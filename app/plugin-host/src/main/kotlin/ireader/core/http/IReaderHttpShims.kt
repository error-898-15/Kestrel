@file:Suppress("unused")
@file:JvmName("DEFAULT_USER_AGENTKt")

package ireader.core.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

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
    open val connectTimeoutSeconds: Long = 30L,
    open val readTimeoutSeconds: Long = 30L,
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
 * shared [OkHttpClient] (with cookies, DNS, TLS, and redirect handling) via Ktor's OkHttp engine.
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
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent.ifBlank { DEFAULT_USER_AGENT })
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            return runCatching {
                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    BrowserResult(
                        responseBody = resp.body?.string().orEmpty(),
                        cookies = resp.headers("Set-Cookie"),
                        statusCode = resp.code
                    )
                }
            }.getOrDefault(BrowserResult())
        }
    }

    private val configuredOkHttp: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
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

    override val cloudflareClient: HttpClient
        get() = default

    override val config: NetworkConfig = NetworkConfig()
    override val sslConfig: SSLConfiguration = SSLConfiguration()
    override val cookieSynchronizer: CookieSynchronizer = CookieSynchronizer()
}
