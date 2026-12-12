// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost

import com.kestrel.core.di.IoDispatcher
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.ProviderSettingField
import com.kestrel.domain.model.ProviderSettingOption
import com.kestrel.domain.model.ProviderSettingType
import com.kestrel.domain.model.ProviderSettingsUiTarget
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.domain.repository.BuiltInRuntimeEngineInfo
import com.kestrel.domain.repository.PluginRuntimeLoader
import com.kestrel.pluginhost.anymex.AnymeXAndLegadoRuntimeBridge
import com.kestrel.pluginhost.echo.EchoExtensionEngine
import com.kestrel.pluginhost.seanime.SeanimeRuntimeEngine
import com.kestrel.pluginhost.sourcerepo.SourceRepoHandlerEngine
import com.kestrel.pluginhost.cloudstream.Cs3PluginLoader
import com.kestrel.pluginhost.hikari.HikiPluginLoader
import com.kestrel.pluginhost.nuvio.CinemetaCatalogClient
import com.kestrel.pluginhost.nuvio.NuvioAdapter
import com.kestrel.pluginhost.nuvio.NuvioJsEngine
import com.kestrel.pluginhost.scraper.UniversalScraperRuntimeManager
import com.kestrel.pluginhost.settings.ProviderSettingsStore
import com.kestrel.pluginhost.skystream.SkyStreamAdapter
import com.kestrel.pluginhost.skystream.SkyStreamJsEngine
import com.kestrel.pluginhost.stremio.StremioAdapter
import com.kestrel.pluginhost.stremio.StremioClient
import com.kestrel.pluginhost.vega.VegaAdapter
import com.kestrel.pluginhost.vega.VegaJsEngine
import com.kestrel.pluginhost.zangetsu.ZangetsuAdapter
import com.kestrel.pluginhost.zangetsu.ZangetsuJsEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes plugin load/unload/settings requests across CloudStream (.cs3),
 * Hikari (.hiki), SkyStream (.sky), Vega, Zangetsu, Nuvio (QuickJS), AnymeX, and Stremio HTTP add-on adapters.
 * Legado book sources and Home Server providers are not loaded through this video plugin pipeline.
 */
