// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.legado

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.mozilla.javascript.Context
import org.mozilla.javascript.ScriptableObject
import java.net.URI
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LegadoRuleSearch(
    val bookList: String? = null,
    val name: String? = null,
    val author: String? = null,
    val intro: String? = null,
    val kind: String? = null,
    val lastChapter: String? = null,
    val coverUrl: String? = null,
    val bookUrl: String? = null
)

@Serializable
data class LegadoRuleBookInfo(
    val init: String? = null,
    val name: String? = null,
    val author: String? = null,
    val intro: String? = null,
    val kind: String? = null,
    val coverUrl: String? = null,
    val tocUrl: String? = null
)

@Serializable
data class LegadoRuleToc(
    val chapterList: String? = null,
    val chapterName: String? = null,
    val chapterUrl: String? = null,
    val nextTocUrl: String? = null
)

@Serializable
data class LegadoRuleContent(
    val content: String? = null,
    val nextContentUrl: String? = null,
    val replaceRegex: String? = null
)

@Serializable
data class LegadoBookSource(
    val bookSourceUrl: String,
    val bookSourceName: String,
    val bookSourceGroup: String? = null,
    val bookSourceType: Int = 0, // 0 = Text Novel, 1 = Audio, 2 = Image
    val enabled: Boolean = true,
    val header: String? = null,
    val searchUrl: String? = null,
    val exploreUrl: String? = null,
    val ruleSearch: LegadoRuleSearch? = null,
    val ruleExplore: LegadoRuleSearch? = null,
    val ruleBookInfo: LegadoRuleBookInfo? = null,
    val ruleToc: LegadoRuleToc? = null,
    val ruleContent: LegadoRuleContent? = null
)

data class LegadoSearchBook(
    val name: String,
    val bookUrl: String,
    val author: String? = null,
    val intro: String? = null,
    val coverUrl: String? = null
)

data class LegadoBookDetail(
    val name: String,
    val author: String? = null,
    val intro: String? = null,
    val coverUrl: String? = null,
    val genres: List<String> = emptyList(),
    val tocUrl: String
)

data class LegadoChapter(
    val name: String,
    val url: String
)

/**
 * Full Legado 3.0 BookSource execution engine.
 * Supports Legado's CSS selector chains (`tag.div@class.item@tag.a@text`), `@css:`,
 * JSONPath (`$.data.list[*]`), `##regex##replacement`, `||` fallback, `&&` concatenation,
 * POST/GET URL option blocks `,{"method":"POST","body":"..."}`, and inline `@js:` / `<js>...</js>`.
 */
