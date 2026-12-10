// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.pluginhost.nuvio.JsExecutionLane
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class AnymeXSourceDescriptor(
    val id: String,
    val name: String,
    val lang: String = "en",
    val baseUrl: String = "",
    val apiUrl: String = "",
    val iconUrl: String? = null,
    val version: String = "1.0.0",
    val itemType: Int = 1, // 0 = Manga, 1 = Anime/Video, 2 = Novel
    val format: String = "MANGAYOMI", // "MANGAYOMI" or "SORA"
    val sourceCodeUrl: String,
    val isNsfw: Boolean = false,
    val dateFormat: String = "",
    val dateFormatLocale: String = "",
    val additionalParams: String = ""
)

@Serializable
data class AnymeXMediaItem(
    val name: String,
    val link: String,
    val imageUrl: String? = null,
    val genres: List<String> = emptyList()
)

@Serializable
data class AnymeXChapterItem(
    val name: String,
    val url: String,
    val dateUpload: String? = null,
    val scanlator: String? = null
)

@Serializable
data class AnymeXDetailResult(
    val name: String,
    val imageUrl: String? = null,
    val description: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val status: Int = 0,
    val genre: List<String> = emptyList(),
    val chapters: List<AnymeXChapterItem> = emptyList()
)

@Serializable
data class AnymeXVideoItem(
    val url: String,
    val originalUrl: String = url,
    val quality: String = "Auto",
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<AnymeXSubtitleItem> = emptyList()
)

@Serializable
data class AnymeXSubtitleItem(
    val file: String,
    val label: String = "English"
)

