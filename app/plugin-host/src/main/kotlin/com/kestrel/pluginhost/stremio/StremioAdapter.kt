// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.stremio

import com.kestrel.domain.model.ActorCredit
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.StreamFormat
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.model.SubtitleTrack
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.PluginSandbox
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Locale

/**
 * Adapts any Stremio HTTP addon manifest.json into Kizaku's [SourceProvider], supporting
 * catalog + genre browsing, metadata enrichment, trailers, streams, dedicated subtitle addons
 * (`/subtitles/{type}/{id}.json`), and anime/TV skip-segment addons.
 */
class StremioAdapter(
    private val plugin: PluginMetadata,
    private val manifest: StremioAddonManifest,
    private val client: StremioClient,
    private val sandbox: PluginSandbox,
    private val settingsStore: ProviderSettingsStore? = null
) : SourceProvider {

    private val baseUrl: String = client.baseUrlOf(plugin.downloadUrl)

    override val pluginId: String = plugin.id
    override val providerId: String = "${plugin.id}:${manifest.id.ifBlank { plugin.internalName }}"
    override val name: String = manifest.name.ifBlank { plugin.displayName }
    override val language: String = plugin.language
    override val repoType: RepoType = RepoType.STREMIO
    override val supportedTypes: Set<MediaType> = manifest.types.map { mapStremioType(it) }
        .toSet().ifEmpty { setOf(MediaType.MOVIE, MediaType.TV_SERIES) }
    override val hasCatalog: Boolean = supportsCatalog()

    private fun customHeaders(): Map<String, String> =
        settingsStore?.getHeaders(pluginId).orEmpty()

    fun declaresResource(resourceName: String): Boolean {
        return manifest.resources.any { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull.equals(resourceName, ignoreCase = true)
                is JsonObject -> (el["name"] as? JsonPrimitive)?.contentOrNull.equals(resourceName, ignoreCase = true)
                else -> false
            }
        }
    }

    fun supportsCatalog(): Boolean {
        val browsableCatalogs = manifest.catalogs.any { !it.isSearchOnly() }
        if (!browsableCatalogs) return false
        return manifest.resources.isEmpty() || declaresResource("catalog")
    }

    fun supportsMeta(): Boolean {
        return if (manifest.resources.isEmpty()) true else declaresResource("meta")
    }

    fun supportsStream(): Boolean {
        return if (manifest.resources.isEmpty()) true else declaresResource("stream")
    }

    fun supportsSubtitles(): Boolean = declaresResource("subtitles")

    fun supportsSkip(): Boolean {
        if (SKIP_RESOURCE_NAMES.any { declaresResource(it) }) return true
        val combined = "${manifest.id} ${manifest.name} ${manifest.description} $baseUrl".lowercase(Locale.US)
        return combined.contains("aniskip") ||
            combined.contains("introdb") ||
            combined.contains("skip-intro") ||
            combined.contains("skipintro") ||
            combined.contains("intro-skip") ||
            combined.contains("anime-skip") ||
            combined.contains("animeskip")
    }

    fun supportsTrailers(): Boolean {
        if (supportsMeta()) return true
        val combined = "${manifest.id} ${manifest.name} ${manifest.description}".lowercase(Locale.US)
        return supportsStream() && (combined.contains("trailer") || combined.contains("youtube"))
    }

    fun supportsType(type: String): Boolean {
        if (manifest.types.isEmpty()) return true
        val want = type.lowercase(Locale.US)
        val declared = manifest.types.map { it.lowercase(Locale.US) }
        if (want in declared) return true
        if (want == "anime" && "series" in declared) return true
        if (want == "series" && "anime" in declared) return true
        return false
    }

    fun supportedIdPrefixes(resourceName: String): List<String> {
        val resourceObj = manifest.resources
            .filterIsInstance<JsonObject>()
            .firstOrNull { (it["name"] as? JsonPrimitive)?.contentOrNull.equals(resourceName, ignoreCase = true) }
        val resourcePrefixes = (resourceObj?.get("idPrefixes") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        if (resourcePrefixes.isNotEmpty()) return resourcePrefixes
        return manifest.idPrefixes.map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun acceptsId(id: String, resourceName: String): Boolean {
        val prefixes = supportedIdPrefixes(resourceName)
        if (prefixes.isEmpty()) return true
        return prefixes.any { id.startsWith(it, ignoreCase = true) }
    }

    override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> =
        sandbox.execute(pluginId) {
            if (!supportsCatalog()) return@execute emptyList()
            val headers = customHeaders()
            val skipOffset = ((page - 1).coerceAtLeast(0)) * PAGE_SIZE
            val browsable = manifest.catalogs.filter { !it.isSearchOnly() }.take(24)

            data class CatalogRequest(
                val catalog: StremioCatalogDescriptor,
                val genre: String? = null
            )

            val requests = mutableListOf<CatalogRequest>()
            for (catalog in browsable) {
                if (page > 1 && !catalog.supportsSkip()) continue
                val genres = catalog.declaredGenres()
                if (catalog.requiresGenre()) {
                    genres.take(MAX_GENRE_ROWS_PER_CATALOG).forEach { g ->
                        requests += CatalogRequest(catalog, genre = g)
                    }
                } else {
                    requests += CatalogRequest(catalog, genre = null)
                    if (page == 1 && browsable.size <= 8 && genres.isNotEmpty()) {
                        genres.take(MAX_GENRE_ROWS_PER_CATALOG).forEach { g ->
                            requests += CatalogRequest(catalog, genre = g)
                        }
                    }
                }
            }

            if (requests.isEmpty()) return@execute emptyList()

            coroutineScope {
                requests.take(28).map { req ->
                    async {
                        val res = runCatching {
                            client.fetchCatalog(
                                baseUrl = baseUrl,
                                type = req.catalog.type,
                                catalogId = req.catalog.id,
                                genre = req.genre,
                                skip = if (skipOffset > 0) skipOffset else null,
                                customHeaders = headers
                            )
                        }.getOrNull()
                        val items = res?.metas.orEmpty().map { meta ->
                            mapMetaPreview(meta, forcedGenre = req.genre)
                        }
                        val baseTitle = req.catalog.name.ifBlank { "${req.catalog.type} • ${req.catalog.id}" }
                        val rowTitle = if (!req.genre.isNullOrBlank()) {
                            "$baseTitle • ${req.genre}"
                        } else {
                            baseTitle
                        }
                        CatalogRow(
                            id = stableId("$providerId:${req.catalog.type}:${req.catalog.id}:${req.genre.orEmpty()}"),
                            providerId = providerId,
                            providerName = name,
                            title = rowTitle,
                            items = items,
                            hasNextPage = req.catalog.supportsSkip() && items.size >= 20
                        )
                    }
                }.awaitAll().filter { it.items.isNotEmpty() }
            }
        }

    override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> =
        sandbox.execute(pluginId) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return@execute emptyList()
            val skipOffset = ((page - 1).coerceAtLeast(0)) * PAGE_SIZE
            val headers = customHeaders()
            val searchable = manifest.catalogs
                .filter { it.supportsSearch() }
                .filter { page == 1 || it.supportsSkip() }
                .take(8)
            if (searchable.isEmpty()) return@execute emptyList()

            coroutineScope {
                searchable.map { catalog ->
                    async {
                        runCatching {
                            client.fetchCatalog(
                                baseUrl = baseUrl,
                                type = catalog.type,
                                catalogId = catalog.id,
                                searchQuery = trimmed,
                                skip = if (skipOffset > 0) skipOffset else null,
                                customHeaders = headers
                            )
                        }.getOrNull()?.metas.orEmpty().map { mapMetaPreview(it) }
                    }
                }.awaitAll().flatten().distinctBy { it.url }
            }
        }

    override suspend fun load(url: String): Result<MediaDetails> =
        sandbox.execute(pluginId) {
            val (type, id) = parseMetaToken(url)
            val headers = customHeaders()
            val addonMeta = if (supportsMeta() && acceptsId(id, "meta")) {
                runCatching { client.fetchMeta(baseUrl, type, id, headers).meta }.getOrNull()
            } else {
                null
            }
            val meta = addonMeta ?: if (id.startsWith("tt", ignoreCase = true)) {
                runCatching {
                    client.fetchMeta(CINEMETA_BASE_URL, type, id).meta
                }.getOrNull()
            } else {
                null
            } ?: error("$name returned no meta for $id")

            mapMetaDetail(meta, url)
        }

    override suspend fun getLinks(data: String): Result<ResolvedLinks> =
        getLinks(data = data, timeoutMs = 25_000L)

    override suspend fun getLinks(data: String, timeoutMs: Long): Result<ResolvedLinks> =
        sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(5_000L)) {
            val (type, id) = parseMetaToken(data)
            val headers = customHeaders()
            val streams = mutableListOf<StreamSource>()
            val subtitles = mutableListOf<SubtitleTrack>()

            coroutineScope {
                val streamsDeferred = if (supportsStream() && acceptsId(id, "stream")) {
                    async {
                        runCatching { client.fetchStreams(baseUrl, type, id, headers) }.getOrNull()
                    }
                } else {
                    null
                }
                val subtitlesDeferred = if (supportsSubtitles() && acceptsId(id, "subtitles")) {
                    async {
                        runCatching { client.fetchSubtitles(baseUrl, type, id, customHeaders = headers) }.getOrNull()
                    }
                } else {
                    null
                }

                val streamResponse = streamsDeferred?.await()
                val subtitleResponse = subtitlesDeferred?.await()

                streamResponse?.streams.orEmpty().forEachIndexed { idx, dto ->
                    val directUrl = dto.url?.trim()
                    if (!directUrl.isNullOrBlank()) {
                        val reqHeaders = dto.behaviorHints?.proxyHeaders?.request.orEmpty()
                        val rawLabel = listOfNotNull(dto.name?.trim(), dto.title?.trim())
                            .filter { it.isNotBlank() }
                            .distinct()
                            .joinToString(" • ")
                            .ifBlank { "Stream ${idx + 1}" }
                        val qualityScore = Regex("(\\d{3,4})p")
                            .find(rawLabel + " " + dto.description.orEmpty())
                            ?.groupValues?.get(1)?.toIntOrNull()
                            ?: when {
                                Regex("\\b(4k|2160|uhd)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rawLabel) -> 2160
                                Regex("\\b(1080|fhd)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rawLabel) -> 1080
                                Regex("\\b(720|hd)\\b", RegexOption.IGNORE_CASE).containsMatchIn(rawLabel) -> 720
                                else -> 0
                            }
                        val format = when {
                            ".m3u8" in directUrl.lowercase(Locale.US) -> StreamFormat.HLS
                            ".mpd" in directUrl.lowercase(Locale.US) -> StreamFormat.DASH
                            ".mp4" in directUrl.lowercase(Locale.US) -> StreamFormat.MP4
                            else -> StreamFormat.OTHER
                        }
                        streams.add(
                            StreamSource(
                                id = stableId("$providerId:$directUrl:$idx"),
                                providerId = providerId,
                                providerName = name,
                                extractorName = rawLabel,
                                url = directUrl,
                                qualityLabel = if (qualityScore > 0) "${qualityScore}p" else "Auto",
                                qualityScore = qualityScore,
                                format = format,
                                headers = reqHeaders,
                                referer = reqHeaders["Referer"] ?: reqHeaders["referer"]
                            )
                        )
                    }

                    dto.subtitles.forEach { sub ->
                        mapSubtitle(sub)?.let { subtitles.add(it) }
                    }
                }

                subtitleResponse?.subtitles.orEmpty().forEach { sub ->
                    mapSubtitle(sub)?.let { subtitles.add(it) }
                }
            }

            ResolvedLinks(
                streams = streams.sortedByDescending { it.qualityScore },
                subtitles = subtitles.distinctBy { it.url }
            )
        }

    /**
     * Queries a subtitle-capable Stremio addon directly via `/subtitles/{type}/{id}.json`.
     */
    suspend fun fetchSubtitlesForId(
        type: String,
        id: String,
        timeoutMs: Long = 10_000L
    ): List<SubtitleTrack> {
        if (!supportsSubtitles() || !acceptsId(id, "subtitles")) return emptyList()
        return sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(3_000L)) {
            val resp = client.fetchSubtitles(baseUrl, type, id, customHeaders = customHeaders())
            resp.subtitles.mapNotNull { mapSubtitle(it) }.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    /**
     * Queries a metadata-capable Stremio addon directly via `/meta/{type}/{id}.json`.
     */
    suspend fun fetchMetaForId(
        type: String,
        id: String,
        timeoutMs: Long = 10_000L
    ): MediaDetails? {
        if (!supportsMeta() || !acceptsId(id, "meta")) return null
        return sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(3_000L)) {
            val meta = client.fetchMeta(baseUrl, type, id, customHeaders()).meta ?: return@execute null
            mapMetaDetail(meta, "$type::$id")
        }.getOrNull()
    }

    /**
     * Queries trailers from either a Stremio meta addon (`meta.trailers` / `meta.trailerStreams`)
     * or a Stremio trailer-stream addon (`stream.ytId` / trailer URLs).
     */
    suspend fun fetchTrailersForId(
        type: String,
        id: String,
        timeoutMs: Long = 8_000L
    ): List<TrailerInfo> {
        if (!supportsTrailers()) return emptyList()
        return sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(3_000L)) {
            val headers = customHeaders()
            val out = mutableListOf<TrailerInfo>()

            if (supportsMeta() && acceptsId(id, "meta")) {
                runCatching { client.fetchMeta(baseUrl, type, id, headers).meta }
                    .getOrNull()
                    ?.let { out += extractTrailers(it) }
            }

            val looksLikeTrailerAddon = "${manifest.id} ${manifest.name} ${manifest.description}"
                .lowercase(Locale.US)
                .let { it.contains("trailer") || it.contains("youtube") }
            if (out.isEmpty() && looksLikeTrailerAddon && supportsStream() && acceptsId(id, "stream")) {
                runCatching { client.fetchStreams(baseUrl, type, id, headers).streams }
                    .getOrNull()
                    .orEmpty()
                    .forEach { dto ->
                        val yt = dto.ytId?.trim().orEmpty()
                        val direct = dto.url?.trim().orEmpty()
                        val label = dto.title?.takeIf { it.isNotBlank() }
                            ?: dto.name?.takeIf { it.isNotBlank() }
                            ?: "Trailer"
                        when {
                            yt.isNotEmpty() -> out += TrailerInfo(
                                url = "https://www.youtube.com/watch?v=$yt",
                                title = label,
                                thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                            )
                            direct.startsWith("http", ignoreCase = true) -> out += TrailerInfo(
                                url = direct,
                                title = label
                            )
                        }
                    }
            }

            out.distinctBy { it.url }
        }.getOrDefault(emptyList())
    }

    /**
     * Queries a Stremio skip/intro/recap addon (AniSkip / IntroDB / community skip addons) for
     * real opening, ending, recap, and credits intervals.
     */
    suspend fun fetchSkipSegmentsForId(
        type: String,
        id: String,
        timeoutMs: Long = 6_000L
    ): List<StremioSkipSegment> {
        if (!supportsSkip()) return emptyList()
        return sandbox.execute(pluginId, timeoutMs = timeoutMs.coerceAtLeast(3_000L)) {
            val headers = customHeaders()
            val encType = client.encodeSegment(type)
            val encId = client.encodeSegment(id)
            val declaredSkipResources = SKIP_RESOURCE_NAMES.filter { declaresResource(it) }
            val endpoints = buildList {
                declaredSkipResources.forEach { resName ->
                    add("/$resName/$encType/$encId.json")
                }
                if (isEmpty()) {
                    add("/skip/$encType/$encId.json")
                    add("/skip-times/$encType/$encId.json")
                    add("/segments/$encType/$encId.json")
                    add("/intro/$encType/$encId.json")
                }
            }.distinct()

            for (endpoint in endpoints) {
                val raw = runCatching { client.fetchRawEndpoint(baseUrl, endpoint, headers) }.getOrNull()
                if (!raw.isNullOrBlank()) {
                    val parsed = parseSkipSegmentsJson(raw)
                    if (parsed.isNotEmpty()) return@execute parsed
                }
            }
            emptyList()
        }.getOrDefault(emptyList())
    }

    private fun mapMetaDetail(meta: StremioMetaDetail, url: String): MediaDetails {
        val episodes = meta.videos.mapIndexed { idx, v ->
            Episode(
                id = stableId("$providerId:${v.id}"),
                name = v.title ?: v.name ?: "Episode ${v.episode ?: (idx + 1)}",
                season = v.season,
                episodeNumber = v.episode ?: (idx + 1),
                dataUrl = "${meta.type}::${v.id}",
                posterUrl = v.thumbnail,
                description = v.overview
            )
        }

        return MediaDetails(
            id = stableId("$providerId:${meta.id}"),
            providerId = providerId,
            providerName = name,
            title = meta.name,
            url = url,
            type = mapStremioType(meta.type),
            plot = meta.description,
            posterUrl = meta.poster,
            backdropUrl = meta.background ?: meta.poster,
            logoUrl = meta.logo,
            year = meta.releaseInfo?.take(4)?.toIntOrNull(),
            durationMinutes = meta.runtime?.filter(Char::isDigit)?.toIntOrNull(),
            rating = meta.imdbRating?.toDoubleOrNull(),
            director = parseDirector(meta.director),
            tags = meta.genres,
            actors = meta.cast.map { ActorCredit(name = it) },
            trailers = extractTrailers(meta),
            episodes = episodes,
            playDataUrl = if (episodes.isEmpty()) "${meta.type}::${meta.id}" else episodes.first().dataUrl
        )
    }

    private fun extractTrailers(meta: StremioMetaDetail): List<TrailerInfo> {
        val out = mutableListOf<TrailerInfo>()
        meta.trailers.forEach { tr ->
            val src = tr.source.trim()
            if (src.isEmpty()) return@forEach
            val isUrl = src.startsWith("http://", ignoreCase = true) || src.startsWith("https://", ignoreCase = true)
            val url = if (isUrl) src else "https://www.youtube.com/watch?v=$src"
            val thumb = if (!isUrl) "https://img.youtube.com/vi/$src/hqdefault.jpg" else null
            out += TrailerInfo(
                url = url,
                title = tr.type.ifBlank { "Trailer" },
                thumbnailUrl = thumb
            )
        }
        meta.trailerStreams.forEach { ts ->
            val yt = ts.ytId?.trim().orEmpty()
            val direct = ts.url?.trim().orEmpty()
            val title = ts.title?.takeIf { it.isNotBlank() }
                ?: ts.name?.takeIf { it.isNotBlank() }
                ?: "Trailer"
            when {
                yt.isNotEmpty() -> out += TrailerInfo(
                    url = "https://www.youtube.com/watch?v=$yt",
                    title = title,
                    thumbnailUrl = "https://img.youtube.com/vi/$yt/hqdefault.jpg"
                )
                direct.startsWith("http", ignoreCase = true) -> out += TrailerInfo(
                    url = direct,
                    title = title
                )
            }
        }
        return out.distinctBy { it.url }
    }

    private fun parseDirector(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        is JsonArray -> element
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
            .takeIf { it.isNotEmpty() }
        else -> null
    }

    private fun mapSubtitle(sub: StremioSubtitleDto): SubtitleTrack? {
        val url = sub.url.trim()
        if (url.isBlank()) return null
        val lang = sub.lang.trim().ifBlank { "und" }
        val niceLabel = sub.label?.trim()?.takeIf { it.isNotEmpty() } ?: formatSubtitleLabel(lang)
        val lower = url.lowercase(Locale.US)
        val mime = when {
            ".vtt" in lower -> "text/vtt"
            ".srt" in lower -> "application/x-subrip"
            ".ass" in lower || ".ssa" in lower -> "text/x-ssa"
            else -> null
        }
        return SubtitleTrack(
            url = url,
            language = lang,
            label = "$niceLabel • $name",
            mimeType = mime
        )
    }

    private fun formatSubtitleLabel(rawLang: String): String {
        val normalized = rawLang.trim().lowercase(Locale.US)
        return when (normalized) {
            "en", "eng" -> "English"
            "bn", "ben" -> "Bengali"
            "hi", "hin" -> "Hindi"
            "ja", "jpn" -> "Japanese"
            "ko", "kor" -> "Korean"
            "es", "spa" -> "Spanish"
            "fr", "fre", "fra" -> "French"
            "de", "ger", "deu" -> "German"
            "it", "ita" -> "Italian"
            "pt", "por" -> "Portuguese"
            "ru", "rus" -> "Russian"
            "ar", "ara" -> "Arabic"
            "zh", "chi", "zho" -> "Chinese"
            "id", "ind" -> "Indonesian"
            "tr", "tur" -> "Turkish"
            "vi", "vie" -> "Vietnamese"
            "th", "tha" -> "Thai"
            else -> rawLang.replaceFirstChar { it.uppercase(Locale.US) }
        }
    }

    private fun parseSkipSegmentsJson(raw: String): List<StremioSkipSegment> {
        val trimmed = raw.trim()
        val out = mutableListOf<StremioSkipSegment>()

        fun addSegment(typeRaw: String, startMs: Long, endMs: Long, label: String? = null) {
            if (startMs < 0L || endMs <= startMs + 2_000L) return
            val normType = when (typeRaw.lowercase(Locale.US)) {
                "op", "mixed-op", "opening", "intro" -> "intro"
                "ed", "mixed-ed", "ending", "outro" -> "outro"
                "recap", "previously" -> "recap"
                "credits", "preview", "post-credits" -> "credits"
                else -> return
            }
            out += StremioSkipSegment(
                type = normType,
                startMs = startMs,
                endMs = endMs,
                label = label?.trim()?.takeIf { it.isNotEmpty() }
            )
        }

        fun parseItem(obj: JSONObject) {
            val typeStr = obj.optString("skipType")
                .ifBlank { obj.optString("type") }
                .ifBlank { obj.optString("category") }
                .ifBlank { obj.optString("name") }
            val interval = obj.optJSONObject("interval") ?: obj
            val startMs = when {
                interval.has("start_ms") -> interval.optLong("start_ms", -1L)
                interval.has("startMs") -> interval.optLong("startMs", -1L)
                interval.has("startTime") -> (interval.optDouble("startTime", -1.0) * 1000.0).toLong()
                interval.has("start_sec") -> (interval.optDouble("start_sec", -1.0) * 1000.0).toLong()
                interval.has("start") -> {
                    val v = interval.optDouble("start", -1.0)
                    if (v > 10_000.0) v.toLong() else (v * 1000.0).toLong()
                }
                else -> -1L
            }
            val endMs = when {
                interval.has("end_ms") -> interval.optLong("end_ms", -1L)
                interval.has("endMs") -> interval.optLong("endMs", -1L)
                interval.has("endTime") -> (interval.optDouble("endTime", -1.0) * 1000.0).toLong()
                interval.has("end_sec") -> (interval.optDouble("end_sec", -1.0) * 1000.0).toLong()
                interval.has("end") -> {
                    val v = interval.optDouble("end", -1.0)
                    if (v > 10_000.0) v.toLong() else (v * 1000.0).toLong()
                }
                else -> -1L
            }
            addSegment(typeStr, startMs, endMs, obj.optString("label"))
        }

        if (trimmed.startsWith("[")) {
            val arr = runCatching { JSONArray(trimmed) }.getOrNull() ?: return emptyList()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { parseItem(it) }
            }
            return out
        }

        val root = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
        val arrayKeys = listOf("segments", "skipTimes", "results", "timestamps", "skips", "data")
        for (key in arrayKeys) {
            val arr = root.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { parseItem(it) }
            }
        }
        val keyedTypes = listOf("recap", "intro", "opening", "op", "outro", "ending", "ed", "credits")
        for (key in keyedTypes) {
            val segObj = root.optJSONObject(key) ?: continue
            val clone = JSONObject(segObj.toString())
            if (!clone.has("type") && !clone.has("skipType")) {
                clone.put("type", key)
            }
            parseItem(clone)
        }
        return out
    }

    private fun mapMetaPreview(meta: StremioMetaPreview, forcedGenre: String? = null): MediaSummary {
        val mergedGenres = buildList {
            meta.genres.forEach { g ->
                if (g.isNotBlank()) add(g.trim())
            }
            if (!forcedGenre.isNullOrBlank() && none { it.equals(forcedGenre, ignoreCase = true) }) {
                add(forcedGenre.trim())
            }
        }.take(4)

        return MediaSummary(
            id = stableId("$providerId:${meta.id}"),
            providerId = providerId,
            providerName = name,
            title = meta.name,
            url = "${meta.type}::${meta.id}",
            type = mapStremioType(meta.type),
            posterUrl = meta.poster,
            year = meta.releaseInfo?.take(4)?.toIntOrNull(),
            rating = meta.imdbRating?.toDoubleOrNull(),
            genres = mergedGenres,
            backdropUrl = meta.background
        )
    }

    private fun parseMetaToken(token: String): Pair<String, String> {
        val parts = token.split("::", limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else "movie" to token
    }

    private fun mapStremioType(type: String): MediaType = when (type.lowercase(Locale.US)) {
        "movie" -> MediaType.MOVIE
        "series" -> MediaType.TV_SERIES
        "anime" -> MediaType.ANIME
        "tv", "channel" -> MediaType.LIVE
        else -> MediaType.OTHER
    }

    private fun stableId(seed: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val CINEMETA_BASE_URL = "https://v3-cinemeta.strem.io"
        private const val PAGE_SIZE = 50
        private const val MAX_GENRE_ROWS_PER_CATALOG = 4
        private val SKIP_RESOURCE_NAMES = listOf("skip", "skip-times", "segments", "aniskip", "intro")
    }
}
