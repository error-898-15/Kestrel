// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.cloudstream

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Spinner
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.hikari.app.HikariApp
import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.PluginSandbox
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
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PluginRuntimeLoader {

    private data class LoadedPluginRecord(
        val pluginId: String,
        val filePath: String,
        val instance: BasePlugin,
        val providers: List<SourceProvider>,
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

    /**
     * PERF: CloudStreamApp.init() reflectively loads MainAPIKt, nicehttp Requests, Jackson
     * ObjectMapper, and SSL/OkHttp shims. Running it inside Hilt constructor init {} blocked
     * the Main Thread for seconds on cold start! Initialize lazily on ioDispatcher instead.
     */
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
                    val hasSettings = (existing.instance as? Plugin)?.openSettings != null
                    if (hasSettings) {
                        _configurablePluginIds.update { it + plugin.id }
                    }
                    return@withLock Result.success(existing.providers)
                }

                runCatching {
                    val path = plugin.localFilePath ?: error("Plugin has not been downloaded")
                    val file = File(path)
                    require(file.exists() && file.length() > 0L) { "Missing .cs3 file at $path" }

                    // Android 14+ refuses dynamic code loading from writable files.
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

                    // Attach plugin APK resources whenever requested or bundled in the zip,
                    // even if manifest.json omitted requiresResources=true.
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
                        metadata = plugin
                    )
                    syncOnlinePluginsList()

                    val hasSettings = (instance as? Plugin)?.openSettings != null
                    _configurablePluginIds.update { current ->
                        if (hasSettings) current + plugin.id else current - plugin.id
                    }

                    sandbox.markHealthy(plugin.id)
                    Log.i(TAG, "Loaded ${plugin.displayName} (${adapters.size} MainAPI provider(s), hasSettings=$hasSettings)")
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

        withContext(ioDispatcher) {
            ensureCloudStreamInitialized()
        }
        CloudStreamApp.bindContextOnly(context)

        val existing = loadedByPluginId[plugin.id]
        if (existing == null) {
            loadPlugin(plugin).onFailure { return Result.failure(it) }
        }
        val record = loadedByPluginId[plugin.id]
            ?: return Result.failure(IllegalStateException("Enable ${plugin.displayName} to open settings"))
        val csPlugin = record.instance as? Plugin
        val openSettingsFn = csPlugin?.openSettings
            ?: return Result.failure(IllegalStateException("${plugin.displayName} has no settings menu"))

        val rawActivity = liveActivity()
            ?: return Result.failure(IllegalStateException("No active screen available for settings"))
        val hostActivity = rawActivity.findFragmentActivity() ?: rawActivity

        // Defensive: attach bundled plugin resources if the plugin didn't declare requiresResources
        if (csPlugin.resources == null) {
            val archive = File(record.filePath)
            if (archive.exists() && hasZipResources(archive)) {
                attachPluginResources(archive, csPlugin)
            }
        }

        // Ensure PluginManager registries are synced before opening settings (some plugins inspect onlinePluginsList)
        PluginManager.plugins[record.filePath] = record.instance
        syncOnlinePluginsList()

        return withContext(Dispatchers.Main.immediate) {
            runCatching {
                if (hostActivity.isFinishing || hostActivity.isDestroyed) {
                    error("Host screen is closing")
                }

                CommonActivity.setActivityInstance(hostActivity)
                CloudStreamApp.bindContextOnly(hostActivity)
                (hostActivity as? com.hikari.app.MainActivity)?.let { HikariApp.mainActivity = it }
                injectActivityIntoApis(
                    APIHolder.allProviders.filter { it.sourcePlugin == record.filePath },
                    hostActivity
                )

                if (hostActivity is FragmentActivity) {
                    // Wait until lifecycle & FragmentManager are ready to accept BottomSheetDialogFragment.show()
                    var waitedMs = 0L
                    while (
                        (hostActivity.supportFragmentManager.isStateSaved ||
                            !hostActivity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) &&
                        waitedMs < 3_000L
                    ) {
                        delay(80L)
                        waitedMs += 80L
                    }
                    if (hostActivity.isFinishing || hostActivity.isDestroyed) {
                        error("Host screen closed before settings could open")
                    }
                    if (hostActivity.supportFragmentManager.isStateSaved) {
                        error("Wait for screen to resume before opening provider settings")
                    }
                    attachTvSettingsDialogHostCallbacks(hostActivity)
                    openSettingsFn.invoke(hostActivity)
                    runCatching { hostActivity.supportFragmentManager.executePendingTransactions() }
                } else {
                    openSettingsFn.invoke(hostActivity)
                }

                ProviderSettingsUiTarget.NativeCloudStreamOpened(plugin.id)
            }.onFailure { err ->
                Log.e(TAG, "Failed to open settings for ${plugin.displayName}", err)
            }
        }
    }

    override suspend fun saveProviderSettings(
        plugin: PluginMetadata,
        values: Map<String, String>,
        customHeaders: Map<String, String>
    ): Result<Unit> = Result.success(Unit)


    /**
     * Adapts dynamically loaded CloudStream `.cs3` plugin `BottomSheetDialogFragment` / `DialogFragment`
     * settings sheets so they render cleanly on Android TV (centered, expanded, generously sized,
     * dark-themed rounded modal with visible D-pad focus highlight and automatic initial focus)
     * instead of collapsing into a tiny clipped strip at the bottom-left of a 16:9 TV screen.
     */
    private fun attachTvSettingsDialogHostCallbacks(activity: FragmentActivity) {
        val fm = activity.supportFragmentManager
        val isTv = isTelevisionOrWideLandscape(activity)
        val callbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
                if (f is DialogFragment) {
                    applySettingsDialogPresentation(activity, f, isTv)
                }
            }

            override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                if (f is DialogFragment) {
                    applySettingsDialogPresentation(activity, f, isTv)
                }
            }

            override fun onFragmentDestroyed(fm: FragmentManager, f: Fragment) {
                if (f is DialogFragment) {
                    runCatching { fm.unregisterFragmentLifecycleCallbacks(this) }
                }
            }
        }
        fm.registerFragmentLifecycleCallbacks(callbacks, false)
    }

    private fun applySettingsDialogPresentation(
        activity: FragmentActivity,
        fragment: DialogFragment,
        isTv: Boolean
    ) {
        val dialog = fragment.dialog ?: return
        val window = dialog.window ?: return
        val dm = activity.resources.displayMetrics
        val density = dm.density
        fun dp(v: Int): Int = (v * density).toInt()

        val rootView = dialog.findViewById<View>(android.R.id.content) ?: window.decorView
        val bottomSheet = dialog.findViewById<FrameLayout>(
            com.google.android.material.R.id.design_bottom_sheet
        )

        if (isTv) {
            val targetWidth = (dm.widthPixels * 0.70f).toInt()
                .coerceAtLeast(dp(540))
                .coerceAtMost(dm.widthPixels - dp(80))
            val targetMaxHeight = (dm.heightPixels * 0.84f).toInt()
                .coerceAtLeast(dp(380))

            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setDimAmount(0.78f)
            window.setGravity(Gravity.CENTER)
            window.setLayout(targetWidth, targetMaxHeight)

            if (bottomSheet != null) {
                runCatching {
                    val behavior = BottomSheetBehavior.from(bottomSheet)
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    behavior.skipCollapsed = true
                    behavior.peekHeight = targetMaxHeight
                    behavior.maxWidth = targetWidth
                    behavior.isDraggable = false
                }
                bottomSheet.layoutParams = bottomSheet.layoutParams?.apply {
                    width = ViewGroup.LayoutParams.MATCH_PARENT
                    height = ViewGroup.LayoutParams.MATCH_PARENT
                } ?: FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                bottomSheet.minimumHeight = (targetMaxHeight * 0.72f).toInt()
                bottomSheet.background = GradientDrawable().apply {
                    setColor(Color.parseColor("#161923"))
                    cornerRadius = dp(20).toFloat()
                    setStroke(dp(1), Color.parseColor("#38FFFFFF"))
                }
                bottomSheet.setPadding(dp(24), dp(20), dp(24), dp(20))
            } else if (dialog is BottomSheetDialog) {
                runCatching {
                    dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    dialog.behavior.skipCollapsed = true
                    dialog.behavior.peekHeight = targetMaxHeight
                    dialog.behavior.isDraggable = false
                }
            }

            // Ensure every interactive control inside the plugin settings XML is D-pad focusable
            // with a clear highlight border and immediately receives initial focus on TV.
            rootView.post {
                val focusTarget = enhanceTvDpadFocus(bottomSheet ?: rootView, density)
                focusTarget?.requestFocus()
            }
        } else {
            // Phone: keep native bottom-sheet UX, simply ensure it expands cleanly so options aren't clipped
            if (bottomSheet != null) {
                runCatching {
                    val behavior = BottomSheetBehavior.from(bottomSheet)
                    behavior.state = BottomSheetBehavior.STATE_EXPANDED
                    behavior.skipCollapsed = true
                }
            }
        }
    }

    private fun enhanceTvDpadFocus(root: View, density: Float): View? {
        var firstFocusable: View? = null
        val dp2 = (2f * density).toInt().coerceAtLeast(2)
        val dp10 = 10f * density

        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            val isInteractive = v is Button ||
                v is CompoundButton ||
                v is EditText ||
                v is Spinner ||
                (v.isClickable && v !is ViewGroup) ||
                (v.isClickable && v is ViewGroup && v.childCount <= 4)

            if (isInteractive) {
                v.isFocusable = true
                if (v is EditText) {
                    v.isFocusableInTouchMode = true
                }
                if (firstFocusable == null) {
                    firstFocusable = v
                }
                val originalBg = v.background
                val existingListener = v.onFocusChangeListener
                v.setOnFocusChangeListener { view, hasFocus ->
                    existingListener?.onFocusChange(view, hasFocus)
                    if (hasFocus) {
                        view.background = GradientDrawable().apply {
                            setColor(Color.parseColor("#2AFFFFFF"))
                            cornerRadius = dp10
                            setStroke(dp2, Color.WHITE)
                        }
                        view.animate().scaleX(1.02f).scaleY(1.02f).setDuration(80L).start()
                    } else {
                        view.background = originalBg
                        view.animate().scaleX(1f).scaleY(1f).setDuration(80L).start()
                    }
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    walk(v.getChildAt(i))
                }
            }
        }
        walk(root)
        return firstFocusable
    }

    private fun isTelevisionOrWideLandscape(activity: Activity): Boolean {
        val cfg = activity.resources.configuration
        if ((cfg.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val uiMode = activity.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true
        }
        val pm = activity.packageManager
        @Suppress("DEPRECATION")
        if (pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
            pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        ) {
            return true
        }
        return cfg.orientation == Configuration.ORIENTATION_LANDSCAPE && cfg.screenWidthDp >= 720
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
                        val field = c.getDeclaredField("app")
                        if (Activity::class.java.isAssignableFrom(field.type) ||
                            Context::class.java.isAssignableFrom(field.type)
                        ) {
                            field.isAccessible = true
                            field.set(api, activity)
                            injected = true
                        }
                    }
                    c = c.superclass
                }
                if (!injected) {
                    runCatching {
                        val companion = api.javaClass.getField("Companion").get(null)
                        val field = companion?.javaClass?.getDeclaredField("app")
                        if (field != null && (Activity::class.java.isAssignableFrom(field.type) ||
                                Context::class.java.isAssignableFrom(field.type))
                        ) {
                            field.isAccessible = true
                            field.set(companion, activity)
                        }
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
            addAssetPath.invoke(assets, file.absolutePath)
            @Suppress("DEPRECATION")
            plugin.resources = Resources(
                assets,
                context.resources.displayMetrics,
                context.resources.configuration
            )
        }.onFailure {
            Log.w(TAG, "Could not attach resources for ${file.name}: ${it.message}")
            // Fallback to host resources so resource lookups don't throw NPE
            if (plugin.resources == null) {
                plugin.resources = context.resources
            }
        }
    }

    companion object {
        private const val TAG = "Cs3PluginLoader"
    }
}
