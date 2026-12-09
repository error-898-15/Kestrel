// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.hikari

import android.content.Context
import android.util.Log
import com.hikari.ext.HikariProvider
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.SeasonInfo
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.PluginSandbox
import com.kestrel.pluginhost.nuvio.JsExecutionLane
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dynamically loads `.hiki` DEX extension archives via [DexClassLoader] AND standalone
 * Hikari `.js` ES-module extensions (exporting `class Extension`) via QuickJS [NuvioJsEngine],
 * registering them as Kestrel [SourceProvider]s.
 */
@Singleton
class HikiPluginLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val adapterRegistry: AdapterRegistry,
    private val sandbox: PluginSandbox,
    private val json: kotlinx.serialization.json.Json,
    private val nuvioJsEngine: NuvioJsEngine,
    private val okHttpClient: OkHttpClient,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    private data class LoadedHikiRecord(
        val pluginId: String,
        val filePath: String,
        val providers: List<SourceProvider>
    )

    private val mutex = Mutex()
    private val loadedByPluginId = ConcurrentHashMap<String, LoadedHikiRecord>()

    suspend fun loadPlugin(plugin: PluginMetadata): Result<List<SourceProvider>> =
        withContext(ioDispatcher) {
            if (plugin.repoType != RepoType.HIKARI) {
                return@withContext Result.success(emptyList())
            }
            val path = plugin.localFilePath
            if (path.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("Hikari plugin file is not installed"))
            }

            mutex.withLock {
                loadedByPluginId[plugin.id]?.let { existing ->
                    if (existing.filePath == path && File(path).exists()) {
                        return@withContext Result.success(existing.providers)
                    }
                    unloadInternal(plugin.id)
                }

                runCatching {
                    val file = File(path)
                    require(file.exists() && file.length() > 0L) { "Missing Hikari plugin file at $path" }

                    if (isJavaScriptPlugin(file)) {
                        val jsCode = file.readText()
                        require(jsCode.isNotBlank()) { "Hikari JS plugin is empty at $path" }
                        val providerId = "${plugin.id}:${plugin.internalName.ifBlank { plugin.id }}"
                        val jsAdapter = HikariJsAdapter(
                            plugin = plugin,
                            providerId = providerId,
                            rawScript = jsCode,
                            nuvioJsEngine = nuvioJsEngine,
                            okHttpClient = okHttpClient,
                            sandbox = sandbox
                        )
                        adapterRegistry.register(jsAdapter)
                        loadedByPluginId[plugin.id] = LoadedHikiRecord(
                            pluginId = plugin.id,
                            filePath = file.absolutePath,
                            providers = listOf(jsAdapter)
                        )
                        sandbox.markHealthy(plugin.id)
                        Log.i(TAG, "Loaded Hikari JS extension ${plugin.displayName}")
                        return@runCatching listOf<SourceProvider>(jsAdapter)
                    }

                    // Android 14+ refuses dynamic DEX loading unless the archive is read-only.
                    runCatching { file.setReadOnly() }

                    val dexOutDir = File(context.codeCacheDir, "hiki_dex/${plugin.id}")
                    val stampFile = File(dexOutDir, ".hiki_stamp")
                    val currentStamp = "${file.length()}:${file.lastModified()}"
                    if (dexOutDir.exists() && runCatching { stampFile.readText() }.getOrNull() != currentStamp) {
                        dexOutDir.deleteRecursively()
                    }
                    dexOutDir.mkdirs()
                    runCatching { stampFile.writeText(currentStamp) }

                    val classLoader = DexClassLoader(
                        file.absolutePath,
                        dexOutDir.absolutePath,
                        null,
                        context.classLoader
                    )

                    val mainClassName = readMainClass(classLoader, file)
                    val loadedClass = classLoader.loadClass(mainClassName)
                    val instance = instantiateProvider(loadedClass)

                    val providerId = "${plugin.id}:${instance.id.ifBlank { plugin.internalName }}"
                    val adapter = HikariAdapter(
                        plugin = plugin,
                        providerId = providerId,
                        provider = instance,
                        sandbox = sandbox
                    )
                    adapterRegistry.register(adapter)
                    loadedByPluginId[plugin.id] = LoadedHikiRecord(
                        pluginId = plugin.id,
                        filePath = file.absolutePath,
                        providers = listOf(adapter)
                    )
                    sandbox.markHealthy(plugin.id)
                    Log.i(TAG, "Loaded Hikari DEX extension ${plugin.displayName} ($mainClassName)")
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    Log.e(TAG, "Failed to load Hikari plugin ${plugin.displayName}", err)
                    sandbox.markError(plugin.id, err.message ?: "Hikari load failed")
                    unloadInternal(plugin.id)
                }
            }
        }

    suspend fun unloadPlugin(pluginId: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                unloadInternal(pluginId)
            }
        }
    }

    private fun unloadInternal(pluginId: String) {
        loadedByPluginId.remove(pluginId)
        adapterRegistry.unregisterByPlugin(pluginId)
    }

    private fun isJavaScriptPlugin(file: File): Boolean {
        if (file.name.endsWith(".js", ignoreCase = true)) return true
        val header = ByteArray(2)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        return read < 2 || header[0] != 'P'.code.toByte() || header[1] != 'K'.code.toByte()
    }

    private fun readMainClass(loader: ClassLoader, file: File): String {
        val rawText = loader.getResourceAsStream("manifest.json")?.bufferedReader()?.use { it.readText() }
            ?: ZipFile(file).use { zip ->
                val entry = zip.getEntry("manifest.json")
                    ?: error("Missing manifest.json in ${file.name}")
                zip.getInputStream(entry).bufferedReader().use { it.readText() }
            }
        val obj = json.parseToJsonElement(rawText).let { it as? kotlinx.serialization.json.JsonObject }
            ?: error("Invalid manifest.json in ${file.name}")
        val mainClass = (obj["mainClass"] as? kotlinx.serialization.json.JsonPrimitive)?.content
            ?: (obj["pluginClassName"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        return mainClass?.takeIf { it.isNotBlank() }
            ?: error("Missing mainClass in Hikari manifest.json")
    }

    private fun instantiateProvider(clazz: Class<*>): HikariProvider {
        val instance = runCatching {
            val ctor = clazz.getDeclaredConstructor()
            ctor.isAccessible = true
            ctor.newInstance()
        }.getOrElse { ctorErr ->
            runCatching {
                clazz.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            }.getOrElse {
                throw IllegalStateException("Cannot instantiate ${clazz.name}: ${ctorErr.message}", ctorErr)
            }
        }
        return instance as? HikariProvider
            ?: error("${clazz.name} does not implement com.hikari.ext.HikariProvider")
    }

    companion object {
        private const val TAG = "HikiPluginLoader"
    }
}

/**
 * Bridges standalone Hikari JavaScript extensions (e.g. `FEAR939/Hikari_Animetoast` exporting
 * `class Extension` with `getProvider(title)` and `getEpisode(hoster, episode)`) into Kestrel's
 * [SourceProvider] pipeline via AniList discovery + QuickJS execution.
 */
private class HikariJsAdapter(
    private val plugin: PluginMetadata,
    override val providerId: String,
    rawScript: String,
    private val nuvioJsEngine: NuvioJsEngine,
    private val okHttpClient: OkHttpClient,
    private val sandbox: PluginSandbox
) : SourceProvider {

    override val pluginId: String = plugin.id
    override val name: String = plugin.displayName.ifBlank { plugin.internalName }
    override val language: String = plugin.language.ifBlank { "en" }
    override val repoType: RepoType = RepoType.HIKARI
    override val iconUrl: String? = plugin.iconUrl
    override val supportedTypes: Set<MediaType> = plugin.tvTypes
        .mapNotNull {
            when (it.lowercase(Locale.US)) {
                "anime" -> MediaType.ANIME
                "movie" -> MediaType.MOVIE
                "tvseries", "series", "tv" -> MediaType.TV_SERIES
                else -> null
            }
        }
        .toSet()
        .ifEmpty { setOf(MediaType.ANIME) }
    override val hasCatalog: Boolean = true

    private val sanitizedScript: String = sanitizeHikariEsModule(rawScript)

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 30_000L) {
            val trending = queryAniList(search = null, sort = "TRENDING_DESC", page = page.coerceAtLeast(1))
            val popular = if (page <= 1) {
                queryAniList(search = null, sort = "POPULARITY_DESC", page = 1)
            } else {
                emptyList()
            }
            buildList {
                if (trending.isNotEmpty()) {
                    add(
                        CatalogRow(
                            id = stableId("$providerId:trending:$page"),
                            providerId = providerId,
                            providerName = name,
                            title = "$name • Trending",
                            items = trending,
                            hasNextPage = trending.size >= 15
                        )
                    )
                }
                if (popular.isNotEmpty()) {
                    add(
                        CatalogRow(
                            id = stableId("$providerId:popular:$page"),
                            providerId = providerId,
                            providerName = name,
                            title = "$name • Popular",
                            items = popular,
                            hasNextPage = popular.size >= 15
                        )
                    )
                }
            }
        }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 25_000L) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@execute emptyList()
            queryAniList(search = trimmed, sort = "SEARCH_MATCH", page = page.coerceAtLeast(1))
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 35_000L) {
            val seed = parseSeedUrl(url)
            val titleObj = JSONObject().apply {
                put("romaji", seed.romaji)
                put("english", seed.english.ifBlank { seed.romaji })
                put("native", seed.native.ifBlank { seed.romaji })
            }
            val callScript = """
                (async function() {
                  try {
                    var ext = __createHikariExtension();
                    if (!ext || typeof ext.getProvider !== 'function') {
                      __nuvioResult({ error: 'Hikari JS extension has no getProvider(title)' });
                      return;
                    }
                    var titleObj = $titleObj;
                    var prov = await ext.getProvider(titleObj);
                    if (!prov) {
                      __nuvioResult({ provider: null, hosters: [] });
                      return;
                    }
                    __nuvioResult({
                      label: String(prov.label || ''),
                      icon: String(prov.icon || ''),
                      url: String(prov.url || ''),
                      hosters: Array.isArray(prov.hosters) ? prov.hosters : []
                    });
                  } catch (e) {
                    __nuvioResult({ error: String((e && e.message) || e || 'getProvider failed') });
                  }
                })();
            """.trimIndent()

            val res = nuvioJsEngine.evaluateCustomScript(
                pluginId = pluginId,
                scraperId = "hikari_$providerId",
                setupScript = HIKARI_JS_SHIM,
                scriptCode = sanitizedScript,
                callScript = callScript,
                timeoutMs = 30_000L,
                lane = JsExecutionLane.INTERACTIVE
            )
            val err = res.optString("error").trim()
            if (err.isNotBlank()) error(err)

            val hostersArr = res.optJSONArray("hosters") ?: JSONArray()
            val episodes = mutableListOf<Episode>()
            val seasons = mutableListOf<SeasonInfo>()
            var epGlobalIdx = 0
            for (hIdx in 0 until hostersArr.length()) {
                val hoster = hostersArr.optJSONObject(hIdx) ?: continue
                val hosterLabel = hoster.optString("label").trim().ifBlank { "Server ${hIdx + 1}" }
                val epsArr = hoster.optJSONArray("episodes") ?: continue
                val seasonNum = hIdx + 1
                seasons.add(SeasonInfo(season = seasonNum, name = hosterLabel))
                for (eIdx in 0 until epsArr.length()) {
                    val epObj = epsArr.optJSONObject(eIdx) ?: continue
                    val epLabel = epObj.optString("label").trim().ifBlank { "Episode ${eIdx + 1}" }
                    val isBundle = epObj.optBoolean("isBundle", false)
                    val epUrl = epObj.optString("url").trim()
                    if (isBundle) {
                        val rangeMatch = Regex("""(\d+)\s*-\s*(\d+)""").find(epLabel)
                        val start = rangeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                        val end = rangeMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: start
                        for (epNum in start..end.coerceAtMost(start + 200)) {
                            val payload = JSONObject().apply {
                                put("title", titleObj)
                                put("hoster", hoster)
                                put("episodeNum", epNum)
                                put("epUrl", epUrl)
                            }.toString()
                            episodes.add(
                                Episode(
                                    id = stableId("$providerId:$url:$hosterLabel:$epNum:$epGlobalIdx"),
                                    name = "$hosterLabel • Episode $epNum",
                                    season = seasonNum,
                                    episodeNumber = epNum,
                                    dataUrl = payload
                                )
                            )
                            epGlobalIdx++
                        }
                    } else {
                        val numMatch = Regex("""(\d+)""").find(epLabel)?.groupValues?.getOrNull(1)?.toIntOrNull()
                            ?: (eIdx + 1)
                        val payload = JSONObject().apply {
                            put("title", titleObj)
                            put("hoster", hoster)
                            put("episodeNum", numMatch)
                            put("epLabel", epLabel)
                            put("epUrl", epUrl)
                        }.toString()
                        episodes.add(
                            Episode(
                                id = stableId("$providerId:$url:$hosterLabel:$epLabel:$epGlobalIdx"),
                                name = "$hosterLabel • $epLabel",
                                season = seasonNum,
                                episodeNumber = numMatch,
                                dataUrl = payload
                            )
                        )
                        epGlobalIdx++
                    }
                }
            }

            MediaDetails(
                id = stableId("$providerId:$url"),
                providerId = providerId,
                providerName = name,
                title = seed.displayTitle,
                url = url,
                type = MediaType.ANIME,
                plot = seed.plot,
                posterUrl = seed.posterUrl,
                backdropUrl = seed.backdropUrl,
                seasons = seasons,
                episodes = episodes
            )
        }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        sandbox.execute(pluginId = pluginId, timeoutMs = 30_000L) {
            val payload = JSONObject(data)
            val hosterJson = payload.optJSONObject("hoster") ?: JSONObject()
            val episodeNum = payload.optInt("episodeNum", 1)
            val epUrl = payload.optString("epUrl")
            val callScript = """
                (async function() {
                  try {
                    var ext = __createHikariExtension();
                    var result = null;
                    if (typeof ext.getEpisode === 'function') {
                      result = await ext.getEpisode($hosterJson, { episode: $episodeNum });
                    } else if (typeof ext.getEpisodeLink === 'function' && ${JSONObject.quote(epUrl)}) {
                      result = await ext.getEpisodeLink(${JSONObject.quote(epUrl)});
                    }
                    __nuvioResult({ link: result });
                  } catch (e) {
                    __nuvioResult({ error: String((e && e.message) || e || 'getEpisode failed') });
                  }
                })();
            """.trimIndent()

            val res = nuvioJsEngine.evaluateCustomScript(
                pluginId = pluginId,
                scraperId = "hikari_$providerId",
                setupScript = HIKARI_JS_SHIM,
                scriptCode = sanitizedScript,
                callScript = callScript,
                timeoutMs = 25_000L,
                lane = JsExecutionLane.INTERACTIVE
            )
            val err = res.optString("error").trim()
            if (err.isNotBlank()) error(err)

            val rawLink = res.opt("link")?.toString()?.trim().orEmpty()
                .takeIf { it.isNotBlank() && it != "null" && it != "undefined" }
                ?: epUrl

            val streams = mutableListOf<StreamSource>()
            if (rawLink.startsWith("http://", true) || rawLink.startsWith("https://", true)) {
                val lower = rawLink.lowercase(Locale.US)
                val fmt = when {
                    ".m3u8" in lower -> StreamFormat.HLS
                    ".mpd" in lower -> StreamFormat.DASH
                    ".mp4" in lower -> StreamFormat.MP4
                    else -> StreamFormat.OTHER
                }
                streams.add(
                    StreamSource(
                        id = stableId("$providerId:stream:$rawLink"),
                        providerId = providerId,
                        providerName = name,
                        extractorName = name,
                        url = rawLink,
                        qualityLabel = "Auto",
                        format = fmt
                    )
                )
            }
            ResolvedLinks(streams = streams)
        }

    private suspend fun queryAniList(
        search: String?,
        sort: String,
        page: Int
    ): List<MediaSummary> = withContext(Dispatchers.IO) {
        val gql = if (search.isNullOrBlank()) {
            """
            query(${"$"}page: Int, ${"$"}sort: [MediaSort]) {
              Page(page: ${"$"}page, perPage: 20) {
                media(type: ANIME, sort: ${"$"}sort, isAdult: false) {
                  id
                  title { romaji english native }
                  coverImage { extraLarge large }
                  bannerImage
                  averageScore
                  seasonYear
                  genres
                }
              }
            }
            """.trimIndent()
        } else {
            """
            query(${"$"}page: Int, ${"$"}search: String) {
              Page(page: ${"$"}page, perPage: 20) {
                media(type: ANIME, search: ${"$"}search, isAdult: false) {
                  id
                  title { romaji english native }
                  coverImage { extraLarge large }
                  bannerImage
                  averageScore
                  seasonYear
                  genres
                }
              }
            }
            """.trimIndent()
        }

        val vars = JSONObject().apply {
            put("page", page)
            if (search.isNullOrBlank()) {
                put("sort", JSONArray().put(sort))
            } else {
                put("search", search)
            }
        }
        val body = JSONObject().apply {
            put("query", gql)
            put("variables", vars)
        }.toString()

        val req = Request.Builder()
            .url("https://graphql.anilist.co")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "Kestrel-Android/1.0")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val arr = root.optJSONObject("data")
                    ?.optJSONObject("Page")
                    ?.optJSONArray("media")
                    ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        val anilistId = m.optInt("id", i)
                        val tObj = m.optJSONObject("title") ?: continue
                        val romaji = tObj.optString("romaji").trim()
                        val english = tObj.optString("english").trim()
                        val native = tObj.optString("native").trim()
                        val display = english.ifBlank { romaji }.ifBlank { native }
                        if (display.isBlank()) continue
                        val cover = m.optJSONObject("coverImage")?.let {
                            it.optString("extraLarge").ifBlank { it.optString("large") }
                        }?.takeIf { it.isNotBlank() }
                        val banner = m.optString("bannerImage").takeIf { it.isNotBlank() }
                        val year = m.optInt("seasonYear").takeIf { it > 1900 }
                        val score = m.optInt("averageScore").takeIf { it > 0 }?.let { it / 10.0 }
                        val genresArr = m.optJSONArray("genres")
                        val genres = buildList {
                            if (genresArr != null) {
                                for (g in 0 until genresArr.length()) {
                                    genresArr.optString(g).takeIf { it.isNotBlank() }?.let(::add)
                                }
                            }
                        }
                        val seedJson = JSONObject().apply {
                            put("id", anilistId)
                            put("romaji", romaji.ifBlank { display })
                            put("english", english.ifBlank { display })
                            put("native", native)
                            put("title", display)
                            if (cover != null) put("poster", cover)
                            if (banner != null) put("backdrop", banner)
                        }.toString()
                        add(
                            MediaSummary(
                                id = stableId("$providerId:al:$anilistId"),
                                providerId = providerId,
                                providerName = name,
                                title = display,
                                url = seedJson,
                                type = MediaType.ANIME,
                                posterUrl = cover,
                                backdropUrl = banner,
                                year = year,
                                rating = score,
                                genres = genres
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private data class HikariSeed(
        val romaji: String,
        val english: String,
        val native: String,
        val displayTitle: String,
        val posterUrl: String?,
        val backdropUrl: String?,
        val plot: String?
    )

    private fun parseSeedUrl(rawUrl: String): HikariSeed {
        val obj = runCatching { JSONObject(rawUrl) }.getOrNull()
        return if (obj != null) {
            val romaji = obj.optString("romaji").ifBlank { obj.optString("title") }
            val english = obj.optString("english").ifBlank { romaji }
            val native = obj.optString("native")
            val display = obj.optString("title").ifBlank { english }.ifBlank { romaji }
            HikariSeed(
                romaji = romaji,
                english = english,
                native = native,
                displayTitle = display,
                posterUrl = obj.optString("poster").takeIf { it.isNotBlank() },
                backdropUrl = obj.optString("backdrop").takeIf { it.isNotBlank() },
                plot = obj.optString("plot").takeIf { it.isNotBlank() }
            )
        } else {
            HikariSeed(
                romaji = rawUrl,
                english = rawUrl,
                native = "",
                displayTitle = rawUrl,
                posterUrl = null,
                backdropUrl = null,
                plot = null
            )
        }
    }

    private fun sanitizeHikariEsModule(raw: String): String = raw
        .replace(Regex("""(?m)^\s*import\s+[^;]+;?\s*$"""), "")
        .replace(Regex("""\bexport\s+default\s+class\b"""), "class Extension")
        .replace(Regex("""\bexport\s+default\s+"""), "var __hikariDefault = ")
        .replace(Regex("""\bexport\s+(?=(class|function|async\s+function|const|let|var)\b)"""), "")

    private fun stableId(seed: String): String =
        MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    private companion object {
        val HIKARI_JS_SHIM = """
            (function(global) {
              var __cacheStore = global.__hikariCacheStore || (global.__hikariCacheStore = {});
              var __cacheBridge = {
                get: function(k) {
                  var e = __cacheStore[String(k)];
                  if (!e) return null;
                  if (e.exp && Date.now() > e.exp) {
                    delete __cacheStore[String(k)];
                    return null;
                  }
                  return e.val;
                },
                set: function(k, v, ttlMs) {
                  __cacheStore[String(k)] = {
                    val: v,
                    exp: ttlMs ? (Date.now() + Number(ttlMs)) : 0
                  };
                }
              };
              if (typeof global.DOMParser === 'undefined') {
                global.DOMParser = function DOMParser() {};
                global.DOMParser.prototype.parseFromString = function(html) {
                  if (global.cheerio && typeof global.cheerio.load === 'function') {
                    var $ = global.cheerio.load(String(html || ''));
                    function wrapCol(col) {
                      if (!col || !col.length) return null;
                      var single = col.first();
                      return {
                        get textContent() { return single.text() || ''; },
                        get innerHTML() { return single.html() || ''; },
                        getAttribute: function(a) {
                          var v = single.attr(a);
                          return (v === undefined || v === null) ? null : String(v);
                        },
                        querySelector: function(sel) {
                          var found = single.find(sel);
                          return found && found.length ? wrapCol(found) : null;
                        },
                        querySelectorAll: function(sel) {
                          var found = single.find(sel);
                          var arr = [];
                          if (found && found.length) {
                            for (var i = 0; i < found.length; i++) {
                              arr.push(wrapCol(found.eq(i)));
                            }
                          }
                          return arr;
                        }
                      };
                    }
                    return {
                      querySelector: function(sel) {
                        var found = $(sel);
                        return found && found.length ? wrapCol(found) : null;
                      },
                      querySelectorAll: function(sel) {
                        var found = $(sel);
                        var arr = [];
                        if (found && found.length) {
                          for (var i = 0; i < found.length; i++) {
                            arr.push(wrapCol(found.eq(i)));
                          }
                        }
                        return arr;
                      }
                    };
                  }
                  return { querySelector: function() { return null; }, querySelectorAll: function() { return []; } };
                };
              }
              global.__createHikariExtension = function() {
                if (typeof Extension === 'function') return new Extension(__cacheBridge);
                if (typeof __hikariDefault === 'function') return new __hikariDefault(__cacheBridge);
                if (global.module && global.module.exports) {
                  var m = global.module.exports.Extension || global.module.exports.default || global.module.exports;
                  if (typeof m === 'function') return new m(__cacheBridge);
                  return m;
                }
                return null;
              };
            })(globalThis);
        """.trimIndent()
    }
}
