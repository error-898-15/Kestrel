// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.anymex

import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.legado.LegadoBookSource
import com.kestrel.pluginhost.legado.LegadoNovelProvider
import com.kestrel.pluginhost.legado.LegadoRuleEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bridges AnymeX (Sora / Mangayomi JS) and Legado 3.0 extensions cleanly into
 * `CompositePluginRuntimeLoader` (for `RepoType.ANYMEX` video providers)
 * and `MangaRepositoryImpl` (for `MangaPluginKind.ANYMEX_MANGA`, `ANYMEX_NOVEL`, `LEGADO`, and `LEGADO_MANGA`).
 */
@Singleton
class AnymeXAndLegadoRuntimeBridge @Inject constructor(
    private val anymeXJsEngine: AnymeXJsEngine,
    private val legadoRuleEngine: LegadoRuleEngine,
    private val adapterRegistry: AdapterRegistry,
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    /**
     * Loads an installed AnymeX Video plugin (`RepoType.ANYMEX`) and registers it in `AdapterRegistry`.
     */
    suspend fun loadAnymeXVideoPlugin(plugin: PluginMetadata): Result<List<SourceProvider>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(plugin.repoType == RepoType.ANYMEX) { "Not an AnymeX video plugin" }
                val parts = plugin.internalName.split("|")
                val format = parts.getOrNull(0)?.ifBlank { "MANGAYOMI" } ?: "MANGAYOMI"
                val baseUrl = parts.getOrNull(1).orEmpty()
                val sourceId = parts.getOrNull(2)?.ifBlank { plugin.id } ?: plugin.id
                val scriptCode = readLocalOrRemoteScript(plugin.localFilePath, plugin.downloadUrl)
                val descriptor = AnymeXSourceDescriptor(
                    id = sourceId,
                    name = plugin.displayName,
                    lang = plugin.language,
                    baseUrl = baseUrl,
                    iconUrl = plugin.iconUrl,
                    version = plugin.version.toString(),
                    itemType = 1,
                    format = format,
                    sourceCodeUrl = plugin.downloadUrl
                )
                val adapter = AnymeXAnimeAdapter(
                    pluginId = plugin.id,
                    descriptor = descriptor,
                    scriptCode = scriptCode,
                    engine = anymeXJsEngine,
                    tvTypes = plugin.tvTypes
                )
                adapterRegistry.unregisterByPlugin(plugin.id)
                adapterRegistry.register(adapter)
                listOf<SourceProvider>(adapter)
            }
        }

    /**
     * Loads an installed AnymeX Manga/Novel or Legado Novel/Manga extension into Kestrel's Manga & Novel pipeline.
     */
    suspend fun loadMangaOrNovelExtension(ext: MangaExtensionMetadata): Result<MangaSourceProvider> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (ext.pluginKind) {
                    MangaPluginKind.LEGADO, MangaPluginKind.LEGADO_MANGA -> {
                        val rawJson = ext.jarUrl?.takeIf { it.isNotBlank() }
                            ?: ext.localApkPath?.let { File(it).takeIf(File::exists)?.readText() }
                            ?: error("Missing Legado BookSource JSON for ${ext.name}")
                        val bookSource = json.decodeFromString<LegadoBookSource>(rawJson)
                        LegadoNovelProvider(
                            extensionId = ext.id,
                            bookSource = bookSource,
                            engine = legadoRuleEngine
                        )
                    }
                    MangaPluginKind.ANYMEX_MANGA, MangaPluginKind.ANYMEX_NOVEL -> {
                        val remoteUrl = ext.apkUrl
                            .removePrefix("anymex-novel://")
                            .removePrefix("anymex-manga://")
                        val scriptCode = readLocalOrRemoteScript(ext.localApkPath, remoteUrl)
                        val descriptor = AnymeXSourceDescriptor(
                            id = ext.id,
                            name = ext.name,
                            lang = ext.lang.lowercase(),
                            baseUrl = ext.sources.firstOrNull()?.baseUrl.orEmpty(),
                            iconUrl = ext.iconUrl,
                            version = ext.versionName,
                            itemType = if (ext.pluginKind == MangaPluginKind.ANYMEX_NOVEL) 2 else 0,
                            format = "MANGAYOMI",
                            sourceCodeUrl = remoteUrl
                        )
                        AnymeXMangaNovelAdapter(
                            extensionId = ext.id,
                            descriptor = descriptor,
                            scriptCode = scriptCode,
                            engine = anymeXJsEngine
                        )
                    }
                    else -> error("Unsupported extension kind for AnymeX/Legado bridge: ${ext.pluginKind}")
                }
            }
        }

    private fun readLocalOrRemoteScript(localPath: String?, remoteUrl: String): String {
        if (!localPath.isNullOrBlank()) {
            val f = File(localPath)
            if (f.exists() && f.length() > 0L) return f.readText()
        }
        val req = Request.Builder()
            .url(remoteUrl)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            )
            .get()
            .build()
        return okHttpClient.newCall(req).execute().use { resp ->
            require(resp.isSuccessful) { "Failed to download extension script (HTTP ${resp.code})" }
            resp.body?.string().orEmpty()
        }
    }
}
