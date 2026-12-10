@file:Suppress("unused")
package ireader.core.prefs

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

interface Preference<T> {
    fun key(): String
    fun get(): T
    fun set(value: T)
    fun isSet(): Boolean
    fun delete()
    fun defaultValue(): T
    fun changes(): Flow<T>
    fun stateIn(scope: CoroutineScope): StateFlow<T>
}

interface PreferenceStore {
    fun getString(key: String, defaultValue: String = ""): Preference<String>
    fun getLong(key: String, defaultValue: Long = 0L): Preference<Long>
    fun getInt(key: String, defaultValue: Int = 0): Preference<Int>
    fun getFloat(key: String, defaultValue: Float = 0f): Preference<Float>
    fun getBoolean(key: String, defaultValue: Boolean = false): Preference<Boolean>
    fun getStringSet(key: String, defaultValue: Set<String> = emptySet()): Preference<Set<String>>
    fun <T> getObject(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T
    ): Preference<T>
    fun <T> getJsonObject(
        key: String,
        defaultValue: T,
        serializer: KSerializer<T>,
        serializersModule: SerializersModule = EmptySerializersModule()
    ): Preference<T>
}

inline fun <reified T : Enum<T>> PreferenceStore.getEnum(
    key: String,
    defaultValue: T
): Preference<T> = getObject(
    key = key,
    defaultValue = defaultValue,
    serializer = { it.name },
    deserializer = { raw -> runCatching { enumValueOf<T>(raw) }.getOrDefault(defaultValue) }
)

class AndroidIReaderPreferenceStore(
    context: Context,
    name: String
) : PreferenceStore {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ireader_ext_$name", Context.MODE_PRIVATE)

    override fun getString(key: String, defaultValue: String): Preference<String> =
        SpPref(key, defaultValue, { prefs.getString(key, defaultValue) ?: defaultValue }) { v ->
            prefs.edit().putString(key, v).apply()
        }

    override fun getLong(key: String, defaultValue: Long): Preference<Long> =
        SpPref(key, defaultValue, { prefs.getLong(key, defaultValue) }) { v ->
            prefs.edit().putLong(key, v).apply()
        }

    override fun getInt(key: String, defaultValue: Int): Preference<Int> =
        SpPref(key, defaultValue, { prefs.getInt(key, defaultValue) }) { v ->
            prefs.edit().putInt(key, v).apply()
        }

    override fun getFloat(key: String, defaultValue: Float): Preference<Float> =
        SpPref(key, defaultValue, { prefs.getFloat(key, defaultValue) }) { v ->
            prefs.edit().putFloat(key, v).apply()
        }

    override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> =
        SpPref(key, defaultValue, { prefs.getBoolean(key, defaultValue) }) { v ->
            prefs.edit().putBoolean(key, v).apply()
        }

    override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> =
        SpPref(key, defaultValue, { prefs.getStringSet(key, defaultValue)?.toSet() ?: defaultValue }) { v ->
            prefs.edit().putStringSet(key, v).apply()
        }

    override fun <T> getObject(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T
    ): Preference<T> = SpPref(
        key = key,
        default = defaultValue,
        reader = {
            prefs.getString(key, null)?.let { runCatching { deserializer(it) }.getOrNull() } ?: defaultValue
        },
        writer = { v -> prefs.edit().putString(key, serializer(v)).apply() }
    )

    override fun <T> getJsonObject(
        key: String,
        defaultValue: T,
        serializer: KSerializer<T>,
        serializersModule: SerializersModule
    ): Preference<T> {
        val json = Json {
            ignoreUnknownKeys = true
            this.serializersModule = serializersModule
        }
        return getObject(
            key = key,
            defaultValue = defaultValue,
            serializer = { json.encodeToString(serializer, it) },
            deserializer = { json.decodeFromString(serializer, it) }
        )
    }

    private inner class SpPref<T>(
        private val key: String,
        private val default: T,
        private val reader: () -> T,
        private val writer: (T) -> Unit
    ) : Preference<T> {
        private val flow = MutableStateFlow(reader())

        override fun key(): String = key
        override fun get(): T = reader()
        override fun set(value: T) {
            writer(value)
            flow.value = value
        }
        override fun isSet(): Boolean = prefs.contains(key)
        override fun delete() {
            prefs.edit().remove(key).apply()
            flow.value = default
        }
        override fun defaultValue(): T = default
        override fun changes(): Flow<T> = flow
        override fun stateIn(scope: CoroutineScope): StateFlow<T> =
            flow.stateIn(scope, SharingStarted.Eagerly, get())
    }
}
