@file:Suppress("unused")

package dev.brahmkshatriya.echo.common.helpers

import java.io.Serializable

data class Page<T>(
    val data: List<T>,
    val continuation: String? = null
) : Serializable

sealed class PagedData<T> {
    abstract suspend fun loadAll(): List<T>

    class Single<T>(
        val load: suspend () -> List<T>
    ) : PagedData<T>() {
        override suspend fun loadAll(): List<T> = load()
    }

    class Continuous<T>(
        val load: suspend (continuation: String?) -> Page<T>
    ) : PagedData<T>() {
        override suspend fun loadAll(): List<T> = load(null).data
        suspend fun loadPage(continuation: String? = null): Page<T> = load(continuation)
    }

    companion object {
        fun <T> empty(): PagedData<T> = Single { emptyList() }
    }
}

open class ClientException(
    override val message: String? = null,
    override val cause: Throwable? = null
) : Exception(message, cause) {
    class Unauthorized(val userId: String? = null) : ClientException("Login required")
    class LoginRequired : ClientException("Login required")
}