@Serializable
data class AnymeXPageItem(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
data class AnymeXCatalogSection(
    val title: String,
    val items: List<AnymeXMediaItem>,
    val extraGenre: String? = null,
    val mediaTypeHint: String? = null
)

/**
 * Dual-model AnymeX Extension Runtime Engine for Kestrel (:plugin-host) running on QuickJS.
 * - Model 1 (Sora): executes ES2022 async Sora JS modules (`searchResults`, `extractDetails`,
 *   `extractEpisodes`, `extractStreamUrl`) with full `fetchv2`, `soraFetch`, `fetch`, `cheerio`, `CryptoJS`.
 * - Model 2 (AnymeX / Mangayomi / Kegareta): executes full ES2022 `class DefaultExtension extends MProvider`
 *   scripts with native `async`/`await`, `Client`, Jsoup `Document`/`Element`, `SharedPreferences`,
 *   `getSourcePreferences()` defaults, `getFilterList()` auto-wiring, `CryptoJS` AES/CBC/HMAC,
 *   Dean Edwards `unpackJs`, `mangayomiSources` metadata hydration, and WAF WebView fallback.
 */
@Singleton
class AnymeXJsEngine @Inject constructor(
    private val nuvioJsEngine: NuvioJsEngine,
    private val json: Json
) {
    /**
     * Extracts missing `apiUrl`, `baseUrl`, `dateFormat`, `dateFormatLocale`, and `additionalParams`
     * directly from `const mangayomiSources = [...]` / `const kegaretaSauces = [...]` embedded in the JS file.
     * Fixes scripts (like MangaDex, AnimeParadise, SubsPlease) that depend on `this.source.apiUrl`.
     */
    fun hydrateDescriptorFromScript(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String
    ): AnymeXSourceDescriptor {
        if (descriptor.format.equals("SORA", ignoreCase = true)) return descriptor
        val metaArrayJson = extractEmbeddedSourcesArray(scriptCode) ?: return descriptor
        val arr = runCatching { JSONArray(metaArrayJson) }.getOrNull() ?: return descriptor
        if (arr.length() == 0) return descriptor

        var best: JSONObject? = null
        var bestScore = -1
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            var score = 0
            val objName = obj.optString("name")
            val objLang = obj.optString("lang")
            val objBase = obj.optString("baseUrl")
            if (objName.equals(descriptor.name, ignoreCase = true)) score += 10
            if (objLang.equals(descriptor.lang, ignoreCase = true)) score += 8
            if (descriptor.baseUrl.isNotBlank() && objBase.equals(descriptor.baseUrl, ignoreCase = true)) score += 6
            if (score > bestScore) {
                bestScore = score
                best = obj
            }
        }
        val chosen = best ?: arr.optJSONObject(0) ?: return descriptor
        return descriptor.copy(
            baseUrl = descriptor.baseUrl.ifBlank { chosen.optString("baseUrl").trim() },
            apiUrl = descriptor.apiUrl.ifBlank { chosen.optString("apiUrl").trim() },
            dateFormat = descriptor.dateFormat.ifBlank { chosen.optString("dateFormat").trim() },
            dateFormatLocale = descriptor.dateFormatLocale.ifBlank { chosen.optString("dateFormatLocale").trim() },
            additionalParams = descriptor.additionalParams.ifBlank { chosen.optString("additionalParams").trim() },
            iconUrl = descriptor.iconUrl?.takeIf { it.isNotBlank() } ?: chosen.optString("iconUrl").takeIf { it.isNotBlank() }
        )
    }

    /**
     * Returns true if a Sora script exports a native catalog/home listing function.
     */
    fun hasNativeSoraCatalog(scriptCode: String): Boolean {
        return Regex(
            """\b(?:function|async\s+function|const|let|var)\s+(?:getHome|getCatalog|fetchPopular|fetchLatest|getPopular)\b"""
        ).containsMatchIn(scriptCode)
    }

    /**
     * Returns true if a TMDB-backed Sora module (e.g. AirFlix, 111movies, VidLink, RGShows)
     * implements built-in bang-command catalogs (`!trending`, `!popular-movie`, `!popular-tv`, etc.).
     */
    fun hasSoraBangCommands(scriptCode: String): Boolean {
        return scriptCode.contains("!trending", ignoreCase = true) ||
            scriptCode.contains("!popular-movie", ignoreCase = true) ||
            scriptCode.contains("!popular-tv", ignoreCase = true) ||
            scriptCode.contains("!top-rated-movie", ignoreCase = true)
    }

    /**
     * Builds real multi-section catalog rows for Sora modules:
     * 1. Native Sora catalog functions (`getHome`/`getCatalog`/`fetchPopular`/`fetchLatest`) if exported.
     * 2. Built-in Sora bang commands (`!trending`, `!popular-movie`, `!popular-tv`, `!top-rated-movie`,
     *    `!top-rated-tv`) for TMDB-backed movie/series modules like AirFlix, 111movies, VidLink, RGShows.
     * 3. Diverse real homepage/category rows (`Popular`, `Latest Releases`, `Movies`, `Series`, `Action`,
     *    `Romance`) for anime/video Sora modules like Anikoto and AllAnime (never using single-show sampleQuery).
     */
    suspend fun getSoraCatalogRows(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        page: Int
    ): List<AnymeXCatalogSection> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)

        suspend fun runSoraQuery(q: String): List<AnymeXMediaItem> {
            val res = runCatching {
                invokeSoraMethod(hydrated, scriptCode, "searchResults", JSONArray().put(q).toString())
            }.getOrNull() ?: return emptyList()
            return parseSoraSearch(res.opt("data"), hydrated.baseUrl)
        }

        // Path 1: Native Sora catalog functions
        if (hasNativeSoraCatalog(scriptCode)) {
            val (popItems, latItems) = coroutineScope {
                val pTask = async {
                    for (fn in listOf("getHome", "getCatalog", "fetchPopular", "getPopular")) {
                        if (!Regex("""\b$fn\b""").containsMatchIn(scriptCode)) continue
                        val res = runCatching {
                            invokeSoraMethod(hydrated, scriptCode, fn, JSONArray().put(page).toString())
                        }.getOrNull() ?: continue
                        val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                        if (items.isNotEmpty()) return@async items
                    }
                    emptyList()
                }
                val lTask = async {
                    for (fn in listOf("fetchLatest", "getLatestUpdates", "getLatest")) {
                        if (!Regex("""\b$fn\b""").containsMatchIn(scriptCode)) continue
                        val res = runCatching {
                            invokeSoraMethod(hydrated, scriptCode, fn, JSONArray().put(page).toString())
                        }.getOrNull() ?: continue
                        val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                        if (items.isNotEmpty()) return@async items
                    }
                    emptyList()
                }
                pTask.await() to lTask.await()
            }
            val nativeSections = buildList {
                if (popItems.isNotEmpty()) add(AnymeXCatalogSection("Popular", popItems))
                if (latItems.isNotEmpty()) add(AnymeXCatalogSection("Latest Releases", latItems))
            }
            if (nativeSections.isNotEmpty()) return@withContext nativeSections
        }

        if (page > 1) return@withContext emptyList()

        // Path 2: TMDB-backed Sora bang-command catalogs (AirFlix, 111movies, VidLink, RGShows, etc.)
        if (hasSoraBangCommands(scriptCode)) {
            val bangSpecs = listOf(
                Triple("Trending", listOf("!trending", "!hot"), Pair<String?, String?>(null, null)),
                Triple("Popular Movies", listOf("!popular-movie", "!popmovie"), Pair<String?, String?>("Movies", "movie")),
                Triple("Popular Series", listOf("!popular-tv", "!poptv"), Pair<String?, String?>("Series", "tv")),
                Triple("Top Rated Movies", listOf("!top-rated-movie", "!topmovie"), Pair<String?, String?>("Movies", "movie")),
                Triple("Top Rated Series", listOf("!top-rated-tv", "!toptv"), Pair<String?, String?>("Series", "tv"))
            )
            val sem = Semaphore(3)
            val rows = coroutineScope {
                bangSpecs.map { (sectionTitle, cmds, hints) ->
                    async {
                        sem.withPermit {
                            for (cmd in cmds) {
                                val items = runSoraQuery(cmd).take(30)
                                if (items.isNotEmpty()) {
                                    return@withPermit AnymeXCatalogSection(
                                        title = sectionTitle,
                                        items = items,
                                        extraGenre = hints.first,
                                        mediaTypeHint = hints.second
                                    )
                                }
                            }
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            if (rows.isNotEmpty()) return@withContext rows
        }

        // Path 3: Standard anime/video Sora modules (Anikoto, AllAnime, AllManga, etc.)
        // Never use single-show sampleQuery (like "frieren" or "one piece") for Popular.
        var popularItems: List<AnymeXMediaItem> = emptyList()
        for (q in listOf("", "a", "e", "the")) {
            val found = runSoraQuery(q)
            if (found.isNotEmpty()) {
                popularItems = found
                break
            }
        }
        val popularLinks = popularItems.map { it.link }.toSet()

        val categorySpecs = listOf(
            Triple("Latest Releases", listOf("2026", "2025"), Pair<String?, String?>(null, null)),
            Triple("Movies", listOf("movie"), Pair<String?, String?>("Movies", "movie")),
            Triple("Series", listOf("season", "tv"), Pair<String?, String?>("Series", "tv")),
            Triple("Action", listOf("action"), Pair<String?, String?>("Action", null)),
            Triple("Romance", listOf("romance"), Pair<String?, String?>("Romance", null))
        )
        val sem = Semaphore(3)
        val extraSections = coroutineScope {
            categorySpecs.map { (sectionTitle, queries, hints) ->
                async {
                    sem.withPermit {
                        for (q in queries) {
                            val items = runSoraQuery(q)
                            if (items.isEmpty()) continue
                            // Drop rows that simply repeat the Popular listing (>80% overlap)
                            if (popularLinks.isNotEmpty()) {
                                val overlap = items.count { it.link in popularLinks }
                                if (overlap * 100 / items.size >= 80) continue
                            }
                            return@withPermit AnymeXCatalogSection(
                                title = sectionTitle,
                                items = items,
                                extraGenre = hints.first,
                                mediaTypeHint = hints.second
                            )
                        }
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }

        buildList {
            if (popularItems.isNotEmpty()) {
                add(AnymeXCatalogSection("Popular", popularItems))
            }
            addAll(extraSections)
        }
    }

    suspend fun getPopular(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        page: Int
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) {
            if (hasNativeSoraCatalog(scriptCode)) {
                for (fn in listOf("getHome", "getCatalog", "fetchPopular", "getPopular")) {
                    if (!Regex("""\b$fn\b""").containsMatchIn(scriptCode)) continue
                    val res = runCatching {
                        invokeSoraMethod(hydrated, scriptCode, fn, JSONArray().put(page).toString())
                    }.getOrNull() ?: continue
                    val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                    if (items.isNotEmpty()) return@withContext items
                }
            }
            if (page > 1) return@withContext emptyList()
            val probeQueries = if (hasSoraBangCommands(scriptCode)) {
                listOf("!trending", "!popular-movie", "!hot")
            } else {
                listOf("", "a", "e", "the")
            }
            for (q in probeQueries) {
                val res = runCatching {
                    invokeSoraMethod(hydrated, scriptCode, "searchResults", JSONArray().put(q).toString())
                }.getOrNull() ?: continue
                val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                if (items.isNotEmpty()) return@withContext items
            }
            return@withContext emptyList()
        }
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getPopular",
            argsJson = JSONArray().put(page).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseMediaList(res.opt("data"), hydrated.baseUrl)
    }

    suspend fun getLatest(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        page: Int
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) {
            if (hasNativeSoraCatalog(scriptCode)) {
                for (fn in listOf("fetchLatest", "getLatestUpdates", "getLatest")) {
                    if (!Regex("""\b$fn\b""").containsMatchIn(scriptCode)) continue
                    val res = runCatching {
                        invokeSoraMethod(hydrated, scriptCode, fn, JSONArray().put(page).toString())
                    }.getOrNull() ?: continue
                    val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                    if (items.isNotEmpty()) return@withContext items
                }
            }
            if (page > 1) return@withContext emptyList()
            val probeQueries = if (hasSoraBangCommands(scriptCode)) {
                listOf("!popular-tv", "!top-rated-movie")
            } else {
                listOf("2026", "2025", "new")
            }
            for (q in probeQueries) {
                val res = runCatching {
                    invokeSoraMethod(hydrated, scriptCode, "searchResults", JSONArray().put(q).toString())
                }.getOrNull() ?: continue
                val items = parseSoraSearch(res.opt("data"), hydrated.baseUrl)
                if (items.isNotEmpty()) return@withContext items
            }
            return@withContext emptyList()
        }
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getLatestUpdates",
            argsJson = JSONArray().put(page).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        if (res.has("unsupported") && res.optBoolean("unsupported", false)) {
            return@withContext emptyList()
        }
        val err = res.optString("error").trim()
        if (err.isNotBlank()) {
            val items = parseMediaList(res.opt("data"), hydrated.baseUrl)
            if (items.isNotEmpty()) return@withContext items
            return@withContext emptyList()
        }
        parseMediaList(res.opt("data"), hydrated.baseUrl)
    }

    /**
     * Reads real genres/categories declared by the extension's `getFilterList()`.
     * Returns emptyList() when the provider declares no genre filter (never invents fake genres).
     */
    suspend fun getFilterGenres(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String
    ): List<String> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) return@withContext emptyList()
        val callScript = """
            (async function() {
              try {
                var inst = globalThis.__resolveMangayomiExtension();
                if (!inst || typeof inst.getFilterList !== 'function') {
                  __nuvioResult({ data: [] });
                  return;
                }
                if (typeof inst.__initPrefs === 'function') {
                  try { inst.__initPrefs(); } catch (_p) {}
                }
                var filters = await Promise.resolve(inst.getFilterList());
                if (!Array.isArray(filters)) {
                  __nuvioResult({ data: [] });
                  return;
                }
                var genres = [];
                var skipNames = { 'all': 1, 'none': 1, 'any': 1, 'default': 1, 'select': 1, 'popular': 1, 'latest': 1, 'trending': 1, 'newest': 1, 'updated': 1, 'ascending': 1, 'descending': 1, 'a-z': 1, 'z-a': 1 };
                function collectFromFilter(f, insideGenreGroup) {
                  if (!f || typeof f !== 'object') return;
                  var fname = String(f.name || f.title || '').toLowerCase();
                  var isGenreBucket = insideGenreGroup ||
                    fname.indexOf('genre') !== -1 ||
                    fname.indexOf('category') !== -1 ||
                    fname.indexOf('categories') !== -1 ||
                    fname.indexOf('tag') !== -1 ||
                    fname.indexOf('type') !== -1;
                  if (Array.isArray(f.values)) {
                    for (var j = 0; j < f.values.length; j++) {
                      var v = f.values[j];
                      if (!v) continue;
                      if (typeof v === 'string') {
                        var trimmed = v.trim();
                        if (isGenreBucket && trimmed && !skipNames[trimmed.toLowerCase()]) {
                          genres.push(trimmed);
                        }
                      } else if (typeof v === 'object') {
                        if (Array.isArray(v.values) || Array.isArray(v.state)) {
                          collectFromFilter(v, isGenreBucket);
                        } else if (isGenreBucket) {
                          var label = String(v.name || v.label || v.value || '').trim();
                          if (label && !skipNames[label.toLowerCase()]) genres.push(label);
                        }
                      }
                    }
                  }
                  if (Array.isArray(f.state)) {
                    for (var k = 0; k < f.state.length; k++) {
                      var s = f.state[k];
                      if (s && typeof s === 'object') {
                        if (Array.isArray(s.values) || Array.isArray(s.state)) {
                          collectFromFilter(s, isGenreBucket);
                        } else if (isGenreBucket) {
                          var slabel = String(s.name || s.label || s.value || '').trim();
                          if (slabel && !skipNames[slabel.toLowerCase()]) genres.push(slabel);
                        }
                      }
                    }
                  }
                }
                for (var i = 0; i < filters.length; i++) {
                  collectFromFilter(filters[i], false);
                }
                __nuvioResult({ data: genres });
              } catch (e) {
                __nuvioResult({ data: [] });
              }
            })();
        """.trimIndent()
        val res = runCatching {
            nuvioJsEngine.evaluateCustomScript(
                pluginId = "anymex_${hydrated.id}",
                scraperId = hydrated.name,
                setupScript = buildAnymeXSetupScript(hydrated),
                scriptCode = sanitizeScriptForQuickJs(scriptCode),
                callScript = callScript,
                timeoutMs = 10_000L,
                lane = JsExecutionLane.BACKGROUND
            )
        }.getOrNull() ?: return@withContext emptyList()
        val arr = res.optJSONArray("data") ?: return@withContext emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val g = arr.optString(i).trim()
            if (g.length in 2..32) out.add(g)
        }
        out.toList()
    }

    suspend fun search(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        query: String,
        page: Int,
        genreFilter: String? = null
    ): List<AnymeXMediaItem> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) {
            val effectiveQuery = query.ifBlank { genreFilter.orEmpty() }
            if (effectiveQuery.isBlank()) return@withContext emptyList()
            val res = invokeSoraMethod(
                descriptor = hydrated,
                scriptCode = scriptCode,
                fnName = "searchResults",
                argsJson = JSONArray().put(effectiveQuery).toString()
            )
            extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
            return@withContext parseSoraSearch(res.opt("data"), hydrated.baseUrl)
        }

        val callScript = """
            (async function() {
              try {
                var inst = globalThis.__resolveMangayomiExtension();
                if (!inst) {
                  __nuvioResult({ error: 'Could not instantiate AnymeX extension class (${hydrated.name})' });
                  return;
                }
                if (typeof inst.__initPrefs === 'function') {
                  try { inst.__initPrefs(); } catch (_p) {}
                }
                var fn = inst['search'];
                if (typeof fn !== 'function') {
                  __nuvioResult({ error: 'Method search is not implemented', unsupported: true });
                  return;
                }
                var filters = [];
                if (typeof inst.getFilterList === 'function') {
                  try {
                    var fl = await Promise.resolve(inst.getFilterList());
                    if (Array.isArray(fl)) filters = fl;
                  } catch (_fe) {}
                }
                var targetGenre = ${JSONObject.quote(genreFilter.orEmpty())}.trim().toLowerCase();
                var matchedGenreFilter = false;
                if (targetGenre && filters.length > 0) {
                  function applyGenreToFilter(f, insideGenreGroup) {
                    if (!f || typeof f !== 'object') return false;
                    var fname = String(f.name || f.title || '').toLowerCase();
                    var isGenreBucket = insideGenreGroup ||
                      fname.indexOf('genre') !== -1 ||
                      fname.indexOf('category') !== -1 ||
                      fname.indexOf('categories') !== -1 ||
                      fname.indexOf('tag') !== -1;
                    var matched = false;
                    if (Array.isArray(f.values) && typeof f.state === 'number') {
                      for (var j = 0; j < f.values.length; j++) {
                        var v = f.values[j];
                        var vName = (typeof v === 'string' ? v : (v && (v.name || v.label || v.value) || '')).toString().trim().toLowerCase();
                        if (vName === targetGenre || (isGenreBucket && vName.indexOf(targetGenre) !== -1)) {
                          f.state = j;
                          matched = true;
                          break;
                        }
                      }
                    }
                    if (Array.isArray(f.state)) {
                      for (var k = 0; k < f.state.length; k++) {
                        var item = f.state[k];
                        if (!item || typeof item !== 'object') continue;
                        if (Array.isArray(item.values) || Array.isArray(item.state)) {
                          if (applyGenreToFilter(item, isGenreBucket)) matched = true;
                        } else {
                          var iName = String(item.name || item.label || item.value || '').trim().toLowerCase();
                          if (iName === targetGenre || (isGenreBucket && iName.indexOf(targetGenre) !== -1)) {
                            if (typeof item.state === 'boolean') item.state = true;
                            else item.state = 1;
                            matched = true;
                          }
                        }
                      }
                    }
                    if (Array.isArray(f.values) && !matched && typeof f.state !== 'number') {
                      for (var m = 0; m < f.values.length; m++) {
                        var child = f.values[m];
                        if (child && typeof child === 'object') {
                          if (Array.isArray(child.values) || Array.isArray(child.state)) {
                            if (applyGenreToFilter(child, isGenreBucket)) matched = true;
                          } else {
                            var cName = String(child.name || child.label || child.value || '').trim().toLowerCase();
                            if (cName === targetGenre || (isGenreBucket && cName.indexOf(targetGenre) !== -1)) {
                              if (typeof child.state === 'boolean') child.state = true;
                              else child.state = 1;
                              matched = true;
                            }
                          }
                        }
                      }
                    }
                    return matched;
                  }
                  for (var fi = 0; fi < filters.length; fi++) {
                    if (applyGenreToFilter(filters[fi], false)) matchedGenreFilter = true;
                  }
                }
                var searchQuery = ${JSONObject.quote(query)};
                if (!searchQuery && targetGenre && !matchedGenreFilter) {
                  searchQuery = ${JSONObject.quote(genreFilter.orEmpty())};
                }
                var result = await Promise.resolve(fn.apply(inst, [searchQuery, $page, filters]));
                __nuvioResult({ data: result, matchedGenreFilter: matchedGenreFilter });
              } catch (e) {
                var msg = (e && e.message) ? String(e.message) : String(e);
                __nuvioResult({ error: msg });
              }
            })();
        """.trimIndent()

        val res = nuvioJsEngine.evaluateCustomScript(
            pluginId = "anymex_${hydrated.id}",
            scraperId = hydrated.name,
            setupScript = buildAnymeXSetupScript(hydrated),
            scriptCode = sanitizeScriptForQuickJs(scriptCode),
            callScript = callScript,
            timeoutMs = 16_000L,
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        val items = parseMediaList(res.opt("data"), hydrated.baseUrl)
        if (!genreFilter.isNullOrBlank()) {
            items.map { item ->
                if (item.genres.any { it.equals(genreFilter, ignoreCase = true) }) item
                else item.copy(genres = item.genres + genreFilter)
            }
        } else {
            items
        }
    }

    suspend fun getDetail(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        url: String
    ): AnymeXDetailResult = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) {
            val (detailRes, epsRes) = coroutineScope {
                val dTask = async {
                    runCatching {
                        invokeSoraMethod(hydrated, scriptCode, "extractDetails", JSONArray().put(url).toString())
                    }.getOrNull()
                }
                val eTask = async {
                    runCatching {
                        invokeSoraMethod(hydrated, scriptCode, "extractEpisodes", JSONArray().put(url).toString())
                    }.getOrNull()
                }
                dTask.await() to eTask.await()
            }
            return@withContext parseSoraDetail(url, detailRes?.opt("data"), epsRes?.opt("data"), hydrated.baseUrl)
        }
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getDetail",
            argsJson = JSONArray().put(url).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseDetail(res.opt("data"), url, hydrated.baseUrl)
    }

    suspend fun getVideoList(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        episodeUrl: String
    ): List<AnymeXVideoItem> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        if (hydrated.format.equals("SORA", ignoreCase = true)) {
            val res = invokeSoraMethod(
                descriptor = hydrated,
                scriptCode = scriptCode,
                fnName = "extractStreamUrl",
                argsJson = JSONArray().put(episodeUrl).toString()
            )
            extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
            return@withContext parseSoraStreams(res.opt("data"), hydrated.baseUrl)
        }
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getVideoList",
            argsJson = JSONArray().put(episodeUrl).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parseVideoList(res.opt("data"), hydrated.baseUrl)
    }

    suspend fun getPageList(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        chapterUrl: String
    ): List<AnymeXPageItem> = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getPageList",
            argsJson = JSONArray().put(chapterUrl).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        extractErrorIfFatal(res)?.let { throw IllegalStateException(it) }
        parsePageList(res.opt("data"), hydrated.baseUrl)
    }

    suspend fun getHtmlContent(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        name: String,
        url: String
    ): String = withContext(Dispatchers.IO) {
        val hydrated = hydrateDescriptorFromScript(descriptor, scriptCode)
        val res = invokeMangayomiMethod(
            descriptor = hydrated,
            scriptCode = scriptCode,
            methodName = "getHtmlContent",
            argsJson = JSONArray().put(name).put(url).toString(),
            lane = JsExecutionLane.INTERACTIVE
        )
        val raw = res.opt("data")?.takeIf { it != JSONObject.NULL }?.let { d ->
            when (d) {
                is String -> d
                else -> d.toString()
            }
        }.orEmpty()
        if (raw.isBlank() || raw == "null") {
            val err = res.optString("error").trim()
            if (err.isNotBlank()) throw IllegalStateException(err)
            return@withContext ""
        }
        val cleanedRes = runCatching {
            invokeMangayomiMethod(
                descriptor = hydrated,
                scriptCode = scriptCode,
                methodName = "cleanHtmlContent",
                argsJson = JSONArray().put(raw).toString(),
                lane = JsExecutionLane.INTERACTIVE
            )
        }.getOrNull()
        val cleanedErr = cleanedRes?.optString("error").orEmpty()
        val cleaned = if (cleanedErr.isBlank()) {
            cleanedRes?.opt("data")?.takeIf { it != JSONObject.NULL }?.toString()
        } else null
        if (!cleaned.isNullOrBlank() && cleaned != "null") cleaned else raw
    }

    private suspend fun invokeMangayomiMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        methodName: String,
        argsJson: String,
        lane: JsExecutionLane
    ): JSONObject {
        val callScript = """
            (async function() {
              try {
                var args = $argsJson;
                var inst = globalThis.__resolveMangayomiExtension();
                if (!inst) {
                  __nuvioResult({ error: 'Could not instantiate AnymeX extension class (${descriptor.name})' });
                  return;
                }
                if (typeof inst.__initPrefs === 'function') {
                  try { inst.__initPrefs(); } catch (_p) {}
                }
                var fn = inst['$methodName'];
                if (typeof fn !== 'function') {
                  __nuvioResult({ error: 'Method $methodName is not implemented', unsupported: true });
                  return;
                }
                var result = await Promise.resolve(fn.apply(inst, args));
                __nuvioResult({ data: result });
              } catch (e) {
                var msg = (e && e.message) ? String(e.message) : String(e);
                __nuvioResult({ error: msg });
              }
            })();
        """.trimIndent()

        return nuvioJsEngine.evaluateCustomScript(
            pluginId = "anymex_${descriptor.id}",
            scraperId = descriptor.name,
            setupScript = buildAnymeXSetupScript(descriptor),
            scriptCode = sanitizeScriptForQuickJs(scriptCode),
            callScript = callScript,
            timeoutMs = 16_000L,
            lane = lane
        )
    }

    private suspend fun invokeSoraMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        fnName: String,
        argsJson: String
    ): JSONObject {
        val callScript = """
            (async function() {
              try {
                var args = $argsJson;
                var fn = (typeof globalThis['$fnName'] === 'function') ? globalThis['$fnName']
                  : (globalThis.module && globalThis.module.exports && typeof globalThis.module.exports['$fnName'] === 'function')
                    ? globalThis.module.exports['$fnName']
                    : null;
                if (!fn) {
                  __nuvioResult({ error: 'Sora function $fnName not found', unsupported: true });
                  return;
                }
                var result = await Promise.resolve(fn.apply(globalThis, args));
                __nuvioResult({ data: result });
              } catch (e) {
                var msg = (e && e.message) ? String(e.message) : String(e);
                __nuvioResult({ error: msg });
              }
            })();
        """.trimIndent()

        return nuvioJsEngine.evaluateCustomScript(
            pluginId = "sora_${descriptor.id}",
            scraperId = descriptor.name,
            setupScript = buildAnymeXSetupScript(descriptor),
            scriptCode = sanitizeScriptForQuickJs(scriptCode),
            callScript = callScript,
            timeoutMs = 16_000L,
            lane = JsExecutionLane.INTERACTIVE
        )
    }

    private fun extractErrorIfFatal(res: JSONObject): String? {
        if (res.optBoolean("unsupported", false)) return null
        val err = res.optString("error").trim()
        if (err.isBlank()) return null
        val hasData = res.has("data") && !res.isNull("data")
        return if (!hasData) err else null
    }

    private fun extractEmbeddedSourcesArray(scriptCode: String): String? {
        val marker = Regex("""(?:const|let|var)\s+(?:mangayomiSources|kegaretaSauces)\s*=\s*\[""")
            .find(scriptCode) ?: return null
        val startBracket = scriptCode.indexOf('[', marker.range.first)
        if (startBracket < 0) return null
        var depth = 0
        var inString = false
        var stringQuote = '"'
        var escaped = false
        for (i in startBracket until scriptCode.length) {
            val c = scriptCode[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == stringQuote) {
                    inString = false
                }
                continue
            }
            when (c) {
                '"', '\'' -> {
                    inString = true
                    stringQuote = c
                }
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        val raw = scriptCode.substring(startBracket, i + 1)
                        // Strip trailing commas before } or ] so org.json.JSONArray parses JS object literals cleanly.
                        return raw
                            .replace(Regex("""//[^\n]*"""), "")
                            .replace(Regex(""",\s*([}\]])"""), "$1")
                    }
                }
            }
        }
        return null
    }

    /**
     * Rewrites ES module top-level `export` statements into QuickJS classic script globals
     * without touching modern ES2022 syntax (`class`, `async`, `await`, `?.`, `??`, etc.).
     */
    private fun sanitizeScriptForQuickJs(raw: String): String = raw
        .replace(Regex("""^\s*import\s+[\s\S]*?from\s+['"][^'"]+['"]\s*;?\s*$""", RegexOption.MULTILINE), "")
        .replace(Regex("""^\s*export\s+default\s+class\s+""", RegexOption.MULTILINE), "globalThis.__kestrelExportClass = class ")
        .replace(Regex("""^\s*export\s+default\s+""", RegexOption.MULTILINE), "globalThis.__kestrelExportDefault = ")
        .replace(Regex("""^\s*export\s+(?=(?:async\s+)?(?:class|function|const|let|var)\b)""", RegexOption.MULTILINE), "")
        .replace(Regex("""^\s*export\s*\{[^}]*\}\s*;?\s*$""", RegexOption.MULTILINE), "")

    private fun buildAnymeXSetupScript(descriptor: AnymeXSourceDescriptor): String {
        val sourceObj = JSONObject()
            .put("id", descriptor.id)
            .put("name", descriptor.name)
            .put("lang", descriptor.lang)
            .put("baseUrl", descriptor.baseUrl)
            .put("apiUrl", descriptor.apiUrl)
            .put("itemType", descriptor.itemType)
            .put("isNsfw", descriptor.isNsfw)
            .put("dateFormat", descriptor.dateFormat)
            .put("dateFormatLocale", descriptor.dateFormatLocale)
            .put("additionalParams", descriptor.additionalParams)
            .toString()

        return """
            (function(global) {
              var __source = $sourceObj;
              global.__kestrelSource = __source;
              global.module = global.module || { exports: {} };
              global.exports = global.module.exports;

              // String prototype helpers expected by Mangayomi / AnymeX scripts
              if (!String.prototype.substringAfter) {
                String.prototype.substringAfter = function(d) {
                  var str = String(this);
                  var idx = str.indexOf(String(d));
                  return idx === -1 ? str : str.slice(idx + String(d).length);
                };
              }
              if (!String.prototype.substringBefore) {
                String.prototype.substringBefore = function(d) {
                  var str = String(this);
                  var idx = str.indexOf(String(d));
                  return idx === -1 ? str : str.slice(0, idx);
                };
              }
              if (!String.prototype.substringAfterLast) {
                String.prototype.substringAfterLast = function(d) {
                  var str = String(this);
                  var idx = str.lastIndexOf(String(d));
                  return idx === -1 ? str : str.slice(idx + String(d).length);
                };
              }
              if (!String.prototype.substringBeforeLast) {
                String.prototype.substringBeforeLast = function(d) {
                  var str = String(this);
                  var idx = str.lastIndexOf(String(d));
                  return idx === -1 ? str : str.slice(0, idx);
                };
              }
              if (!String.prototype.substringBetween) {
                String.prototype.substringBetween = function(a, b) {
                  var str = String(this);
                  var i = str.indexOf(String(a));
                  if (i === -1) return '';
                  var start = i + String(a).length;
                  var j = str.indexOf(String(b), start);
                  return j === -1 ? '' : str.slice(start, j);
                };
              }

              var __prefsStore = Object.assign({}, global.SCRAPER_SETTINGS || {});
              var __prefsInitialized = false;

              function __seedPrefsFromExtension(inst) {
                if (__prefsInitialized || !inst) return;
                __prefsInitialized = true;
                if (typeof inst.getSourcePreferences !== 'function') return;
                try {
                  var prefs = inst.getSourcePreferences();
                  if (!Array.isArray(prefs)) return;
                  for (var i = 0; i < prefs.length; i++) {
                    var p = prefs[i];
                    if (!p || !p.key) continue;
                    var k = String(p.key);
                    if (Object.prototype.hasOwnProperty.call(__prefsStore, k)) continue;
                    if (p.editTextPreference && p.editTextPreference.value !== undefined) {
                      __prefsStore[k] = p.editTextPreference.value;
                    } else if (p.listPreference && Array.isArray(p.listPreference.entryValues)) {
                      var idx = Number(p.listPreference.valueIndex || 0);
                      if (idx >= 0 && idx < p.listPreference.entryValues.length) {
                        __prefsStore[k] = p.listPreference.entryValues[idx];
                      } else if (p.listPreference.entryValues.length > 0) {
                        __prefsStore[k] = p.listPreference.entryValues[0];
                      }
                    } else if (p.multiSelectListPreference && Array.isArray(p.multiSelectListPreference.values)) {
                      __prefsStore[k] = p.multiSelectListPreference.values.slice();
                    } else if (p.checkBoxPreference && p.checkBoxPreference.value !== undefined) {
                      __prefsStore[k] = Boolean(p.checkBoxPreference.value);
                    } else if (p.switchPreferenceCompat && p.switchPreferenceCompat.value !== undefined) {
                      __prefsStore[k] = Boolean(p.switchPreferenceCompat.value);
                    }
                  }
                } catch (_e) {}
              }

              class SharedPreferences {
                get(key, defaultValue) {
                  var k = String(key || '');
                  if (Object.prototype.hasOwnProperty.call(__prefsStore, k)) {
                    var v = __prefsStore[k];
                    return (v === undefined || v === null) ? (defaultValue !== undefined ? defaultValue : '') : v;
                  }
                  if (defaultValue !== undefined) return defaultValue;
                  if (k.toLowerCase().indexOf('override_base_url') !== -1) return '';
                  if (k.toLowerCase().indexOf('baseurl') !== -1) return __source.baseUrl || '';
                  return '';
                }
                getString(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  return (v === undefined || v === null) ? '' : String(v);
                }
                getBoolean(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  if (typeof v === 'boolean') return v;
                  if (v === 'true') return true;
                  if (v === 'false') return false;
                  return Boolean(defaultValue);
                }
                getInt(key, defaultValue) {
                  var n = Number(this.get(key, defaultValue));
                  return isNaN(n) ? Number(defaultValue || 0) : n;
                }
                getStringSet(key, defaultValue) {
                  var v = this.get(key, defaultValue);
                  return Array.isArray(v) ? v : (defaultValue || []);
                }
                set(key, value) { __prefsStore[String(key)] = value; }
                putString(key, value) { __prefsStore[String(key)] = String(value); }
              }
              global.SharedPreferences = SharedPreferences;

              class MProvider {
                get source() { return __source; }
                set source(v) { __source = v; }
                get supportsLatest() { return true; }
                get headers() { return {}; }
                getHeaders(url) { return this.headers || {}; }
                getPreference(key) { return new SharedPreferences().get(key); }
                getSourcePreferences() { return []; }
                getFilterList() { return []; }
                __initPrefs() { __seedPrefsFromExtension(this); }
              }
              global.MProvider = MProvider;

              function __resolveTargetUrl(rawUrl) {
                var u = String(rawUrl || '').trim();
                if (!u) return '';
                if (/^https?:\/\//i.test(u)) return u;
                if (u.indexOf('//') === 0) return 'https:' + u;
                var base = String(__source.baseUrl || __source.apiUrl || '').trim().replace(/\/+$/, '');
                if (!base) return u;
                return base + '/' + u.replace(/^\/+/, '');
              }

              async function __anyRequest(method, rawUrl, headersArg, bodyArg) {
                var targetUrl = __resolveTargetUrl(rawUrl);
                var reqHeaders = {};
                var rawHdrs = headersArg;
                if (rawHdrs && typeof rawHdrs === 'object' && rawHdrs.headers && typeof rawHdrs.headers === 'object') {
                  rawHdrs = rawHdrs.headers;
                }
                if (rawHdrs && typeof rawHdrs === 'object') {
                  for (var hk in rawHdrs) {
                    if (Object.prototype.hasOwnProperty.call(rawHdrs, hk) && rawHdrs[hk] !== undefined && rawHdrs[hk] !== null) {
                      var hv = String(rawHdrs[hk]).trim();
                      // Never send blank headers (e.g. MangaDex passes "user-agent": "" when unset)
                      if (hv.length > 0) {
                        reqHeaders[hk] = hv;
                      }
                    }
                  }
                }
                var hasUa = false, hasRef = false;
                for (var k in reqHeaders) {
                  var low = k.toLowerCase();
                  if (low === 'user-agent' && reqHeaders[k]) hasUa = true;
                  if (low === 'referer' && reqHeaders[k]) hasRef = true;
                }
                if (!hasUa) {
                  reqHeaders['User-Agent'] = ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(descriptor.baseUrl))};
                }
                if (!hasRef && __source.baseUrl) {
                  reqHeaders['Referer'] = String(__source.baseUrl).replace(/\/+$/, '') + '/';
                }
                var opts = {
                  method: String(method || 'GET').toUpperCase(),
                  headers: reqHeaders
                };
                if (bodyArg !== undefined && bodyArg !== null && opts.method !== 'GET' && opts.method !== 'HEAD') {
                  if (typeof bodyArg === 'string') {
                    opts.body = bodyArg;
                  } else if (typeof bodyArg === 'object') {
                    var ct = '';
                    for (var ck in reqHeaders) {
                      if (ck.toLowerCase() === 'content-type') ct = reqHeaders[ck].toLowerCase();
                    }
                    if (ct.indexOf('application/x-www-form-urlencoded') !== -1) {
                      var pairs = [];
                      for (var bk in bodyArg) {
                        if (Object.prototype.hasOwnProperty.call(bodyArg, bk)) {
                          pairs.push(encodeURIComponent(bk) + '=' + encodeURIComponent(String(bodyArg[bk])));
                        }
                      }
                      opts.body = pairs.join('&');
                    } else {
                      opts.body = JSON.stringify(bodyArg);
                      if (!ct) reqHeaders['Content-Type'] = 'application/json';
                    }
                  }
                }

                var resp = await global.fetch(targetUrl, opts);
                var status = Number((resp && resp.status) || 0);
                var bodyStr = '';
                try { bodyStr = resp ? await resp.text() : ''; } catch (_te) { bodyStr = ''; }

                // MangaDex API returns 403 "Bot challenge not passed" for Chrome UAs, but accepts Android Dalvik UA directly.
                if (status === 403 && opts.method === 'GET' && bodyStr && bodyStr.indexOf('Bot challenge not passed') !== -1) {
                  try {
                    var dalvikHeaders = Object.assign({}, reqHeaders);
                    for (var dk in dalvikHeaders) {
                      if (dk.toLowerCase() === 'user-agent') delete dalvikHeaders[dk];
                    }
                    dalvikHeaders['User-Agent'] = 'Dalvik/2.1.0 (Linux; U; Android 14; Pixel 8 Build/AP1A.240305.019.A1)';
                    var dResp = await global.fetch(targetUrl, Object.assign({}, opts, { headers: dalvikHeaders }));
                    var dBody = dResp ? await dResp.text() : '';
                    if (dResp && Number(dResp.status || 0) >= 200 && Number(dResp.status || 0) < 300 && dBody) {
                      resp = dResp;
                      status = Number(dResp.status);
                      bodyStr = dBody;
                    }
                  } catch (_dErr) {}
                }

                // Some scripts hardcode "User-Agent": "MangaYomi" which Cloudflare rejects with 403; retry with real browser UA first.
                var curUa = '';
                for (var uk in reqHeaders) {
                  if (uk.toLowerCase() === 'user-agent') curUa = String(reqHeaders[uk] || '');
                }
                if (status === 403 && opts.method === 'GET' && curUa && curUa.toLowerCase().indexOf('mozilla/') === -1 && curUa.toLowerCase().indexOf('dalvik/') === -1) {
                  try {
                    var browserHeaders = Object.assign({}, reqHeaders);
                    for (var bk2 in browserHeaders) {
                      if (bk2.toLowerCase() === 'user-agent') delete browserHeaders[bk2];
                    }
                    browserHeaders['User-Agent'] = ${JSONObject.quote(KestrelCookieJar.getEffectiveUserAgent(descriptor.baseUrl))};
                    var bResp = await global.fetch(targetUrl, Object.assign({}, opts, { headers: browserHeaders }));
                    var bBody = bResp ? await bResp.text() : '';
                    if (bResp && Number(bResp.status || 0) >= 200 && Number(bResp.status || 0) < 300 && bBody) {
                      resp = bResp;
                      status = Number(bResp.status);
                      bodyStr = bBody;
                    }
                  } catch (_bErr) {}
                }

                var lowBody = bodyStr ? bodyStr.slice(0, 8192).toLowerCase() : '';
                var looksCf = (status === 403 || status === 503 || status === 429) ||
                  (lowBody && (
                    lowBody.indexOf('just a moment') !== -1 ||
                    lowBody.indexOf('cf-browser-verification') !== -1 ||
                    lowBody.indexOf('challenge-platform') !== -1 ||
                    lowBody.indexOf('attention required! | cloudflare') !== -1 ||
                    lowBody.indexOf('checking your browser') !== -1 ||
                    lowBody.indexOf('cf-turnstile') !== -1 ||
                    lowBody.indexOf('ddos-guard') !== -1
                  ));
                if (looksCf && opts.method === 'GET') {
                  try {
                    var cfResp = await global.fetch(targetUrl, Object.assign({}, opts, { browser: true }));
                    if (cfResp && Number(cfResp.status || 0) > 0) {
                      var cfBody = await cfResp.text();
                      if (cfBody && cfBody.length > 0 && cfBody.indexOf('cf-browser-verification') === -1) {
                        resp = cfResp;
                        status = Number(cfResp.status || 200);
                        bodyStr = cfBody;
                      }
                    }
                  } catch (_cfErr) {}
                }

                var hdrMap = {};
                if (resp && resp.headers && typeof resp.headers.forEach === 'function') {
                  try {
                    resp.headers.forEach(function(val, key) { hdrMap[key] = val; });
                  } catch (_he) {}
                } else if (resp && resp.headers && typeof resp.headers === 'object') {
                  hdrMap = resp.headers;
                }
                return {
                  statusCode: status,
                  status: status,
                  ok: status >= 200 && status < 300,
                  body: bodyStr,
                  url: String((resp && resp.url) || targetUrl),
                  headers: hdrMap,
                  request: { url: String((resp && resp.url) || targetUrl) },
                  text: function() { return bodyStr; },
                  json: function() { try { return JSON.parse(bodyStr); } catch (_je) { return {}; } }
                };
              }

              class Client {
                constructor(sourceOrOpts) {
                  this._source = (sourceOrOpts && sourceOrOpts.baseUrl) ? sourceOrOpts : __source;
                  this._baseUrl = (this._source && this._source.baseUrl) || __source.baseUrl || '';
                }
                get(url, headers) { return __anyRequest('GET', url, headers || {}, null); }
                post(url, headers, body) { return __anyRequest('POST', url, headers || {}, body); }
                put(url, headers, body) { return __anyRequest('PUT', url, headers || {}, body); }
                patch(url, headers, body) { return __anyRequest('PATCH', url, headers || {}, body); }
                delete(url, headers, body) { return __anyRequest('DELETE', url, headers || {}, body); }
                head(url, headers) { return __anyRequest('HEAD', url, headers || {}, null); }
              }
              global.Client = Client;

              global.fetchv2 = function(url, headers, method, body) {
                return __anyRequest(method || 'GET', url, headers || {}, body);
              };
              global.soraFetch = function(url, options) {
                options = options || {};
                return __anyRequest(options.method || 'GET', url, options.headers || {}, options.body || null);
              };

              // Mangayomi JS utilities: unpackJs, cryptoHandler, aesDecrypt, base64, parseDates
              global.decodeBase64 = function(s) {
                try { return global.Buffer.from(String(s || ''), 'base64').toString('utf8'); } catch (_e) { return global.atob(String(s || '')); }
              };
              global.encodeBase64 = function(s) {
                try { return global.Buffer.from(String(s || ''), 'utf8').toString('base64'); } catch (_e) { return global.btoa(String(s || '')); }
              };
              global.unpackJs = function(packed) {
                try {
                  var src = String(packed || '');
                  var m = src.match(/eval\(function\(p,a,c,k,e,[dr]\)\{[\s\S]*?\}\('([\s\S]*?)',\s*(\d+),\s*(\d+),\s*'([\s\S]*?)'\.split\('\|'\)/);
                  if (!m) return src;
                  var p = m[1].replace(/\\'/g, "'").replace(/\\\\/g, "\\");
                  var a = parseInt(m[2], 10);
                  var c = parseInt(m[3], 10);
                  var k = m[4].split('|');
                  function base(n, radix) {
                    var chars = '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ';
                    if (n < radix) return n < 36 ? n.toString(36) : chars[n];
                    return base(Math.floor(n / radix), radix) + base(n % radix, radix);
                  }
                  while (c--) {
                    if (k[c]) {
                      p = p.replace(new RegExp('\\b' + base(c, a) + '\\b', 'g'), k[c]);
                    }
                  }
                  return p;
                } catch (_e) { return String(packed || ''); }
              };
              global.aesDecrypt = function(cipherB64, keyStr, ivStr) {
                try {
                  var key = global.CryptoJS.enc.Utf8.parse(String(keyStr || ''));
                  var iv = ivStr ? global.CryptoJS.enc.Utf8.parse(String(ivStr)) : undefined;
                  var res = global.CryptoJS.AES.decrypt(String(cipherB64 || ''), key, iv ? { iv: iv, mode: global.CryptoJS.mode.CBC, padding: global.CryptoJS.pad.Pkcs7 } : {});
                  return res.toString(global.CryptoJS.enc.Utf8);
                } catch (_e) { return ''; }
              };
              global.aesEncrypt = function(plain, keyStr, ivStr) {
                try {
                  var key = global.CryptoJS.enc.Utf8.parse(String(keyStr || ''));
                  var iv = ivStr ? global.CryptoJS.enc.Utf8.parse(String(ivStr)) : undefined;
                  var res = global.CryptoJS.AES.encrypt(String(plain || ''), key, iv ? { iv: iv, mode: global.CryptoJS.mode.CBC, padding: global.CryptoJS.pad.Pkcs7 } : {});
                  return res.toString();
                } catch (_e) { return ''; }
              };
              global.cryptoHandler = function(text, iv, secretKey, encrypt) {
                return encrypt ? global.aesEncrypt(text, secretKey, iv) : global.aesDecrypt(text, secretKey, iv);
              };
              global.parseDates = function(dates) {
                if (!Array.isArray(dates)) return [];
                return dates.map(function(d) {
                  var ts = Date.parse(String(d || ''));
                  return isNaN(ts) ? String(Date.now()) : String(ts);
                });
              };
              global.getMapValue = function(jsonStr, attr) {
                try {
                  var obj = (typeof jsonStr === 'string') ? JSON.parse(jsonStr) : jsonStr;
                  return obj && obj[attr] !== undefined ? String(obj[attr]) : '';
                } catch (_e) { return ''; }
              };

              var __PLACEHOLDER_RE = /(blank\.gif|loading\.gif|placeholder|1x1|data:image\/svg\+xml)/i;
              function __pickBestImgAttr(attrs) {
                if (!attrs) return '';
                var keys = ['data-src', 'data-lazy-src', 'data-original', 'data-cfsrc', 'data-url', 'src', 'poster'];
                for (var i = 0; i < keys.length; i++) {
                  var v = attrs[keys[i]];
                  if (v && String(v).trim() && !__PLACEHOLDER_RE.test(String(v))) {
                    return String(v).trim();
                  }
                }
                var srcset = attrs['data-srcset'] || attrs['srcset'];
                if (srcset) {
                  var first = String(srcset).split(',')[0].trim().split(/\s+/)[0];
                  if (first && !__PLACEHOLDER_RE.test(first)) return first;
                }
                return String(attrs['src'] || '').trim();
              }

              function __simpleXpath(nodeOrDoc, expr) {
                try {
                  var s = String(expr || '').trim();
                  if (!s) return [];
                  var attrMatch = s.match(/\/@([a-zA-Z0-9_-]+)$/);
                  var wantText = /\/text\(\)$/.test(s);
                  var clean = s.replace(/\/@[a-zA-Z0-9_-]+$/, '').replace(/\/text\(\)$/, '');
                  var css = clean
                    .replace(/^\.?\/\//, '')
                    .replace(/^\.?\//, '')
                    .replace(/\[@class=['"]([^'"]+)['"]\]/g, function(_, cls) {
                      return '.' + cls.trim().split(/\s+/).join('.');
                    })
                    .replace(/\[contains\(@class,\s*['"]([^'"]+)['"]\)\]/g, '[class*="$1"]')
                    .replace(/\[@id=['"]([^'"]+)['"]\]/g, '#$1')
                    .replace(/\[@([a-zA-Z0-9_-]+)=['"]([^'"]+)['"]\]/g, '[$1="$2"]')
                    .replace(/\/\//g, ' ')
                    .replace(/\//g, ' > ');
                  var els = nodeOrDoc.select(css);
                  if (attrMatch) {
                    var an = attrMatch[1];
                    return els.map(function(e) { return e.attr(an); }).filter(Boolean);
                  }
                  if (wantText) {
                    return els.map(function(e) { return e.text; }).filter(Boolean);
                  }
                  return els.map(function(e) { return e.text; });
                } catch (_e) { return []; }
              }

              function __wrapDomNode(raw, docId) {
                if (!raw || typeof raw !== 'object') return null;
                var attrs = raw.attrs || {};
                var nodeId = Number(raw.nodeId || -1);
                var _innerCache = null;
                var _outerCache = null;
                return {
                  _nodeId: nodeId,
                  _docId: docId,
                  tagName: String(raw.tagName || ''),
                  get text() { return String(raw.text || ''); },
                  get ownText() { return String(raw.text || ''); },
                  get className() { return String(attrs['class'] || ''); },
                  get id() { return String(attrs['id'] || ''); },
                  get innerHtml() {
                    if (_innerCache === null) {
                      if (nodeId >= 0) {
                        var r = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domReadHtml', nodeId: nodeId, outer: false })) || '{}');
                        _innerCache = String(r.html || '');
                      } else _innerCache = '';
                    }
                    return _innerCache;
                  },
                  get html() { return this.innerHtml; },
                  get outerHtml() {
                    if (_outerCache === null) {
                      if (nodeId >= 0) {
                        var r = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domReadHtml', nodeId: nodeId, outer: true })) || '{}');
                        _outerCache = String(r.html || '');
                      } else _outerCache = '';
                    }
                    return _outerCache;
                  },
                  get getHref() { return String(attrs['href'] || attrs['data-href'] || '').trim(); },
                  get getSrc() { return __pickBestImgAttr(attrs); },
                  attr: function(name) {
                    var n = String(name || '');
                    if (Object.prototype.hasOwnProperty.call(attrs, n)) return String(attrs[n] || '');
                    var low = n.toLowerCase();
                    for (var ak in attrs) {
                      if (ak.toLowerCase() === low) return String(attrs[ak] || '');
                    }
                    return '';
                  },
                  hasAttr: function(name) {
                    var n = String(name || '');
                    if (Object.prototype.hasOwnProperty.call(attrs, n)) return true;
                    var low = n.toLowerCase();
                    for (var ak in attrs) {
                      if (ak.toLowerCase() === low) return true;
                    }
                    return false;
                  },
                  select: function(sel) {
                    if (nodeId < 0 || !sel) return [];
                    var list = JSON.parse(__nuvioCall(JSON.stringify({
                      op: 'domSelect',
                      docId: docId,
                      selector: String(sel),
                      contextNodeIds: [nodeId]
                    })) || '[]');
                    var out = [];
                    for (var i = 0; i < list.length; i++) {
                      var w = __wrapDomNode(list[i], docId);
                      if (w) out.push(w);
                    }
                    return out;
                  },
                  selectFirst: function(sel) {
                    var arr = this.select(sel);
                    return arr.length > 0 ? arr[0] : null;
                  },
                  xpath: function(expr) { return __simpleXpath(this, expr); },
                  xpathFirst: function(expr) { var r = __simpleXpath(this, expr); return r.length > 0 ? r[0] : ''; },
                  getElementsByTag: function(tag) { return this.select(String(tag || '')); },
                  getElementsByClass: function(cls) { return this.select('.' + String(cls || '').trim().replace(/\s+/g, '.')); },
                  getElementById: function(id) { return this.selectFirst('#' + String(id || '')); },
                  get children() {
                    if (nodeId < 0) return [];
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'children', nodeIds: [nodeId] })) || '[]');
                    var out = [];
                    for (var i = 0; i < list.length; i++) {
                      var w = __wrapDomNode(list[i], docId);
                      if (w) out.push(w);
                    }
                    return out;
                  },
                  get parent() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'parent', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  },
                  get nextElementSibling() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'next', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  },
                  get previousElementSibling() {
                    if (nodeId < 0) return null;
                    var list = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domTraverse', kind: 'prev', nodeIds: [nodeId] })) || '[]');
                    return list.length > 0 ? __wrapDomNode(list[0], docId) : null;
                  }
                };
              }

              class Document {
                constructor(html) {
                  this._rawHtml = String(html || '');
                  var loaded = JSON.parse(__nuvioCall(JSON.stringify({ op: 'domLoad', html: this._rawHtml })) || '{}');
                  this._docId = Number(loaded.docId || 0);
                }
                get html() { return this._rawHtml; }
                get outerHtml() { return this._rawHtml; }
                get innerHtml() { return this._rawHtml; }
                get text() {
                  var res = JSON.parse(__nuvioCall(JSON.stringify({ op: 'htmlText', html: this._rawHtml })) || '{}');
                  return String(res.text || '');
                }
                get body() { return this.selectFirst('body'); }
                select(sel) {
                  if (!sel) return [];
                  var list = JSON.parse(__nuvioCall(JSON.stringify({
                    op: 'domSelect',
                    docId: this._docId,
                    selector: String(sel),
                    html: this._rawHtml
                  })) || '[]');
                  var out = [];
                  for (var i = 0; i < list.length; i++) {
                    var w = __wrapDomNode(list[i], this._docId);
                    if (w) out.push(w);
                  }
                  return out;
                }
                selectFirst(sel) {
                  var arr = this.select(sel);
                  return arr.length > 0 ? arr[0] : null;
                }
                xpath(expr) { return __simpleXpath(this, expr); }
                xpathFirst(expr) { var r = __simpleXpath(this, expr); return r.length > 0 ? r[0] : ''; }
                getElementsByTag(tag) { return this.select(String(tag || '')); }
                getElementsByClass(cls) { return this.select('.' + String(cls || '').trim().replace(/\s+/g, '.')); }
                getElementById(id) { return this.selectFirst('#' + String(id || '')); }
                querySelector(sel) { return this.selectFirst(sel); }
                querySelectorAll(sel) { return this.select(sel); }
                attr() { return ''; }
              }
              global.Document = Document;

              class DOMParser {
                parseFromString(html, mime) { return new Document(html); }
              }
              global.DOMParser = DOMParser;

              global.substringAfter = function(s, d) {
                var str = String(s || '');
                var idx = str.indexOf(String(d));
                return idx === -1 ? str : str.slice(idx + String(d).length);
              };
              global.substringBefore = function(s, d) {
                var str = String(s || '');
                var idx = str.indexOf(String(d));
                return idx === -1 ? str : str.slice(0, idx);
              };
              global.substringBetween = function(s, a, b) {
                var str = String(s || '');
                var i = str.indexOf(String(a));
                if (i === -1) return '';
                var start = i + String(a).length;
                var j = str.indexOf(String(b), start);
                return j === -1 ? '' : str.slice(start, j);
              };

              global.__resolveMangayomiExtension = function() {
                if (global.__kestrelDefaultInstance) return global.__kestrelDefaultInstance;
                // Hydrate missing source fields directly from script-level mangayomiSources if present
                try {
                  var metaList = (typeof mangayomiSources !== 'undefined' && Array.isArray(mangayomiSources))
                    ? mangayomiSources
                    : ((typeof kegaretaSauces !== 'undefined' && Array.isArray(kegaretaSauces)) ? kegaretaSauces : null);
                  if (metaList && metaList.length > 0) {
                    var matched = metaList[0];
                    for (var mi = 0; mi < metaList.length; mi++) {
                      var cand = metaList[mi];
                      if (cand && cand.name && String(cand.name).toLowerCase() === String(__source.name || '').toLowerCase() &&
                          (!cand.lang || String(cand.lang).toLowerCase() === String(__source.lang || '').toLowerCase())) {
                        matched = cand;
                        break;
                      }
                    }
                    if (matched) {
                      if (!__source.apiUrl && matched.apiUrl) __source.apiUrl = String(matched.apiUrl);
                      if (!__source.baseUrl && matched.baseUrl) __source.baseUrl = String(matched.baseUrl);
                      if (!__source.dateFormat && matched.dateFormat) __source.dateFormat = String(matched.dateFormat);
                      if (!__source.dateFormatLocale && matched.dateFormatLocale) __source.dateFormatLocale = String(matched.dateFormatLocale);
                      if (!__source.additionalParams && matched.additionalParams) __source.additionalParams = String(matched.additionalParams);
                    }
                  }
                } catch (_me) {}

                var inst = null;
                if (typeof DefaultExtension === 'function') {
                  inst = new DefaultExtension();
                } else if (typeof global.__kestrelExportClass === 'function') {
                  inst = new global.__kestrelExportClass();
                } else if (global.__kestrelExportDefault) {
                  var d = global.__kestrelExportDefault;
                  inst = (typeof d === 'function') ? new d() : d;
                } else if (global.module && global.module.exports) {
                  var m = global.module.exports;
                  if (typeof m === 'function') inst = new m();
                  else if (typeof m.DefaultExtension === 'function') inst = new m.DefaultExtension();
                  else if (m.default) inst = (typeof m.default === 'function') ? new m.default() : m.default;
                  else if (typeof m.getPopular === 'function' || typeof m.search === 'function') inst = m;
                }
                if (inst) {
                  if (!inst.source) inst.source = __source;
                  __seedPrefsFromExtension(inst);
                  global.__kestrelDefaultInstance = inst;
                }
                return inst;
              };
            })(globalThis);
        """.trimIndent()
    }

    private fun parseMediaList(dataAny: Any?, baseUrl: String): List<AnymeXMediaItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull()
            ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["list"] as? JsonArray)
                ?: (parsed["items"] as? JsonArray)
                ?: (parsed["results"] as? JsonArray)
                ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = (obj.str("name") ?: obj.str("title"))
                ?.let(::decodeHtmlEntities)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            // Preserve raw link verbatim: Mangayomi/AnymeX extensions return relative paths or raw IDs
            // (e.g. MangaDex "/manga/uuid", Mangafire "lxx3", Mangapill "/manga/123") and expect
            // that exact value back in getDetail(url).
            val rawLink = (obj.str("link") ?: obj.str("url") ?: obj.str("path"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val rawImg = (obj.str("imageUrl") ?: obj.str("cover") ?: obj.str("poster") ?: obj.str("image"))
                ?.trim()?.takeIf { it.isNotBlank() }
            val genres = when (val g = obj["genre"] ?: obj["genres"]) {
                is JsonArray -> g.mapNotNull {
                    (it as? JsonPrimitive)?.contentOrNull?.let(::decodeHtmlEntities)?.trim()?.takeIf(String::isNotBlank)
                }
                is JsonPrimitive -> g.contentOrNull.orEmpty().split(',')
                    .map { decodeHtmlEntities(it).trim() }
                    .filter { it.isNotBlank() }
                else -> emptyList()
            }
            AnymeXMediaItem(
                name = name,
                link = rawLink,
                imageUrl = rawImg?.let { resolveUrl(baseUrl, it) },
                genres = genres
            )
        }
    }

    private fun parseSoraSearch(dataAny: Any?, baseUrl: String): List<AnymeXMediaItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull() ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["results"] as? JsonArray) ?: (parsed["list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = (obj.str("title") ?: obj.str("name"))
                ?.let(::decodeHtmlEntities)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            if (title.equals("Error", ignoreCase = true) ||
                title.equals("No results", ignoreCase = true) ||
                title.equals("No results found", ignoreCase = true)
            ) {
                return@mapNotNull null
            }
            // Preserve raw href verbatim so Sora modules like AirFlix ("/movie/123") and Anikoto
            // ("anime/slug?showId=123") receive the exact identifier expected by extractDetails/extractEpisodes.
            val href = (obj.str("href") ?: obj.str("url") ?: obj.str("link"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val img = (obj.str("image") ?: obj.str("poster") ?: obj.str("imageUrl"))
                ?.trim()?.takeIf { it.isNotBlank() }
                ?.let { resolveUrl(baseUrl, it) }
            AnymeXMediaItem(name = title, link = href, imageUrl = img)
        }
    }

    private fun parseDetail(dataAny: Any?, fallbackUrl: String, baseUrl: String): AnymeXDetailResult {
        if (dataAny == null || dataAny == JSONObject.NULL) return AnymeXDetailResult(name = "")
        val obj = runCatching { json.parseToJsonElement(dataAny.toString()) as? JsonObject }.getOrNull()
            ?: return AnymeXDetailResult(name = "")
        val chaptersArr = (obj["chapters"] as? JsonArray)
            ?: (obj["episodes"] as? JsonArray)
            ?: (obj["list"] as? JsonArray)
            ?: JsonArray(emptyList())
        val chapters = chaptersArr.mapNotNull { chEl ->
            val cObj = chEl as? JsonObject ?: return@mapNotNull null
            // Preserve chapter/episode URL verbatim: extensions pass raw UUIDs (MangaDex), chapter IDs
            // (Weeb Central), relative paths (Mangapill, Mangafire, JMComic), pipe tokens (AniKoto),
            // or JSON strings (SubsPlease) directly into getPageList/getVideoList/getHtmlContent.
            val cUrl = (cObj.str("url") ?: cObj.str("link") ?: cObj.str("href"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            AnymeXChapterItem(
                name = decodeHtmlEntities(cObj.str("name") ?: cObj.str("title") ?: "Chapter").trim(),
                url = cUrl,
                dateUpload = cObj.str("dateUpload") ?: (cObj["dateUpload"] as? JsonPrimitive)?.contentOrNull,
                scanlator = cObj.str("scanlator")?.let(::decodeHtmlEntities)?.trim()?.takeIf { it.isNotBlank() }
            )
        }
        val genreList = when (val g = obj["genre"] ?: obj["genres"]) {
            is JsonArray -> g.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull?.let(::decodeHtmlEntities)?.trim()?.takeIf(String::isNotBlank)
            }
            is JsonPrimitive -> g.contentOrNull.orEmpty().split(',')
                .map { decodeHtmlEntities(it).trim() }
                .filter { it.isNotBlank() }
            else -> emptyList()
        }
        val rawImg = (obj.str("imageUrl") ?: obj.str("cover") ?: obj.str("poster"))?.trim()?.takeIf { it.isNotBlank() }
        val decodedName = (obj.str("name") ?: obj.str("title"))?.let(::decodeHtmlEntities)?.trim().orEmpty()
        return AnymeXDetailResult(
            name = decodedName,
            imageUrl = rawImg?.let { resolveUrl(baseUrl, it) },
            description = (obj.str("description") ?: obj.str("synopsis"))?.let(::decodeHtmlEntities)?.trim(),
            author = obj.str("author")?.let(::decodeHtmlEntities)?.trim(),
            artist = obj.str("artist")?.let(::decodeHtmlEntities)?.trim(),
            status = (obj["status"] as? JsonPrimitive)?.intOrNull ?: 0,
            genre = genreList,
            chapters = chapters
        )
    }

    private fun parseSoraDetail(
        fallbackUrl: String,
        detailAny: Any?,
        epsAny: Any?,
        baseUrl: String
    ): AnymeXDetailResult {
        val detailsEl = detailAny?.takeIf { it != JSONObject.NULL }?.let {
            runCatching { json.parseToJsonElement(it.toString()) }.getOrNull()
        }
        val dObj = when (detailsEl) {
            is JsonArray -> detailsEl.firstOrNull() as? JsonObject
            is JsonObject -> detailsEl
            else -> null
        }
        val epsEl = epsAny?.takeIf { it != JSONObject.NULL }?.let {
            runCatching { json.parseToJsonElement(it.toString()) }.getOrNull()
        }
        val epsArr = when (epsEl) {
            is JsonArray -> epsEl
            is JsonObject -> (epsEl["episodes"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        val chapters = epsArr.mapIndexedNotNull { index, epEl ->
            val eo = epEl as? JsonObject ?: return@mapIndexedNotNull null
            // Preserve episode href verbatim (e.g. AirFlix "/movie/123" or "/tv/123/1/1", Anikoto "anime/...?ids=...").
            val epHref = (eo.str("href") ?: eo.str("url") ?: eo.str("link"))?.trim()?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            val num = (eo["number"] as? JsonPrimitive)?.contentOrNull ?: (index + 1).toString()
            val title = eo.str("title")?.let(::decodeHtmlEntities)?.trim()?.takeIf { it.isNotBlank() }
                ?: "Episode $num"
            AnymeXChapterItem(name = title, url = epHref)
        }
        val rawImg = dObj?.let { it.str("image") ?: it.str("poster") ?: it.str("imageUrl") }
        val decodedTitle = dObj?.let { it.str("title") ?: it.str("name") }?.let(::decodeHtmlEntities)?.trim().orEmpty()
        return AnymeXDetailResult(
            name = decodedTitle,
            imageUrl = rawImg?.let { resolveUrl(baseUrl, it) },
            description = (dObj?.str("description") ?: dObj?.str("synopsis"))?.let(::decodeHtmlEntities)?.trim(),
            chapters = chapters
        )
    }

    private fun decodeHtmlEntities(raw: String): String {
        if ('&' !in raw) return raw
        var out = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&hellip;", "…")
        if ("&#" in out) {
            out = NUMERIC_DEC_ENTITY_REGEX.replace(out) { m ->
                val cp = m.groupValues[1].toIntOrNull()
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
            }
            out = NUMERIC_HEX_ENTITY_REGEX.replace(out) { m ->
                val cp = m.groupValues[1].toIntOrNull(16)
                if (cp != null && Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else m.value
            }
        }
        return out
    }

    private fun parseVideoList(dataAny: Any?, baseUrl: String): List<AnymeXVideoItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val parsed = runCatching { json.parseToJsonElement(dataAny.toString()) }.getOrNull() ?: return emptyList()
        val arr = when (parsed) {
            is JsonArray -> parsed
            is JsonObject -> (parsed["videos"] as? JsonArray) ?: (parsed["list"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = (o.str("url") ?: o.str("file") ?: o.str("src") ?: o.str("streamUrl"))?.trim()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val headers = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { k to it }
            }?.toMap().orEmpty().ifEmpty {
                if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
            }
            val subs = (o["subtitles"] as? JsonArray).orEmpty().mapNotNull { s ->
                val so = s as? JsonObject ?: return@mapNotNull null
                val f = so.str("file") ?: so.str("url") ?: return@mapNotNull null
                AnymeXSubtitleItem(file = f, label = so.str("label") ?: so.str("lang") ?: "Subtitle")
            }
            AnymeXVideoItem(
                url = url,
                originalUrl = o.str("originalUrl") ?: url,
                quality = o.str("quality") ?: o.str("label") ?: "Auto",
                headers = headers,
                subtitles = subs
            )
        }
    }

    private fun parseSoraStreams(dataAny: Any?, baseUrl: String): List<AnymeXVideoItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val raw = dataAny.toString().trim()
        val defaultHeaders = if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
        if (raw.startsWith("http://") || raw.startsWith("https://")) {
            return listOf(AnymeXVideoItem(url = raw, quality = "Auto", headers = defaultHeaders))
        }
        val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        fun extractHeaders(o: JsonObject): Map<String, String> =
            (o["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { k to it }
            }?.toMap().orEmpty().ifEmpty { defaultHeaders }

        fun extractSubs(el: Any?): List<AnymeXSubtitleItem> = when (el) {
            is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }
                ?.let { listOf(AnymeXSubtitleItem(it, "Subtitle")) }.orEmpty()
            is JsonArray -> el.mapNotNull { s ->
                when (s) {
                    is JsonPrimitive -> s.contentOrNull?.takeIf { it.startsWith("http") }?.let { AnymeXSubtitleItem(it, "Subtitle") }
                    is JsonObject -> (s.str("url") ?: s.str("file"))?.let {
                        AnymeXSubtitleItem(it, s.str("label") ?: s.str("lang") ?: "Subtitle")
                    }
                    else -> null
                }
            }
            else -> emptyList()
        }

        return when (parsed) {
            is JsonPrimitive -> parsed.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                listOf(AnymeXVideoItem(url = it, quality = "Auto", headers = defaultHeaders))
            }.orEmpty()
            is JsonObject -> {
                val streamsArr = (parsed["streams"] as? JsonArray) ?: (parsed["sources"] as? JsonArray)
                val topSubs = extractSubs(parsed["subtitles"] ?: parsed["subtitle"])
                val topHeaders = extractHeaders(parsed)
                if (streamsArr != null) {
                    streamsArr.mapNotNull { s ->
                        when (s) {
                            is JsonPrimitive -> s.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                                AnymeXVideoItem(url = it, quality = "Auto", headers = topHeaders, subtitles = topSubs)
                            }
                            is JsonObject -> {
                                val u = s.str("streamUrl") ?: s.str("url") ?: s.str("file") ?: return@mapNotNull null
                                AnymeXVideoItem(
                                    url = u,
                                    quality = s.str("title") ?: s.str("quality") ?: s.str("label") ?: "Auto",
                                    headers = extractHeaders(s).ifEmpty { topHeaders },
                                    subtitles = (extractSubs(s["subtitles"]) + topSubs).distinctBy { it.file }
                                )
                            }
                            else -> null
                        }
                    }
                } else {
                    val u = parsed.str("stream") ?: parsed.str("streamUrl") ?: parsed.str("url") ?: parsed.str("file")
                    if (!u.isNullOrBlank()) {
                        listOf(AnymeXVideoItem(url = u, quality = parsed.str("quality") ?: "Auto", headers = topHeaders, subtitles = topSubs))
                    } else emptyList()
                }
            }
            is JsonArray -> parsed.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                        AnymeXVideoItem(url = it, quality = "Auto", headers = defaultHeaders)
                    }
                    is JsonObject -> (el.str("streamUrl") ?: el.str("url") ?: el.str("file"))?.let {
                        AnymeXVideoItem(
                            url = it,
                            quality = el.str("title") ?: el.str("quality") ?: el.str("label") ?: "Auto",
                            headers = extractHeaders(el),
                            subtitles = extractSubs(el["subtitles"])
                        )
                    }
                    else -> null
                }
            }
        }
    }

    private fun parsePageList(dataAny: Any?, baseUrl: String): List<AnymeXPageItem> {
        if (dataAny == null || dataAny == JSONObject.NULL) return emptyList()
        val arr = runCatching {
            val el = json.parseToJsonElement(dataAny.toString())
            when (el) {
                is JsonArray -> el
                is JsonObject -> (el["list"] as? JsonArray) ?: (el["pages"] as? JsonArray) ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
        }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                    AnymeXPageItem(
                        url = resolveUrl(baseUrl, it),
                        headers = if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
                    )
                }
                is JsonObject -> {
                    val u = (el.str("url") ?: el.str("imageUrl") ?: el.str("src"))?.trim()?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val headers = (el["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { k to it }
                    }?.toMap().orEmpty().ifEmpty {
                        if (baseUrl.isNotBlank()) mapOf("Referer" to baseUrl) else emptyMap()
                    }
                    AnymeXPageItem(url = resolveUrl(baseUrl, u), headers = headers)
                }
                else -> null
            }
        }
    }

    private fun resolveUrl(baseUrl: String, target: String): String {
        val clean = target.trim()
        if (clean.isBlank()) return ""
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        if (clean.startsWith("//")) return "https:$clean"
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) return clean
        return "$cleanBase/${clean.trimStart('/')}"
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val NUMERIC_DEC_ENTITY_REGEX = Regex("&#(\\d+);")
        val NUMERIC_HEX_ENTITY_REGEX = Regex("&#[xX]([0-9a-fA-F]+);")
    }
}
