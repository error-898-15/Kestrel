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

const val DEFAULT_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/136.0.6478.71 Mobile Safari/537.36"

data class BrowserResult(
    val responseBody: String,
    val cookies: List<String> = emptyList(),
    val statusCode: Int = 200
)

open class BrowserEngine(
    private val okHttpClient: OkHttpClient = OkHttpClient()
) {
    open suspend fun fetch(
        url: String,
        selector: String? = null,
        headers: Map<String, String> = emptyMap(),
        timeout: Long = 30_000L,
        userAgent: String = DEFAULT_USER_AGENT
    ): BrowserResult {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return okHttpClient.newCall(builder.build()).execute().use { resp ->
            BrowserResult(
                responseBody = resp.body?.string().orEmpty(),
                statusCode = resp.code
            )
        }
    }
}

open class NetworkConfig(
    var userAgent: String = DEFAULT_USER_AGENT,
    var connectTimeoutSeconds: Long = 30L,
    var readTimeoutSeconds: Long = 30L
)

open class SSLConfiguration
open class CookieSynchronizer

interface CloudflareBypassHandler {
    suspend fun bypass(url: String): Boolean = false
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

class KestrelIReaderHttpClients(
    okHttpClient: OkHttpClient
) : HttpClientsInterface {
    private val sharedJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override val browser: BrowserEngine = BrowserEngine(okHttpClient)

    override val default: HttpClient = HttpClient(OkHttp) {
        engine {
            preconfigured = okHttpClient
        }
        install(ContentNegotiation) {
            json(sharedJson)
        }
    }

    override val cloudflareClient: HttpClient get() = default
    override val config: NetworkConfig = NetworkConfig()
    override val sslConfig: SSLConfiguration = SSLConfiguration()
    override val cookieSynchronizer: CookieSynchronizer = CookieSynchronizer()
}
