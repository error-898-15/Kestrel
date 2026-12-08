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
import com.kestrel.domain.repository.PluginRuntimeLoader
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
 * Hikari (.hiki), SkyStream (.sky), Vega, Zangetsu, Nuvio (QuickJS), and Stremio HTTP add-on adapters.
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

            RepoType.HIKARI -> hikiPluginLoader.loadPlugin(plugin).onSuccess {
                _otherConfigurableIds.update { ids -> ids + plugin.id }
            }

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
        }

    override suspend fun unloadPlugin(pluginId: String) {
        cs3PluginLoader.unloadPlugin(pluginId)
        hikiPluginLoader.unloadPlugin(pluginId)
        _otherConfigurableIds.update { it - pluginId }
        adapterRegistry.unregisterByPlugin(pluginId)
    }

    override fun getProvider(providerId: String): SourceProvider? =
        adapterRegistry.get(providerId)

    override suspend fun openOrLoadSettings(plugin: PluginMetadata): Result<ProviderSettingsUiTarget> =
        when (plugin.repoType) {
            RepoType.CLOUDSTREAM -> {
                val res = cs3PluginLoader.openOrLoadSettings(plugin)
                if (res.isSuccess) {
                    res
                } else {
                    Result.success(buildStandardOverrideConfig(plugin, defaultNote = res.exceptionOrNull()?.message))
                }
            }

            RepoType.HIKARI -> withContext(ioDispatcher) {
                Result.success(
                    buildStandardOverrideConfig(
                        plugin = plugin,
                        defaultNote = "Configure domain mirror override and custom HTTP headers for ${plugin.displayName}."
                    )
                )
            }

            RepoType.VEGA, RepoType.SKYSTREAM -> withContext(ioDispatcher) {
                val inspectedFields = runCatching {
                    val file = plugin.localFilePath?.let(::File)?.takeIf { it.exists() && it.isFile }
                    if (file != null && plugin.repoType == RepoType.SKYSTREAM) {
                        val payload = skyStreamJsEngine.loadArchive(file)
                        nuvioJsEngine.inspectSettingsSchema(
                            pluginId = plugin.id,
                            scraperId = "sky-${plugin.internalName}",
                            scriptCode = payload.scriptCode
                        )
                    } else {
                        emptyList()
                    }
                }.getOrDefault(emptyList())

                Result.success(
                    buildStandardOverrideConfig(
                        plugin = plugin,
                        scriptFields = inspectedFields,
                        defaultNote = null
                    )
                )
            }

            RepoType.ZANGETSU -> withContext(ioDispatcher) {
                val inspectedFields = runCatching {
                    val file = plugin.localFilePath?.let(::File)?.takeIf { it.exists() && it.isFile }
                        ?: return@runCatching emptyList()
                    zangetsuJsEngine.inspectSettingsSchema(
                        pluginId = plugin.id,
                        sourceId = plugin.internalName,
                        scriptCode = file.readText()
                    )
                }.getOrDefault(emptyList())

                Result.success(
                    buildStandardOverrideConfig(
                        plugin = plugin,
                        scriptFields = inspectedFields,
                        defaultNote = null
                    )
                )
            }

            RepoType.NUVIO -> withContext(ioDispatcher) {
                val inspectedFields = runCatching {
                    val file = plugin.localFilePath?.let(::File)?.takeIf { it.exists() && it.isFile }
                        ?: return@runCatching emptyList()
                    nuvioJsEngine.inspectSettingsSchema(
                        pluginId = plugin.id,
                        scraperId = plugin.internalName,
                        scriptCode = file.readText()
                    )
                }.getOrDefault(emptyList())

                Result.success(
                    buildStandardOverrideConfig(
                        plugin = plugin,
                        scriptFields = inspectedFields,
                        defaultNote = null
                    )
                )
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
                        }.distinctBy { it.value }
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
                    }.distinctBy { it.key }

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
                }.recoverCatching {
                    ProviderSettingsUiTarget.StremioConfig(
                        pluginId = plugin.id,
                        displayName = plugin.displayName,
                        manifestUrl = plugin.downloadUrl,
                        configureWebUrl = stremioClient.configureUrlOf(plugin.downloadUrl, null),
                        isConfigurable = true,
                        fields = emptyList(),
                        customHeaders = settingsStore.getHeaders(plugin.id)
                    )
                }
            }
        }

    private fun buildStandardOverrideConfig(
        plugin: PluginMetadata,
        scriptFields: List<ProviderSettingField> = emptyList(),
        defaultNote: String? = null
    ): ProviderSettingsUiTarget.NuvioConfig {
        val savedValues = settingsStore.getValues(plugin.id)
        val savedHeaders = settingsStore.getHeaders(plugin.id)
        val merged = mutableListOf<ProviderSettingField>()
        if (!defaultNote.isNullOrBlank()) {
            merged.add(
                ProviderSettingField(
                    key = "_provider_note",
                    type = ProviderSettingType.HEADER,
                    label = "${plugin.displayName} Configuration",
                    description = defaultNote
                )
            )
        }
        merged.addAll(scriptFields)
        if (merged.none { it.key.equals("customBaseUrl", ignoreCase = true) || it.key.equals("baseUrl", ignoreCase = true) }) {
            merged.add(
                ProviderSettingField(
                    key = "customBaseUrl",
                    type = ProviderSettingType.TEXT,
                    label = "Domain / Base URL Override",
                    description = "Optional mirror URL (e.g. https://mirror.example.com)",
                    defaultValue = "",
                    currentValue = savedValues["customBaseUrl"].orEmpty()
                )
            )
        }
        if (merged.none { it.key.equals("userAgent", ignoreCase = true) }) {
            merged.add(
                ProviderSettingField(
                    key = "userAgent",
                    type = ProviderSettingType.TEXT,
                    label = "Custom User-Agent",
                    description = "Optional User-Agent header override",
                    defaultValue = "",
                    currentValue = savedValues["userAgent"].orEmpty()
                )
            )
        }
        return ProviderSettingsUiTarget.NuvioConfig(
            pluginId = plugin.id,
            displayName = plugin.displayName,
            fields = merged.distinctBy { it.key },
            customHeaders = savedHeaders
        )
    }

    override suspend fun saveProviderSettings(
        plugin: PluginMetadata,
        values: Map<String, String>,
        customHeaders: Map<String, String>
    ): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            when (plugin.repoType) {
                RepoType.CLOUDSTREAM -> {
                    cs3PluginLoader.saveProviderSettings(plugin, values, customHeaders).getOrThrow()
                }
                RepoType.HIKARI,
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
