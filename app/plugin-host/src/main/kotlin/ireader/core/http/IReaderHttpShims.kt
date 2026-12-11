@file:Suppress("unused")
@file:JvmName("DEFAULT_USER_AGENTKt")

package ireader.core.http

import com.hikari.app.net.Http
import com.kestrel.core.network.KestrelCookieJar
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit

const val DEFAULT_USER_AGENT: String =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

/**
 * Thrown when a site enforces an interactive Cloudflare / Turnstile / Captcha check that
 * headless WebView could not clear automatically, prompting Kestrel's UI to offer Open in WebView.
 */
class IReaderCloudflareException(
    val targetUrl: String,
    message: String = "Captcha error, please open in webview ($targetUrl)"
) : IOException(message)

open class BrowserEngine {
    open suspend fun fetch(
        url: String,
        selector: String? = null,
        headers: Map<String, String> = emptyMap(),
        timeout: Long = 50000L,
        userAgent: String = DEFAULT_USER_AGENT,
    ): BrowserResult = BrowserResult(responseBody = "", cookies = emptyList())
}

data class BrowserResult(
    val responseBody: String = "",
    val cookies: List<String> = emptyList(),
    val statusCode: Int = 200,
)

open class NetworkConfig(
    open val userAgent: String = DEFAULT_USER_AGENT,
    open val connectTimeoutSeconds: Long = 10L,
    open val readTimeoutSeconds: Long = 15L,
)

open class SSLConfiguration
open class CookieSynchronizer

interface CloudflareBypassHandler {
    suspend fun bypass(url: String, headers: Map<String, String> = emptyMap()): String? = null
}

object NoOpCloudflareBypassHandler : CloudflareBypassHandler

interface HttpClientsInterface {
    val browser: BrowserEngine
    val default: HttpClient
    val cloudflareClient: HttpClient
    val config: NetworkConfig
    val sslConfig: SSLConfiguration
    val cookieSynchronizer: CookieSynchronizer
    val cloudflareBypassHandler: CloudflareBypassHandler
        get() = NoOpCloudflareBypassHandler
}

/**
 * Kestrel implementation of IReader's [HttpClientsInterface] backed by Kestrel's
 * shared [OkHttpClient] (with synced WebView cookies, DoH DNS, and Cloudflare WebView bypass)
 * via Ktor's OkHttp engine.
 */
