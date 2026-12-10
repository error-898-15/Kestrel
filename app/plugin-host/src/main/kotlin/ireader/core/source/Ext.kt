@file:Suppress("unused")
package ireader.core.source

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request

inline fun <reified T> Iterable<*>.findInstance(): T? = find { it is T } as? T

suspend fun HttpResponse.asJsoup(html: String? = null): Document =
    Ksoup.parse(html ?: this.bodyAsText(), request.url.toString())

fun String.asJsoup(html: String? = null): Document =
    Ksoup.parse(html ?: this)

fun Document.selectFirstOrNull(selector: String): Element? =
    runCatching { this.selectFirst(selector) }.getOrNull()

fun Document.selectFirstAny(vararg selectors: String): Element? {
    for (selector in selectors) {
        val el = runCatching { this.selectFirst(selector) }.getOrNull()
        if (el != null) return el
    }
    return null
}

fun Element.textNormalized(): String =
    this.text().replace(Regex("\\s+"), " ").trim()

fun Element.attrOrText(attr: String): String {
    val v = this.attr(attr)
    return if (v.isNotBlank()) v else this.text()
}

fun Element.attrOrNull(attr: String): String? =
    this.attr(attr).takeIf { it.isNotBlank() }
