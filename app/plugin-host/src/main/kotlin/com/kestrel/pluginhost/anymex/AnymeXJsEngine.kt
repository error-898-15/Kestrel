// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.NativeArray
import org.mozilla.javascript.NativeObject
import org.mozilla.javascript.ScriptableObject
import java.net.URLEncoder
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
    val itemType: Int = 1, // 0 = Manga, 1 = Anime, 2 = Novel
    val format: String = "MANGAYOMI", // "MANGAYOMI" or "SORA"
    val sourceCodeUrl: String,
    val isNsfw: Boolean = false
)

@Serializable
data class AnymeXMediaItem(
    val name: String,
    val link: String,
    val imageUrl: String? = null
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

/**
 * Unified AnymeX Extension Runtime Bridge for Kestrel (:plugin-host).
 * Executes both Mangayomi-style JS extensions (`MProvider` / `Document` / `Client`)
 * and Sora-style JS modules (`searchResults`, `extractDetails`, `extractEpisodes`, `extractStreamUrl`)
 * inside a sandboxed Rhino ES6 engine backed by Kestrel's OkHttpClient & Jsoup.
 */
@Singleton
class AnymeXJsEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun getPopular(descriptor: AnymeXSourceDescriptor, scriptCode: String, page: Int): List<AnymeXMediaItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                return@withContext search(descriptor, scriptCode, "a", page)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getPopular", arrayOf(page))
            parseMediaList(raw)
        }

    suspend fun getLatest(descriptor: AnymeXSourceDescriptor, scriptCode: String, page: Int): List<AnymeXMediaItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                return@withContext search(descriptor, scriptCode, "new", page)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getLatestUpdates", arrayOf(page))
            parseMediaList(raw)
        }

    suspend fun search(descriptor: AnymeXSourceDescriptor, scriptCode: String, query: String, page: Int): List<AnymeXMediaItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                val raw = invokeSoraMethod(descriptor, scriptCode, "searchResults", arrayOf(query))
                return@withContext parseSoraSearch(raw)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "search", arrayOf(query, page, emptyList<Any>()))
            parseMediaList(raw)
        }

    suspend fun getDetail(descriptor: AnymeXSourceDescriptor, scriptCode: String, url: String): AnymeXDetailResult =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                val detailRaw = invokeSoraMethod(descriptor, scriptCode, "extractDetails", arrayOf(url))
                val episodesRaw = invokeSoraMethod(descriptor, scriptCode, "extractEpisodes", arrayOf(url))
                return@withContext parseSoraDetail(detailRaw, episodesRaw, url)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getDetail", arrayOf(url))
            parseMangayomiDetail(raw)
        }

    suspend fun getVideoList(descriptor: AnymeXSourceDescriptor, scriptCode: String, episodeUrl: String): List<AnymeXVideoItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                val raw = invokeSoraMethod(descriptor, scriptCode, "extractStreamUrl", arrayOf(episodeUrl))
                return@withContext parseSoraStreams(raw)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getVideoList", arrayOf(episodeUrl))
            parseVideoList(raw)
        }

    suspend fun getPageList(descriptor: AnymeXSourceDescriptor, scriptCode: String, chapterUrl: String): List<AnymeXPageItem> =
        withContext(Dispatchers.IO) {
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getPageList", arrayOf(chapterUrl))
            parsePageList(raw)
        }

    suspend fun getHtmlContent(descriptor: AnymeXSourceDescriptor, scriptCode: String, name: String, chapterUrl: String): String =
        withContext(Dispatchers.IO) {
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getHtmlContent", arrayOf(name, chapterUrl))
            when (raw) {
                is String -> raw
                else -> raw?.toString().orEmpty()
            }
        }

    private fun invokeMangayomiMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        methodName: String,
        args: Array<Any>
    ): String {
        val cx = Context.enter()
        return try {
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initStandardObjects()
            installBridges(scope, descriptor)

            val sanitizedScript = stripEsModuleSyntax(scriptCode)
            cx.evaluateString(scope, MANGAYOMI_SHIM_JS, "mangayomi_shim.js", 1, null)
            cx.evaluateString(scope, sanitizedScript, "${descriptor.id}.js", 1, null)

            val argsJson = encodeArgsToJsArray(args)
            val runner = """
                (function() {
                    var sourceObj = {
                        id: ${jsonQuote(descriptor.id)},
                        name: ${jsonQuote(descriptor.name)},
                        lang: ${jsonQuote(descriptor.lang)},
                        baseUrl: ${jsonQuote(descriptor.baseUrl)},
                        apiUrl: ${jsonQuote(descriptor.apiUrl)},
                        itemType: ${descriptor.itemType}
                    };
                    var provider = (typeof DefaultExtension !== 'undefined')
                        ? new DefaultExtension(sourceObj)
                        : (typeof MProvider !== 'undefined' && typeof _exportedProvider !== 'undefined')
                            ? new _exportedProvider(sourceObj)
                            : null;
                    if (!provider || typeof provider.$methodName !== 'function') {
                        return JSON.stringify(null);
                    }
                    var res = provider.$methodName.apply(provider, $argsJson);
                    return JSON.stringify(__unwrapSync(res));
                })();
            """.trimIndent()
            cx.evaluateString(scope, runner, "runner.js", 1, null)?.toString() ?: "null"
        } finally {
            Context.exit()
        }
    }

    private fun invokeSoraMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        fnName: String,
        args: Array<Any>
    ): String {
        val cx = Context.enter()
        return try {
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initStandardObjects()
            installBridges(scope, descriptor)
            cx.evaluateString(scope, SORA_SHIM_JS, "sora_shim.js", 1, null)
            cx.evaluateString(scope, stripEsModuleSyntax(scriptCode), "${descriptor.id}_sora.js", 1, null)
            val argsJson = encodeArgsToJsArray(args)
            val runner = """
                (function() {
                    if (typeof $fnName !== 'function') return "[]";
                    var res = $fnName.apply(null, $argsJson);
                    var unwrapped = __unwrapSync(res);
                    return typeof unwrapped === 'string' ? unwrapped : JSON.stringify(unwrapped);
                })();
            """.trimIndent()
            cx.evaluateString(scope, runner, "sora_runner.js", 1, null)?.toString() ?: "[]"
        } finally {
            Context.exit()
        }
    }

    private fun installBridges(scope: ScriptableObject, descriptor: AnymeXSourceDescriptor) {
        ScriptableObject.putProperty(scope, "__kestrelHttp", HttpHostBridge(okHttpClient))
        ScriptableObject.putProperty(scope, "__kestrelHtml", HtmlHostBridge())
        ScriptableObject.putProperty(scope, "__kestrelBaseUrl", descriptor.baseUrl)
    }

    private fun stripEsModuleSyntax(code: String): String {
        return code
            .replace(Regex("""export\s+default\s+class\s+(\w+)"""), "class $1; var _exportedProvider = $1; class __unused_$1")
            .replace(Regex("""export\s+default\s+class\s+extends"""), "class DefaultExtension extends")
            .replace(Regex("""export\s+class\s+"""), "class ")
            .replace(Regex("""export\s+function\s+"""), "function ")
            .replace(Regex("""export\s+const\s+"""), "const ")
            .replace(Regex("""export\s+async\s+function\s+"""), "function ")
            .replace(Regex("""async\s+function\s+"""), "function ")
            .replace(Regex("""\basync\s+(\w+\s*\()"""), "$1")
            .replace(Regex("""\bawait\s+"""), "")
    }

    private fun encodeArgsToJsArray(args: Array<Any>): String {
        val parts = args.map { arg ->
            when (arg) {
                is Number, is Boolean -> arg.toString()
                is String -> jsonQuote(arg)
                else -> "[]"
            }
        }
        return "[${parts.joinToString(",")}]"
    }

    private fun jsonQuote(value: String): String =
        json.encodeToString(kotlinx.serialization.serializer(), value)

    private fun parseMediaList(rawJson: String): List<AnymeXMediaItem> {
        val el = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val arr: JsonArray = when (el) {
            is JsonArray -> el
            is JsonObject -> (el["list"] as? JsonArray) ?: (el["items"] as? JsonArray) ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val name = obj.str("name") ?: obj.str("title") ?: return@mapNotNull null
            val link = obj.str("link") ?: obj.str("url") ?: obj.str("href") ?: return@mapNotNull null
            AnymeXMediaItem(
                name = name,
                link = link,
                imageUrl = obj.str("imageUrl") ?: obj.str("image") ?: obj.str("poster")
            )
        }
    }

    private fun parseSoraSearch(raw: String): List<AnymeXMediaItem> {
        val el = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val arr = el as? JsonArray ?: return emptyList()
        return arr.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            val title = obj.str("title") ?: obj.str("name") ?: return@mapNotNull null
            val href = obj.str("href") ?: obj.str("url") ?: obj.str("link") ?: return@mapNotNull null
            AnymeXMediaItem(name = title, link = href, imageUrl = obj.str("image") ?: obj.str("imageUrl"))
        }
    }

    private fun parseMangayomiDetail(rawJson: String): AnymeXDetailResult {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return AnymeXDetailResult(name = "Unknown")
        val chaptersArr = (obj["chapters"] as? JsonArray) ?: (obj["episodes"] as? JsonArray) ?: JsonArray(emptyList())
        val chapters = chaptersArr.mapNotNull { item ->
            val c = item as? JsonObject ?: return@mapNotNull null
            val url = c.str("url") ?: c.str("link") ?: c.str("href") ?: return@mapNotNull null
            AnymeXChapterItem(
                name = c.str("name") ?: c.str("title") ?: "Episode",
                url = url,
                dateUpload = c.str("dateUpload"),
                scanlator = c.str("scanlator")
            )
        }
        val genres = (obj["genre"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
        return AnymeXDetailResult(
            name = obj.str("name") ?: obj.str("title") ?: "Unknown",
            imageUrl = obj.str("imageUrl") ?: obj.str("image"),
            description = obj.str("description"),
            author = obj.str("author"),
            artist = obj.str("artist"),
            genre = genres,
            chapters = chapters
        )
    }

    private fun parseSoraDetail(detailRaw: String, episodesRaw: String, fallbackUrl: String): AnymeXDetailResult {
        val detailEl = runCatching { json.parseToJsonElement(detailRaw) }.getOrNull()
        val detailObj = when (detailEl) {
            is JsonArray -> detailEl.firstOrNull() as? JsonObject
            is JsonObject -> detailEl
            else -> null
        }
        val epArr = runCatching { json.parseToJsonElement(episodesRaw).jsonArray }.getOrNull() ?: JsonArray(emptyList())
        val chapters = epArr.mapIndexedNotNull { idx, item ->
            val obj = item as? JsonObject ?: return@mapIndexedNotNull null
            val href = obj.str("href") ?: obj.str("url") ?: return@mapIndexedNotNull null
            val num = obj.str("number") ?: "${idx + 1}"
            AnymeXChapterItem(
                name = obj.str("title") ?: "Episode $num",
                url = href
            )
        }
        return AnymeXDetailResult(
            name = detailObj?.str("title") ?: detailObj?.str("name") ?: fallbackUrl.substringAfterLast('/'),
            imageUrl = detailObj?.str("image") ?: detailObj?.str("imageUrl"),
            description = detailObj?.str("description"),
            chapters = chapters
        )
    }

    private fun parseVideoList(rawJson: String): List<AnymeXVideoItem> {
        val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url") ?: obj.str("originalUrl") ?: return@mapNotNull null
            val headers = (obj["headers"] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
            }?.toMap().orEmpty()
            val subs = (obj["subtitles"] as? JsonArray)?.mapNotNull { s ->
                val so = s as? JsonObject ?: return@mapNotNull null
                val file = so.str("file") ?: so.str("url") ?: return@mapNotNull null
                AnymeXSubtitleItem(file = file, label = so.str("label") ?: so.str("lang") ?: "Sub")
            }.orEmpty()
            AnymeXVideoItem(
                url = url,
                originalUrl = obj.str("originalUrl") ?: url,
                quality = obj.str("quality") ?: "Auto",
                headers = headers,
                subtitles = subs
            )
        }
    }

    private fun parseSoraStreams(raw: String): List<AnymeXVideoItem> {
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return listOf(AnymeXVideoItem(url = trimmed, quality = "Auto"))
        }
        val el = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyList()
        return when (el) {
            is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                listOf(AnymeXVideoItem(url = it, quality = "Auto"))
            }.orEmpty()
            is JsonObject -> {
                val streamUrl = el.str("stream") ?: el.str("url") ?: el.str("streams")
                val subs = el.str("subtitles")?.takeIf { it.startsWith("http") }?.let {
                    listOf(AnymeXSubtitleItem(file = it, label = "Subtitle"))
                }.orEmpty()
                if (!streamUrl.isNullOrBlank()) {
                    listOf(AnymeXVideoItem(url = streamUrl, quality = "Auto", subtitles = subs))
                } else {
                    (el["streams"] as? JsonArray)?.let { parseVideoList(it.toString()) }.orEmpty()
                }
            }
            is JsonArray -> parseVideoList(trimmed)
            else -> emptyList()
        }
    }

    private fun parsePageList(rawJson: String): List<AnymeXPageItem> {
        val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull?.takeIf { it.isNotBlank() }?.let { AnymeXPageItem(url = it) }
                is JsonObject -> {
                    val url = item.str("url") ?: item.str("imageUrl") ?: return@mapNotNull null
                    val headers = (item["headers"] as? JsonObject)?.entries?.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
                    }?.toMap().orEmpty()
                    AnymeXPageItem(url = url, headers = headers)
                }
                else -> null
            }
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    class HttpHostBridge(private val client: OkHttpClient) {
        fun request(method: String, url: String, headersJson: String?, body: String?): String {
            val headersMap = mutableMapOf<String, String>()
            if (!headersJson.isNullOrBlank() && headersJson != "null" && headersJson != "undefined") {
                runCatching {
                    val obj = Json.parseToJsonElement(headersJson).jsonObject
                    obj.forEach { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { headersMap[k] = it }
                    }
                }
            }
            val reqBuilder = Request.Builder()
                .url(url)
                .headers(headersMap.toHeaders())
            val upper = method.uppercase()
            if (upper == "POST" || upper == "PUT" || upper == "PATCH") {
                val contentType = headersMap.entries.firstOrNull { it.key.equals("content-type", true) }?.value
                    ?: "application/x-www-form-urlencoded"
                reqBuilder.method(upper, (body ?: "").toRequestBody(contentType.toMediaTypeOrNull()))
            } else {
                reqBuilder.get()
            }
            return client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
                JsonObject(
                    mapOf(
                        "statusCode" to JsonPrimitive(resp.code),
                        "body" to JsonPrimitive(text),
                        "headers" to JsonObject(respHeaders.mapValues { JsonPrimitive(it.value) })
                    )
                ).toString()
            }
        }
    }

    class HtmlHostBridge {
        fun selectAll(html: String, css: String): String {
            val doc = Jsoup.parse(html)
            val elements = doc.select(css)
            val arr = elements.map { el ->
                JsonObject(
                    mapOf(
                        "text" to JsonPrimitive(el.text()),
                        "outerHtml" to JsonPrimitive(el.outerHtml()),
                        "innerHtml" to JsonPrimitive(el.html()),
                        "href" to JsonPrimitive(el.attr("href")),
                        "src" to JsonPrimitive(el.attr("src")),
                        "attrs" to JsonObject(el.attributes().associate { it.key to JsonPrimitive(it.value) })
                    )
                )
            }
            return JsonArray(arr).toString()
        }
    }

    private companion object {
        val MANGAYOMI_SHIM_JS = """
            function __unwrapSync(val) {
                if (val && typeof val.then === 'function' && val.__resolvedValue !== undefined) {
                    return val.__resolvedValue;
                }
                return val;
            }
            function Client() {}
            Client.prototype.get = function(url, headers) {
                var raw = String(__kestrelHttp.request("GET", String(url), headers ? JSON.stringify(headers) : null, null));
                return JSON.parse(raw);
            };
            Client.prototype.post = function(url, headers, body) {
                var payload = (typeof body === 'string') ? body : (body ? JSON.stringify(body) : "");
                var raw = String(__kestrelHttp.request("POST", String(url), headers ? JSON.stringify(headers) : null, payload));
                return JSON.parse(raw);
            };
            function ElementWrapper(data) {
                this._data = data || {};
                this.text = this._data.text || "";
                this.outerHtml = this._data.outerHtml || "";
                this.innerHtml = this._data.innerHtml || "";
                this.getHref = this._data.href || "";
                this.getSrc = this._data.src || "";
            }
            ElementWrapper.prototype.attr = function(name) {
                if (this._data.attrs && this._data.attrs[name] !== undefined) return this._data.attrs[name];
                return "";
            };
            ElementWrapper.prototype.select = function(css) {
                var raw = String(__kestrelHtml.selectAll(this.outerHtml, String(css)));
                return JSON.parse(raw).map(function(d) { return new ElementWrapper(d); });
            };
            ElementWrapper.prototype.selectFirst = function(css) {
                var list = this.select(css);
                return list.length > 0 ? list[0] : null;
            };
            function Document(html) {
                this._html = String(html || "");
            }
            Document.prototype.select = function(css) {
                var raw = String(__kestrelHtml.selectAll(this._html, String(css)));
                return JSON.parse(raw).map(function(d) { return new ElementWrapper(d); });
            };
            Document.prototype.selectFirst = function(css) {
                var list = this.select(css);
                return list.length > 0 ? list[0] : null;
            };
            function MProvider(source) {
                this.source = source || {};
            }
            function SharedPreferences() { this._store = {}; }
            SharedPreferences.prototype.get = function(k) { return this._store[k] || ""; };
            function unpackJs(packed) { return String(packed || ""); }
        """.trimIndent()

        val SORA_SHIM_JS = """
            function __unwrapSync(val) { return val; }
            function fetchv2(url, headers, method, body) {
                var raw = String(__kestrelHttp.request(method || "GET", String(url), headers ? JSON.stringify(headers) : null, body || null));
                var parsed = JSON.parse(raw);
                return {
                    status: parsed.statusCode,
                    headers: parsed.headers,
                    text: function() { return parsed.body; },
                    json: function() { return JSON.parse(parsed.body); }
                };
            }
            function fetch(url, options) {
                var opts = options || {};
                return fetchv2(url, opts.headers || null, opts.method || "GET", opts.body || null);
            }
            function soraFetch(url, options) { return fetch(url, options); }
        """.trimIndent()
    }
}