class KestrelIReaderHttpClients(
    private val okHttpClient: OkHttpClient
) : HttpClientsInterface {

    private val sharedJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override val browser: BrowserEngine = object : BrowserEngine() {
        override suspend fun fetch(
            url: String,
            selector: String?,
            headers: Map<String, String>,
            timeout: Long,
            userAgent: String
        ): BrowserResult {
            val effectiveHeaders = LinkedHashMap<String, String>(headers)
            if (effectiveHeaders.keys.none { it.equals("User-Agent", ignoreCase = true) }) {
                effectiveHeaders["User-Agent"] = userAgent.ifBlank { DEFAULT_USER_AGENT }
            }
            val rendered = Http.renderPageForWaf(
                url = url,
                headers = effectiveHeaders,
                timeoutMs = timeout.coerceIn(8_000L, 22_000L)
            )
            val finalUrl = rendered.finalUrl.ifBlank { url }
            KestrelCookieJar.syncFromWebView(finalUrl, rendered.userAgent, rendered.cookies)
            if (finalUrl != url) {
                KestrelCookieJar.syncFromWebView(url, rendered.userAgent, rendered.cookies)
            }
            val cookieList = rendered.cookies
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (rendered.html.isNotBlank()) {
                return BrowserResult(
                    responseBody = rendered.html,
                    cookies = cookieList,
                    statusCode = 200
                )
            }
            val reqBuilder = Request.Builder().url(url)
            effectiveHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
            return runCatching {
                configuredOkHttp.newCall(reqBuilder.build()).execute().use { resp ->
                    BrowserResult(
                        responseBody = resp.body?.string().orEmpty(),
                        cookies = resp.headers("Set-Cookie"),
                        statusCode = resp.code
                    )
                }
            }.getOrDefault(BrowserResult(statusCode = 503))
        }
    }

    override val cloudflareBypassHandler: CloudflareBypassHandler = object : CloudflareBypassHandler {
        override suspend fun bypass(url: String, headers: Map<String, String>): String? {
            val rendered = Http.renderPageForWaf(url = url, headers = headers, timeoutMs = 18_000L)
            val finalUrl = rendered.finalUrl.ifBlank { url }
            KestrelCookieJar.syncFromWebView(finalUrl, rendered.userAgent, rendered.cookies)
            if (finalUrl != url) {
                KestrelCookieJar.syncFromWebView(url, rendered.userAgent, rendered.cookies)
            }
            return rendered.html.takeIf { it.isNotBlank() && !isWafChallengeHtml(it) }
        }
    }

    /**
     * Ensures every IReader request uses the exact WebView User-Agent whenever Cloudflare cookies
     * were solved for that host (preventing 403 rejection when plugins hardcode Chrome/104 or 126).
     */
    private val userAgentConsistencyInterceptor = Interceptor { chain ->
        val req = chain.request()
        val urlStr = req.url.toString()
        val solvedUa = KestrelCookieJar.getUserAgentForHost(urlStr)
        val existingUa = req.header("User-Agent")
        val targetUa = when {
            solvedUa != null -> solvedUa
            existingUa.isNullOrBlank() || existingUa == DEFAULT_USER_AGENT ->
                KestrelCookieJar.getEffectiveUserAgent(urlStr)
            else -> existingUa
        }
        val updated = if (targetUa != existingUa) {
            req.newBuilder().header("User-Agent", targetUa).build()
        } else {
            req
        }
        chain.proceed(updated)
    }

    private val configuredOkHttp: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(32, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor(userAgentConsistencyInterceptor)
            .build()
    }

    private val cloudflareInterceptor = Interceptor { chain ->
        val req = chain.request()
        val resp = chain.proceed(req)
        val status = resp.code
        val contentType = resp.header("Content-Type").orEmpty().lowercase()
        val isHtmlLike = contentType.isBlank() || "html" in contentType || "text" in contentType
        val isCfStatus = status == 403 || status == 503 || status == 429
        val peekBody = if (isHtmlLike) {
            runCatching { resp.peekBody(12_288L).string() }.getOrDefault("")
        } else {
            ""
        }
        val hasCfHeader = !resp.header("cf-mitigated").isNullOrBlank() ||
            (isCfStatus && resp.header("Server").orEmpty().contains("cloudflare", ignoreCase = true))
        val contentLength = resp.body?.contentLength() ?: -1L
        val isWafBody = if (status in 200..299 && contentLength > 24_576L) {
            // Large HTTP 200 content pages are only WAF interstitials if their <title> or hard challenge form matches.
            isWafChallengeHtml(peekBody)
        } else {
            isWafChallengeHtml(peekBody)
        }
        if (!hasCfHeader && !isWafBody && !(isCfStatus && isHtmlLike)) {
            return@Interceptor resp
        }

        val url = req.url.toString()
        val isGet = req.method.equals("GET", ignoreCase = true)
        val wafTargetUrl = if (isGet) {
            url
        } else {
            req.header("Referer")?.takeIf { it.startsWith("http", ignoreCase = true) }
                ?: "${req.url.scheme}://${req.url.host}/"
        }

        val reqHeaders = LinkedHashMap<String, String>()
        for (i in 0 until req.headers.size) {
            val name = req.headers.name(i)
            if (!name.equals("User-Agent", ignoreCase = true) && !name.equals("Cookie", ignoreCase = true)) {
                reqHeaders[name] = req.headers.value(i)
            }
        }
        val rendered = runCatching {
            runBlocking { Http.renderPageForWaf(url = wafTargetUrl, headers = reqHeaders, timeoutMs = 18_000L) }
        }.getOrNull()

        if (rendered != null) {
            val finalUrl = rendered.finalUrl.ifBlank { wafTargetUrl }
            KestrelCookieJar.syncFromWebView(finalUrl, rendered.userAgent, rendered.cookies)
            if (finalUrl != wafTargetUrl) {
                KestrelCookieJar.syncFromWebView(wafTargetUrl, rendered.userAgent, rendered.cookies)
            }
            if (wafTargetUrl != url) {
                KestrelCookieJar.syncFromWebView(url, rendered.userAgent, rendered.cookies)
            }

            if (isGet && rendered.html.isNotBlank() && !isWafChallengeHtml(rendered.html)) {
                resp.close()
                return@Interceptor Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", "text/html; charset=utf-8")
                    .body(rendered.html.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .build()
            }

            // For POST AJAX requests (e.g. Madara admin-ajax.php / ArNovel ajax/chapters) or when
            // WebView cleared cookies on a redirect, retry the original request with the solved UA + cookies.
            if (rendered.cookies.isNotBlank() && !isWafChallengeHtml(rendered.html)) {
                resp.close()
                val retryReq = req.newBuilder()
                    .header("User-Agent", rendered.userAgent.ifBlank { KestrelCookieJar.getEffectiveUserAgent(url) })
                    .build()
                val retried = chain.proceed(retryReq)
                val retryPeek = if (retried.code in listOf(403, 503, 429) || retried.isSuccessful) {
                    runCatching { retried.peekBody(6144L).string() }.getOrDefault("")
                } else ""
                if (retried.isSuccessful && !isWafChallengeHtml(retryPeek)) {
                    return@Interceptor retried
                }
                retried.close()
                throw IReaderCloudflareException(
                    targetUrl = wafTargetUrl,
                    message = "Captcha error, please open in webview"
                )
            }
        }

        // Do NOT silently hand a 403/503 Cloudflare challenge page to Ktor asJsoup() where it
        // parses 0 novels and shows a misleading "returned no titles" error.
        if (hasCfHeader || isWafBody || isCfStatus) {
            resp.close()
            throw IReaderCloudflareException(
                targetUrl = wafTargetUrl,
                message = "Captcha error, please open in webview"
            )
        }
        resp
    }

    private val cloudflareOkHttp: OkHttpClient by lazy {
        configuredOkHttp.newBuilder()
            .addInterceptor(cloudflareInterceptor)
            .build()
    }

    private fun isWafChallengeHtml(html: String): Boolean =
        KestrelCookieJar.isCloudflareOrWafHtml(html)

    // Route BOTH `default` and `cloudflareClient` through the Cloudflare+UA-aware OkHttp client
    // because IReader's HttpSource.client & SourceFactory use `default` for Madara/ArNovel/Rewayahfans.
    override val default: HttpClient by lazy {
        HttpClient(OkHttp) {
            followRedirects = true
            engine {
                preconfigured = cloudflareOkHttp
            }
            install(ContentNegotiation) {
                json(sharedJson)
            }
        }
    }

    override val cloudflareClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            followRedirects = true
            engine {
                preconfigured = cloudflareOkHttp
            }
            install(ContentNegotiation) {
                json(sharedJson)
            }
        }
    }

    override val config: NetworkConfig = NetworkConfig()
    override val sslConfig: SSLConfiguration = SSLConfiguration()
    override val cookieSynchronizer: CookieSynchronizer = CookieSynchronizer()
}
