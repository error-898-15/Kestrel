@file:Suppress("unused")

package dev.brahmkshatriya.echo.common.settings

import android.content.Context
import android.content.SharedPreferences

sealed class Setting {
    abstract val title: String
    abstract val key: String
    open val summary: String? = null
}

data class SettingSwitch(
    override val title: String,
    override val key: String,
    override val summary: String? = null,
    val defaultValue: Boolean = false
) : Setting()

data class SettingTextInput(
    override val title: String,
    override val key: String,
    override val summary: String? = null,
    val defaultValue: String = ""
) : Setting()

data class SettingList(
    override val title: String,
    override val key: String,
    val entryTitles: List<String>,
    val entryValues: List<String>,
    val defaultEntryIndex: Int? = null,
    override val summary: String? = null
) : Setting()

data class SettingCategory(
    override val title: String,
    override val key: String,
    val items: List<Setting>,
    override val summary: String? = null
) : Setting()

interface Settings {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
    fun getInt(key: String): Int?
    fun putInt(key: String, value: Int?)
    fun getBoolean(key: String): Boolean?
    fun putBoolean(key: String, value: Boolean?)
    fun getLong(key: String): Long? = getString(key)?.toLongOrNull()
    fun putLong(key: String, value: Long?) = putString(key, value?.toString())
}

class AndroidEchoSettings(
    context: Context,
    prefName: String
) : Settings {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)

    override fun getString(key: String): String? =
        if (prefs.contains(key)) prefs.getString(key, null) else null

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }

    override fun getInt(key: String): Int? =
        if (prefs.contains(key)) runCatching { prefs.getInt(key, 0) }.getOrNull() else null

    override fun putInt(key: String, value: Int?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putInt(key, value)
        }.apply()
    }

    override fun getBoolean(key: String): Boolean? =
        if (prefs.contains(key)) runCatching { prefs.getBoolean(key, false) }.getOrNull() else null

    override fun putBoolean(key: String, value: Boolean?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putBoolean(key, value)
        }.apply()
    }
}