@Singleton
class CompositePluginRuntimeLoader @Inject constructor(
    private val cs3PluginLoader: Cs3PluginLoader,
    private val hikiPluginLoader: HikiPluginLoader,
    private val nuvioJsEngine: NuvioJsEngine,
    private val vegaJsEngine: VegaJsEngine,
    private val zangetsuJsEngine: ZangetsuJsEngine,
    private val skyStreamJsEngine: SkyStreamJsEngine,
    private val cinemetaCatalogClient: CinemetaCatalogClient,
    private val stremioClient: StremioClient,
    private val settingsStore: ProviderSettingsStore,
    private val adapterRegistry: AdapterRegistry,
    private val universalScraperRuntimeManager: UniversalScraperRuntimeManager,
    private val sandbox: PluginSandbox,
    private val anymeXAndLegadoRuntimeBridge: AnymeXAndLegadoRuntimeBridge,
    private val echoExtensionEngine: EchoExtensionEngine,
    private val seanimeRuntimeEngine: SeanimeRuntimeEngine,
    private val sourceRepoHandlerEngine: SourceRepoHandlerEngine,
    private val unifiedRuntimeEngineRegistry: UnifiedRuntimeEngineRegistry,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PluginRuntimeLoader {

    private val _otherConfigurableIds = MutableStateFlow<Set<String>>(emptySet())
    private val _localHomeReloadRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    private val pendingReloadPluginIds = Collections.synchronizedSet(HashSet<String>())

    override val activeProviders: Flow<List<SourceProvider>> =
        adapterRegistry.providers.map { it.values.toList() }

    override val homeReloadRequests: Flow<Unit> =
        merge(cs3PluginLoader.homeReloadRequests, _localHomeReloadRequests, universalScraperRuntimeManager.reloadRequests)

    override val configurablePluginIds: Flow<Set<String>> =
        combine(cs3PluginLoader.configurablePluginIds, _otherConfigurableIds) { cs3Ids, otherIds ->
            cs3Ids + otherIds
        }

    override suspend fun loadPlugin(plugin: PluginMetadata): Result<List<SourceProvider>> =
        when (plugin.repoType) {
            RepoType.CLOUDSTREAM -> cs3PluginLoader.loadPlugin(plugin)

            RepoType.HIKARI -> hikiPluginLoader.loadPlugin(plugin)

            RepoType.VEGA -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath ?: error("Vega bundle is not installed")
                    require(File(filePath).exists()) { "Missing Vega bundle at $filePath" }
                    val adapter = VegaAdapter(
                        plugin = plugin,
                        engine = vegaJsEngine,
                        sandbox = sandbox
                    )
                    adapterRegistry.register(adapter)
                    _otherConfigurableIds.update { it + plugin.id }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "Vega load failed")
                }
            }

            RepoType.ZANGETSU -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath ?: error("Zangetsu script is not installed")
                    require(File(filePath).exists()) { "Missing Zangetsu script at $filePath" }
                    val adapter = ZangetsuAdapter(
                        plugin = plugin,
                        engine = zangetsuJsEngine,
                        sandbox = sandbox
                    )
                    adapterRegistry.register(adapter)
                    _otherConfigurableIds.update { it + plugin.id }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "Zangetsu load failed")
                }
            }

            RepoType.SKYSTREAM -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath ?: error("SkyStream archive is not installed")
                    require(File(filePath).exists()) { "Missing SkyStream archive at $filePath" }
                    val adapter = SkyStreamAdapter(
                        plugin = plugin,
                        engine = skyStreamJsEngine,
                        sandbox = sandbox
                    )
                    adapterRegistry.register(adapter)
                    _otherConfigurableIds.update { it + plugin.id }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "SkyStream load failed")
                }
            }

            RepoType.NUVIO -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath ?: error("Nuvio scraper file is not installed")
                    require(File(filePath).exists()) { "Missing Nuvio script at $filePath" }
                    val adapter = NuvioAdapter(
                        plugin = plugin,
                        engine = nuvioJsEngine,
                        catalogClient = cinemetaCatalogClient,
                        sandbox = sandbox,
                        settingsStore = settingsStore
                    )
                    adapterRegistry.register(adapter)
                    _otherConfigurableIds.update { it + plugin.id }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "Nuvio load failed")
                }
            }

            RepoType.STREMIO -> withContext(ioDispatcher) {
                runCatching {
                    val headers = settingsStore.getHeaders(plugin.id)
                    val manifest = stremioClient.fetchManifest(plugin.downloadUrl, headers)
                    val adapter = StremioAdapter(
                        plugin = plugin,
                        manifest = manifest,
                        client = stremioClient,
                        sandbox = sandbox,
                        settingsStore = settingsStore
                    )
                    adapterRegistry.register(adapter)
                    _otherConfigurableIds.update { it + plugin.id }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf<SourceProvider>(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "Stremio manifest load failed")
                }
            }

            RepoType.ANYMEX -> anymeXAndLegadoRuntimeBridge.loadAnymeXVideoPlugin(plugin)
                .onSuccess {
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                }
                .onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "AnymeX load failed")
                }

            RepoType.LEGADO -> Result.failure(
                IllegalStateException("${plugin.displayName} is a Legado book source; open it from Manga & Novels")
            )

            RepoType.ECHO -> withContext(ioDispatcher) {
                echoExtensionEngine.loadPlugin(plugin)
                    .map { maybeVideoProvider ->
                        if (maybeVideoProvider != null) {
                            adapterRegistry.register(maybeVideoProvider)
                            listOf(maybeVideoProvider)
                        } else {
                            // Echo Music / Radio / Lyrics provider is active in the Music tab via EchoMusicRuntimeBridge
                            emptyList()
                        }
                    }
                    .onSuccess {
                        sandbox.markHealthy(plugin.id)
                        if (pendingReloadPluginIds.remove(plugin.id)) {
                            _localHomeReloadRequests.tryEmit(Unit)
                        }
                    }
                    .onFailure { err ->
                        pendingReloadPluginIds.remove(plugin.id)
                        sandbox.markError(plugin.id, err.message ?: "Echo extension load failed")
                    }
            }

            RepoType.SEANIME -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath ?: error("Seanime script is not installed")
                    val scriptFile = File(filePath)
                    require(scriptFile.exists()) { "Missing Seanime script at $filePath" }
                    val adapter = sourceRepoHandlerEngine.registerVideoPlugin(plugin, scriptFile)
                        ?: seanimeRuntimeEngine.createVideoProvider(plugin, scriptFile).also { adapterRegistry.register(it) }
                    sandbox.markHealthy(plugin.id)
                    if (pendingReloadPluginIds.remove(plugin.id)) {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                    listOf(adapter)
                }.onFailure { err ->
                    pendingReloadPluginIds.remove(plugin.id)
                    sandbox.markError(plugin.id, err.message ?: "Seanime load failed")
                }
            }

            RepoType.HOME_SERVER -> Result.failure(
                IllegalStateException("${plugin.displayName} is a Home Server source and is managed in Settings")
            )
        }

    override suspend fun unloadPlugin(pluginId: String) {
        cs3PluginLoader.unloadPlugin(pluginId)
        hikiPluginLoader.unloadPlugin(pluginId)
        echoExtensionEngine.unloadPlugin(pluginId)
        sourceRepoHandlerEngine.unloadVideoPlugin(pluginId, RepoType.SEANIME)
        _otherConfigurableIds.update { it - pluginId }
        adapterRegistry.unregisterByPlugin(pluginId)
    }

    override fun getProvider(providerId: String): SourceProvider? =
        adapterRegistry.get(providerId)

    override fun getBuiltInRuntimeEngines(): List<BuiltInRuntimeEngineInfo> =
        unifiedRuntimeEngineRegistry.builtInEngines

    override suspend fun openOrLoadSettings(plugin: PluginMetadata): Result<ProviderSettingsUiTarget> =
        when (plugin.repoType) {
            RepoType.CLOUDSTREAM -> cs3PluginLoader.openOrLoadSettings(plugin)

            RepoType.HIKARI,
            RepoType.ANYMEX,
            RepoType.ECHO,
            RepoType.SEANIME,
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> Result.failure(IllegalStateException("${plugin.displayName} has no settings menu"))

            RepoType.VEGA, RepoType.SKYSTREAM -> withContext(ioDispatcher) {
                runCatching {
                    ProviderSettingsUiTarget.NuvioConfig(
                        pluginId = plugin.id,
                        displayName = plugin.displayName,
                        fields = emptyList(),
                        customHeaders = settingsStore.getHeaders(plugin.id)
                    )
                }
            }

            RepoType.ZANGETSU -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath
                        ?: error("Install ${plugin.displayName} before configuring settings")
                    val file = File(filePath)
                    require(file.exists()) { "Missing Zangetsu script for ${plugin.displayName}" }
                    val fields = zangetsuJsEngine.inspectSettingsSchema(
                        pluginId = plugin.id,
                        sourceId = plugin.internalName,
                        scriptCode = file.readText()
                    )
                    ProviderSettingsUiTarget.NuvioConfig(
                        pluginId = plugin.id,
                        displayName = plugin.displayName,
                        fields = fields,
                        customHeaders = settingsStore.getHeaders(plugin.id)
                    )
                }
            }

            RepoType.NUVIO -> withContext(ioDispatcher) {
                runCatching {
                    val filePath = plugin.localFilePath
                        ?: error("Install ${plugin.displayName} before configuring settings")
                    val file = File(filePath)
                    require(file.exists()) { "Missing scraper file for ${plugin.displayName}" }
                    val fields = nuvioJsEngine.inspectSettingsSchema(
                        pluginId = plugin.id,
                        scraperId = plugin.internalName,
                        scriptCode = file.readText()
                    )
                    ProviderSettingsUiTarget.NuvioConfig(
                        pluginId = plugin.id,
                        displayName = plugin.displayName,
                        fields = fields,
                        customHeaders = settingsStore.getHeaders(plugin.id)
                    )
                }
            }

            RepoType.STREMIO -> withContext(ioDispatcher) {
                runCatching {
                    val savedHeaders = settingsStore.getHeaders(plugin.id)
                    val savedValues = settingsStore.getValues(plugin.id)
                    val manifest = runCatching {
                        stremioClient.fetchManifest(plugin.downloadUrl, savedHeaders)
                    }.getOrNull()

                    val fields = manifest?.config.orEmpty().mapIndexed { idx, field ->
                        val type = when (field.type.lowercase()) {
                            "password" -> ProviderSettingType.PASSWORD
                            "number" -> ProviderSettingType.NUMBER
                            "checkbox", "boolean", "toggle" -> ProviderSettingType.TOGGLE
                            "select" -> ProviderSettingType.SELECT
                            else -> ProviderSettingType.TEXT
                        }
                        val defaultVal = (field.default as? JsonPrimitive)?.contentOrNull.orEmpty()
                        val options = field.options.mapNotNull { el ->
                            when (el) {
                                is JsonPrimitive -> el.contentOrNull?.takeIf { it.isNotBlank() }
                                    ?.let { ProviderSettingOption(it, it) }
                                is JsonObject -> {
                                    val value = (el["value"] as? JsonPrimitive)?.contentOrNull
                                        ?: (el["label"] as? JsonPrimitive)?.contentOrNull
                                    val label = (el["label"] as? JsonPrimitive)?.contentOrNull ?: value
                                    if (!value.isNullOrBlank()) {
                                        ProviderSettingOption(label = label ?: value, value = value)
                                    } else {
                                        null
                                    }
                                }
                                else -> null
                            }
                        }
                        val key = field.key.ifBlank { "config_$idx" }
                        ProviderSettingField(
                            key = key,
                            type = type,
                            label = field.title.ifBlank { key },
                            defaultValue = defaultVal,
                            currentValue = savedValues[key] ?: defaultVal,
                            options = options,
                            required = field.required
                        )
                    }

                    ProviderSettingsUiTarget.StremioConfig(
                        pluginId = plugin.id,
                        displayName = plugin.displayName,
                        manifestUrl = plugin.downloadUrl,
                        configureWebUrl = stremioClient.configureUrlOf(plugin.downloadUrl, manifest),
                        isConfigurable = manifest?.behaviorHints?.configurable == true ||
                            !manifest?.behaviorHints?.configurationURL.isNullOrBlank() ||
                            fields.isNotEmpty(),
                        fields = fields,
                        customHeaders = savedHeaders
                    )
                }
            }
        }

    override suspend fun saveProviderSettings(
        plugin: PluginMetadata,
        values: Map<String, String>,
        customHeaders: Map<String, String>
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            when (plugin.repoType) {
                RepoType.CLOUDSTREAM,
                RepoType.HIKARI,
                RepoType.ANYMEX,
                RepoType.ECHO,
                RepoType.SEANIME,
                RepoType.LEGADO,
                RepoType.HOME_SERVER -> Unit
                RepoType.NUVIO,
                RepoType.STREMIO,
                RepoType.VEGA,
                RepoType.ZANGETSU,
                RepoType.SKYSTREAM -> {
                    settingsStore.saveValues(plugin.id, values)
                    settingsStore.saveHeaders(plugin.id, customHeaders)
                    if (plugin.isEnabled) {
                        pendingReloadPluginIds.add(plugin.id)
                    } else {
                        _localHomeReloadRequests.tryEmit(Unit)
                    }
                }
            }
            Unit
        }
    }
}
