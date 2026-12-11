@file:Suppress("unused")

package ireader.core.log

/**
 * Binary-compatible shim for `ireader.core.log.Log` imported by upstream IReader v2.1+ extensions
 * (such as FreeWebNovel, LightNovelPub, RoyalRoad, etc.).
 */
object Log {
    private const val TAG = "IReaderExt"

    fun verbose(message: String, vararg args: Any?) {
        android.util.Log.v(TAG, format(message, args))
    }

    fun verbose(throwable: Throwable, message: String = "", vararg args: Any?) {
        android.util.Log.v(TAG, format(message, args), throwable)
    }

    fun debug(message: String, vararg args: Any?) {
        android.util.Log.d(TAG, format(message, args))
    }

    fun debug(throwable: Throwable, message: String = "", vararg args: Any?) {
        android.util.Log.d(TAG, format(message, args), throwable)
    }

    fun info(message: String, vararg args: Any?) {
        android.util.Log.i(TAG, format(message, args))
    }

    fun info(throwable: Throwable, message: String = "", vararg args: Any?) {
        android.util.Log.i(TAG, format(message, args), throwable)
    }

    fun warn(message: String, vararg args: Any?) {
        android.util.Log.w(TAG, format(message, args))
    }

    fun warn(throwable: Throwable, message: String = "", vararg args: Any?) {
        android.util.Log.w(TAG, format(message, args), throwable)
    }

    fun error(message: String, vararg args: Any?) {
        android.util.Log.e(TAG, format(message, args))
    }

    fun error(throwable: Throwable, message: String = "", vararg args: Any?) {
        android.util.Log.e(TAG, format(message, args), throwable)
    }

    fun error(message: String, throwable: Throwable) {
        android.util.Log.e(TAG, message, throwable)
    }

    private fun format(message: String, args: Array<out Any?>): String {
        if (args.isEmpty()) return message
        return runCatching { String.format(message, *args) }.getOrDefault(message)
    }
}
