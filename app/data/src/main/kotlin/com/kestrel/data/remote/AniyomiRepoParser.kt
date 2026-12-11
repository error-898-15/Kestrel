// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.remote

import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaRepoConfig
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.pluginhost.aniyomi.BundledKotatsuSourceInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ParsedAniyomiRepo(
    val repo: MangaRepoConfig,
    val extensions: List<MangaExtensionMetadata>
)

@Singleton
class AniyomiRepoParser @Inject constructor(
    private val json: Json,
    private val anymeXAndLegadoParsers: AnymeXAndLegadoParsers
) {
    constructor(json: Json) : this(json, AnymeXAndLegadoParsers(json))
    /**
     * Parses raw bytes from any supported Novels & Manga repository:
     * - LNReader v3 plugins JSON (`plugins.min.json`)
     * - Kotatsu Parsers GitHub tree JSON (`api.github.com/repos/KotatsuApp/kotatsu-parsers/git/trees/...`)
     * - GZIP-compressed or raw Protobuf (`index.pb`)
     * - Legacy Aniyomi/Tachiyomi JSON array (`index.min.json`, `index.json`)
     * - Keiyoushi v2 JSON object (`index.json`)
     */
    fun parseBytes(
        rawInputUrl: String,
        resolvedUrl: String,
        rawBytes: ByteArray,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        val payload = if (rawBytes.size >= 2 &&
            rawBytes[0] == 0x1f.toByte() &&
            rawBytes[1] == 0x8b.toByte()
        ) {
            GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
        } else {
            rawBytes
        }

        var idx = 0
        if (payload.size >= 3 &&
            payload[0] == 0xEF.toByte() &&
            payload[1] == 0xBB.toByte() &&
            payload[2] == 0xBF.toByte()
        ) {
            idx = 3
        }
        while (idx < payload.size &&
            (payload[idx] == ' '.code.toByte() ||
                payload[idx] == '\t'.code.toByte() ||
                payload[idx] == '\r'.code.toByte() ||
                payload[idx] == '\n'.code.toByte())
        ) {
            idx++
        }

        val firstByte = payload.getOrNull(idx)
        return if (firstByte == '{'.code.toByte() || firstByte == '['.code.toByte()) {
            parse(rawInputUrl, resolvedUrl, payload.decodeToString(), nowEpochMs)
        } else {
            parseProtobuf(rawInputUrl, resolvedUrl, payload, nowEpochMs)
        }
    }

    /**
     * Builds the full official Kotatsu Parsers catalog directly from the bundled
     * `org.koitharu.kotatsu.parsers.model.MangaParserSource` enum (~882+ manga sources).
     */
    fun buildBundledKotatsuRepo(
        rawInputUrl: String,
        resolvedUrl: String,
        sources: List<BundledKotatsuSourceInfo>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        val repoId = stableId("KOTATSU:$rawInputUrl")
        val extensions = sources.map { src ->
            val langUpper = src.lang.uppercase(Locale.US).ifBlank { "ALL" }
            val langLower = langUpper.lowercase(Locale.US)
            val pkg = "kotatsu.$langLower.${src.enumName.lowercase(Locale.US)}"
            val curatedDomain = CURATED_KOTATSU_SITES.firstOrNull {
                it.name.equals(src.title, ignoreCase = true) ||
                    it.id.equals(src.enumName, ignoreCase = true)
            }?.domain.orEmpty()
            val cleanDomain = src.domain.ifBlank { curatedDomain }
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .trim()
            val iconUrl = cleanDomain.takeIf { it.isNotBlank() }?.let {
                "https://www.google.com/s2/favicons?sz=128&domain=$it"
            }
            val baseUrl = cleanDomain.takeIf { it.isNotBlank() }?.let { "https://$it" }.orEmpty()
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = src.title,
                packageName = pkg,
                apkUrl = "kotatsu://${src.enumName}",
                iconUrl = iconUrl,
                versionName = "1",
                versionCode = 1,
                lang = langUpper,
                isNsfw = src.isNsfw,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = pkg,
                        name = src.title,
                        lang = langLower,
                        baseUrl = baseUrl,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }
        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = "Kotatsu Parsers",
                description = "Official Kotatsu manga sources (bundled, ${extensions.size} sources)",
                badgeLabel = "KOT",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    /**
     * Builds a rich Kotatsu Parsers repo directly from either GitHub's recursive git-tree JSON
     * or the curated fallback manifest if GitHub API rate-limits anonymous requests.
     */
    fun parseKotatsuFallback(
        rawInputUrl: String,
        resolvedUrl: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        val repoId = stableId("KOTATSU:$rawInputUrl")
        val extensions = CURATED_KOTATSU_SITES.map { entry ->
            val pkg = "kotatsu.${entry.lang.lowercase(Locale.US)}.${entry.id}"
            val rawKtUrl = "https://raw.githubusercontent.com/KotatsuApp/kotatsu-parsers/master/${entry.path}"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = entry.name,
                packageName = pkg,
                apkUrl = rawKtUrl,
                iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=${entry.domain}",
                versionName = "1.0.0",
                versionCode = 1,
                lang = entry.lang.uppercase(Locale.US),
                isNsfw = false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = pkg,
                        name = entry.name,
                        lang = entry.lang.lowercase(Locale.US),
                        baseUrl = "https://${entry.domain}",
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }
        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = "Kotatsu Parsers",
                description = "Kotatsu community manga parsers (${extensions.size} sources)",
                badgeLabel = "KOT",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    fun parse(
        rawInputUrl: String,
        resolvedUrl: String,
        rawJson: String,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ParsedAniyomiRepo {
        if (anymeXAndLegadoParsers.isLegadoManifest(rawJson)) {
            return anymeXAndLegadoParsers.parseLegadoRepo(
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                rawJson = rawJson,
                nowEpochMs = nowEpochMs
            )
        }
        if (anymeXAndLegadoParsers.isAnymeXManifest(rawJson, resolvedUrl)) {
            return anymeXAndLegadoParsers.parseAnymeXMangaNovelRepo(
                rawInputUrl = rawInputUrl,
                resolvedUrl = resolvedUrl,
                rawJson = rawJson,
                nowEpochMs = nowEpochMs
            )
        }
        val repoId = stableId("MANGA:$resolvedUrl")
        val repoBase = resolvedUrl.substringBeforeLast('/')
        val root = json.parseToJsonElement(rawJson)

        // 0A. Detect Suwatte repository (`sources.json` with `sources` array containing `.stt` runner entries)
        if (root is JsonObject && root["sources"] is JsonArray && isSuwatteRepoObject(root, resolvedUrl)) {
            return parseSuwatteRepo(repoId, rawInputUrl, resolvedUrl, repoBase, root, nowEpochMs)
        }

        // 0B. Detect Paperback v0.8 / v0.9 repository (`versioning.json` with `builtWith` + `sources`)
        if (root is JsonObject && root["sources"] is JsonArray && isPaperbackRepoObject(root, resolvedUrl)) {
            return parsePaperbackRepo(repoId, rawInputUrl, resolvedUrl, repoBase, root, nowEpochMs)
        }

        // 0C. Detect Aidoku repository (`index.min.json` with `.aix` packages in `sources` object or root array)
        if (isAidokuRepoPayload(root, resolvedUrl)) {
            return parseAidokuRepo(repoId, rawInputUrl, resolvedUrl, repoBase, root, nowEpochMs)
        }

        // 0D. Detect Seanime Marketplace (`manga-provider` entries routed exclusively to Manga tab)
        if (root is JsonArray && isSeanimeMangaArray(root, resolvedUrl)) {
            return parseSeanimeMangaRepo(repoId, rawInputUrl, resolvedUrl, root, nowEpochMs)
        }

        // 1. Detect LNReader v3 plugins array (`id`, `name`, `site`, `lang`, `version`, `url`, `iconUrl`)
        if (root is JsonArray) {
            val firstObj = root.firstOrNull() as? JsonObject
            val isLnReader = firstObj != null &&
                firstObj.str("site") != null &&
                firstObj.str("url")?.endsWith(".js", ignoreCase = true) == true
            if (isLnReader) {
                return parseLnReaderArray(rawInputUrl, resolvedUrl, root, nowEpochMs)
            }

            // 1b. Detect IReader novel extensions JSON array (`pkg` starts with "ireader." or `apk` starts with "ireader-" or `sourceDir` present)
            val isIReader = firstObj != null && (
                firstObj.str("pkg")?.startsWith("ireader.", ignoreCase = true) == true ||
                    firstObj.str("apk")?.startsWith("ireader-", ignoreCase = true) == true ||
                    firstObj["sourceDir"] != null ||
                    resolvedUrl.contains("ireader", ignoreCase = true)
                )
            if (isIReader) {
                return parseIReaderArray(rawInputUrl, resolvedUrl, root, nowEpochMs)
            }

            // 1c. Detect Tsundoku flat JSON array (`isNovel: true` or `.novelextension.` package)
            val isTsundokuFlat = root.any { el ->
                val o = el as? JsonObject ?: return@any false
                o.bool("isNovel") == true ||
                    o.str("pkg")?.contains(".novelextension.", ignoreCase = true) == true
            } || resolvedUrl.contains("tsundoku", ignoreCase = true) ||
                resolvedUrl.contains("novelsourcery", ignoreCase = true)
            if (isTsundokuFlat) {
                return parseTsundokuFlatArray(rawInputUrl, resolvedUrl, root, nowEpochMs)
            }

            // Standard Aniyomi / Tachiyomi JSON array
            val name = deriveRepoName(resolvedUrl)
            val extensions = root.mapIndexedNotNull { _, el ->
                val obj = el as? JsonObject ?: return@mapIndexedNotNull null
                val pkg = obj.str("pkg") ?: obj.str("packageName") ?: return@mapIndexedNotNull null
                val rawName = obj.str("name").orEmpty().ifBlank { pkg }
                val displayName = rawName
                    .replace(Regex("^(Aniyomi|Tachiyomi):\\s*", RegexOption.IGNORE_CASE), "")
                    .ifBlank { rawName }
                val apk = obj.str("apk").orEmpty()
                val apkUrl = when {
                    apk.startsWith("http", ignoreCase = true) -> apk
                    apk.isNotBlank() -> "$repoBase/apk/$apk"
                    else -> ""
                }
                val iconUrl = obj.str("iconUrl") ?: "$repoBase/icon/$pkg.png"
                val lang = obj.str("lang")?.uppercase() ?: "ALL"
                val version = obj.str("version") ?: "1.0"
                val code = obj.int("code") ?: 1
                val nsfw = (obj.int("nsfw") ?: 0) == 1
                val sources = parseSources(obj["sources"] as? JsonArray, displayName, lang, pkg)
                MangaExtensionMetadata(
                    id = stableId("$repoId:$pkg"),
                    repoId = repoId,
                    name = displayName,
                    packageName = pkg,
                    apkUrl = apkUrl,
                    iconUrl = iconUrl,
                    versionName = version,
                    versionCode = code,
                    lang = lang,
                    isNsfw = nsfw,
                    sources = sources,
                    installState = MangaExtensionInstallState.NOT_INSTALLED
                )
            }
            return ParsedAniyomiRepo(
                repo = MangaRepoConfig(
                    id = repoId,
                    url = rawInputUrl,
                    resolvedUrl = resolvedUrl,
                    name = name,
                    description = "Aniyomi / Tachiyomi extension index repository",
                    badgeLabel = name.take(3).uppercase(),
                    addedAtEpochMs = nowEpochMs,
                    lastCheckedEpochMs = nowEpochMs,
                    isHealthy = true
                ),
                extensions = extensions
            )
        }

        val obj = root.jsonObject

        // 2. Detect Kotatsu Parsers GitHub Git Tree JSON (`tree` array with `.kt` parser paths)
        if (obj["tree"] is JsonArray &&
            (rawInputUrl.contains("kotatsu", ignoreCase = true) ||
                resolvedUrl.contains("kotatsu", ignoreCase = true))
        ) {
            return parseKotatsuGitTree(rawInputUrl, resolvedUrl, obj["tree"]!!.jsonArray, nowEpochMs)
        }

        // 3. Keiyoushi / Aniyomi v2 / Tsundoku (NovelSourcery) object schema
        val rawExts = (obj["extensionList"] as? JsonObject)?.get("extensions")?.jsonArray
            ?: obj["extensions"]?.jsonArray
            ?: error("Unrecognized repository JSON schema")
        val rawName = obj.str("name") ?: deriveRepoName(resolvedUrl)
        val isTsundokuRepo = rawName.contains("NovelSourcery", ignoreCase = true) ||
            rawName.contains("Tsundoku", ignoreCase = true) ||
            resolvedUrl.contains("novelsourcery", ignoreCase = true) ||
            resolvedUrl.contains("tsundoku", ignoreCase = true) ||
            rawExts.any { el ->
                val o = el as? JsonObject ?: return@any false
                o.bool("isNovel") == true ||
                    o.str("packageName")?.contains(".novelextension.", ignoreCase = true) == true
            }
        val displayRepoName = when {
            rawName.equals("Keiyoushi", ignoreCase = true) -> "Keiyoushi (manga)"
            rawName.equals("NovelSourcery", ignoreCase = true) -> "Tsundoku Novels (NovelSourcery)"
            isTsundokuRepo && !rawName.contains("novel", ignoreCase = true) -> "$rawName (Tsundoku Novels)"
            else -> rawName
        }
        val extensions = rawExts.mapIndexedNotNull { idx, el ->
            val extObj = el as? JsonObject ?: return@mapIndexedNotNull null
            val rawPkg = extObj.str("packageName") ?: extObj.str("pkg") ?: "ext.$idx"
            val entryIsNovel = extObj.bool("isNovel") == true ||
                rawPkg.contains(".novelextension.", ignoreCase = true) ||
                isTsundokuRepo
            val pkg = if (entryIsNovel && !rawPkg.contains(".novelextension.", ignoreCase = true)) {
                "eu.kanade.tachiyomi.novelextension.${rawPkg.substringAfterLast('.')}"
            } else {
                rawPkg
            }
            val name = extObj.str("name")?.ifBlank { null } ?: pkg
            val res = extObj["resources"] as? JsonObject
            val rawApk = res?.str("apkUrl") ?: extObj.str("apkUrl") ?: extObj.str("apk").orEmpty()
            val apkUrl = when {
                rawApk.startsWith("http", ignoreCase = true) -> rawApk
                rawApk.isNotBlank() -> "$repoBase/apk/$rawApk"
                else -> "$repoBase/apk/$rawPkg.apk"
            }
            val jarUrl = res?.str("jarUrl")
            val iconUrl = res?.str("iconUrl") ?: extObj.str("iconUrl") ?: "$repoBase/icon/$rawPkg.png"
            val versionName = extObj.str("versionName") ?: extObj.str("version") ?: "1.0"
            val versionCode = extObj.str("versionCode")?.toIntOrNull()
                ?: extObj.int("versionCode")
                ?: 1
            val contentWarning = extObj.str("contentWarning").orEmpty()
            val nsfw = contentWarning.contains("NSFW", ignoreCase = true) ||
                contentWarning.contains("18") ||
                extObj.int("nsfw") == 1 ||
                extObj.bool("nsfw") == true
            val sources = parseSources(extObj["sources"] as? JsonArray, name, "ALL", pkg)
            val distinctLangs = sources.map { it.lang.uppercase() }.filter { it.isNotBlank() }.distinct()
            val lang = if (distinctLangs.size == 1) distinctLangs.first() else "ALL"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = apkUrl,
                jarUrl = jarUrl,
                iconUrl = iconUrl,
                versionName = versionName,
                versionCode = versionCode,
                lang = lang,
                isNsfw = nsfw,
                sources = sources,
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }
        val customBadge = obj.str("badgeLabel")?.takeIf { it.isNotBlank() }
        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = displayRepoName,
                description = when {
                    rawName.equals("Keiyoushi", ignoreCase = true) ->
                        "The community manga extension repo for Tachiyomi / Mihon / Aniyomi"
                    isTsundokuRepo ->
                        "Official Tsundoku / NovelSourcery light novel & web novel extensions (${extensions.size} sources)"
                    else ->
                        "Extension repository (${extensions.size} sources)"
                },
                badgeLabel = when {
                    rawName.equals("Keiyoushi", ignoreCase = true) -> "KEI"
                    isTsundokuRepo -> "TSU"
                    customBadge != null -> customBadge.take(4).uppercase()
                    else -> displayRepoName.take(3).uppercase()
                },
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }


    private fun parseIReaderArray(
        rawInputUrl: String,
        resolvedUrl: String,
        root: JsonArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoId = stableId("IREADER:$resolvedUrl")
        val repoBase = resolvedUrl.substringBefore('?').substringBeforeLast('/')
        val extensions = root.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val rawPkg = obj.str("pkg")?.trim()?.takeIf { it.isNotBlank() }
                ?: obj.str("packageName")?.trim()?.takeIf { it.isNotBlank() }
                ?: "ireader.source.$idx"
            val pkg = if (rawPkg.startsWith("ireader.", ignoreCase = true)) rawPkg else "ireader.$rawPkg"
            val name = obj.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: rawPkg
            val apk = obj.str("apk")?.trim().orEmpty()
            val apkUrl = when {
                apk.startsWith("http://", ignoreCase = true) || apk.startsWith("https://", ignoreCase = true) -> apk
                apk.isNotBlank() -> "$repoBase/apk/$apk"
                else -> "$repoBase/apk/$rawPkg.apk"
            }
            val jarUrl = when {
                apk.endsWith(".apk", ignoreCase = true) && !apk.startsWith("http", ignoreCase = true) ->
                    "$repoBase/jar/${apk.removeSuffix(".apk")}.jar"
                else -> obj.str("jarUrl")
            }
            val iconUrl = obj.str("iconUrl")?.takeIf { it.isNotBlank() }
                ?: if (apk.endsWith(".apk", ignoreCase = true) && !apk.startsWith("http", ignoreCase = true)) {
                    "$repoBase/icon/${apk.removeSuffix(".apk")}.png"
                } else {
                    "$repoBase/icon/$rawPkg.png"
                }
            val lang = obj.str("lang")?.trim()?.uppercase(Locale.US)?.ifBlank { "EN" } ?: "EN"
            val version = obj.str("version")?.trim()?.ifBlank { "1.0" } ?: "1.0"
            val code = obj.int("code") ?: obj.int("versionCode") ?: 1
            val nsfw = obj.bool("nsfw") == true || obj.int("nsfw") == 1
            val sourceId = obj.str("id")?.takeIf { it.isNotBlank() } ?: pkg
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = apkUrl,
                jarUrl = jarUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = code,
                lang = lang,
                isNsfw = nsfw,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = sourceId,
                        name = name,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = "",
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.let(::deduplicateKeepingNewest)

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = deriveRepoName(resolvedUrl),
                description = "Official IReader novel extensions repository (${extensions.size} sources)",
                badgeLabel = "IRD",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parseTsundokuFlatArray(
        rawInputUrl: String,
        resolvedUrl: String,
        root: JsonArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoId = stableId("TSUNDOKU:$resolvedUrl")
        val repoBase = resolvedUrl.substringBefore('?').substringBeforeLast('/')
        val extensions = root.mapIndexedNotNull { _, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val rawPkg = obj.str("pkg") ?: obj.str("packageName") ?: return@mapIndexedNotNull null
            val isNovel = obj.bool("isNovel") == true ||
                rawPkg.contains(".novelextension.", ignoreCase = true)
            if (!isNovel && root.any { (it as? JsonObject)?.bool("isNovel") == true }) {
                return@mapIndexedNotNull null
            }
            val pkg = if (rawPkg.contains(".novelextension.", ignoreCase = true)) {
                rawPkg
            } else {
                "eu.kanade.tachiyomi.novelextension.${rawPkg.substringAfterLast('.')}"
            }
            val rawName = obj.str("name").orEmpty().ifBlank { pkg }
            val displayName = rawName
                .replace(Regex("^(Tsundoku|Tachiyomi|Aniyomi):\\s*", RegexOption.IGNORE_CASE), "")
                .ifBlank { rawName }
            val apk = obj.str("apk").orEmpty()
            val apkUrl = when {
                apk.startsWith("http", ignoreCase = true) -> apk
                apk.isNotBlank() -> "$repoBase/apk/$apk"
                else -> ""
            }
            val iconUrl = obj.str("iconUrl") ?: "$repoBase/icon/$rawPkg.png"
            val lang = obj.str("lang")?.uppercase(Locale.US) ?: "ALL"
            val version = obj.str("version") ?: "1.0"
            val code = obj.int("code") ?: 1
            val nsfw = obj.int("nsfw") == 1 || obj.bool("nsfw") == true
            val sources = parseSources(obj["sources"] as? JsonArray, displayName, lang, pkg)
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = displayName,
                packageName = pkg,
                apkUrl = apkUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = code,
                lang = lang,
                isNsfw = nsfw,
                sources = sources,
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.let(::deduplicateKeepingNewest)

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = deriveRepoName(resolvedUrl),
                description = "Tsundoku novel extensions repository (${extensions.size} sources)",
                badgeLabel = "TSU",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parseLnReaderArray(
        rawInputUrl: String,
        resolvedUrl: String,
        root: JsonArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoId = stableId("LNREADER:$resolvedUrl")
        val extensions = root.mapIndexedNotNull { _, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val pluginId = obj.str("id")?.trim()?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val name = obj.str("name")?.trim()?.takeIf { it.isNotBlank() } ?: pluginId
            val site = obj.str("site")?.trim().orEmpty()
            val jsUrl = obj.str("url")?.trim().orEmpty()
            val iconUrl = obj.str("iconUrl")?.trim()
            val version = obj.str("version")?.trim() ?: "3.0.0"
            val rawLang = obj.str("lang")?.trim().orEmpty()
            val langCode = normalizeLnReaderLang(rawLang)
            val pkg = "lnreader.$pluginId"
            val numericCode = version.split(".").mapNotNull { it.toIntOrNull() }
                .fold(0) { acc, part -> acc * 100 + part }.coerceAtLeast(1)

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = jsUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = numericCode,
                lang = langCode,
                isNsfw = name.contains("18+", ignoreCase = true) || name.contains("nsfw", ignoreCase = true),
                sources = listOf(
                    MangaSourceDescriptor(
                        id = pkg,
                        name = name,
                        lang = langCode.lowercase(Locale.US),
                        baseUrl = site,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.let(::deduplicateKeepingNewest)
        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = "LNReader Novels",
                description = "Official LNReader v3 light novel & web novel plugins (${extensions.size} plugins)",
                badgeLabel = "LNR",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parseKotatsuGitTree(
        rawInputUrl: String,
        resolvedUrl: String,
        tree: JsonArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoId = stableId("KOTATSU:$rawInputUrl")
        val curatedByFile = CURATED_KOTATSU_SITES.associateBy { it.path.substringAfterLast('/') }
        val prefix = "src/main/kotlin/org/koitharu/kotatsu/parsers/site/"
        val parsed = tree.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            if (item.str("type") != "blob") return@mapNotNull null
            val path = item.str("path").orEmpty()
            if (!path.startsWith(prefix) || !path.endsWith(".kt")) return@mapNotNull null
            val rel = path.removePrefix(prefix)
            val parts = rel.split("/")
            val fileName = parts.last()
            val className = fileName.removeSuffix(".kt")
            if (className.endsWith("Base") || className == "Common" || className == "MangaParser" || className == "PagedMangaParser" || className == "SinglePageMangaParser") {
                return@mapNotNull null
            }
            val langDir = parts.firstOrNull()?.takeIf { it.length in 2..3 } ?: "en"
            val lang = langDir.uppercase(Locale.US)
            val curated = curatedByFile[fileName]
            val readableName = curated?.name ?: className
                .replace(Regex("([a-z])([A-Z])"), "$1 $2")
                .trim()
            val domain = curated?.domain ?: "${className.lowercase(Locale.US)}.com"
            val pkg = "kotatsu.${langDir.lowercase(Locale.US)}.${className.lowercase(Locale.US)}"
            val rawKtUrl = "https://raw.githubusercontent.com/KotatsuApp/kotatsu-parsers/master/$path"

            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = readableName,
                packageName = pkg,
                apkUrl = rawKtUrl,
                iconUrl = "https://www.google.com/s2/favicons?sz=128&domain=$domain",
                versionName = "1.0.0",
                versionCode = 1,
                lang = lang,
                isNsfw = false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = pkg,
                        name = readableName,
                        lang = langDir.lowercase(Locale.US),
                        baseUrl = "https://$domain",
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        if (parsed.isEmpty()) {
            return parseKotatsuFallback(rawInputUrl, resolvedUrl, nowEpochMs)
        }

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = "Kotatsu Parsers",
                description = "Kotatsu community manga parsers (${parsed.size} sources)",
                badgeLabel = "KOT",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = parsed
        )
    }

    private fun normalizeLnReaderLang(raw: String): String {
        val clean = raw.replace("\u200E", "").trim().lowercase(Locale.US)
        return when {
            clean.contains("english") || clean == "en" -> "EN"
            clean.contains("arab") || clean.contains("العربية") -> "AR"
            clean.contains("español") || clean.contains("spanish") -> "ES"
            clean.contains("français") || clean.contains("french") -> "FR"
            clean.contains("indonesia") -> "ID"
            clean.contains("portugu") -> "PT"
            clean.contains("русский") || clean.contains("russian") -> "RU"
            clean.contains("日本語") || clean.contains("japanese") -> "JA"
            clean.contains("한국") || clean.contains("korean") -> "KO"
            clean.contains("中文") || clean.contains("chinese") -> "ZH"
            clean.contains("tiếng") || clean.contains("viet") -> "VI"
            clean.contains("türk") || clean.contains("turkish") -> "TR"
            clean.contains("bengali") || clean.contains("বাংলা") -> "BN"
            clean.isBlank() -> "ALL"
            else -> clean.take(3).uppercase(Locale.US)
        }
    }

    private fun parseProtobuf(
        rawInputUrl: String,
        resolvedUrl: String,
        payload: ByteArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoId = stableId("MANGA:$resolvedUrl")
        val repoBase = resolvedUrl.substringBeforeLast('/')
        val rootFields = decodeProtoMessage(payload)
        val rawName = protoString(rootFields, 1).ifBlank { deriveRepoName(resolvedUrl) }
        val displayRepoName = if (rawName.equals("Keiyoushi", ignoreCase = true)) {
            "Keiyoushi (manga)"
        } else {
            rawName
        }
        val badgeLabel = if (rawName.equals("Keiyoushi", ignoreCase = true)) {
            "KEI"
        } else {
            displayRepoName.take(3).uppercase()
        }
        val extBytesList = rootFields[2]?.mapNotNull { it.bytes }.orEmpty()
        val extensions = extBytesList.mapIndexedNotNull { idx, extBytes ->
            val fields = decodeProtoMessage(extBytes)
            val pkg = protoString(fields, 1).ifBlank { "ext.$idx" }
            val name = protoString(fields, 2).ifBlank { pkg }
            val apkName = protoString(fields, 3)
            val apkUrl = when {
                apkName.startsWith("http", ignoreCase = true) -> apkName
                apkName.isNotBlank() -> "$repoBase/apk/$apkName"
                else -> ""
            }
            val jarUrl = protoString(fields, 4).takeIf { it.isNotBlank() }
            val iconUrl = protoString(fields, 5).takeIf { it.isNotBlank() } ?: "$repoBase/icon/$pkg.png"
            val versionName = protoString(fields, 6).ifBlank { "1.0" }
            val versionCode = fields[7]?.firstOrNull()?.varint?.toInt() ?: 1
            val nsfw = (fields[8]?.firstOrNull()?.varint ?: 0L) != 0L
            val sources = fields[9].orEmpty().mapNotNull { pv ->
                val sb = pv.bytes ?: return@mapNotNull null
                val s = decodeProtoMessage(sb)
                val sid = protoString(s, 1).ifBlank { "${pkg}_${s.hashCode()}" }
                MangaSourceDescriptor(
                    id = sid,
                    name = protoString(s, 2).ifBlank { name },
                    lang = protoString(s, 3).ifBlank { "all" },
                    baseUrl = protoString(s, 4)
                )
            }
            val distinctLangs = sources.map { it.lang.uppercase() }.filter { it.isNotBlank() }.distinct()
            val lang = if (distinctLangs.size == 1) distinctLangs.first() else "ALL"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = apkUrl,
                jarUrl = jarUrl,
                iconUrl = iconUrl,
                versionName = versionName,
                versionCode = versionCode,
                lang = lang,
                isNsfw = nsfw,
                sources = sources,
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }
        require(extensions.isNotEmpty()) {
            "Unrecognized or empty Protobuf repository at $resolvedUrl"
        }
        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = displayRepoName,
                description = if (rawName.equals("Keiyoushi", ignoreCase = true)) {
                    "The community manga extension repo for Tachiyomi / Mihon / Aniyomi"
                } else {
                    "Aniyomi / Keiyoushi extension repository (${extensions.size} extensions)"
                },
                badgeLabel = badgeLabel,
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private class ProtoVal(val wireType: Int, val varint: Long = 0L, val bytes: ByteArray? = null)

    private fun decodeProtoMessage(buf: ByteArray): Map<Int, List<ProtoVal>> {
        val fields = HashMap<Int, MutableList<ProtoVal>>()
        var pos = 0
        while (pos < buf.size) {
            val (tag, p1) = readVarint(buf, pos)
            pos = p1
            val fieldNum = (tag ushr 3).toInt()
            val wireType = (tag and 0x7L).toInt()
            val value = when (wireType) {
                0 -> {
                    val (v, p2) = readVarint(buf, pos)
                    pos = p2
                    ProtoVal(wireType, varint = v)
                }
                2 -> {
                    val (lenLong, p2) = readVarint(buf, pos)
                    val len = lenLong.toInt().coerceAtLeast(0)
                    val end = (p2 + len).coerceAtMost(buf.size)
                    val slice = buf.copyOfRange(p2, end)
                    pos = end
                    ProtoVal(wireType, bytes = slice)
                }
                1 -> {
                    pos = (pos + 8).coerceAtMost(buf.size)
                    ProtoVal(wireType)
                }
                5 -> {
                    pos = (pos + 4).coerceAtMost(buf.size)
                    ProtoVal(wireType)
                }
                else -> return fields
            }
            fields.getOrPut(fieldNum) { ArrayList() }.add(value)
        }
        return fields
    }

    private fun readVarint(buf: ByteArray, start: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = start
        while (pos < buf.size && shift < 64) {
            val b = buf[pos++].toInt() and 0xFF
            result = result or ((b.toLong() and 0x7FL) shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
        }
        return result to pos
    }

    private fun protoString(fields: Map<Int, List<ProtoVal>>, fieldNum: Int): String =
        fields[fieldNum]?.firstOrNull()?.bytes?.decodeToString().orEmpty()

    private fun parseSources(
        array: JsonArray?,
        fallbackName: String,
        fallbackLang: String,
        pkg: String
    ): List<MangaSourceDescriptor> {
        val isAnimePkg = pkg.contains(".animeextension.", ignoreCase = true)
        if (array == null) {
            return if (isAnimePkg) {
                listOf(
                    MangaSourceDescriptor(
                        id = pkg,
                        name = fallbackName,
                        lang = fallbackLang,
                        baseUrl = "",
                        isVideo = true
                    )
                )
            } else {
                emptyList()
            }
        }
        return array.mapIndexedNotNull { idx, el ->
            val s = el as? JsonObject ?: return@mapIndexedNotNull null
            MangaSourceDescriptor(
                id = s.str("id") ?: "${pkg}_$idx",
                name = s.str("name") ?: fallbackName,
                lang = s.str("language") ?: s.str("lang") ?: fallbackLang,
                baseUrl = s.str("homeUrl") ?: s.str("baseUrl").orEmpty(),
                isVideo = isAnimePkg || s.bool("isVideo") == true
            )
        }
    }

    private fun isTrackerOnlySource(id: String, name: String): Boolean {
        val idLow = id.lowercase(Locale.US).trim()
        val nameLow = name.lowercase(Locale.US).trim()
        val trackerTokens = setOf(
            "anilist",
            "myanimelist",
            "mal",
            "kitsu",
            "mangaupdates",
            "mangabaka",
            "shikimori",
            "simkl",
            "bangumi",
            "suwayomi-tracker"
        )
        return idLow in trackerTokens ||
            nameLow in trackerTokens ||
            idLow.endsWith(".anilist") ||
            idLow.endsWith(".mangabaka") ||
            idLow.endsWith(".myanimelist") ||
            idLow.endsWith(".kitsu") ||
            idLow.endsWith(".mangaupdates") ||
            idLow.contains("tracker")
    }

    private fun deriveRepoName(url: String): String = when {
        "ireader" in url.lowercase(Locale.US) -> "IReader Novels"
        "novelsourcery" in url.lowercase(Locale.US) -> "Tsundoku Novels (NovelSourcery)"
        "tsundoku" in url.lowercase(Locale.US) -> "Tsundoku Novels"
        "lnreader" in url.lowercase(Locale.US) -> "LNReader Novels"
        "kotatsu" in url.lowercase(Locale.US) -> "Kotatsu Parsers"
        "aniyomiorg" in url -> "Aniyomi Extensions"
        "keiyoushi" in url -> "Keiyoushi (manga)"
        "salmanbappi" in url -> "SalmanBappi Extensions"
        "bubz727" in url -> "Anime Repo ID (Aniyomi)"
        else -> url.substringAfter("://").substringBefore('/').ifBlank { "Repository" }
    }

    /**
     * Best-effort display name derived purely from a repository URL (`owner/repo` for git hosts,
     * otherwise the bare host name). Returns an empty string when nothing useful can be inferred
     * so callers can chain `.ifBlank { "Fallback" }`.
     */
    private fun inferRepoName(url: String): String {
        val clean = url.trim().substringBefore('#').substringBefore('?')
        if (clean.isBlank()) return ""
        val noScheme = clean.substringAfter("://", clean)
        val host = noScheme.substringBefore('/').lowercase(Locale.US).removePrefix("www.")
        val segments = noScheme.substringAfter('/', "").split('/').filter { it.isNotBlank() }
        val isGitHost = host == "raw.githubusercontent.com" ||
            host == "github.com" ||
            host == "gitlab.com" ||
            host == "codeberg.org" ||
            host == "raw.githack.com" ||
            host == "cdn.jsdelivr.net"
        return when {
            isGitHost && segments.size >= 2 -> "${segments[0]}/${segments[1]}"
            isGitHost -> segments.firstOrNull().orEmpty()
            else -> host
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    /**
     * Deduplicates repo entries by [MangaExtensionMetadata.id], keeping the newest release
     * (highest [MangaExtensionMetadata.versionCode], breaking ties by semantic versionName).
     * Fixes repos like IReader repov2 where older broken APKs (e.g. AllNovelFull v2.1 novgo.net)
     * appear earlier in index.min.json than the newer fixed APK (v2.3 allnovelfull.com).
     */
    private fun deduplicateKeepingNewest(
        items: List<MangaExtensionMetadata>
    ): List<MangaExtensionMetadata> {
        val bestById = LinkedHashMap<String, MangaExtensionMetadata>(items.size)
        for (item in items) {
            val prev = bestById[item.id]
            if (prev == null || isNewerExtensionVersion(item, prev)) {
                bestById[item.id] = item
            }
        }
        return bestById.values.toList()
    }

    private fun isNewerExtensionVersion(
        candidate: MangaExtensionMetadata,
        current: MangaExtensionMetadata
    ): Boolean {
        if (candidate.versionCode != current.versionCode) {
            return candidate.versionCode > current.versionCode
        }
        val candParts = candidate.versionName.split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() }
        val currParts = current.versionName.split(Regex("[^0-9]+")).mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(candParts.size, currParts.size)
        for (i in 0 until maxLen) {
            val c = candParts.getOrElse(i) { 0 }
            val p = currParts.getOrElse(i) { 0 }
            if (c != p) return c > p
        }
        return false
    }

    private fun stableId(seed: String): String =
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    private data class CuratedKotatsuEntry(
        val id: String,
        val name: String,
        val lang: String,
        val domain: String,
        val path: String
    )


    private fun isSuwatteRepoObject(obj: JsonObject, resolvedUrl: String): Boolean {
        if ("listName" in obj || "catalogVersion" in obj) return true
        if (resolvedUrl.endsWith("/sources.json", ignoreCase = true) && "builtWith" !in obj) {
            val first = (obj["sources"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return false
            return "thumbnail" in first || "environment" in first || "path" in first
        }
        return false
    }

    private fun isPaperbackRepoObject(obj: JsonObject, resolvedUrl: String): Boolean {
        if ("builtWith" in obj || "repository" in obj) return true
        return resolvedUrl.endsWith("/versioning.json", ignoreCase = true)
    }

    private fun isAidokuRepoPayload(root: kotlinx.serialization.json.JsonElement, resolvedUrl: String): Boolean {
        val arr = when (root) {
            is JsonObject -> root["sources"] as? JsonArray
            is JsonArray -> root
            else -> null
        } ?: return false
        val first = arr.firstOrNull() as? JsonObject ?: return false
        val dl = first.str("downloadURL") ?: first.str("file").orEmpty()
        return dl.endsWith(".aix", ignoreCase = true) ||
            (resolvedUrl.contains("aidoku", ignoreCase = true) && ("downloadURL" in first || "file" in first))
    }

    private fun isSeanimeMangaArray(arr: JsonArray, resolvedUrl: String): Boolean {
        return arr.mapNotNull { it as? JsonObject }.any { obj ->
            "manifestURI" in obj && obj.str("type").equals("manga-provider", ignoreCase = true)
        }
    }

    private fun parseSuwatteRepo(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        repoBase: String,
        obj: JsonObject,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val listName = obj.str("listName")?.takeIf { it.isNotBlank() }
            ?: inferRepoName(resolvedUrl).ifBlank { "Suwatte" }
        val sourcesArr = obj["sources"] as? JsonArray ?: JsonArray(emptyList())
        val extensions = sourcesArr.mapNotNull { el ->
            val src = el as? JsonObject ?: return@mapNotNull null
            val id = src.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = src.str("name")?.takeIf { it.isNotBlank() } ?: id
            val runnerType = src.str("type")?.lowercase(Locale.US).orEmpty()
            val caps = (src["capabilities"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase() }.orEmpty()
            val isTracker = runnerType == "tracker" ||
                isTrackerOnlySource(id, name) ||
                (caps.isNotEmpty() && caps.all { it.contains("track") || it.contains("sync") })
            if (isTracker) return@mapNotNull null
            val path = src.str("path")?.takeIf { it.isNotBlank() } ?: id
            val website = src.str("website").orEmpty()
            val thumb = src.str("thumbnail")
            val version = src.str("version").orEmpty().ifBlank { "1.0" }
            val langs = (src["languages"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val lang = langs.firstOrNull()?.uppercase(Locale.US)?.ifBlank { "EN" } ?: "EN"
            val isNovel = "novels" in caps || "novel" in caps || name.contains("novel", ignoreCase = true)
            val bundleUrl = if (path.startsWith("http://") || path.startsWith("https://")) {
                path
            } else {
                "$repoBase/sources/${path.removeSuffix(".stt")}.stt"
            }
            val iconUrl = when {
                thumb.isNullOrBlank() -> null
                thumb.startsWith("http://") || thumb.startsWith("https://") -> thumb
                else -> "$repoBase/assets/${thumb.trimStart('/')}"
            }
            val pkg = if (isNovel) "suwatte.novel.$id" else "suwatte.manga.$id"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = bundleUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = 1,
                lang = lang,
                isNsfw = (src["rating"] as? JsonPrimitive)?.intOrNull?.let { it >= 2 } ?: false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = "suwatte:$pkg",
                        name = name,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = website,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = listName,
                description = "Suwatte repository (${extensions.size} sources)",
                badgeLabel = "SUW",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parsePaperbackRepo(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        repoBase: String,
        obj: JsonObject,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoMeta = obj["repository"] as? JsonObject
        val repoName = repoMeta?.str("name")?.takeIf { it.isNotBlank() }
            ?: inferRepoName(resolvedUrl).ifBlank { "Paperback" }
        val toolchain = (obj["builtWith"] as? JsonObject)?.str("toolchain").orEmpty()
        val isV09 = toolchain.startsWith("1.") || resolvedUrl.contains("/0.9/", ignoreCase = true)
        val sourcesArr = obj["sources"] as? JsonArray ?: JsonArray(emptyList())

        val extensions = sourcesArr.mapNotNull { el ->
            val src = el as? JsonObject ?: return@mapNotNull null
            val id = src.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = src.str("name")?.takeIf { it.isNotBlank() } ?: id
            // Paperback 0.9 capability flags: 1 = MANGA_CHAPTERS, 2 = MANGA_TRACKING.
            // Skip tracker-only extensions (AniList, MangaBaka, MAL, Kitsu, etc.) that cannot serve chapters.
            val capInts = (src["capabilities"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                .orEmpty()
            val isTrackerCap = capInts.isNotEmpty() && (2 in capInts) && (1 !in capInts)
            if (isTrackerCap || isTrackerOnlySource(id, name)) return@mapNotNull null
            val version = src.str("version").orEmpty().ifBlank { "1.0.0" }
            val website = src.str("websiteBaseURL").orEmpty()
            val icon = src.str("icon")
            val lang = src.str("language")?.uppercase(Locale.US)?.ifBlank { "EN" } ?: "EN"
            val rating = src.str("contentRating").orEmpty()
            val badges = (src["badges"] as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.str("label")?.lowercase(Locale.US) }
                .orEmpty()
            val isNovel = name.contains("novel", ignoreCase = true) ||
                id.contains("novel", ignoreCase = true) ||
                badges.any { it == "novel" || it == "novels" || it == "light novel" }
            val scriptName = if (isV09) "index.js" else "source.js"
            val bundleUrl = "$repoBase/$id/$scriptName"
            val iconUrl = when {
                icon.isNullOrBlank() -> null
                icon.startsWith("http://") || icon.startsWith("https://") -> icon
                isV09 -> "$repoBase/$id/static/$icon"
                else -> "$repoBase/$id/includes/$icon"
            }
            val pkg = if (isNovel) "paperback.novel.$id" else "paperback.manga.$id"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = bundleUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = 1,
                lang = lang,
                isNsfw = rating.equals("ADULT", true),
                sources = listOf(
                    MangaSourceDescriptor(
                        id = "paperback:$pkg",
                        name = name,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = website,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = repoName,
                description = "Paperback repository (${extensions.size} sources)",
                badgeLabel = "PB",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parseAidokuRepo(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        repoBase: String,
        root: kotlinx.serialization.json.JsonElement,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoName = (root as? JsonObject)?.str("name")?.takeIf { it.isNotBlank() }
            ?: inferRepoName(resolvedUrl).ifBlank { "Aidoku" }
        val sourcesArr = when (root) {
            is JsonObject -> root["sources"] as? JsonArray ?: JsonArray(emptyList())
            is JsonArray -> root
            else -> JsonArray(emptyList())
        }
        val extensions = sourcesArr.mapNotNull { el ->
            val src = el as? JsonObject ?: return@mapNotNull null
            val id = src.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = src.str("name")?.takeIf { it.isNotBlank() } ?: id
            val rawDl = src.str("downloadURL") ?: src.str("file") ?: return@mapNotNull null
            val trimmedDl = rawDl.trimStart('/')
            val aixUrl = when {
                rawDl.startsWith("http://", ignoreCase = true) || rawDl.startsWith("https://", ignoreCase = true) -> rawDl
                trimmedDl.startsWith("sources/", ignoreCase = true) || trimmedDl.contains("/") -> "$repoBase/$trimmedDl"
                else -> "$repoBase/sources/$trimmedDl"
            }
            val rawIcon = src.str("iconURL") ?: src.str("icon")
            val trimmedIcon = rawIcon?.trimStart('/')
            val iconUrl = when {
                trimmedIcon.isNullOrBlank() -> null
                trimmedIcon.startsWith("http://", ignoreCase = true) || trimmedIcon.startsWith("https://", ignoreCase = true) -> trimmedIcon
                trimmedIcon.startsWith("icons/", ignoreCase = true) || trimmedIcon.contains("/") -> "$repoBase/$trimmedIcon"
                else -> "$repoBase/icons/$trimmedIcon"
            }
            val langs = (src["languages"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val lang = (langs.firstOrNull() ?: src.str("lang") ?: "EN").uppercase(Locale.US)
            val baseUrl = src.str("baseURL").orEmpty()
            val version = (src["version"] as? JsonPrimitive)?.contentOrNull ?: "1"
            val pkg = "aidoku.${id.lowercase(Locale.US)}"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = aixUrl,
                iconUrl = iconUrl,
                versionName = version,
                versionCode = version.toIntOrNull() ?: 1,
                lang = lang,
                isNsfw = ((src["contentRating"] as? JsonPrimitive)?.intOrNull ?: (src["nsfw"] as? JsonPrimitive)?.intOrNull ?: 0) >= 2,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = "aidoku:$pkg",
                        name = name,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = baseUrl,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = repoName,
                description = "Aidoku .aix repository (${extensions.size} sources)",
                badgeLabel = "AID",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private fun parseSeanimeMangaRepo(
        repoId: String,
        rawInputUrl: String,
        resolvedUrl: String,
        arr: JsonArray,
        nowEpochMs: Long
    ): ParsedAniyomiRepo {
        val repoName = when {
            resolvedUrl.contains("Seanime-contributions", true) -> "Seanime Manga (Pal)"
            resolvedUrl.contains("Bas1874", true) -> "Bas1874 Seanime Manga"
            else -> inferRepoName(resolvedUrl).ifBlank { "Seanime Manga" }
        }
        val extensions = arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            if (!obj.str("type").equals("manga-provider", ignoreCase = true)) return@mapNotNull null
            val id = obj.str("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: id
            val manifestUri = obj.str("manifestURI")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val lang = obj.str("lang")?.uppercase(Locale.US)?.ifBlank { "EN" } ?: "EN"
            val iconUrl = obj.str("icon")?.takeIf { it.startsWith("http") }
            val version = obj.str("version").orEmpty().ifBlank { "1.0.0" }
            val website = obj.str("website").orEmpty()
            val pkg = "seanime.manga.$id"
            MangaExtensionMetadata(
                id = stableId("$repoId:$pkg"),
                repoId = repoId,
                name = name,
                packageName = pkg,
                apkUrl = "seanime-manga://$manifestUri",
                iconUrl = iconUrl,
                versionName = version,
                versionCode = 1,
                lang = lang,
                isNsfw = false,
                sources = listOf(
                    MangaSourceDescriptor(
                        id = "seanime_manga:$pkg",
                        name = name,
                        lang = lang.lowercase(Locale.US),
                        baseUrl = website,
                        isVideo = false
                    )
                ),
                installState = MangaExtensionInstallState.NOT_INSTALLED
            )
        }.distinctBy { it.id }

        return ParsedAniyomiRepo(
            repo = MangaRepoConfig(
                id = repoId,
                url = rawInputUrl,
                resolvedUrl = resolvedUrl,
                name = repoName,
                description = "Seanime Manga providers (${extensions.size} sources)",
                badgeLabel = "SEA",
                addedAtEpochMs = nowEpochMs,
                lastCheckedEpochMs = nowEpochMs,
                isHealthy = true
            ),
            extensions = extensions
        )
    }

    private companion object {
        val CURATED_KOTATSU_SITES = listOf(
            CuratedKotatsuEntry("mangadex", "MangaDex", "ALL", "mangadex.org", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/all/MangaDexParser.kt"),
            CuratedKotatsuEntry("mangakakalot", "MangaKakalot", "EN", "mangakakalot.com", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/mangabox/en/MangaKakalot.kt"),
            CuratedKotatsuEntry("manganato", "MangaNato", "EN", "manganato.com", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/mangabox/en/MangaNato.kt"),
            CuratedKotatsuEntry("asurascans", "Asura Scans", "EN", "asuracomic.net", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/en/AsuraScansParser.kt"),
            CuratedKotatsuEntry("mangapark", "MangaPark", "EN", "mangapark.net", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/en/MangaPark.kt"),
            CuratedKotatsuEntry("bato", "Bato.to", "ALL", "bato.to", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/all/BatoTo.kt"),
            CuratedKotatsuEntry("weebcentral", "WeebCentral", "EN", "weebcentral.com", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/en/WeebCentral.kt"),
            CuratedKotatsuEntry("flamecomics", "Flame Comics", "EN", "flamecomics.xyz", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/en/FlameComics.kt"),
            CuratedKotatsuEntry("reaperscans", "Reaper Scans", "EN", "reaperscans.com", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/en/ReaperScans.kt"),
            CuratedKotatsuEntry("mangafire", "MangaFire", "ALL", "mangafire.to", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/all/MangaFire.kt"),
            CuratedKotatsuEntry("mangabuddy", "MangaBuddy", "EN", "mangabuddy.com", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/madtheme/en/MangaBuddy.kt"),
            CuratedKotatsuEntry("comick", "ComicK", "ALL", "comick.io", "src/main/kotlin/org/koitharu/kotatsu/parsers/site/all/ComickFunParser.kt")
        )
    }
}
