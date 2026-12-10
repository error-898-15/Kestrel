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
import java.util.concurrent.TimeUnit

const val DEFAULT_USER_AGENT: String =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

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
                timeoutMs = timeout.coerceIn(8_000L, 20_000L)
            )
            val finalUrl = rendered.finalUrl.ifBlank { url }
            if (rendered.cookies.isNotBlank()) {
                KestrelCookieJar.importCookieHeader(finalUrl, rendered.cookies)
                if (finalUrl != url) {
                    KestrelCookieJar.importCookieHeader(url, rendered.cookies)
                }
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
            val rendered = Http.renderPageForWaf(url = url, headers = headers, timeoutMs = 15_000L)
            if (rendered.cookies.isNotBlank()) {
                KestrelCookieJar.importCookieHeader(rendered.finalUrl.ifBlank { url }, rendered.cookies)
                KestrelCookieJar.importCookieHeader(url, rendered.cookies)
            }
            return rendered.html.takeIf { it.isNotBlank() }
        }
    }

    private val configuredOkHttp: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val cloudflareInterceptor = Interceptor { chain ->
        val req = chain.request()
        val resp = chain.proceed(req)
        if (!req.method.equals("GET", ignoreCase = true)) {
            return@Interceptor resp
        }
        val status = resp.code
        val contentType = resp.header("Content-Type").orEmpty().lowercase()
        val isHtmlLike = contentType.isBlank() || "html" in contentType || "text" in contentType
        val isCfStatus = status == 403 || status == 503 || status == 429
        val peekBody = if (!isCfStatus && isHtmlLike && resp.isSuccessful) {
            runCatching { resp.peekBody(6144L).string() }.getOrDefault("")
        } else {
            ""
        }
        if (!isCfStatus && !isWafChallengeHtml(peekBody)) {
            return@Interceptor resp
        }

        val url = req.url.toString()
        val reqHeaders = LinkedHashMap<String, String>()
        for (i in 0 until req.headers.size) {
            reqHeaders[req.headers.name(i)] = req.headers.value(i)
        }
        val rendered = runCatching {
            runBlocking { Http.renderPageForWaf(url = url, headers = reqHeaders, timeoutMs = 15_000L) }
        }.getOrNull()

        if (rendered != null) {
            if (rendered.cookies.isNotBlank()) {
                KestrelCookieJar.importCookieHeader(rendered.finalUrl.ifBlank { url }, rendered.cookies)
                KestrelCookieJar.importCookieHeader(url, rendered.cookies)
            }
            if (rendered.html.isNotBlank() && !isWafChallengeHtml(rendered.html)) {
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
        }
        resp
    }

    private val cloudflareOkHttp: OkHttpClient by lazy {
        configuredOkHttp.newBuilder()
            .addInterceptor(cloudflareInterceptor)
            .build()
    }

    private fun isWafChallengeHtml(html: String): Boolean {
        if (html.isBlank()) return false
        val head = html.take(6144).lowercase()
        return ("just a moment" in head && ("cloudflare" in head || "cf-browser-verification" in head || "__cf_chl" in head)) ||
            "challenge-platform" in head ||
            "checking your browser" in head ||
            "ddos-guard" in head ||
            "attention required! | cloudflare" in head
    }

    override val default: HttpClient by lazy {
        HttpClient(OkHttp) {
            followRedirects = true
            engine {
                preconfigured = configuredOkHttp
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
