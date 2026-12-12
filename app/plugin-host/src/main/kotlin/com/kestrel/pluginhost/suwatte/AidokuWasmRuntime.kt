// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.suwatte

import android.util.Log
import com.dylibso.chicory.runtime.HostFunction
import com.dylibso.chicory.runtime.ImportValues
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.runtime.WasmFunctionHandle
import com.dylibso.chicory.wasm.Parser
import com.dylibso.chicory.wasm.types.FunctionImport
import com.dylibso.chicory.wasm.types.FunctionType
import com.dylibso.chicory.wasm.types.ValType
import com.kestrel.core.network.KestrelCookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.Elements
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipFile

/**
 * Pure-JVM Aidoku `.aix` WebAssembly Runtime powered by Chicory 1.5.3.
 *
 * Executes authentic Aidoku Rust/WASM sources (`Payload/main.wasm`) implementing the full
 * `aidoku-rs` host import ABI (`env`, `std`, `net`, `html`, `defaults`, `js`) and Postcard
 * binary serialization for `Manga`, `MangaPageResult`, `Chapter`, `Page`, `Listing`, and
 * `HomeLayout`.
 */
class AidokuWasmRuntime(
    private val aixFile: File,
    private val okHttpClient: OkHttpClient
) {
    data class AidokuManga(
        val key: String,
        val title: String,
        val cover: String? = null,
        val artists: List<String> = emptyList(),
        val authors: List<String> = emptyList(),
        val description: String? = null,
        val url: String? = null,
        val tags: List<String> = emptyList(),
        val status: Int = 0,
        val chapters: List<AidokuChapter> = emptyList()
    )

    data class AidokuChapter(
        val key: String,
        val title: String? = null,
        val chapterNumber: Float? = null,
        val volumeNumber: Float? = null,
        val dateUploaded: Long? = null,
        val scanlators: List<String> = emptyList(),
        val url: String? = null,
        val language: String? = null
    )

    data class AidokuPageResult(
        val entries: List<AidokuManga>,
        val hasNextPage: Boolean
    )

    data class AidokuPage(
        val url: String? = null,
        val text: String? = null,
        val headers: Map<String, String> = emptyMap()
    )

    data class AidokuListing(
        val id: String,
        val name: String,
        val kind: Int = 0
    )

    private sealed class HostResource {
        class Buffer(val bytes: ByteArray) : HostResource()
        class HttpReq(
            val method: String,
            var url: String = "",
            val headers: LinkedHashMap<String, String> = linkedMapOf(),
            var body: ByteArray? = null,
            var responseCode: Int = 0,
            var responseUrl: String = "",
            var responseHeaders: Map<String, String> = emptyMap(),
            var responseBody: ByteArray? = null
        ) : HostResource()
        class HtmlDoc(val doc: Document) : HostResource()
        class HtmlElem(val elem: Element) : HostResource()
        class HtmlList(val elems: Elements) : HostResource()
        class HtmlNode(val node: Node) : HostResource()
        class HtmlNodeList(val nodes: List<Node>) : HostResource()
        class WebViewSession(
            var url: String = "",
            var html: String = "",
            var loaded: Boolean = false
        ) : HostResource()
    }

    private val lock = Any()
    private val nextRid = AtomicInteger(1)
    private val resources = ConcurrentHashMap<Int, HostResource>()
    private val defaultsStore = ConcurrentHashMap<String, ByteArray>()
    private val partialHomeMangas = LinkedHashMap<String, AidokuManga>()

    @Volatile
    private var instance: Instance? = null

    private val sourceMeta: JSONObject by lazy { readJsonEntry("Payload/source.json", "source.json") }
    private val baseUrlFromMeta: String by lazy {
        val info = sourceMeta.optJSONObject("info")
        info?.optString("url")
            ?.ifBlank { info.optJSONArray("urls")?.optString(0).orEmpty() }
            ?.ifBlank { sourceMeta.optString("baseURL") }
            .orEmpty()
    }

    private fun readJsonEntry(vararg paths: String): JSONObject = runCatching {
        ZipFile(aixFile).use { zip ->
            for (p in paths) {
                val entry = zip.getEntry(p) ?: continue
                return@use JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
            }
            JSONObject()
        }
    }.getOrElse { JSONObject() }

    private fun readBytesEntry(vararg paths: String): ByteArray? = runCatching {
        ZipFile(aixFile).use { zip ->
            for (p in paths) {
                val entry = zip.getEntry(p) ?: continue
                return@use zip.getInputStream(entry).use { it.readBytes() }
            }
            null
        }
    }.getOrNull()

    private fun seedDefaults() {
        if (defaultsStore.isNotEmpty()) return
        // Seed from Payload/defaults.json if present
        runCatching {
            val raw = readBytesEntry("Payload/defaults.json", "defaults.json")?.decodeToString() ?: return@runCatching
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.opt(k)
                    encodeDefaultJsonValue(v)?.let { defaultsStore[k] = it }
                }
            }
        }
        // Seed default values declared inside Payload/settings.json (supports groups, pages, nested items)
        runCatching {
            val raw = readBytesEntry("Payload/settings.json", "settings.json")?.decodeToString() ?: return@runCatching
            val trimmed = raw.trim()
            when {
                trimmed.startsWith("[") -> collectSettingsDefaults(JSONArray(trimmed))
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("items")?.let { collectSettingsDefaults(it) }
                    obj.optJSONArray("settings")?.let { collectSettingsDefaults(it) }
                }
            }
        }
        // Ensure `languages` default is always populated from source.json
        if (!defaultsStore.containsKey("languages")) {
            val info = sourceMeta.optJSONObject("info")
            val langs = mutableListOf<String>()
            val langArr = info?.optJSONArray("languages")
            if (langArr != null) {
                for (i in 0 until langArr.length()) {
                    val code = langArr.optString(i)
                    if (code.isNotBlank()) langs.add(code)
                }
            }
            if (langs.isEmpty()) {
                val single = info?.optString("lang").orEmpty()
                langs.add(if (single.isNotBlank()) single else "en")
            }
            val selectedLangs = when {
                langs.any { it.equals("All", ignoreCase = true) } -> listOf("All")
                langs.contains("en") -> listOf("en")
                else -> langs.take(3)
            }
            val w = PostcardWriter()
            w.writeStringList(selectedLangs)
            defaultsStore["languages"] = w.toByteArray()
        }
        // Guarantee standard Aidoku defaults (fixes MangaDex "Unable to fetch default content ratings" & Atsumaru!)
        if (!defaultsStore.containsKey("contentRating")) {
            val w = PostcardWriter()
            w.writeStringList(listOf("safe", "suggestive"))
            defaultsStore["contentRating"] = w.toByteArray()
        }
        if (!defaultsStore.containsKey("contentRatings")) {
            val w = PostcardWriter()
            w.writeStringList(listOf("Safe", "Suggestive"))
            defaultsStore["contentRatings"] = w.toByteArray()
        }
        if (!defaultsStore.containsKey("coverQuality")) {
            val w = PostcardWriter()
            w.writeString(".512.jpg")
            defaultsStore["coverQuality"] = w.toByteArray()
        }
        if (!defaultsStore.containsKey("dataSaver")) {
            val w = PostcardWriter()
            w.writeBool(false)
            defaultsStore["dataSaver"] = w.toByteArray()
        }
        if (!defaultsStore.containsKey("lockedChapters")) {
            val w = PostcardWriter()
            w.writeBool(true)
            defaultsStore["lockedChapters"] = w.toByteArray()
        }
    }

    private fun collectSettingsDefaults(arr: JSONArray) {
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val key = item.optString("key")
            val type = item.optString("type").lowercase()
            if (key.isNotBlank() && !defaultsStore.containsKey(key)) {
                if (item.has("default") && !item.isNull("default")) {
                    encodeDefaultJsonValue(item.opt("default"))?.let { defaultsStore[key] = it }
                } else if (type == "select" || type == "segment") {
                    val vals = item.optJSONArray("values")
                    if (vals != null && vals.length() > 0) {
                        encodeDefaultJsonValue(vals.opt(0))?.let { defaultsStore[key] = it }
                    }
                } else if (type == "switch" || type == "toggle") {
                    val w = PostcardWriter()
                    w.writeBool(false)
                    defaultsStore[key] = w.toByteArray()
                }
            }
            item.optJSONArray("items")?.let { collectSettingsDefaults(it) }
            item.optJSONArray("children")?.let { collectSettingsDefaults(it) }
        }
    }

    private fun encodeDefaultJsonValue(value: Any?): ByteArray? {
        val w = PostcardWriter()
        return when (value) {
            is Boolean -> { w.writeBool(value); w.toByteArray() }
            is Int -> { w.writeVarintSigned(value.toLong()); w.toByteArray() }
            is Long -> { w.writeVarintSigned(value); w.toByteArray() }
            is Double -> { w.writeF32(value.toFloat()); w.toByteArray() }
            is Float -> { w.writeF32(value); w.toByteArray() }
            is String -> { w.writeString(value); w.toByteArray() }
            is JSONArray -> {
                val list = (0 until value.length()).mapNotNull { value.optString(it).takeIf { s -> s.isNotBlank() } }
                w.writeStringList(list)
                w.toByteArray()
            }
            else -> null
        }
    }

    private fun allocResource(res: HostResource): Int {
        val id = nextRid.getAndIncrement()
        resources[id] = res
        return id
    }

    private fun allocBuffer(bytes: ByteArray): Int = allocResource(HostResource.Buffer(bytes))

    private fun ensureInstance(): Instance {
        instance?.let { return it }
        synchronized(lock) {
            instance?.let { return it }
            seedDefaults()
            val wasmBytes = readBytesEntry("Payload/main.wasm", "main.wasm")
                ?: error("Aidoku .aix package is missing Payload/main.wasm")
            val wasmModule = Parser.parse(wasmBytes)

            val knownHandlers = buildHostHandlers()
            val importsBuilder = ImportValues.builder()
            val importSection = wasmModule.importSection()
            val typeSection = wasmModule.typeSection()

            for (i in 0 until importSection.importCount()) {
                val imp = importSection.getImport(i)
                if (imp is FunctionImport) {
                    val fnType = typeSection.getType(imp.typeIndex())
                    val key = "${imp.module()}.${imp.name()}"
                    val rawHandler = knownHandlers[key] ?: createDefaultStubHandler(key, fnType)
                    val handler = adaptReturnArity(rawHandler, fnType)
                    importsBuilder.addFunction(HostFunction(imp.module(), imp.name(), fnType, handler))
                }
            }

            val inst = Instance.builder(wasmModule)
                .withImportValues(importsBuilder.build())
                .build()

            // Aidoku-rs exports `start()` to initialize SOURCE singleton
            runCatching { inst.export("start").apply() }
            instance = inst
            return inst
        }
    }

    private fun createDefaultStubHandler(key: String, fnType: FunctionType): WasmFunctionHandle =
        WasmFunctionHandle { _, _ ->
            Log.d(TAG, "Auto-stubbed Aidoku import $key")
            val retCount = fnType.returns().size
            if (retCount == 0) {
                null
            } else {
                LongArray(retCount) { idx ->
                    val vt = fnType.returns()[idx]
                    if (vt == ValType.I32) -1L else 0L
                }
            }
        }

    private fun buildHostHandlers(): Map<String, WasmFunctionHandle> {
        val m = HashMap<String, WasmFunctionHandle>()

        fun readStr(inst: Instance, ptr: Long, len: Long): String {
            val p = ptr.toInt()
            val l = len.toInt()
            if (p <= 0 || l <= 0) return ""
            return inst.memory().readString(p, l)
        }

        fun readBytes(inst: Instance, ptr: Long, len: Long): ByteArray {
            val p = ptr.toInt()
            val l = len.toInt()
            if (p <= 0 || l <= 0) return ByteArray(0)
            return inst.memory().readBytes(p, l)
        }

        // -------- env --------
        m["env.print"] = WasmFunctionHandle { inst, args ->
            val msg = readStr(inst, args[0], args[1])
            Log.d(TAG, "[WASM] $msg")
            null
        }
        m["env.abort"] = WasmFunctionHandle { _, _ ->
            throw IllegalStateException("Aidoku WASM aborted")
        }
        m["env.sleep"] = WasmFunctionHandle { _, args ->
            val secs = args[0].toInt().coerceIn(0, 5)
            if (secs > 0) runCatching { Thread.sleep(secs * 1000L) }
            null
        }
        m["env.send_partial_result"] = WasmFunctionHandle { inst, args ->
            val ptr = args.firstOrNull()?.toInt() ?: return@WasmFunctionHandle null
            runCatching {
                val bytes = readEncodedResultBytes(inst, ptr) ?: return@runCatching
                val mangas = PostcardReader(bytes).readHomePartialResultMangas()
                mangas.forEach { partialHomeMangas.putIfAbsent(it.key, it) }
            }
            null
        }

        // -------- std --------
        m["std.destroy"] = WasmFunctionHandle { _, args ->
            resources.remove(args[0].toInt())
            null
        }
        m["std.buffer_len"] = WasmFunctionHandle { _, args ->
            val res = resources[args[0].toInt()] as? HostResource.Buffer
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(res.bytes.size.toLong())
        }
        m["std.read_buffer"] = WasmFunctionHandle { inst, args ->
            val res = resources[args[0].toInt()] as? HostResource.Buffer
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val ptr = args[1].toInt()
            val len = args[2].toInt().coerceAtMost(res.bytes.size)
            if (len > 0) inst.memory().write(ptr, res.bytes, 0, len)
            longArrayOf(0L)
        }
        m["std.current_date"] = WasmFunctionHandle { _, _ ->
            longArrayOf(java.lang.Double.doubleToRawLongBits(System.currentTimeMillis() / 1000.0))
        }
        m["std.utc_offset"] = WasmFunctionHandle { _, _ ->
            longArrayOf((TimeZone.getDefault().rawOffset / 1000).toLong())
        }
        m["std.parse_date"] = WasmFunctionHandle { inst, args ->
            val dateStr = readStr(inst, args[0], args[1])
            val fmt = readStr(inst, args[2], args[3])
            val loc = if (args.size > 5) readStr(inst, args[4], args[5]) else ""
            val tz = if (args.size > 7) readStr(inst, args[6], args[7]) else "UTC"
            val ts = parseAidokuDate(dateStr, fmt, loc, tz)
            longArrayOf(java.lang.Double.doubleToRawLongBits(ts))
        }

        // -------- defaults --------
        m["defaults.get"] = WasmFunctionHandle { inst, args ->
            val key = readStr(inst, args[0], args[1])
            val bytes = defaultsStore[key] ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocBuffer(bytes).toLong())
        }
        m["defaults.set"] = WasmFunctionHandle { inst, args ->
            val key = readStr(inst, args[0], args[1])
            val kind = args[2].toInt()
            val ptr = args[3].toInt()
            if (kind == 6 || ptr <= 0) {
                defaultsStore.remove(key)
            } else {
                val payload = readEncodedResultBytes(inst, ptr)
                if (payload != null) defaultsStore[key] = payload
            }
            longArrayOf(0L)
        }

        // -------- net --------
        val methods = arrayOf("GET", "POST", "PUT", "HEAD", "DELETE", "PATCH", "OPTIONS", "CONNECT", "TRACE")
        m["net.init"] = WasmFunctionHandle { _, args ->
            val idx = args[0].toInt()
            val method = methods.getOrElse(idx) { "GET" }
            longArrayOf(allocResource(HostResource.HttpReq(method)).toLong())
        }
        m["net.set_url"] = WasmFunctionHandle { inst, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            req.url = readStr(inst, args[1], args[2])
            longArrayOf(0L)
        }
        m["net.set_header"] = WasmFunctionHandle { inst, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val k = readStr(inst, args[1], args[2])
            val v = readStr(inst, args[3], args[4])
            if (k.isNotBlank()) req.headers[k] = v
            longArrayOf(0L)
        }
        m["net.set_body"] = WasmFunctionHandle { inst, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            req.body = readBytes(inst, args[1], args[2])
            longArrayOf(0L)
        }
        m["net.set_timeout"] = WasmFunctionHandle { _, _ -> longArrayOf(0L) }
        m["net.set_rate_limit"] = WasmFunctionHandle { _, _ -> longArrayOf() }
        m["net.send"] = WasmFunctionHandle { _, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(executeHttpRequest(req).toLong())
        }
        m["net.send_all"] = WasmFunctionHandle { inst, args ->
            val ptr = args[0].toInt()
            val count = args[1].toInt()
            for (i in 0 until count) {
                val rid = inst.memory().readInt(ptr + i * 4)
                val req = resources[rid] as? HostResource.HttpReq ?: continue
                executeHttpRequest(req)
            }
            longArrayOf(0L)
        }
        m["net.data_len"] = WasmFunctionHandle { _, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val body = req.responseBody ?: return@WasmFunctionHandle longArrayOf(-7L)
            longArrayOf(body.size.toLong())
        }
        m["net.read_data"] = WasmFunctionHandle { inst, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val body = req.responseBody ?: return@WasmFunctionHandle longArrayOf(-7L)
            val ptr = args[1].toInt()
            val len = args[2].toInt().coerceAtMost(body.size)
            if (len > 0) inst.memory().write(ptr, body, 0, len)
            longArrayOf(0L)
        }
        m["net.get_status_code"] = WasmFunctionHandle { _, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(req.responseCode.toLong())
        }
        m["net.get_header"] = WasmFunctionHandle { inst, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val key = readStr(inst, args[1], args[2])
            val v = req.responseHeaders.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: return@WasmFunctionHandle longArrayOf(-7L)
            longArrayOf(allocBuffer(v.toByteArray(Charsets.UTF_8)).toLong())
        }
        m["net.get_url"] = WasmFunctionHandle { _, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val u = req.responseUrl.ifBlank { req.url }
            longArrayOf(allocBuffer(u.toByteArray(Charsets.UTF_8)).toLong())
        }
        m["net.html"] = WasmFunctionHandle { _, args ->
            val req = resources[args[0].toInt()] as? HostResource.HttpReq
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val htmlText = req.responseBody?.decodeToString().orEmpty()
            val doc = Jsoup.parse(htmlText, req.responseUrl.ifBlank { req.url })
            longArrayOf(allocResource(HostResource.HtmlDoc(doc)).toLong())
        }

        // -------- html (Jsoup-backed SwiftSoup-compatible host) --------
        fun asElements(rid: Int): Elements? = when (val r = resources[rid]) {
            is HostResource.HtmlDoc -> Elements(r.doc)
            is HostResource.HtmlElem -> Elements(r.elem)
            is HostResource.HtmlList -> r.elems
            is HostResource.HtmlNode -> (r.node as? Element)?.let { Elements(it) }
            is HostResource.HtmlNodeList -> Elements(r.nodes.filterIsInstance<Element>())
            else -> null
        }

        fun asFirstElement(rid: Int): Element? = when (val r = resources[rid]) {
            is HostResource.HtmlDoc -> r.doc
            is HostResource.HtmlElem -> r.elem
            is HostResource.HtmlList -> r.elems.firstOrNull()
            is HostResource.HtmlNode -> r.node as? Element
            is HostResource.HtmlNodeList -> r.nodes.filterIsInstance<Element>().firstOrNull()
            else -> null
        }

        m["html.parse"] = WasmFunctionHandle { inst, args ->
            val html = readStr(inst, args[0], args[1])
            val base = readStr(inst, args[2], args[3])
            val doc = if (base.isNotBlank()) Jsoup.parse(html, base) else Jsoup.parse(html)
            longArrayOf(allocResource(HostResource.HtmlDoc(doc)).toLong())
        }
        m["html.parse_fragment"] = WasmFunctionHandle { inst, args ->
            val html = readStr(inst, args[0], args[1])
            val base = readStr(inst, args[2], args[3])
            val doc = if (base.isNotBlank()) Jsoup.parseBodyFragment(html, base) else Jsoup.parseBodyFragment(html)
            longArrayOf(allocResource(HostResource.HtmlDoc(doc)).toLong())
        }
        m["html.escape"] = WasmFunctionHandle { inst, args ->
            val text = readStr(inst, args[0], args[1])
            longArrayOf(allocBuffer(Entities.escape(text).toByteArray()).toLong())
        }
        m["html.unescape"] = WasmFunctionHandle { inst, args ->
            val text = readStr(inst, args[0], args[1])
            longArrayOf(allocBuffer(Entities.unescape(text).toByteArray()).toLong())
        }
        m["html.kind"] = WasmFunctionHandle { _, args ->
            val k = when (val r = resources[args[0].toInt()]) {
                is HostResource.HtmlDoc -> 0
                is HostResource.HtmlElem -> 1
                is HostResource.HtmlList, is HostResource.HtmlNodeList -> 2
                is HostResource.HtmlNode -> when (r.node) {
                    is Element -> 1
                    is TextNode -> 3
                    is Comment, is DataNode -> 4
                    else -> 3
                }
                else -> -1
            }
            longArrayOf(k.toLong())
        }
        m["html.select"] = WasmFunctionHandle { inst, args ->
            val els = asElements(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            val query = readStr(inst, args[1], args[2])
            val matched = runCatching { els.select(query) }.getOrNull() ?: return@WasmFunctionHandle longArrayOf(-4L)
            longArrayOf(allocResource(HostResource.HtmlList(matched)).toLong())
        }
        m["html.select_first"] = WasmFunctionHandle { inst, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            val query = readStr(inst, args[1], args[2])
            val matched = runCatching { el.selectFirst(query) }.getOrNull() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(matched)).toLong())
        }
        m["html.first"] = WasmFunctionHandle { _, args ->
            val el = asElements(args[0].toInt())?.firstOrNull() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(el)).toLong())
        }
        m["html.last"] = WasmFunctionHandle { _, args ->
            val el = asElements(args[0].toInt())?.lastOrNull() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(el)).toLong())
        }
        m["html.get"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val idx = args[1].toInt()
            when (val r = resources[rid]) {
                is HostResource.HtmlNodeList -> {
                    val node = r.nodes.getOrNull(idx) ?: return@WasmFunctionHandle longArrayOf(-5L)
                    val wrapped = if (node is Element) HostResource.HtmlElem(node) else HostResource.HtmlNode(node)
                    longArrayOf(allocResource(wrapped).toLong())
                }
                else -> {
                    val els = asElements(rid) ?: return@WasmFunctionHandle longArrayOf(-1L)
                    val el = els.getOrNull(idx) ?: return@WasmFunctionHandle longArrayOf(-5L)
                    longArrayOf(allocResource(HostResource.HtmlElem(el)).toLong())
                }
            }
        }
        m["html.size"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val sz = when (val r = resources[rid]) {
                is HostResource.HtmlNodeList -> r.nodes.size
                else -> asElements(rid)?.size ?: 0
            }
            longArrayOf(sz.toLong())
        }
        m["html.children"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocResource(HostResource.HtmlList(el.children())).toLong())
        }
        m["html.child_nodes"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val node = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> r.node
                else -> asFirstElement(rid)
            } ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocResource(HostResource.HtmlNodeList(node.childNodes())).toLong())
        }
        m["html.parent"] = WasmFunctionHandle { _, args ->
            val p = asFirstElement(args[0].toInt())?.parent() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(p)).toLong())
        }
        m["html.siblings"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocResource(HostResource.HtmlList(el.siblingElements())).toLong())
        }
        m["html.next"] = WasmFunctionHandle { _, args ->
            val n = asFirstElement(args[0].toInt())?.nextElementSibling() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(n)).toLong())
        }
        m["html.previous"] = WasmFunctionHandle { _, args ->
            val p = asFirstElement(args[0].toInt())?.previousElementSibling() ?: return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocResource(HostResource.HtmlElem(p)).toLong())
        }
        m["html.attr"] = WasmFunctionHandle { inst, args ->
            val els = asElements(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            val key = readStr(inst, args[1], args[2])
            val v = els.attr(key)
            if (v.isEmpty() && !els.hasAttr(key)) return@WasmFunctionHandle longArrayOf(-5L)
            longArrayOf(allocBuffer(v.toByteArray()).toLong())
        }
        m["html.has_attr"] = WasmFunctionHandle { inst, args ->
            val els = asElements(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(0L)
            val key = readStr(inst, args[1], args[2])
            longArrayOf(if (els.hasAttr(key)) 1L else 0L)
        }
        m["html.set_attr"] = WasmFunctionHandle { inst, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            el.attr(readStr(inst, args[1], args[2]), readStr(inst, args[3], args[4]))
            longArrayOf(0L)
        }
        m["html.remove_attr"] = WasmFunctionHandle { inst, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            el.removeAttr(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.text"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val textVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> when (val n = r.node) {
                    is TextNode -> n.text()
                    is Element -> n.text()
                    is DataNode -> n.wholeData
                    else -> ""
                }
                else -> asElements(rid)?.text() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(textVal.toByteArray()).toLong())
        }
        m["html.untrimmed_text"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val textVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> when (val n = r.node) {
                    is TextNode -> n.wholeText
                    is Element -> n.wholeText()
                    is DataNode -> n.wholeData
                    else -> ""
                }
                else -> asFirstElement(rid)?.wholeText() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(textVal.toByteArray()).toLong())
        }
        m["html.own_text"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val textVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> when (val n = r.node) {
                    is TextNode -> n.text()
                    is Element -> n.ownText()
                    else -> ""
                }
                else -> asFirstElement(rid)?.ownText() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(textVal.toByteArray()).toLong())
        }
        m["html.data"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val textVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> when (val n = r.node) {
                    is DataNode -> n.wholeData
                    is Element -> n.data()
                    else -> ""
                }
                else -> asFirstElement(rid)?.data() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(textVal.toByteArray()).toLong())
        }
        m["html.html"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val htmlVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> r.node.outerHtml()
                else -> asElements(rid)?.html() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(htmlVal.toByteArray()).toLong())
        }
        m["html.outer_html"] = WasmFunctionHandle { _, args ->
            val rid = args[0].toInt()
            val htmlVal = when (val r = resources[rid]) {
                is HostResource.HtmlNode -> r.node.outerHtml()
                else -> asElements(rid)?.outerHtml() ?: return@WasmFunctionHandle longArrayOf(-1L)
            }
            longArrayOf(allocBuffer(htmlVal.toByteArray()).toLong())
        }
        m["html.id"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocBuffer(el.id().toByteArray()).toLong())
        }
        m["html.tag_name"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocBuffer(el.tagName().toByteArray()).toLong())
        }
        m["html.class_name"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocBuffer(el.className().toByteArray()).toLong())
        }
        m["html.has_class"] = WasmFunctionHandle { inst, args ->
            val els = asElements(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(0L)
            val cls = readStr(inst, args[1], args[2])
            longArrayOf(if (els.hasClass(cls)) 1L else 0L)
        }
        m["html.add_class"] = WasmFunctionHandle { inst, args ->
            asElements(args[0].toInt())?.addClass(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.remove_class"] = WasmFunctionHandle { inst, args ->
            asElements(args[0].toInt())?.removeClass(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.base_uri"] = WasmFunctionHandle { _, args ->
            val el = asFirstElement(args[0].toInt()) ?: return@WasmFunctionHandle longArrayOf(-1L)
            longArrayOf(allocBuffer(el.baseUri().toByteArray()).toLong())
        }
        m["html.set_text"] = WasmFunctionHandle { inst, args ->
            asFirstElement(args[0].toInt())?.text(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.set_html"] = WasmFunctionHandle { inst, args ->
            asFirstElement(args[0].toInt())?.html(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.prepend"] = WasmFunctionHandle { inst, args ->
            asFirstElement(args[0].toInt())?.prepend(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.append"] = WasmFunctionHandle { inst, args ->
            asFirstElement(args[0].toInt())?.append(readStr(inst, args[1], args[2]))
            longArrayOf(0L)
        }
        m["html.remove"] = WasmFunctionHandle { _, args ->
            asElements(args[0].toInt())?.remove()
            longArrayOf(0L)
        }

        // -------- js / webview --------
        m["js.webview_create"] = WasmFunctionHandle { _, _ ->
            longArrayOf(allocResource(HostResource.WebViewSession()).toLong())
        }
        m["js.webview_load_html"] = WasmFunctionHandle { inst, args ->
            val session = resources[args[0].toInt()] as? HostResource.WebViewSession
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val htmlContent = if (args.size > 2) readStr(inst, args[1], args[2]) else ""
            val urlStr = if (args.size > 4) readStr(inst, args[3], args[4]) else ""
            session.html = htmlContent
            session.url = urlStr
            session.loaded = true
            longArrayOf(0L)
        }
        m["js.webview_load"] = WasmFunctionHandle { _, args ->
            val session = resources[args[0].toInt()] as? HostResource.WebViewSession
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val req = resources[args.getOrNull(1)?.toInt() ?: -1] as? HostResource.HttpReq
            if (req != null) {
                executeHttpRequest(req)
                session.url = req.responseUrl.ifBlank { req.url }
                session.html = req.responseBody?.decodeToString().orEmpty()
            }
            session.loaded = true
            longArrayOf(0L)
        }
        m["js.webview_wait_for_load"] = WasmFunctionHandle { _, args ->
            val session = resources[args.getOrNull(0)?.toInt() ?: -1] as? HostResource.WebViewSession
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            session.loaded = true
            longArrayOf(0L)
        }
        m["js.webview_eval"] = WasmFunctionHandle { inst, args ->
            val session = resources[args.getOrNull(0)?.toInt() ?: -1] as? HostResource.WebViewSession
                ?: return@WasmFunctionHandle longArrayOf(-1L)
            val jsCode = if (args.size > 2) readStr(inst, args[1], args[2]) else ""
            val evalOut = evaluateAidokuWebViewScript(session, jsCode)
            longArrayOf(allocBuffer(evalOut.toByteArray(Charsets.UTF_8)).toLong())
        }

        return m
    }

    private fun executeHttpRequest(req: HostResource.HttpReq): Int {
        if (req.url.isBlank()) return -9
        return try {
            val builder = Request.Builder().url(req.url)
            var hasUa = false
            var contentType: String? = null
            for ((k, v) in req.headers) {
                if (k.equals("User-Agent", true)) hasUa = true
                if (k.equals("Content-Type", true)) contentType = v
                builder.header(k, v)
            }
            if (!hasUa) {
                builder.header("User-Agent", KestrelCookieJar.getEffectiveUserAgent(req.url))
            }
            val method = req.method.uppercase(Locale.US)
            when (method) {
                "GET" -> builder.get()
                "HEAD" -> builder.head()
                "DELETE" -> {
                    val b = req.body?.toRequestBody(contentType?.toMediaTypeOrNull())
                    if (b != null) builder.delete(b) else builder.delete()
                }
                else -> {
                    val b = (req.body ?: ByteArray(0)).toRequestBody(contentType?.toMediaTypeOrNull())
                    builder.method(method, b)
                }
            }
            okHttpClient.newCall(builder.build()).execute().use { resp ->
                req.responseCode = resp.code
                req.responseUrl = resp.request.url.toString()
                val hdrs = LinkedHashMap<String, String>()
                for (name in resp.headers.names()) {
                    hdrs[name] = resp.headers.values(name).joinToString(", ")
                }
                req.responseHeaders = hdrs
                req.responseBody = resp.body?.bytes() ?: ByteArray(0)
                0
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Aidoku net.send failed for ${req.url}: ${t.message}")
            -10
        }
    }

    private fun adaptReturnArity(
        delegate: WasmFunctionHandle,
        fnType: FunctionType
    ): WasmFunctionHandle = WasmFunctionHandle { inst, args ->
        val raw = delegate.apply(inst, *args)
        val expected = fnType.returns().size
        when {
            expected == 0 -> null
            raw == null || raw.isEmpty() -> LongArray(expected) { idx ->
                if (fnType.returns()[idx] == ValType.I32) 0L else 0L
            }
            raw.size == expected -> raw
            else -> LongArray(expected) { idx -> raw.getOrElse(idx) { 0L } }
        }
    }

    private fun evaluateAidokuWebViewScript(session: HostResource.WebViewSession, script: String): String {
        val trimmed = script.trim()
        if (trimmed.isBlank()) return ""
        val doc = runCatching { Jsoup.parse(session.html, session.url.ifBlank { "https://localhost/" }) }.getOrNull()
        return when {
            trimmed == "document.body.innerText" || trimmed == "document.body.textContent" ->
                doc?.body()?.text().orEmpty()
            trimmed == "document.documentElement.innerHTML" || trimmed == "document.body.innerHTML" ->
                doc?.body()?.html().orEmpty()
            trimmed == "document.documentElement.outerHTML" ->
                doc?.outerHtml().orEmpty()
            trimmed == "window.location.href" || trimmed == "location.href" ->
                session.url
            trimmed == "document.cookie" ->
                session.url.toHttpUrlOrNull()?.let { httpUrl ->
                    KestrelCookieJar.loadForRequest(httpUrl).joinToString("; ") { "${it.name}=${it.value}" }
                }.orEmpty()
            trimmed == "navigator.userAgent" ->
                KestrelCookieJar.getEffectiveUserAgent(session.url.ifBlank { "https://localhost/" })
            trimmed.startsWith("document.querySelector") -> {
                val sel = Regex("document\\.querySelector(?:All)?\\([\"']([^\"']+)[\"']\\)")
                    .find(trimmed)?.groupValues?.getOrNull(1)
                val el = if (!sel.isNullOrBlank()) doc?.selectFirst(sel) else null
                when {
                    trimmed.contains(".href") -> el?.absUrl("href").orEmpty().ifBlank { el?.attr("href").orEmpty() }
                    trimmed.contains(".src") -> el?.absUrl("src").orEmpty().ifBlank { el?.attr("src").orEmpty() }
                    trimmed.contains(".innerHTML") -> el?.html().orEmpty()
                    else -> el?.text().orEmpty()
                }
            }
            else -> {
                // Attempt simple string/HTML literal extraction or DOM text fallback without crashing WASM
                doc?.body()?.text().orEmpty()
            }
        }
    }

    private fun parseAidokuDate(dateStr: String, format: String, locale: String, tz: String): Double {
        if (dateStr.isBlank() || format.isBlank()) return -5.0
        return try {
            val loc = if (locale.isNotBlank()) Locale.forLanguageTag(locale.replace('_', '-')) else Locale.US
            val sdf = SimpleDateFormat(format, loc)
            sdf.timeZone = when {
                tz.equals("current", true) || tz.isBlank() -> TimeZone.getDefault()
                else -> TimeZone.getTimeZone(tz)
            }
            val parsed = sdf.parse(dateStr) ?: return -5.0
            parsed.time / 1000.0
        } catch (_: Throwable) {
            -5.0
        }
    }

    private fun readEncodedResultBytes(inst: Instance, ptr: Int): ByteArray? {
        if (ptr <= 0) return null
        val mem = inst.memory()
        val totalLen = mem.readInt(ptr)
        if (totalLen == -1) {
            // AidokuError::Message format: [-1 (4B)][cap (4B)][totalLen (4B)][utf8 msg]
            val errLen = mem.readInt(ptr + 8)
            val msgLen = (errLen - 12).coerceAtLeast(0)
            val msg = if (msgLen > 0) mem.readString(ptr + 12, msgLen) else "Aidoku source error"
            runCatching { inst.export("free_result").apply(ptr.toLong()) }
            throw IllegalStateException(msg)
        }
        if (totalLen < 8) {
            runCatching { inst.export("free_result").apply(ptr.toLong()) }
            return null
        }
        val payloadLen = totalLen - 8
        val payload = if (payloadLen > 0) mem.readBytes(ptr + 8, payloadLen) else ByteArray(0)
        runCatching { inst.export("free_result").apply(ptr.toLong()) }
        return payload
    }

    private fun hasExport(inst: Instance, name: String): Boolean =
        runCatching { inst.export(name) != null }.getOrDefault(false)

    // ==================== Public High-Level Aidoku Operations ====================

    fun getPopularOrHome(page: Int, preferLatest: Boolean = false): AidokuPageResult = synchronized(lock) {
        val inst = ensureInstance()

        // 1. Try get_manga_list with listings from source.json or get_listings()
        if (hasExport(inst, "get_manga_list")) {
            val listings = getListingsInternal(inst)
            val chosen = if (preferLatest) {
                listings.firstOrNull { it.name.contains("latest", true) || it.id.contains("latest", true) || it.name.contains("recent", true) || it.name.contains("update", true) }
                    ?: listings.lastOrNull()
            } else {
                listings.firstOrNull { it.name.contains("popular", true) || it.id.contains("popular", true) || it.name.contains("trending", true) }
                    ?: listings.firstOrNull()
            }
            if (chosen != null) {
                val res = callGetMangaList(inst, chosen, page)
                if (res.entries.isNotEmpty()) return res
            }
        }

        // 2. Try get_home() (page 1) and extract manga from all home components
        if (page == 1 && hasExport(inst, "get_home")) {
            val homeEntries = callGetHome(inst)
            if (homeEntries.isNotEmpty()) {
                return AidokuPageResult(entries = homeEntries, hasNextPage = false)
            }
        }

        // 3. Fallback to get_search_manga_list(query = None, page = page, filters = [])
        if (hasExport(inst, "get_search_manga_list")) {
            return callSearchMangaList(inst, null, page)
        }

        AidokuPageResult(emptyList(), false)
    }

    fun search(query: String, page: Int): AidokuPageResult = synchronized(lock) {
        val inst = ensureInstance()
        if (!hasExport(inst, "get_search_manga_list")) return AidokuPageResult(emptyList(), false)
        callSearchMangaList(inst, query.takeIf { it.isNotBlank() }, page)
    }

    fun getMangaUpdate(mangaKey: String, title: String, needsDetails: Boolean, needsChapters: Boolean): AidokuManga? =
        synchronized(lock) {
            val inst = ensureInstance()
            if (!hasExport(inst, "get_manga_update")) return null
            val w = PostcardWriter()
            writeMangaStub(w, mangaKey, title)
            val mangaRid = allocBuffer(w.toByteArray())
            try {
                val res = inst.export("get_manga_update").apply(
                    mangaRid.toLong(),
                    if (needsDetails) 1L else 0L,
                    if (needsChapters) 1L else 0L
                )
                val ptr = res.firstOrNull()?.toInt() ?: return null
                val bytes = readEncodedResultBytes(inst, ptr) ?: return null
                PostcardReader(bytes).readManga()
            } finally {
                resources.remove(mangaRid)
            }
        }

    fun getPageList(mangaKey: String, chapterKey: String): List<AidokuPage> = synchronized(lock) {
        val inst = ensureInstance()
        if (!hasExport(inst, "get_page_list")) return emptyList()
        val mw = PostcardWriter()
        writeMangaStub(mw, mangaKey, "")
        val cw = PostcardWriter()
        writeChapterStub(cw, chapterKey)
        val mangaRid = allocBuffer(mw.toByteArray())
        val chapterRid = allocBuffer(cw.toByteArray())
        try {
            val res = inst.export("get_page_list").apply(mangaRid.toLong(), chapterRid.toLong())
            val ptr = res.firstOrNull()?.toInt() ?: return emptyList()
            val bytes = readEncodedResultBytes(inst, ptr) ?: return emptyList()
            val reader = PostcardReader(bytes)
            val count = reader.readVarint().toInt().coerceIn(0, 2000)
            val out = ArrayList<AidokuPage>(count)
            repeat(count) {
                reader.readPage()?.let { out.add(it) }
            }
            out
        } finally {
            resources.remove(mangaRid)
            resources.remove(chapterRid)
        }
    }

    private fun getListingsInternal(inst: Instance): List<AidokuListing> {
        val out = mutableListOf<AidokuListing>()
        // Read static listings from source.json
        val arr = sourceMeta.optJSONArray("listings")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { obj.optString("name") }
                val name = obj.optString("name").ifBlank { id }
                if (id.isNotBlank()) out.add(AidokuListing(id = id, name = name, kind = obj.optInt("kind", 0)))
            }
        }
        // Also try dynamic listings export
        if (out.isEmpty() && hasExport(inst, "get_listings")) {
            runCatching {
                val ptr = inst.export("get_listings").apply().firstOrNull()?.toInt() ?: return@runCatching
                val bytes = readEncodedResultBytes(inst, ptr) ?: return@runCatching
                val r = PostcardReader(bytes)
                val count = r.readVarint().toInt().coerceIn(0, 100)
                repeat(count) {
                    out.add(r.readListing())
                }
            }
        }
        return out
    }

    private fun callGetMangaList(inst: Instance, listing: AidokuListing, page: Int): AidokuPageResult {
        val w = PostcardWriter()
        w.writeString(listing.id)
        w.writeString(listing.name)
        w.writeVarint(listing.kind.toLong())
        val rid = allocBuffer(w.toByteArray())
        return try {
            val ptr = inst.export("get_manga_list").apply(rid.toLong(), page.toLong()).firstOrNull()?.toInt()
                ?: return AidokuPageResult(emptyList(), false)
            val bytes = readEncodedResultBytes(inst, ptr) ?: return AidokuPageResult(emptyList(), false)
            PostcardReader(bytes).readMangaPageResult()
        } finally {
            resources.remove(rid)
        }
    }

    private fun callSearchMangaList(inst: Instance, query: String?, page: Int): AidokuPageResult {
        val queryRid = if (query.isNullOrBlank()) -1 else allocBuffer(query.toByteArray(Charsets.UTF_8))
        val filtersRid = allocBuffer(byteArrayOf(0x00)) // Postcard Vec::new() (len 0)
        return try {
            val ptr = inst.export("get_search_manga_list")
                .apply(queryRid.toLong(), page.toLong(), filtersRid.toLong())
                .firstOrNull()?.toInt()
                ?: return AidokuPageResult(emptyList(), false)
            val bytes = readEncodedResultBytes(inst, ptr) ?: return AidokuPageResult(emptyList(), false)
            PostcardReader(bytes).readMangaPageResult()
        } finally {
            if (queryRid > 0) resources.remove(queryRid)
            resources.remove(filtersRid)
        }
    }

    private fun callGetHome(inst: Instance): List<AidokuManga> {
        partialHomeMangas.clear()
        val finalEntries = runCatching {
            val ptr = inst.export("get_home").apply().firstOrNull()?.toInt() ?: return@runCatching emptyList()
            val bytes = readEncodedResultBytes(inst, ptr) ?: return@runCatching emptyList()
            PostcardReader(bytes).readHomeLayoutMangas()
        }.getOrDefault(emptyList())
        val merged = LinkedHashMap<String, AidokuManga>()
        finalEntries.forEach { merged.putIfAbsent(it.key, it) }
        partialHomeMangas.values.forEach { merged.putIfAbsent(it.key, it) }
        return merged.values.toList()
    }

    fun getImageHeaders(url: String, contextMap: Map<String, String> = emptyMap()): Map<String, String> =
        synchronized(lock) {
            val inst = ensureInstance()
            if (!hasExport(inst, "get_image_request")) return emptyMap()
            val urlRid = allocBuffer(url.toByteArray(Charsets.UTF_8))
            val ctxRid = if (contextMap.isEmpty()) {
                -1
            } else {
                val w = PostcardWriter()
                w.writeVarint(contextMap.size.toLong())
                contextMap.forEach { (k, v) ->
                    w.writeString(k)
                    w.writeString(v)
                }
                allocBuffer(w.toByteArray())
            }
            try {
                val reqRid = inst.export("get_image_request")
                    .apply(urlRid.toLong(), ctxRid.toLong())
                    .firstOrNull()?.toInt() ?: return emptyMap()
                val req = resources[reqRid] as? HostResource.HttpReq ?: return emptyMap()
                val hdrs = LinkedHashMap(req.headers)
                resources.remove(reqRid)
                hdrs
            } catch (_: Throwable) {
                emptyMap()
            } finally {
                resources.remove(urlRid)
                if (ctxRid > 0) resources.remove(ctxRid)
            }
        }

    private fun writeMangaStub(w: PostcardWriter, key: String, title: String) {
        w.writeString(key)       // key: String
        w.writeString(title)     // title: String
        w.writeByte(0)           // cover: None
        w.writeByte(0)           // artists: None
        w.writeByte(0)           // authors: None
        w.writeByte(0)           // description: None
        w.writeByte(0)           // url: None
        w.writeByte(0)           // tags: None
        w.writeVarint(0)         // status: Unknown
        w.writeVarint(0)         // content_rating: Safe
        w.writeVarint(0)         // viewer: Unknown
        w.writeVarint(0)         // update_strategy: Always
        w.writeByte(0)           // next_update_time: None
        w.writeByte(0)           // chapters: None
    }

    private fun writeChapterStub(w: PostcardWriter, key: String) {
        w.writeString(key)       // key: String
        w.writeByte(0)           // title: None
        w.writeByte(0)           // chapter_number: None
        w.writeByte(0)           // volume_number: None
        w.writeByte(0)           // date_uploaded: None
        w.writeByte(0)           // scanlators: None
        w.writeByte(0)           // url: None
        w.writeByte(0)           // language: None
        w.writeByte(0)           // thumbnail: None
        w.writeBool(false)       // locked: false
    }

    // ==================== Postcard Wire Format Encoder / Decoder ====================

    private class PostcardWriter {
        private val out = ByteArrayOutputStream()

        fun writeByte(v: Int) = out.write(v and 0xFF)

        fun writeBool(v: Boolean) = writeByte(if (v) 1 else 0)

        fun writeVarint(v: Long) {
            var x = v
            while ((x and -0x80L) != 0L) {
                out.write(((x and 0x7FL) or 0x80L).toInt())
                x = x ushr 7
            }
            out.write((x and 0x7FL).toInt())
        }

        fun writeVarintSigned(v: Long) {
            val zigzag = (v shl 1) xor (v shr 63)
            writeVarint(zigzag)
        }

        fun writeF32(v: Float) {
            val bits = java.lang.Float.floatToRawIntBits(v)
            out.write(bits and 0xFF)
            out.write((bits ushr 8) and 0xFF)
            out.write((bits ushr 16) and 0xFF)
            out.write((bits ushr 24) and 0xFF)
        }

        fun writeString(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            writeVarint(b.size.toLong())
            out.write(b)
        }

        fun writeStringList(list: List<String>) {
            writeVarint(list.size.toLong())
            list.forEach { writeString(it) }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private class PostcardReader(private val data: ByteArray) {
        private var pos = 0

        fun readByte(): Int {
            if (pos >= data.size) error("Unexpected EOF in postcard")
            return data[pos++].toInt() and 0xFF
        }

        fun readBool(): Boolean = readByte() != 0

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                val b = readByte()
                result = result or ((b.toLong() and 0x7FL) shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }

        fun readVarintSigned(): Long {
            val raw = readVarint()
            return (raw ushr 1) xor -(raw and 1L)
        }

        fun readF32(): Float {
            if (pos + 4 > data.size) error("Unexpected EOF reading f32")
            val bits = ByteBuffer.wrap(data, pos, 4).order(ByteOrder.LITTLE_ENDIAN).int
            pos += 4
            return java.lang.Float.intBitsToFloat(bits)
        }

        fun readString(): String {
            val len = readVarint().toInt()
            if (len < 0 || pos + len > data.size) error("Invalid string length $len")
            val s = String(data, pos, len, Charsets.UTF_8)
            pos += len
            return s
        }

        fun <T> readOption(block: () -> T): T? = if (readBool()) block() else null

        fun <T> readVec(block: () -> T): List<T> {
            val len = readVarint().toInt().coerceIn(0, 5000)
            return List(len) { block() }
        }

        fun readStringMap(): Map<String, String> {
            val len = readVarint().toInt().coerceIn(0, 500)
            val map = LinkedHashMap<String, String>(len)
            repeat(len) {
                val k = readString()
                val v = readString()
                map[k] = v
            }
            return map
        }

        fun readListing(): AidokuListing {
            val id = readString()
            val name = readString()
            val kind = readVarint().toInt()
            return AidokuListing(id = id, name = name, kind = kind)
        }

        fun readChapter(): AidokuChapter {
            val key = readString()
            val title = readOption { readString() }
            val chapterNum = readOption { readF32() }
            val volumeNum = readOption { readF32() }
            val dateUploaded = readOption { readVarintSigned() }
            val scanlators = readOption { readVec { readString() } }.orEmpty()
            val url = readOption { readString() }
            val language = readOption { readString() }
            readOption { readString() } // thumbnail
            readBool() // locked
            return AidokuChapter(
                key = key,
                title = title,
                chapterNumber = chapterNum,
                volumeNumber = volumeNum,
                dateUploaded = dateUploaded,
                scanlators = scanlators,
                url = url,
                language = language
            )
        }

        fun readManga(): AidokuManga {
            val key = readString()
            val title = readString()
            val cover = readOption { readString() }
            val artists = readOption { readVec { readString() } }.orEmpty()
            val authors = readOption { readVec { readString() } }.orEmpty()
            val description = readOption { readString() }
            val url = readOption { readString() }
            val tags = readOption { readVec { readString() } }.orEmpty()
            val status = readVarint().toInt()
            readVarint() // content_rating
            readVarint() // viewer
            readVarint() // update_strategy
            readOption { readVarintSigned() } // next_update_time
            val chapters = readOption { readVec { readChapter() } }.orEmpty()
            return AidokuManga(
                key = key,
                title = title,
                cover = cover,
                artists = artists,
                authors = authors,
                description = description,
                url = url,
                tags = tags,
                status = status,
                chapters = chapters
            )
        }

        fun readMangaPageResult(): AidokuPageResult {
            val entries = readVec { readManga() }
            val hasNext = readBool()
            return AidokuPageResult(entries = entries, hasNextPage = hasNext)
        }

        fun readPage(): AidokuPage? {
            val variant = readVarint().toInt()
            var url: String? = null
            var text: String? = null
            val headers = LinkedHashMap<String, String>()
            when (variant) {
                0 -> { // PageContent::Url(String, Option<HashMap<String, String>>)
                    url = readString()
                    val ctx = readOption { readStringMap() }
                    if (ctx != null) {
                        ctx["Referer"]?.let { headers["Referer"] = it }
                        ctx["referer"]?.let { headers["Referer"] = it }
                    }
                }
                1 -> { // PageContent::Text(String)
                    text = readString()
                }
                2 -> { // PageContent::Image(ImageRef { rid: i32 })
                    readVarintSigned()
                }
                3 -> { // PageContent::Zip(String, String)
                    url = readString()
                    readString()
                }
                else -> error("Unknown PageContent variant $variant")
            }
            readOption { readString() } // thumbnail
            readBool() // has_description
            readOption { readString() } // description
            return if (!url.isNullOrBlank() || !text.isNullOrBlank()) {
                AidokuPage(url = url, text = text, headers = headers)
            } else {
                null
            }
        }

        fun readHomePartialResultMangas(): List<AidokuManga> {
            return runCatching {
                when (readVarint().toInt()) {
                    0 -> readHomeLayoutMangas()
                    1 -> {
                        val out = LinkedHashMap<String, AidokuManga>()
                        readHomeComponentInto(out)
                        out.values.toList()
                    }
                    else -> emptyList()
                }
            }.getOrDefault(emptyList())
        }

        fun readHomeLayoutMangas(): List<AidokuManga> {
            val out = LinkedHashMap<String, AidokuManga>()
            val compCount = readVarint().toInt().coerceIn(0, 200)
            repeat(compCount) {
                if (!readHomeComponentInto(out)) return out.values.toList()
            }
            return out.values.toList()
        }

        private fun readHomeComponentInto(out: LinkedHashMap<String, AidokuManga>): Boolean {
            readOption { readString() }
            readOption { readString() }
            when (readVarint().toInt()) {
                0 -> {
                    val links = readVec { readLink() }
                    links.forEach { it?.let { m -> out.putIfAbsent(m.key, m) } }
                    readOption { readF32() }
                    readOption { readVarintSigned() }
                    readOption { readVarintSigned() }
                }
                1 -> {
                    val entries = readVec { readManga() }
                    entries.forEach { out.putIfAbsent(it.key, it) }
                    readOption { readF32() }
                }
                2 -> {
                    val links = readVec { readLink() }
                    links.forEach { it?.let { m -> out.putIfAbsent(m.key, m) } }
                    readOption { readListing() }
                }
                3 -> {
                    readBool()
                    readOption { readVarintSigned() }
                    val links = readVec { readLink() }
                    links.forEach { it?.let { m -> out.putIfAbsent(m.key, m) } }
                    readOption { readListing() }
                }
                4 -> {
                    readOption { readVarintSigned() }
                    val pairs = readVec {
                        val m = readManga()
                        readChapter()
                        m
                    }
                    pairs.forEach { out.putIfAbsent(it.key, it) }
                    readOption { readListing() }
                }
                5 -> {
                    val filterCount = readVarint().toInt().coerceIn(0, 200)
                    repeat(filterCount) {
                        readString()
                        readOption {
                            val fvCount = readVarint().toInt().coerceIn(0, 200)
                            repeat(fvCount) { skipFilterValue() }
                        }
                    }
                }
                6 -> {
                    val links = readVec { readLink() }
                    links.forEach { it?.let { m -> out.putIfAbsent(m.key, m) } }
                }
                else -> return false
            }
            return true
        }

        private fun skipFilterValue() {
            when (readVarint().toInt()) {
                0 -> { readString(); readString() }
                1 -> { readString(); readVarintSigned(); readVarintSigned() }
                2 -> { readString(); readVarintSigned() }
                3 -> { readString(); readString() }
                4 -> { readString(); readVec { readString() }; readVec { readString() } }
                5 -> { readString(); readOption { readF32() }; readOption { readF32() } }
                else -> error("Unknown FilterValue variant")
            }
        }

        private fun readLink(): AidokuManga? {
            val title = readString()
            val subtitle = readOption { readString() }
            val imageUrl = readOption { readString() }
            val value = readOption {
                when (readVarint().toInt()) {
                    0 -> { readString(); null } // Url
                    1 -> { readListing(); null } // Listing
                    2 -> readManga() // Manga
                    else -> null
                }
            }
            return value?.copy(
                title = value.title.ifBlank { title },
                cover = value.cover ?: imageUrl,
                description = value.description ?: subtitle
            )
        }
    }

    companion object {
        private const val TAG = "AidokuWasmRuntime"
    }
}