@Singleton
class LegadoRuleEngine @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun explore(source: LegadoBookSource, page: Int = 1): List<LegadoSearchBook> =
        withContext(Dispatchers.IO) {
            val rawExplore = source.exploreUrl.orEmpty().trim()
            if (rawExplore.isBlank()) {
                return@withContext search(source, "a", page)
            }
            val firstEntryUrl = parseFirstExploreUrl(rawExplore) ?: return@withContext emptyList()
            val rule = source.ruleExplore ?: source.ruleSearch ?: return@withContext emptyList()
            val html = fetchUrlSpec(source, firstEntryUrl.replace("{{page}}", page.toString()))
            extractBookList(source, html, rule)
        }

    suspend fun search(source: LegadoBookSource, query: String, page: Int = 1): List<LegadoSearchBook> =
        withContext(Dispatchers.IO) {
            val searchSpec = source.searchUrl ?: return@withContext emptyList()
            val rule = source.ruleSearch ?: return@withContext emptyList()
            val encodedKey = URLEncoder.encode(query, "UTF-8")
            val expanded = searchSpec
                .replace("{{key}}", encodedKey)
                .replace("{{page}}", page.toString())
            val html = fetchUrlSpec(source, expanded)
            extractBookList(source, html, rule)
        }

    suspend fun getBookDetail(source: LegadoBookSource, bookUrl: String, fallbackName: String): LegadoBookDetail =
        withContext(Dispatchers.IO) {
            val resolvedUrl = resolveUrl(source.bookSourceUrl, bookUrl)
            val html = fetchUrlSpec(source, resolvedUrl)
            val rule = source.ruleBookInfo
            val name = evaluateString(html, rule?.name, resolvedUrl).ifBlank { fallbackName }
            val author = evaluateString(html, rule?.author, resolvedUrl).ifBlank { null }
            val intro = evaluateString(html, rule?.intro, resolvedUrl).ifBlank { null }
            val cover = evaluateString(html, rule?.coverUrl, resolvedUrl).takeIf { it.isNotBlank() }
                ?.let { resolveUrl(resolvedUrl, it) }
            val genres = evaluateString(html, rule?.kind, resolvedUrl)
                .split(',', '/', '|', '\n')
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val tocUrlRaw = evaluateString(html, rule?.tocUrl, resolvedUrl)
            val tocUrl = if (tocUrlRaw.isNotBlank()) resolveUrl(resolvedUrl, tocUrlRaw) else resolvedUrl
            LegadoBookDetail(
                name = name,
                author = author,
                intro = intro,
                coverUrl = cover,
                genres = genres,
                tocUrl = tocUrl
            )
        }

    suspend fun getChapters(source: LegadoBookSource, tocUrl: String): List<LegadoChapter> =
        withContext(Dispatchers.IO) {
            val rule = source.ruleToc ?: return@withContext emptyList()
            val chapters = mutableListOf<LegadoChapter>()
            val visited = mutableSetOf<String>()
            var currentUrl: String? = resolveUrl(source.bookSourceUrl, tocUrl)
            var pageGuard = 0

            while (!currentUrl.isNullOrBlank() && currentUrl !in visited && pageGuard < 20) {
                visited.add(currentUrl)
                pageGuard++
                val body = fetchUrlSpec(source, currentUrl)
                val items = extractNodes(body, rule.chapterList)
                for (node in items) {
                    val chName = evaluateNodeString(node, rule.chapterName, currentUrl).trim()
                    val chUrlRaw = evaluateNodeString(node, rule.chapterUrl, currentUrl).trim()
                    if (chName.isNotBlank() && chUrlRaw.isNotBlank()) {
                        chapters.add(LegadoChapter(name = chName, url = resolveUrl(currentUrl, chUrlRaw)))
                    }
                }
                val nextRaw = evaluateString(body, rule.nextTocUrl, currentUrl).trim()
                currentUrl = nextRaw.takeIf { it.isNotBlank() }?.let { resolveUrl(currentUrl, it) }
            }
            chapters
        }

    suspend fun getChapterText(source: LegadoBookSource, chapterUrl: String): List<String> =
        withContext(Dispatchers.IO) {
            val rule = source.ruleContent ?: return@withContext emptyList()
            val fullText = StringBuilder()
            val visited = mutableSetOf<String>()
            var currentUrl: String? = resolveUrl(source.bookSourceUrl, chapterUrl)
            var pageGuard = 0

            while (!currentUrl.isNullOrBlank() && currentUrl !in visited && pageGuard < 10) {
                visited.add(currentUrl)
                pageGuard++
                val body = fetchUrlSpec(source, currentUrl)
                var chunk = evaluateString(body, rule.content, currentUrl)
                if (!rule.replaceRegex.isNullOrBlank()) {
                    chunk = applyLegadoRegex(chunk, rule.replaceRegex)
                }
                if (chunk.isNotBlank()) {
                    if (fullText.isNotEmpty()) fullText.append("\n\n")
                    fullText.append(chunk)
                }
                val nextRaw = evaluateString(body, rule.nextContentUrl, currentUrl).trim()
                currentUrl = nextRaw.takeIf { it.isNotBlank() }?.let { resolveUrl(currentUrl, it) }
            }

            val cleaned = Jsoup.parse(fullText.toString().replace("<br>", "\n", ignoreCase = true))
                .wholeText()
            cleaned.split(Regex("""\r?\n+"""))
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }

    private fun extractBookList(
        source: LegadoBookSource,
        body: String,
        rule: LegadoRuleSearch
    ): List<LegadoSearchBook> {
        val nodes = extractNodes(body, rule.bookList)
        return nodes.mapNotNull { node ->
            val name = evaluateNodeString(node, rule.name, source.bookSourceUrl).trim()
            val urlRaw = evaluateNodeString(node, rule.bookUrl, source.bookSourceUrl).trim()
            if (name.isBlank() || urlRaw.isBlank()) return@mapNotNull null
            val cover = evaluateNodeString(node, rule.coverUrl, source.bookSourceUrl).trim()
                .takeIf { it.isNotBlank() }
                ?.let { resolveUrl(source.bookSourceUrl, it) }
            LegadoSearchBook(
                name = name,
                bookUrl = resolveUrl(source.bookSourceUrl, urlRaw),
                author = evaluateNodeString(node, rule.author, source.bookSourceUrl).trim().ifBlank { null },
                intro = evaluateNodeString(node, rule.intro, source.bookSourceUrl).trim().ifBlank { null },
                coverUrl = cover
            )
        }
    }

    private fun fetchUrlSpec(source: LegadoBookSource, rawSpec: String): String {
        val (urlPart, optJson) = splitUrlAndOptions(rawSpec)
        val fullUrl = resolveUrl(source.bookSourceUrl, urlPart.trim())
        val headers = parseHeadersJson(source.header).toMutableMap()
        if (!headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) {
            headers["User-Agent"] = DEFAULT_UA
        }
        var method = "GET"
        var bodyStr: String? = null
        if (!optJson.isNullOrBlank()) {
            runCatching {
                val obj = json.parseToJsonElement(optJson) as? JsonObject
                (obj?.get("method") as? JsonPrimitive)?.contentOrNull?.let { method = it.uppercase() }
                (obj?.get("body") as? JsonPrimitive)?.contentOrNull?.let { bodyStr = it }
                (obj?.get("headers") as? JsonObject)?.forEach { (k, v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.let { headers[k] = it }
                }
            }
        }
        val reqBuilder = Request.Builder().url(fullUrl).headers(headers.toHeaders())
        if (method == "POST") {
            val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                ?: if (bodyStr?.trimStart()?.startsWith("{") == true) "application/json; charset=utf-8"
                else "application/x-www-form-urlencoded; charset=utf-8"
            reqBuilder.post((bodyStr ?: "").toRequestBody(contentType.toMediaTypeOrNull()))
        } else {
            reqBuilder.get()
        }
        return okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            resp.body?.string().orEmpty()
        }
    }

    private sealed interface RuleNode {
        data class Html(val element: Element) : RuleNode
        data class JsonNode(val element: JsonElement) : RuleNode
    }

    private fun extractNodes(body: String, ruleRaw: String?): List<RuleNode> {
        val rule = ruleRaw?.trim().orEmpty()
        if (rule.isBlank()) return emptyList()
        if (rule.startsWith("$.") || rule.startsWith("$[") || body.trimStart().startsWith("{") || body.trimStart().startsWith("[")) {
            val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
            if (parsed != null) {
                val resolved = resolveJsonPathList(parsed, rule.removePrefix("$."))
                if (resolved.isNotEmpty()) return resolved.map { RuleNode.JsonNode(it) }
            }
        }
        val doc = Jsoup.parse(body)
        val css = convertLegadoRuleToCss(rule).first
        return runCatching { doc.select(css).map { RuleNode.Html(it) } }.getOrDefault(emptyList())
    }

    private fun evaluateString(body: String, ruleRaw: String?, baseUrl: String): String {
        val trimmed = body.trimStart()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val el = runCatching { json.parseToJsonElement(body) }.getOrNull()
            if (el != null) {
                return evaluateNodeString(RuleNode.JsonNode(el), ruleRaw, baseUrl)
            }
        }
        val doc = Jsoup.parse(body, baseUrl)
        return evaluateNodeString(RuleNode.Html(doc), ruleRaw, baseUrl)
    }

    private fun evaluateNodeString(node: RuleNode, ruleRaw: String?, baseUrl: String): String {
        if (ruleRaw.isNullOrBlank()) return ""
        val (baseRule, jsSnippet) = extractInlineJs(ruleRaw)
        val alternatives = baseRule.split("||")
        var result = ""
        for (alt in alternatives) {
            val combinedParts = alt.split("&&").map { part ->
                evalSingleRule(node, part.trim())
            }.filter { it.isNotBlank() }
            if (combinedParts.isNotEmpty()) {
                result = combinedParts.joinToString("\n")
                break
            }
        }
        if (!jsSnippet.isNullOrBlank()) {
            result = evalInlineJs(jsSnippet, result, baseUrl)
        }
        return result
    }

    private fun evalSingleRule(node: RuleNode, singleRule: String): String {
        if (singleRule.isBlank()) return ""
        val regexParts = singleRule.split("##")
        val selectorPart = regexParts[0].trim()
        val rawValue = when (node) {
            is RuleNode.JsonNode -> {
                val cleanPath = selectorPart.removePrefix("$.")
                val matches = resolveJsonPathList(node.element, cleanPath)
                matches.joinToString("\n") { el ->
                    when (el) {
                        is JsonPrimitive -> el.contentOrNull.orEmpty()
                        else -> el.toString()
                    }
                }
            }
            is RuleNode.Html -> {
                val (css, extractor) = convertLegadoRuleToCss(selectorPart)
                val targetElements = if (css.isBlank()) listOf(node.element) else runCatching {
                    node.element.select(css)
                }.getOrDefault(emptyList())
                if (targetElements.isEmpty()) "" else when (extractor) {
                    "text", "" -> targetElements.joinToString("\n") { it.text() }
                    "textNodes" -> targetElements.joinToString("\n") { el ->
                        el.textNodes().joinToString("\n") { it.text().trim() }
                    }
                    "html", "outerHtml" -> targetElements.joinToString("\n") { it.html() }
                    else -> targetElements.first().attr(extractor).ifBlank {
                        targetElements.first().absUrl(extractor)
                    }
                }
            }
        }
        return if (regexParts.size >= 2) {
            val pattern = regexParts[1]
            val replacement = regexParts.getOrNull(2).orEmpty()
            runCatching { rawValue.replace(Regex(pattern), replacement) }.getOrDefault(rawValue)
        } else {
            rawValue
        }
    }

    private fun convertLegadoRuleToCss(rawRule: String): Pair<String, String> {
        val rule = rawRule.trim().removePrefix("@css:").trim()
        val tokens = rule.split("@")
        val cssSegments = mutableListOf<String>()
        var extractor = "text"

        tokens.forEachIndexed { idx, rawToken ->
            val token = rawToken.trim()
            val isLast = idx == tokens.lastIndex
            if (isLast && token in setOf("text", "html", "outerHtml", "textNodes", "href", "src", "data-src", "content", "title", "alt")) {
                extractor = token
                return@forEachIndexed
            }
            val cleaned = token.substringBefore('.')
            when {
                token.startsWith("class.") -> {
                    val cls = token.removePrefix("class.").substringBefore('.').trim().replace(" ", ".")
                    cssSegments.add(".$cls")
                }
                token.startsWith("id.") -> {
                    val id = token.removePrefix("id.").substringBefore('.').trim()
                    cssSegments.add("#$id")
                }
                token.startsWith("tag.") -> {
                    val tag = token.removePrefix("tag.").substringBefore('.').trim()
                    cssSegments.add(tag)
                }
                token.startsWith("text.") -> {
                    val needle = token.removePrefix("text.").trim()
                    cssSegments.add(":contains($needle)")
                }
                token.isNotBlank() && cleaned.isNotBlank() -> cssSegments.add(token)
            }
        }
        return cssSegments.joinToString(" ") to extractor
    }

    private fun resolveJsonPathList(root: JsonElement, path: String): List<JsonElement> {
        if (path.isBlank() || path == "$") return listOf(root)
        var current = listOf(root)
        val segments = path.split('.').filter { it.isNotBlank() }
        for (seg in segments) {
            val clean = seg.removeSuffix("[*]").removeSuffix("[]")
            val next = mutableListOf<JsonElement>()
            for (item in current) {
                when (item) {
                    is JsonObject -> {
                        val child = item[clean] ?: continue
                        if (child is JsonArray && (seg.endsWith("[*]") || seg.endsWith("[]"))) {
                            next.addAll(child)
                        } else if (child is JsonArray) {
                            next.addAll(child)
                        } else {
                            next.add(child)
                        }
                    }
                    is JsonArray -> {
                        item.forEach { arrItem ->
                            if (arrItem is JsonObject) {
                                arrItem[clean]?.let { next.add(it) }
                            }
                        }
                    }
                    else -> Unit
                }
            }
            current = next
        }
        return current
    }

    private fun extractInlineJs(rule: String): Pair<String, String?> {
        val jsTagRegex = Regex("""<js>([\s\S]*?)</js>""", RegexOption.IGNORE_CASE)
        jsTagRegex.find(rule)?.let { m ->
            return rule.replace(m.value, "").trim() to m.groupValues[1].trim()
        }
        val atJsIndex = rule.indexOf("@js:")
        if (atJsIndex >= 0) {
            return rule.substring(0, atJsIndex).trim() to rule.substring(atJsIndex + 4).trim()
        }
        return rule to null
    }

    private fun evalInlineJs(jsCode: String, resultInput: String, baseUrl: String): String {
        val cx = Context.enter()
        return try {
            cx.optimizationLevel = -1
            cx.languageVersion = Context.VERSION_ES6
            val scope = cx.initStandardObjects()
            ScriptableObject.putProperty(scope, "result", resultInput)
            ScriptableObject.putProperty(scope, "baseUrl", baseUrl)
            cx.evaluateString(scope, jsCode, "legado_inline.js", 1, null)?.toString() ?: resultInput
        } catch (_: Throwable) {
            resultInput
        } finally {
            Context.exit()
        }
    }

    private fun applyLegadoRegex(text: String, replaceRegex: String): String {
        var out = text
        replaceRegex.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split("##")
            val pattern = parts[0]
            val replacement = parts.getOrNull(1).orEmpty()
            runCatching { out = out.replace(Regex(pattern), replacement) }
        }
        return out
    }

    private fun parseFirstExploreUrl(exploreUrl: String): String? {
        if (exploreUrl.startsWith("[")) {
            val arr = runCatching { json.parseToJsonElement(exploreUrl) as? JsonArray }.getOrNull()
            val firstObj = arr?.firstOrNull() as? JsonObject
            return (firstObj?.get("url") as? JsonPrimitive)?.contentOrNull
        }
        val firstLine = exploreUrl.lines().firstOrNull { "::" in it } ?: return exploreUrl.lines().firstOrNull()
        return firstLine.substringAfter("::").trim()
    }

    private fun splitUrlAndOptions(rawSpec: String): Pair<String, String?> {
        val idx = rawSpec.indexOf(",{")
        return if (idx > 0) {
            rawSpec.substring(0, idx) to rawSpec.substring(idx + 1)
        } else {
            rawSpec to null
        }
    }

    private fun parseHeadersJson(headerRaw: String?): Map<String, String> {
        if (headerRaw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = json.parseToJsonElement(headerRaw) as? JsonObject ?: return emptyMap()
            obj.entries.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun resolveUrl(baseUrl: String, target: String): String {
        if (target.startsWith("http://") || target.startsWith("https://")) return target
        if (target.startsWith("//")) return "https:$target"
        return runCatching { URI(baseUrl).resolve(target).toString() }.getOrDefault(target)
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Kestrel) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
