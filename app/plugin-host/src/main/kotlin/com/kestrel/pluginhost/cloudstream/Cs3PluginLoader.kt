// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.cloudstream

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import com.hikari.app.HikariApp
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingField
import com.kestrel.domain.model.ProviderSettingType
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.PluginSandbox
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.findFragmentActivity
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.PluginData
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.utils.extractorApis
import dagger.hilt.android.qualifiers.ApplicationContext
import dalvik.system.DexClassLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads CloudStream .cs3 DEX archives at runtime using [DexClassLoader],
 * reads manifest.json, instantiates the Plugin subclass, calls load(context),
 * and collects registered MainAPI & ExtractorApi instances.
 */
@Singleton
class Cs3PluginLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val adapterRegistry: AdapterRegistry,
    private val sandbox: PluginSandbox,
    private val settingsStore: ProviderSettingsStore,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PluginRuntimeLoader {

    private data class LoadedPluginRecord(
        val pluginId: String,
        val filePath: String,
        val instance: BasePlugin,
        val providers: List<SourceProvider>,
        val apis: List<MainAPI>,
        val metadata: PluginMetadata
    )

    private data class ParsedCs3Manifest(
        val pluginClassName: String?,
        val requiresResources: Boolean
    )

    private val mutex = Mutex()
    private val cloudStreamInitialized = java.util.concurrent.atomic.AtomicBoolean(false)
    private val loadedByPluginId = ConcurrentHashMap<String, LoadedPluginRecord>()
    private val _configurablePluginIds = MutableStateFlow<Set<String>>(emptySet())
    private val _homeReloadRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val homeReloadRequests: Flow<Unit> = _homeReloadRequests.asSharedFlow()

    private fun ensureCloudStreamInitialized() {
        if (cloudStreamInitialized.compareAndSet(false, true)) {
            CloudStreamApp.init(context)
            LoadResponse.malIdPrefix = "mal"
            LoadResponse.kitsuIdPrefix = "kitsu"
            LoadResponse.aniListIdPrefix = "anilist"
        }
    }

    override val activeProviders: Flow<List<SourceProvider>> =
        adapterRegistry.providers.map { all ->
            all.values.filter { it.repoType == RepoType.CLOUDSTREAM }
        }

    override val configurablePluginIds: Flow<Set<String>> = _configurablePluginIds.asStateFlow()

    override suspend fun loadPlugin(plugin: PluginMetadata): Result<List<SourceProvider>> =
        withContext(ioDispatcher) {
            mutex.withLock {
                if (plugin.repoType != RepoType.CLOUDSTREAM) {
                    return@withLock Result.success(emptyList())
                }
                ensureCloudStreamInitialized()
                val existing = loadedByPluginId[plugin.id]
                if (existing != null) {
                    applyStoredOverrides(plugin.id, existing.apis)
                    return@withLock Result.success(existing.providers)
                }

                runCatching {
                    val path = plugin.localFilePath ?: error("Plugin has not been downloaded")
                    val file = File(path)
                    require(file.exists() && file.length() > 0L) { "Missing .cs3 file at $path" }
                    runCatching { file.setReadOnly() }

                    val dexOutDir = File(context.codeCacheDir, "cs3_dex/${plugin.id}")
                    val stampFile = File(dexOutDir, ".cs3_stamp")
                    val currentStamp = "${file.length()}:${file.lastModified()}"
                    if (dexOutDir.exists() && runCatching { stampFile.readText() }.getOrNull() != currentStamp) {
                        dexOutDir.deleteRecursively()
                    }
                    dexOutDir.mkdirs()
                    runCatching { stampFile.writeText(currentStamp) }

                    val classLoader = DexClassLoader(
                        file.absolutePath,
                        dexOutDir.absolutePath,
                        null,
                        context.classLoader
                    )

                    val manifest = readManifest(classLoader, file)
                    val className = manifest.pluginClassName
                        ?.takeIf { it.isNotBlank() }
                        ?: error("Missing pluginClassName in manifest.json")

                    @Suppress("UNCHECKED_CAST")
                    val pluginClass = classLoader.loadClass(className) as Class<out BasePlugin>
                    val instance = pluginClass.getDeclaredConstructor().newInstance()
                    instance.filename = file.absolutePath

                    if (instance is Plugin && (manifest.requiresResources || hasZipResources(file))) {
                        attachPluginResources(file, instance)
                    }

                    val beforeApis = APIHolder.allProviders.toSet()
                    val activeActivity = liveActivity()
                    val loadContext: Context = activeActivity ?: context
                    if (instance is Plugin) {
                        instance.load(loadContext)
                    } else {
                        instance.load()
                    }

                    val bySourcePlugin = APIHolder.allProviders.filter { it.sourcePlugin == file.absolutePath }
                    val newlyAdded = APIHolder.allProviders.filter { it !in beforeApis }
                    val matchingApis = (bySourcePlugin + newlyAdded).distinct()

                    if (activeActivity != null) {
                        injectActivityIntoApis(matchingApis, activeActivity)
                    }
                    applyStoredOverrides(plugin.id, matchingApis)

                    val adapters = matchingApis.mapIndexed { idx, api ->
                        if (api.sourcePlugin.isNullOrBlank()) {
                            api.sourcePlugin = file.absolutePath
                        }
                        val providerId = "${plugin.id}:${api.name.ifBlank { "provider_$idx" }}"
                        CloudStreamAdapter(
                            pluginId = plugin.id,
                            providerId = providerId,
                            api = api,
                            sandbox = sandbox
                        )
                    }

                    adapters.forEach { adapterRegistry.register(it) }
                    PluginManager.plugins[file.absolutePath] = instance
                    loadedByPluginId[plugin.id] = LoadedPluginRecord(
                        pluginId = plugin.id,
                        filePath = file.absolutePath,
                        instance = instance,
                        providers = adapters,
                        apis = matchingApis,
                        metadata = plugin
                    )
                    syncOnlinePluginsList()

                    _configurablePluginIds.update { current -> current + plugin.id }

                    sandbox.markHealthy(plugin.id)
                    Log.i(TAG, "Loaded ${plugin.displayName} (${adapters.size} MainAPI provider(s))")
                    adapters
                }.onFailure { err ->
                    Log.e(TAG, "Failed to load ${plugin.displayName}", err)
                    sandbox.markError(plugin.id, err.message ?: "Load failed")
                    unloadInternal(plugin.id)
                }
            }
        }

    override suspend fun unloadPlugin(pluginId: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                unloadInternal(pluginId)
            }
        }
    }

    override fun getProvider(providerId: String): SourceProvider? =
        adapterRegistry.get(providerId)

    override suspend fun openOrLoadSettings(plugin: PluginMetadata): Result<ProviderSettingsUiTarget> {
        if (plugin.repoType != RepoType.CLOUDSTREAM) {
            return Result.failure(IllegalArgumentException("Not a CloudStream plugin"))
        }
        CloudStreamApp.bindContextOnly(context)

        // Ensure loaded if installed, without crashing if disabled or missing local archive
        if (loadedByPluginId[plugin.id] == null && !plugin.localFilePath.isNullOrBlank()) {
            runCatching { loadPlugin(plugin) }
        }

        val record = loadedByPluginId[plugin.id]
        val csPlugin = record?.instance as? Plugin
        val openSettingsFn = csPlugin?.openSettings
        val defaultMainUrl = record?.apis?.firstOrNull()?.mainUrl.orEmpty()

        val uiMode = runCatching {
            (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
        }.getOrNull()
        val isTvDevice = uiMode == Configuration.UI_MODE_TYPE_TELEVISION

        val rawActivity = liveActivity()
        val hostActivity = rawActivity?.findFragmentActivity() ?: rawActivity

        // On Android TV or when native openSettings is unavailable, always open Kestrel's safe TV/Mobile settings modal
        if (openSettingsFn == null || hostActivity == null || isTvDevice) {
            return Result.success(buildSafeFallbackConfig(plugin, defaultMainUrl, null))
        }

        // Attach merged resources defensively so plugin XML layouts never crash on missing host attributes
        if (csPlugin.resources == null && record != null) {
            val archive = File(record.filePath)
            if (archive.exists() && hasZipResources(archive)) {
                attachPluginResources(archive, csPlugin)
            }
        }

        return withContext(Dispatchers.Main.immediate) {
            val nativeAttempt = runCatching {
                if (hostActivity.isFinishing || hostActivity.isDestroyed) {
                    error("Host screen is closing")
                }
                CommonActivity.setActivityInstance(hostActivity)
                (hostActivity as? com.hikari.app.MainActivity)?.let { HikariApp.mainActivity = it }
                injectActivityIntoApis(
                    APIHolder.allProviders.filter { it.sourcePlugin == record.filePath },
                    hostActivity
                )

                if (hostActivity is FragmentActivity && hostActivity.supportFragmentManager.isStateSaved) {
                    var waitedMs = 0L
                    while (hostActivity.supportFragmentManager.isStateSaved && waitedMs < 1_500L) {
                        delay(100L)
                        waitedMs += 100L
                    }
                    if (hostActivity.supportFragmentManager.isStateSaved) {
                        error("FragmentManager state saved")
                    }
                }

                // Monitor immediate Fragment/inflation errors and prevent uncaught UI crash
                var inflationFailed: Throwable? = null
                val fragmentActivity = hostActivity as? FragmentActivity
                val callback = if (fragmentActivity != null) {
                    object : FragmentManager.FragmentLifecycleCallbacks() {
                        override fun onFragmentPreAttached(fm: FragmentManager, f: Fragment, ctx: Context) {
                            runCatching {
                                ctx.setTheme(hostActivity.applicationInfo.theme)
                            }
                        }

                        override fun onFragmentViewCreated(
                            fm: FragmentManager,
                            f: Fragment,
                            v: View,
                            savedInstanceState: Bundle?
                        ) {
                            // Successfully inflated
                        }
                    }.also { cb ->
                        fragmentActivity.supportFragmentManager.registerFragmentLifecycleCallbacks(cb, true)
                    }
                } else null

                val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
                try {
                    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                        Log.e(TAG, "Caught async plugin settings error for ${plugin.displayName}", throwable)
                        inflationFailed = throwable
                    }
                    openSettingsFn.invoke(hostActivity)
                } finally {
                    Thread.setDefaultUncaughtExceptionHandler(previousHandler)
                    if (fragmentActivity != null && callback != null) {
                        runCatching {
                            fragmentActivity.supportFragmentManager.unregisterFragmentLifecycleCallbacks(callback)
                        }
                    }
                }

                if (inflationFailed != null) {
                    throw inflationFailed!!
                }
                ProviderSettingsUiTarget.NativeCloudStreamOpened(plugin.id)
            }

            nativeAttempt.fold(
                onSuccess = { Result.success(it) },
                onFailure = { err ->
                    Log.w(TAG, "Native .cs3 settings fell back to Kestrel modal for ${plugin.displayName}: ${err.message}")
                    Result.success(
                        buildSafeFallbackConfig(
                            plugin = plugin,
                            defaultMainUrl = defaultMainUrl,
                            note = "Native plugin dialog could not render safely (${err.javaClass.simpleName}). Use Kestrel provider overrides below."
                        )
                    )
                }
            )
        }
    }

    override suspend fun saveProviderSettings(
        plugin: PluginMetadata,
        values: Map<String, String>,
        customHeaders: Map<String, String>
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            settingsStore.saveValues(plugin.id, values)
            settingsStore.saveHeaders(plugin.id, customHeaders)
            loadedByPluginId[plugin.id]?.let { rec ->
                applyStoredOverrides(plugin.id, rec.apis)
            }
            Unit
        }
    }

    private fun buildSafeFallbackConfig(
        plugin: PluginMetadata,
        defaultMainUrl: String,
        note: String?
    ): ProviderSettingsUiTarget.NuvioConfig {
        val savedValues = settingsStore.getValues(plugin.id)
        val savedHeaders = settingsStore.getHeaders(plugin.id)
        val fields = buildList {
            if (!note.isNullOrBlank()) {
                add(
                    ProviderSettingField(
                        key = "_cs3_notice",
                        type = ProviderSettingType.HEADER,
                        label = "${plugin.displayName} Safe Configuration",
                        description = note
                    )
                )
            }
            add(
                ProviderSettingField(
                    key = "customBaseUrl",
                    type = ProviderSettingType.TEXT,
                    label = "Domain / Mirror URL Override",
                    description = if (defaultMainUrl.isNotBlank()) "Current: $defaultMainUrl" else "https://example.com",
                    defaultValue = defaultMainUrl,
                    currentValue = savedValues["customBaseUrl"] ?: defaultMainUrl
                )
            )
            add(
                ProviderSettingField(
                    key = "userAgent",
                    type = ProviderSettingType.TEXT,
                    label = "Custom User-Agent",
                    description = "Optional User-Agent override for protected streams",
                    defaultValue = "",
                    currentValue = savedValues["userAgent"].orEmpty()
                )
            )
            add(
                ProviderSettingField(
                    key = "preferDoh",
                    type = ProviderSettingType.TOGGLE,
                    label = "Prefer DoH / Mirror Bypass",
                    description = "Route provider lookups using Kestrel DNS resolver settings",
                    defaultValue = "false",
                    currentValue = savedValues["preferDoh"] ?: "false"
                )
            )
        }
        return ProviderSettingsUiTarget.NuvioConfig(
            pluginId = plugin.id,
            displayName = plugin.displayName,
            fields = fields,
            customHeaders = savedHeaders
        )
    }

    private fun applyStoredOverrides(pluginId: String, apis: List<MainAPI>) {
        val values = settingsStore.getValues(pluginId)
        val baseUrl = values["customBaseUrl"]?.trim()?.trimEnd('/').orEmpty()
        if (baseUrl.isNotBlank() && (baseUrl.startsWith("http://") || baseUrl.startsWith("https://"))) {
            apis.forEach { api ->
                runCatching { api.mainUrl = baseUrl }
            }
        }
    }

    private fun liveActivity(): Activity? {
        fun usable(a: Activity?): Boolean = a != null && !a.isFinishing && !a.isDestroyed
        val common = runCatching { CommonActivity.activity }.getOrNull()
        if (usable(common)) return common
        val hikari = HikariApp.mainActivity
        if (usable(hikari)) return hikari
        return null
    }

    private fun injectActivityIntoApis(apis: List<MainAPI>, activity: Activity) {
        for (api in apis) {
            runCatching {
                var injected = false
                var c: Class<*>? = api.javaClass
                while (c != null && !injected) {
                    runCatching {
                        c.getDeclaredField("app").apply { isAccessible = true }.set(api, activity)
                        injected = true
                    }
                    c = c.superclass
                }
                if (!injected) {
                    runCatching {
                        val companion = api.javaClass.getField("Companion").get(null)
                        companion?.javaClass?.getDeclaredField("app")
                            ?.apply { isAccessible = true }
                            ?.set(companion, activity)
                    }
                }
            }
        }
    }

    private fun unloadInternal(pluginId: String) {
        val record = loadedByPluginId.remove(pluginId)
        _configurablePluginIds.update { it - pluginId }
        adapterRegistry.unregisterByPlugin(pluginId)
        if (record != null) {
            PluginManager.plugins.remove(record.filePath)
            runCatching { record.instance.beforeUnload() }
            APIHolder.allProviders.removeAll { it.sourcePlugin == record.filePath }
            extractorApis.removeAll { it.sourcePlugin == record.filePath }
            syncOnlinePluginsList()
        }
    }

    private fun syncOnlinePluginsList() {
        PluginManager.onlinePluginsList = loadedByPluginId.values.map { record ->
            PluginData(
                internalName = record.metadata.internalName,
                url = record.metadata.downloadUrl,
                isOnline = true,
                filePath = record.filePath,
                version = record.metadata.version
            )
        }
    }

    private fun readManifest(loader: ClassLoader, file: File): ParsedCs3Manifest {
        val rawText = loader.getResourceAsStream("manifest.json")?.bufferedReader()?.use { it.readText() }
            ?: ZipFile(file).use { zip ->
                val entry = zip.getEntry("manifest.json")
                    ?: error("No manifest.json in ${file.name}")
                zip.getInputStream(entry).bufferedReader().use { it.readText() }
            }
        val obj = json.parseToJsonElement(rawText).jsonObject
        val className = (obj["pluginClassName"] as? JsonPrimitive)?.contentOrNull
        val reqRes = (obj["requiresResources"] as? JsonPrimitive)?.booleanOrNull ?: false
        return ParsedCs3Manifest(pluginClassName = className, requiresResources = reqRes)
    }

    private fun hasZipResources(file: File): Boolean =
        runCatching {
            ZipFile(file).use { zip ->
                if (zip.getEntry("resources.arsc") != null) return@use true
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    if (entries.nextElement().name.startsWith("res/")) return@use true
                }
                false
            }
        }.getOrDefault(false)

    private fun attachPluginResources(file: File, plugin: Plugin) {
        runCatching {
            val assets = AssetManager::class.java.getDeclaredConstructor().newInstance()
            val addAssetPath = AssetManager::class.java.getMethod("addAssetPath", String::class.java)
            runCatching { addAssetPath.invoke(assets, context.applicationInfo.sourceDir) }
            addAssetPath.invoke(assets, file.absolutePath)
            @Suppress("DEPRECATION")
            plugin.resources = Resources(
                assets,
                context.resources.displayMetrics,
                context.resources.configuration
            )
        }.onFailure {
            Log.w(TAG, "Could not attach resources for ${file.name}: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "Cs3PluginLoader"
    }
}
