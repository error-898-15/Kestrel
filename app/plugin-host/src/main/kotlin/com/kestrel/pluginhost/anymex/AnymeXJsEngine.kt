// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import android.util.Base64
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
 * Dual-model AnymeX Extension Runtime Engine for Kestrel (:plugin-host).
 * - Model 1 (Sora): executes Sora JS modules (`searchResults`, `extractDetails`, `extractEpisodes`,
 *   `extractStreamUrl`) with full `fetchv2`, `soraFetch`, `fetch`, `btoa`, `atob`, and sync Promise shims.
 * - Model 2 (AnymeX / Mangayomi / Kegareta): executes `MProvider` JS extensions with `Client` & `Document` (Jsoup).
 */
@Singleton
class AnymeXJsEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun getPopular(descriptor: AnymeXSourceDescriptor, scriptCode: String, page: Int): List<AnymeXMediaItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                val queries = listOf("a", "one", "love", "2025")
                for (q in queries) {
                    val items = runCatching { search(descriptor, scriptCode, q, page) }.getOrDefault(emptyList())
                    if (items.isNotEmpty()) return@withContext items
                }
                return@withContext emptyList()
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getPopular", arrayOf(page))
            parseMediaList(raw)
        }

    suspend fun getLatest(descriptor: AnymeXSourceDescriptor, scriptCode: String, page: Int): List<AnymeXMediaItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                return@withContext runCatching { search(descriptor, scriptCode, "new", page) }
                    .getOrDefault(emptyList())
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
                val detailRaw = runCatching { invokeSoraMethod(descriptor, scriptCode, "extractDetails", arrayOf(url)) }.getOrNull()
                val epsRaw = runCatching { invokeSoraMethod(descriptor, scriptCode, "extractEpisodes", arrayOf(url)) }.getOrNull()
                return@withContext parseSoraDetail(url, detailRaw, epsRaw)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getDetail", arrayOf(url))
            parseDetail(raw)
        }

    suspend fun getVideoList(descriptor: AnymeXSourceDescriptor, scriptCode: String, episodeUrl: String): List<AnymeXVideoItem> =
        withContext(Dispatchers.IO) {
            if (descriptor.format.equals("SORA", ignoreCase = true)) {
                val raw = invokeSoraMethod(descriptor, scriptCode, "extractStreamUrl", arrayOf(episodeUrl))
                return@withContext parseSoraStreams(raw, descriptor.baseUrl)
            }
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getVideoList", arrayOf(episodeUrl))
            parseVideoList(raw)
        }

    suspend fun getPageList(descriptor: AnymeXSourceDescriptor, scriptCode: String, chapterUrl: String): List<AnymeXPageItem> =
        withContext(Dispatchers.IO) {
            val raw = invokeMangayomiMethod(descriptor, scriptCode, "getPageList", arrayOf(chapterUrl))
            parsePageList(raw)
        }

    suspend fun getHtmlContent(descriptor: AnymeXSourceDescriptor, scriptCode: String, name: String, url: String): String =
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                invokeMangayomiMethod(descriptor, scriptCode, "getHtmlContent", arrayOf(name, url))
            }.getOrElse {
                httpRequest("GET", url, emptyMap(), null).body
            }
            raw?.toString().orEmpty()
        }

    private fun invokeMangayomiMethod(
        descriptor: AnymeXSourceDescriptor,
        scriptCode: String,
        methodName: String,
        args: Array<Any>
    ): String {
        val ctx = Context.enter()
        return try {
            ctx.optimizationLevel = -1
            ctx.languageVersion = Context.VERSION_ES6
            val scope = ctx.initStandardObjects()
            installPolyfills(scope, descriptor)
            val cleanedScript = sanitizeScriptForRhino(scriptCode)
            ctx.evaluateString(scope, cleanedScript, descriptor.name, 1, null)

            val runner = """
                (function() {
                    var inst = (typeof DefaultExtension !== 'undefined') ? new DefaultExtension()
                             : (typeof Extension !== 'undefined') ? new Extension()
                             : null;
                    if (!inst) {
                        for (var k in this) {
                            try {
                                if (typeof this[k] === 'function' && this[k].prototype && typeof this[k].prototype.getPopular === 'function') {
                                    inst = new this[k]();
                                    break;
                                }
                            } catch (e) {}
                        }
                    }
                    if (!inst) throw new Error('No MProvider extension class found');
                    inst.source = __kestrelSource;
                    var res = inst["$methodName"].apply(inst, __kestrelArgs);
                    if (res && typeof res.then === 'function' && res.__value !== undefined) res = res.__value;
                    return (typeof res === 'string') ? res : JSON.stringify(res || {});
                })();
            """.trimIndent()
            ScriptableObject.putProperty(scope, "__kestrelArgs", Context.javaToJS(args, scope))
            val out = ctx.evaluateString(scope, runner, "kestrel_anymex_runner", 1, null)
            Context.toString(out)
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
        val ctx = Context.enter()
        return try {
            ctx.optimizationLevel = -1
            ctx.languageVersion = Context.VERSION_ES6
            val scope = ctx.initStandardObjects()
            installPolyfills(scope, descriptor)
            val cleanedScript = sanitizeScriptForRhino(scriptCode)
            ctx.evaluateString(scope, cleanedScript, descriptor.name, 1, null)
            ScriptableObject.putProperty(scope, "__kestrelArgs", Context.javaToJS(args, scope))
            val runner = """
                (function() {
                    var fn = this["$fnName"];
                    if (typeof fn !== 'function') return "[]";
                    var res = fn.apply(this, __kestrelArgs);
                    if (res && typeof res.then === 'function' && res.__value !== undefined) res = res.__value;
                    return (typeof res === 'string') ? res : JSON.stringify(res || []);
                })();
            """.trimIndent()
            val out = ctx.evaluateString(scope, runner, "kestrel_sora_runner", 1, null)
            Context.toString(out)
        } finally {
            Context.exit()
        }
    }

    /**
     * Converts ES2017 async/await syntax to synchronous Rhino ES6 execution backed by sync HTTP bridges.
     */
    private fun sanitizeScriptForRhino(raw: String): String = raw
        .replace(Regex("""export\s+default\s+"""), "")
        .replace(Regex("""export\s+(?=class|function|const|let|var)"""), "")
        .replace(Regex("""async\s+function"""), "function")
        .replace(Regex("""async\s+([A-Za-z_$][\w$]*)\s*\("""), "$1(")
        .replace(Regex("""async\s*\("""), "(")
        .replace(Regex("""await\s+"""), "")

    private fun installPolyfills(scope: ScriptableObject, descriptor: AnymeXSourceDescriptor) {
        val bridge = JsHostBridge(okHttpClient)
        ScriptableObject.putProperty(scope, "__kestrelBridge", Context.javaToJS(bridge, scope))
        val sourceJson = """{"id":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(descriptor.id))},"name":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(descriptor.name))},"lang":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(descriptor.lang))},"baseUrl":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(descriptor.baseUrl))},"apiUrl":${json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(descriptor.apiUrl))}}"""

        val polyfillJs = """
            var __kestrelSource = $sourceJson;
            var console = { log: function(){}, warn: function(){}, error: function(){}, debug: function(){} };
            function btoa(s) { return String(__kestrelBridge.base64Encode(String(s || ''))); }
            function atob(s) { return String(__kestrelBridge.base64Decode(String(s || ''))); }

            function __SyncPromise(val) {
                this.__value = val;
                this.then = function(fn) {
                    try { return new __SyncPromise(typeof fn === 'function' ? fn(this.__value) : this.__value); }
                    catch (e) { return new __SyncPromise(null); }
                };
                this.catch = function() { return this; };
                this.finally = function(fn) { if (typeof fn === 'function') fn(); return this; };
            }
            if (typeof Promise === 'undefined') {
                var Promise = function(executor) {
                    var resolved = null;
                    try { executor(function(v){ resolved = v; }, function(){}); } catch (e) {}
                    return new __SyncPromise(resolved);
                };
                Promise.resolve = function(v) { return new __SyncPromise(v); };
                Promise.reject = function() { return new __SyncPromise(null); };
                Promise.all = function(arr) {
                    var out = [];
                    for (var i = 0; i < (arr || []).length; i++) {
                        var item = arr[i];
                        out.push(item && item.__value !== undefined ? item.__value : item);
                    }
                    return new __SyncPromise(out);
                };
            }

            function __wrapResponse(raw) {
                var bodyStr = String(raw.body || '');
                var statusCode = Number(raw.statusCode || 200);
                var headersMap = {};
                try { headersMap = JSON.parse(String(raw.headersJson || '{}')); } catch (e) {}
                return {
                    statusCode: statusCode,
                    status: statusCode,
                    ok: statusCode >= 200 && statusCode < 300,
                    body: bodyStr,
                    headers: headersMap,
                    text: function() { return bodyStr; },
                    json: function() { try { return JSON.parse(bodyStr); } catch (e) { return {}; } }
                };
            }

            function fetchv2(url, headers, method, body) {
                var m = String(method || 'GET').toUpperCase();
                var h = headers ? JSON.stringify(headers) : '{}';
                var b = (body === undefined || body === null) ? null : (typeof body === 'string' ? body : JSON.stringify(body));
                return __wrapResponse(__kestrelBridge.request(m, String(url), h, b));
            }
            function soraFetch(url, options) {
                options = options || {};
                return fetchv2(url, options.headers || {}, options.method || 'GET', options.body || null);
            }
            function fetch(url, options) { return soraFetch(url, options); }

            function Client() {}
            Client.prototype.get = function(url, headers) { return fetchv2(url, headers || {}, 'GET', null); };
            Client.prototype.post = function(url, headers, body) { return fetchv2(url, headers || {}, 'POST', body || null); };

            function __wrapElement(el) {
                if (!el) return null;
                return {
                    text: String(el.text || ''),
                    outerHtml: String(el.outerHtml || ''),
                    innerHtml: String(el.innerHtml || ''),
                    getHref: String(el.href || ''),
                    getSrc: String(el.src || ''),
                    attr: function(name) { return String(__kestrelBridge.elAttr(el.outerHtml, String(name))); },
                    select: function(sel) {
                        var list = JSON.parse(String(__kestrelBridge.selectHtml(el.outerHtml, String(sel))));
                        return list.map(__wrapElement);
                    },
                    selectFirst: function(sel) {
                        var list = JSON.parse(String(__kestrelBridge.selectHtml(el.outerHtml, String(sel))));
                        return list.length > 0 ? __wrapElement(list[0]) : null;
                    }
                };
            }

            function Document(html) {
                this._html = String(html || '');
            }
            Document.prototype.select = function(sel) {
                var list = JSON.parse(String(__kestrelBridge.selectHtml(this._html, String(sel))));
                return list.map(__wrapElement);
            };
            Document.prototype.selectFirst = function(sel) {
                var list = JSON.parse(String(__kestrelBridge.selectHtml(this._html, String(sel))));
                return list.length > 0 ? __wrapElement(list[0]) : null;
            };

            function MProvider() { this.source = __kestrelSource; }
            MProvider.prototype.getHeaders = function() { return {}; };
            MProvider.prototype.getPreference = function() { return null; };
            function SharedPreferences() {}
            SharedPreferences.prototype.get = function() { return ''; };
        """.trimIndent()
        Context.getCurrentContext().evaluateString(scope, polyfillJs, "kestrel_polyfills", 1, null)
    }

    private fun parseMediaList(rawJson: String): List<AnymeXMediaItem> {
        val el = runCatching { json.parseToJsonElement(rawJson) }.getOrNull() ?: return emptyList()
        val arr: List<JsonObject> = when (el) {
            is JsonArray -> el.mapNotNull { it as? JsonObject }
            is JsonObject -> (el["list"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
            else -> emptyList()
        }
        return arr.mapNotNull { o ->
            val name = o.str("name") ?: o.str("title") ?: return@mapNotNull null
            val link = o.str("link") ?: o.str("href") ?: o.str("url") ?: return@mapNotNull null
            AnymeXMediaItem(name = name, link = link, imageUrl = o.str("imageUrl") ?: o.str("image") ?: o.str("poster"))
        }
    }

    private fun parseSoraSearch(rawJson: String): List<AnymeXMediaItem> = parseMediaList(rawJson)

    private fun parseDetail(rawJson: String): AnymeXDetailResult {
        val obj = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return AnymeXDetailResult(name = "Unknown")
        val chapters = (obj["chapters"] as? JsonArray).orEmpty().mapNotNull { c ->
            val co = c as? JsonObject ?: return@mapNotNull null
            val url = co.str("url") ?: co.str("href") ?: return@mapNotNull null
            AnymeXChapterItem(
                name = co.str("name") ?: co.str("title") ?: "Episode",
                url = url,
                dateUpload = co.str("dateUpload"),
                scanlator = co.str("scanlator")
            )
        }
        val genres = (obj["genre"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        return AnymeXDetailResult(
            name = obj.str("name") ?: obj.str("title") ?: "Untitled",
            imageUrl = obj.str("imageUrl") ?: obj.str("image"),
            description = obj.str("description"),
            author = obj.str("author"),
            artist = obj.str("artist"),
            genre = genres,
            chapters = chapters
        )
    }

    private fun parseSoraDetail(url: String, detailRaw: String?, epsRaw: String?): AnymeXDetailResult {
        val detailObj = detailRaw?.let {
            runCatching {
                val el = json.parseToJsonElement(it)
                if (el is JsonArray) el.firstOrNull() as? JsonObject else el as? JsonObject
            }.getOrNull()
        }
        val chapters = epsRaw?.let {
            runCatching {
                json.parseToJsonElement(it).jsonArray.mapIndexedNotNull { idx, el ->
                    val o = el as? JsonObject ?: return@mapIndexedNotNull null
                    val href = o.str("href") ?: o.str("url") ?: return@mapIndexedNotNull null
                    val num = o.str("number") ?: "${idx + 1}"
                    AnymeXChapterItem(name = o.str("title") ?: "Episode $num", url = href)
                }
            }.getOrDefault(emptyList())
        }.orEmpty()
        return AnymeXDetailResult(
            name = detailObj?.str("title") ?: detailObj?.str("name") ?: url.substringAfterLast('/'),
            imageUrl = detailObj?.str("image") ?: detailObj?.str("imageUrl"),
            description = detailObj?.str("description"),
            chapters = chapters
        )
    }

    private fun parseVideoList(rawJson: String): List<AnymeXVideoItem> {
        val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val url = o.str("url") ?: o.str("originalUrl") ?: return@mapNotNull null
            val headers = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
            }?.toMap().orEmpty()
            val subs = (o["subtitles"] as? JsonArray).orEmpty().mapNotNull { s ->
                val so = s as? JsonObject ?: return@mapNotNull null
                val f = so.str("file") ?: so.str("url") ?: return@mapNotNull null
                AnymeXSubtitleItem(file = f, label = so.str("label") ?: "Subtitle")
            }
            AnymeXVideoItem(
                url = url,
                originalUrl = o.str("originalUrl") ?: url,
                quality = o.str("quality") ?: "Auto",
                headers = headers,
                subtitles = subs
            )
        }
    }

    private fun parseSoraStreams(raw: String, baseUrl: String): List<AnymeXVideoItem> {
        val trimmed = raw.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return listOf(AnymeXVideoItem(url = trimmed, quality = "Auto", headers = mapOf("Referer" to baseUrl)))
        }
        val parsed = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() ?: return emptyList()
        return when (parsed) {
            is JsonPrimitive -> parsed.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                listOf(AnymeXVideoItem(url = it, quality = "Auto", headers = mapOf("Referer" to baseUrl)))
            }.orEmpty()
            is JsonObject -> {
                val streamsArr = parsed["streams"] as? JsonArray
                val subtitles = (parsed["subtitles"] as? JsonArray).orEmpty().mapNotNull { s ->
                    when (s) {
                        is JsonPrimitive -> s.contentOrNull?.let { AnymeXSubtitleItem(it, "Subtitle") }
                        is JsonObject -> (s.str("url") ?: s.str("file"))?.let {
                            AnymeXSubtitleItem(it, s.str("label") ?: s.str("lang") ?: "Subtitle")
                        }
                        else -> null
                    }
                }
                if (streamsArr != null) {
                    streamsArr.mapNotNull { s ->
                        val so = s as? JsonObject ?: return@mapNotNull null
                        val u = so.str("streamUrl") ?: so.str("url") ?: return@mapNotNull null
                        AnymeXVideoItem(
                            url = u,
                            quality = so.str("title") ?: so.str("quality") ?: "Auto",
                            headers = mapOf("Referer" to baseUrl),
                            subtitles = subtitles
                        )
                    }
                } else {
                    val u = parsed.str("stream") ?: parsed.str("streamUrl") ?: parsed.str("url")
                    if (!u.isNullOrBlank()) {
                        listOf(AnymeXVideoItem(url = u, quality = "Auto", headers = mapOf("Referer" to baseUrl), subtitles = subtitles))
                    } else emptyList()
                }
            }
            is JsonArray -> parsed.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }?.let {
                        AnymeXVideoItem(url = it, quality = "Auto", headers = mapOf("Referer" to baseUrl))
                    }
                    is JsonObject -> (el.str("streamUrl") ?: el.str("url"))?.let {
                        AnymeXVideoItem(url = it, quality = el.str("title") ?: el.str("quality") ?: "Auto", headers = mapOf("Referer" to baseUrl))
                    }
                    else -> null
                }
            }
        }
    }

    private fun parsePageList(rawJson: String): List<AnymeXPageItem> {
        val arr = runCatching { json.parseToJsonElement(rawJson).jsonArray }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            when (el) {
                is JsonPrimitive -> el.contentOrNull?.takeIf { it.startsWith("http") }?.let { AnymeXPageItem(it) }
                is JsonObject -> {
                    val u = el.str("url") ?: el.str("imageUrl") ?: return@mapNotNull null
                    val headers = (el["headers"] as? JsonObject)?.mapNotNull { (k, v) ->
                        (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
                    }?.toMap().orEmpty()
                    AnymeXPageItem(url = u, headers = headers)
                }
                else -> null
            }
        }
    }

    private fun httpRequest(method: String, url: String, headers: Map<String, String>, body: String?): HostHttpResponse {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (method.equals("POST", true)) {
            val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                ?: "application/x-www-form-urlencoded"
            builder.post((body ?: "").toRequestBody(contentType.toMediaTypeOrNull()))
        } else {
            builder.get()
        }
        return okHttpClient.newCall(builder.build()).execute().use { resp ->
            val respHeaders = resp.headers.toMultimap().mapValues { it.value.joinToString(", ") }
            HostHttpResponse(
                statusCode = resp.code,
                body = resp.body?.string().orEmpty(),
                headersJson = json.encodeToString(
                    kotlinx.serialization.builtins.MapSerializer(
                        kotlinx.serialization.builtins.serializer<String>(),
                        kotlinx.serialization.builtins.serializer<String>()
                    ),
                    respHeaders
                )
            )
        }
    }

    data class HostHttpResponse(val statusCode: Int, val body: String, val headersJson: String)

    inner class JsHostBridge(private val client: OkHttpClient) {
        fun request(method: String, url: String, headersJson: String, body: String?): HostHttpResponse {
            val headersMap = runCatching {
                json.parseToJsonElement(headersJson).jsonObject.mapNotNull { (k, v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.let { k to it }
                }.toMap()
            }.getOrDefault(emptyMap())
            return runCatching { httpRequest(method, url, headersMap, body) }
                .getOrElse { HostHttpResponse(500, "", "{}") }
        }

        fun base64Encode(input: String): String =
            Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        fun base64Decode(input: String): String =
            runCatching { String(Base64.decode(input, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault("")

        fun selectHtml(html: String, selector: String): String {
            val doc = Jsoup.parse(html)
            val arr = JsonArray(doc.select(selector).map { el ->
                JsonObject(mapOf(
                    "text" to JsonPrimitive(el.text()),
                    "outerHtml" to JsonPrimitive(el.outerHtml()),
                    "innerHtml" to JsonPrimitive(el.html()),
                    "href" to JsonPrimitive(el.attr("href")),
                    "src" to JsonPrimitive(el.attr("src").ifBlank { el.attr("data-src") })
                ))
            })
            return arr.toString()
        }

        fun elAttr(outerHtml: String, attrName: String): String {
            val el = Jsoup.parseBodyFragment(outerHtml).body().children().firstOrNull() ?: return ""
            return el.attr(attrName)
        }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
