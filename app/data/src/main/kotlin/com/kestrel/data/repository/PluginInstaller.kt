// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import com.kestrel.data.remote.RepoUrlResolver
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.pluginhost.PluginSandbox
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PluginInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val urlResolver: RepoUrlResolver,
    private val json: Json
) {
    private fun pluginDirectory(repoId: String): File =
        File(context.filesDir, "plugins/$repoId").apply { mkdirs() }

    fun targetFile(plugin: PluginMetadata): File {
        val ext = when (plugin.repoType) {
            RepoType.CLOUDSTREAM -> "cs3"
            RepoType.HIKARI -> if (isJsDownloadUrl(plugin.downloadUrl)) "js" else "hiki"
            RepoType.SKYSTREAM -> "sky"
            RepoType.VEGA -> "vega.json"
            RepoType.ZANGETSU,
            RepoType.NUVIO -> "js"
            RepoType.STREMIO -> "json"
            RepoType.ANYMEX -> "js"
            RepoType.ECHO -> "eapk"
            RepoType.SEANIME -> "js"
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> "json"
        }
        val safeName = plugin.internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(pluginDirectory(plugin.repoId), "$safeName.$ext")
    }

    fun isInstalledOnDisk(plugin: PluginMetadata): Boolean {
        if (plugin.repoType == RepoType.STREMIO) return true
        val path = plugin.localFilePath ?: return false
        val file = File(path)
        return file.exists() && file.length() > 0L
    }

    fun downloadAndVerify(plugin: PluginMetadata): File {
        if (plugin.repoType == RepoType.CLOUDSTREAM) {
            require(plugin.apiVersion in 0..PluginSandbox.SUPPORTED_CLOUDSTREAM_API_VERSION) {
                "Unsupported plugin API version ${plugin.apiVersion}"
            }
        }

        val destFile = targetFile(plugin)
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        if (tmpFile.exists()) tmpFile.delete()

        if (plugin.repoType == RepoType.VEGA) {
            downloadVegaBundle(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.ECHO) {
            downloadEchoExtensionPackage(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.SEANIME) {
            downloadSeanimeExtensionScript(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.ANYMEX &&
            plugin.downloadUrl.trim().substringBefore('?').endsWith(".json", ignoreCase = true)
        ) {
            downloadSoraModuleScript(plugin, tmpFile)
        } else {
            val candidates = buildDownloadCandidates(plugin)
            var lastError: Throwable? = null
            var downloaded = false

            for (candidateUrl in candidates) {
                for (attempt in 1..2) {
                    try {
                        downloadToFile(candidateUrl, tmpFile)
                        when (plugin.repoType) {
                            RepoType.CLOUDSTREAM -> verifyCs3Archive(tmpFile)
                            RepoType.HIKARI -> if (isJsDownloadUrl(candidateUrl) || destFile.extension.equals("js", true)) verifyJsScript(tmpFile, "HIKARI") else verifyHikiArchive(tmpFile)
                            RepoType.SKYSTREAM -> verifySkyArchive(tmpFile)
                            RepoType.ZANGETSU,
                            RepoType.NUVIO -> verifyJsScript(tmpFile, plugin.repoType.name)
                            RepoType.STREMIO -> require(tmpFile.length() > 0L) { "Empty Stremio manifest" }
                            RepoType.VEGA -> Unit
                            RepoType.ANYMEX,
                            RepoType.SEANIME -> verifyJsScript(tmpFile, plugin.repoType.name)
                            RepoType.ECHO -> require(tmpFile.length() > 64L) { "Empty Echo package" }
                            RepoType.LEGADO,
                            RepoType.HOME_SERVER -> require(tmpFile.length() > 0L) {
                                "Empty ${plugin.repoType.name} download"
                            }
                        }
                        downloaded = true
                        break
                    } catch (t: Throwable) {
                        lastError = t
                        if (tmpFile.exists()) tmpFile.delete()
                    }
                }
                if (downloaded) break
            }

            if (!downloaded) {
                throw lastError ?: IllegalStateException("Download failed for ${plugin.displayName}")
            }
        }

        if (destFile.exists()) {
            destFile.setWritable(true)
            destFile.delete()
        }
        if (!tmpFile.renameTo(destFile)) {
            tmpFile.copyTo(destFile, overwrite = true)
            tmpFile.delete()
        }

        // Required by Android 14+ before loading DEX code via PathClassLoader/DexClassLoader.
        if (plugin.repoType == RepoType.CLOUDSTREAM ||
            plugin.repoType == RepoType.ECHO ||
            (plugin.repoType == RepoType.HIKARI && !destFile.extension.equals("js", true))
        ) {
            destFile.setReadOnly()
        }

        return destFile
    }


    private fun downloadEchoExtensionPackage(plugin: PluginMetadata, outFile: File) {
        val rawUrl = plugin.downloadUrl.trim().replace(" ", "%20")
        val assetUrl = resolveEchoDownloadAssetUrl(rawUrl, plugin.displayName)
        downloadToFile(assetUrl, outFile)
        val header = ByteArray(2)
        outFile.inputStream().use { it.read(header) }
        require(header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            "Downloaded Echo extension is not a valid .eapk/.apk archive"
        }
    }

    private fun resolveEchoDownloadAssetUrl(rawUrl: String, displayName: String): String {
        val cleanNoQuery = rawUrl.substringBefore('?').substringBefore('#')
        if (cleanNoQuery.endsWith(".eapk", ignoreCase = true) ||
            cleanNoQuery.endsWith(".apk", ignoreCase = true)
        ) {
            return urlResolver.rewriteGitHostUrl(rawUrl)
        }

        // Convert plain GitHub repo / releases web URL to GitHub API releases URL
        val ghRepoMatch = Regex("^https?://github\\.com/([^/]+)/([^/#?]+)(?:/releases(?:/latest)?)?/?$", RegexOption.IGNORE_CASE)
            .matchEntire(cleanNoQuery)
        val apiUrl = when {
            rawUrl.contains("api.github.com/repos/", ignoreCase = true) -> rawUrl
            ghRepoMatch != null -> {
                val (owner, repo) = ghRepoMatch.destructured
                "https://api.github.com/repos/$owner/${repo.removeSuffix(".git")}/releases"
            }
            else -> return urlResolver.rewriteGitHostUrl(rawUrl)
        }

        // 1. Try GitHub API (supports both JSONObject `/releases/latest` and JSONArray `/releases`)
        val apiPicked = runCatching {
            val req = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string().orEmpty().trim()
                pickEchoAssetFromGitHubJson(body)
            }
        }.getOrNull()
        if (!apiPicked.isNullOrBlank()) return apiPicked

        // 2. Fallback: GitHub HTML releases page + expanded_assets (immune to unauthenticated GitHub API 403 rate limits)
        val ownerRepo = Regex("github\\.com/(?:repos/)?([^/]+)/([^/#?]+)", RegexOption.IGNORE_CASE)
            .find(apiUrl)
        if (ownerRepo != null) {
            val owner = ownerRepo.groupValues[1]
            val repo = ownerRepo.groupValues[2].removeSuffix(".git")
            val htmlPicked = runCatching {
                val latestPage = "https://github.com/$owner/$repo/releases/latest"
                val latestReq = Request.Builder()
                    .url(latestPage)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .build()
                val finalTagUrl = okHttpClient.newCall(latestReq).execute().use { r ->
                    val html = r.body?.string().orEmpty()
                    extractEchoAssetFromGitHubHtml(html) ?: run {
                        val resolved = r.request.url.toString()
                        val tag = resolved.substringAfter("/releases/tag/", "").substringBefore('?').substringBefore('#')
                        if (tag.isNotBlank()) "TAG::$tag" else null
                    }
                }
                if (finalTagUrl != null && finalTagUrl.startsWith("http")) {
                    finalTagUrl
                } else if (finalTagUrl != null && finalTagUrl.startsWith("TAG::")) {
                    val tag = finalTagUrl.removePrefix("TAG::")
                    val expandedUrl = "https://github.com/$owner/$repo/releases/expanded_assets/$tag"
                    val expReq = Request.Builder()
                        .url(expandedUrl)
                        .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                        .build()
                    okHttpClient.newCall(expReq).execute().use { er ->
                        extractEchoAssetFromGitHubHtml(er.body?.string().orEmpty())
                    }
                } else {
                    null
                }
            }.getOrNull()
            if (!htmlPicked.isNullOrBlank()) return htmlPicked
        }

        error("No .eapk or .apk asset found in GitHub release for $displayName")
    }

    private fun pickEchoAssetFromGitHubJson(body: String): String? {
        if (body.isBlank()) return null
        fun pickFromRelease(releaseObj: JSONObject): String? {
            val assets = releaseObj.optJSONArray("assets") ?: return null
            var apkFallback: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name").lowercase()
                val dl = asset.optString("browser_download_url")
                if (dl.isBlank()) continue
                if (name.endsWith(".eapk")) return dl
                if (name.endsWith(".apk") && apkFallback == null) apkFallback = dl
            }
            return apkFallback
        }
        return if (body.startsWith("[")) {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val rel = arr.optJSONObject(i) ?: continue
                val found = pickFromRelease(rel)
                if (!found.isNullOrBlank()) return found
            }
            null
        } else {
            pickFromRelease(JSONObject(body))
        }
    }

    private fun extractEchoAssetFromGitHubHtml(html: String): String? {
        if (html.isBlank()) return null
        val regex = Regex("href=\"(/[^\"]+/releases/download/[^\"]+\\.(?:eapk|apk))\"", RegexOption.IGNORE_CASE)
        val matches = regex.findAll(html).map { "https://github.com${it.groupValues[1]}" }.toList()
        return matches.firstOrNull { it.endsWith(".eapk", ignoreCase = true) }
            ?: matches.firstOrNull()
    }

    private fun downloadSeanimeExtensionScript(plugin: PluginMetadata, outFile: File) {
        val rawUrl = plugin.downloadUrl.trim()
        val body = fetchModuleWithMirrors(rawUrl, required = true)
            ?: error("Failed to fetch Seanime manifest/script for ${plugin.displayName}")
        val trimmed = body.trimStart()
        val sidecarFile = File(
            outFile.parentFile,
            outFile.name.removeSuffix(".tmp") + ".seanime-meta.json"
        )
        val scriptBody = if (trimmed.startsWith("{")) {
            val obj = JSONObject(body)
            // Persist Seanime manifest metadata + userConfig defaults alongside the script so
            // SeanimeRuntimeEngine can resolve `{{field}}` placeholders & `$getUserPreference(...)`
            // exactly like official Seanime (`internal/extension/userconfig.go`).
            val meta = JSONObject().apply {
                put("id", obj.optString("id").ifBlank { plugin.internalName })
                put("name", obj.optString("name").ifBlank { plugin.displayName })
                put("type", obj.optString("type"))
                put("lang", obj.optString("lang"))
                put("manifestURI", obj.optString("manifestURI").ifBlank { rawUrl })
                val defaults = JSONObject()
                val userConfig = obj.optJSONObject("userConfig")
                val fields = userConfig?.optJSONArray("fields")
                if (fields != null) {
                    for (i in 0 until fields.length()) {
                        val field = fields.optJSONObject(i) ?: continue
                        val fieldName = field.optString("name").trim()
                        if (fieldName.isNotBlank()) {
                            defaults.put(fieldName, field.optString("default"))
                        }
                    }
                }
                put("userConfigDefaults", defaults)
            }
            runCatching { sidecarFile.writeText(meta.toString()) }

            val inlinePayload = obj.optString("payload")
            if (inlinePayload.isNotBlank()) {
                inlinePayload
            } else {
                val rawPayloadUri = obj.optString("payloadURI").ifBlank {
                    error("Seanime manifest missing payload / payloadURI for ${plugin.displayName}")
                }
                val resolvedUri = if (rawPayloadUri.startsWith("http://", true) || rawPayloadUri.startsWith("https://", true)) {
                    rawPayloadUri
                } else {
                    val baseDir = rawUrl.substringBefore('?').substringBeforeLast('/')
                    "$baseDir/${rawPayloadUri.trimStart('/')}"
                }
                fetchModuleWithMirrors(resolvedUri, required = true)
                    ?: error("Failed to download Seanime script for ${plugin.displayName}")
            }
        } else {
            // Direct .ts / .js script URL
            body
        }
        outFile.writeText(scriptBody)
        require(outFile.length() > 16L) { "Empty Seanime script for ${plugin.displayName}" }
    }

    private fun downloadSoraModuleScript(plugin: PluginMetadata, outFile: File) {
        val manifestBody = fetchModuleWithMirrors(plugin.downloadUrl.trim(), required = true)
            ?: error("Failed to fetch Sora module manifest for ${plugin.displayName}")
        val obj = json.parseToJsonElement(manifestBody).jsonObject
        val rawScriptUrl = (obj["scriptUrl"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["sourceCodeUrl"] as? JsonPrimitive)?.contentOrNull
            ?: error("Sora manifest missing scriptUrl for ${plugin.displayName}")
        val resolvedScriptUrl = if (rawScriptUrl.startsWith("http://") || rawScriptUrl.startsWith("https://")) {
            rawScriptUrl
        } else {
            val baseDir = plugin.downloadUrl.substringBeforeLast('/')
            "$baseDir/${rawScriptUrl.trimStart('/')}"
        }
        val scriptBody = fetchModuleWithMirrors(resolvedScriptUrl, required = true)
            ?: error("Failed to download Sora JS script for ${plugin.displayName}")
        outFile.writeText(scriptBody)
        verifyJsScript(outFile, "Sora")
    }

    private fun downloadVegaBundle(plugin: PluginMetadata, outFile: File) {
        val raw = plugin.downloadUrl.trim()
        val distBaseUrl = if (raw.startsWith("vega://", ignoreCase = true)) {
            raw.substring("vega://".length).removeSuffix("/")
        } else {
            urlResolver.rewriteGitHostUrl(raw).removeSuffix("/")
        }

        val postsJs = fetchModuleWithMirrors("$distBaseUrl/posts.js", required = true)
            ?: error("Missing posts.js for Vega provider ${plugin.displayName}")
        val metaJs = fetchModuleWithMirrors("$distBaseUrl/meta.js", required = true)
            ?: error("Missing meta.js for Vega provider ${plugin.displayName}")
        val streamJs = fetchModuleWithMirrors("$distBaseUrl/stream.js", required = true)
            ?: error("Missing stream.js for Vega provider ${plugin.displayName}")
        val catalogJs = fetchModuleWithMirrors("$distBaseUrl/catalog.js", required = false).orEmpty()
        val episodesJs = fetchModuleWithMirrors("$distBaseUrl/episodes.js", required = false).orEmpty()

        val bundle = JSONObject()
            .put("value", plugin.internalName)
            .put("displayName", plugin.displayName)
            .put("distBaseUrl", distBaseUrl)
            .put("catalogJs", catalogJs)
            .put("postsJs", postsJs)
            .put("metaJs", metaJs)
            .put("episodesJs", episodesJs)
            .put("streamJs", streamJs)
            .toString()

        outFile.writeText(bundle)
    }

    private fun fetchModuleWithMirrors(url: String, required: Boolean): String? {
        val clean = urlResolver.rewriteGitHostUrl(url).replace(" ", "%20")
        val candidates = buildList {
            add(clean)
            toJsDelivrMirror(clean)?.let { add(it) }
        }.distinct()

        var lastErr: Throwable? = null
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .header("Accept", "*/*")
                    .get()
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 404 && !required) return null
                        error("HTTP ${resp.code} fetching $candidate")
                    }
                    val body = resp.body?.string().orEmpty()
                    val preview = body.trimStart()
                    if (preview.startsWith("<!DOCTYPE html", ignoreCase = true) ||
                        preview.startsWith("<html", ignoreCase = true)
                    ) {
                        error("HTML error page returned for $candidate")
                    }
                    if (body.isBlank()) {
                        if (!required) return null
                        error("Empty module at $candidate")
                    }
                    return body
                }
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        if (required && lastErr != null) throw lastErr
        return null
    }

    private fun buildDownloadCandidates(plugin: PluginMetadata): List<String> {
        val primary = urlResolver.rewriteGitHostUrl(plugin.downloadUrl.trim()).replace(" ", "%20")
        val candidates = mutableListOf(primary)

        // Add jsDelivr CDN fallback when raw.githubusercontent.com is throttled/blocked by ISP.
        toJsDelivrMirror(primary)?.let { candidates.add(it) }

        if (plugin.repoType == RepoType.NUVIO || plugin.repoType == RepoType.ZANGETSU) {
            val base = primary.substringBeforeLast('/')
            val fileName = primary.substringAfterLast('/')
            if (!primary.contains("/providers/", ignoreCase = true) && fileName.isNotBlank()) {
                val alt = "$base/providers/$fileName"
                candidates.add(alt)
                toJsDelivrMirror(alt)?.let { candidates.add(it) }
            }
        }
        return candidates.distinct()
    }

    private fun toJsDelivrMirror(url: String): String? {
        val rawRegex = Regex("^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.*)$")
        val match = rawRegex.matchEntire(url) ?: return null
        val (owner, repo, branch, path) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
    }

    private fun downloadToFile(url: String, outFile: File) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
            .header("Accept", "*/*")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code} downloading $url")
            }
            val body = response.body ?: error("Empty download response from $url")
            outFile.outputStream().use { out ->
                body.byteStream().copyTo(out)
            }
        }
    }

    private fun isJsDownloadUrl(url: String): Boolean =
        url.trim().substringBefore('?').substringBefore('#').endsWith(".js", ignoreCase = true)

    private fun verifyJsScript(file: File, label: String) {
        require(file.exists() && file.length() > 0L) { "Downloaded $label script is empty" }
        val preview = file.bufferedReader().use { reader ->
            val buf = CharArray(512)
            val read = reader.read(buf)
            if (read > 0) String(buf, 0, read).trimStart() else ""
        }
        require(
            !preview.startsWith("<!DOCTYPE html", ignoreCase = true) &&
                !preview.startsWith("<html", ignoreCase = true)
        ) {
            "$label script URL returned an HTML error page instead of JavaScript"
        }
    }

    private fun verifySkyArchive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .sky archive: file is empty" }
        ZipFile(file).use { zip ->
            val scriptEntry = zip.getEntry("plugin.js")
                ?: error("Invalid .sky archive: missing plugin.js")
            require(scriptEntry.size > 0 || scriptEntry.compressedSize > 0) {
                "Invalid .sky archive: empty plugin.js"
            }
        }
    }

    private fun verifyHikiArchive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .hiki archive: file is empty" }
        ZipFile(file).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
                ?: error("Invalid .hiki archive: missing classes.dex")
            require(dexEntry.size > 0 || dexEntry.compressedSize > 0) {
                "Invalid .hiki archive: empty classes.dex"
            }
            val manifestEntry = zip.getEntry("manifest.json")
                ?: error("Invalid .hiki archive: missing manifest.json")
            val manifestText = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
            val manifestObj = json.parseToJsonElement(manifestText).jsonObject
            val mainClass = (manifestObj["mainClass"] as? JsonPrimitive)?.contentOrNull
            require(!mainClass.isNullOrBlank()) {
                "Invalid .hiki manifest.json: missing mainClass"
            }
        }
    }

    fun verifyCs3Archive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .cs3 archive: file is empty" }
        ZipFile(file).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
                ?: error("Invalid .cs3 archive: missing classes.dex")
            require(dexEntry.size > 0 || dexEntry.compressedSize > 0) {
                "Invalid .cs3 archive: empty classes.dex"
            }
            val manifestEntry = zip.getEntry("manifest.json")
                ?: error("Invalid .cs3 archive: missing manifest.json")
            val manifestText = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
            val manifestObj = json.parseToJsonElement(manifestText).jsonObject
            val pluginClassName = (manifestObj["pluginClassName"] as? JsonPrimitive)?.contentOrNull
            require(!pluginClassName.isNullOrBlank()) {
                "Invalid .cs3 manifest.json: missing pluginClassName"
            }
        }
    }

    fun deletePluginFile(localFilePath: String?) {
        if (localFilePath.isNullOrBlank()) return
        val file = File(localFilePath)
        if (file.exists()) {
            file.setWritable(true)
            file.delete()
        }
    }

    fun deleteRepoDirectory(repoId: String) {
        val dir = File(context.filesDir, "plugins/$repoId")
        if (dir.exists()) {
            dir.walkBottomUp().forEach { it.setWritable(true) }
            dir.deleteRecursively()
        }
    }
}
