// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.pluginhost.aniyomi.AniyomiExtensionLoader
import com.kestrel.pluginhost.aniyomi.LoadedAniyomiExtension
import com.kestrel.pluginhost.aniyomi.LnReaderAndKotatsuRuntime
import com.kestrel.pluginhost.aniyomi.LoadedNovelSource
import com.kestrel.pluginhost.aniyomi.TsundokuNovelSourceProvider
import com.kestrel.pluginhost.anymex.AnymeXAndLegadoRuntimeBridge
import com.kestrel.pluginhost.anymex.AnymeXMangaNovelAdapter
import com.kestrel.pluginhost.ireader.IReaderExtensionLoader
import com.kestrel.pluginhost.ireader.IReaderNovelProvider
import com.kestrel.pluginhost.ireader.LoadedIReaderExtension
import com.kestrel.pluginhost.legado.LegadoNovelProvider
import com.kestrel.pluginhost.suwatte.SuwattePaperbackAidokuEngine
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aggregates Novel & hybrid script ecosystems inside [SourceRepoHandlerEngine]:
 * - LNReader JS v3 plugins
 * - IReader APK extensions
 * - Tsundoku / NovelSourcery APK extensions
 * - Legado BookSource JSON extensions
 * - AnymeX (Mangayomi / Sora JS) manga & novel extensions
 */
@Singleton
class NovelEcosystemAdapters @Inject constructor(
    private val lnKotatsuRuntime: LnReaderAndKotatsuRuntime,
    private val ireaderExtensionLoader: IReaderExtensionLoader,
    private val aniyomiExtensionLoader: AniyomiExtensionLoader,
    private val anymeXAndLegadoRuntimeBridge: AnymeXAndLegadoRuntimeBridge
) {
    private val scriptNovelProviders = ConcurrentHashMap<String, MangaSourceProvider>()
    private val anymeXMangaProviders = ConcurrentHashMap<String, MangaSourceProvider>()

    fun registerLnReaderPlugin(ext: MangaExtensionMetadata, jsFile: File): LoadedNovelSource =
        lnKotatsuRuntime.registerNovelPlugin(ext, jsFile)

    suspend fun loadIReaderExtension(ext: MangaExtensionMetadata): Result<LoadedIReaderExtension> =
        ireaderExtensionLoader.loadExtension(ext)

    suspend fun loadTsundokuExtension(ext: MangaExtensionMetadata): Result<LoadedAniyomiExtension> =
        aniyomiExtensionLoader.loadExtension(ext)

    suspend fun loadAnymeXOrLegado(ext: MangaExtensionMetadata): Result<MangaSourceProvider> {
        val res = anymeXAndLegadoRuntimeBridge.loadMangaOrNovelExtension(ext)
        res.onSuccess { provider ->
            when (ext.pluginKind) {
                MangaPluginKind.ANYMEX_MANGA, MangaPluginKind.LEGADO_MANGA ->
                    anymeXMangaProviders[ext.id] = provider
                else ->
                    scriptNovelProviders[ext.id] = provider
            }
        }
        return res
    }

    fun unload(extensionId: String) {
        lnKotatsuRuntime.unload(extensionId)
        ireaderExtensionLoader.unloadExtension(extensionId)
        aniyomiExtensionLoader.unloadExtension(extensionId)
        scriptNovelProviders.remove(extensionId)
        anymeXMangaProviders.remove(extensionId)
    }

    fun findLnReaderSource(extensionId: String, sourceId: String): LoadedNovelSource? =
        lnKotatsuRuntime.findNovelSource(extensionId, sourceId)

    fun getAllLnReaderSources(): List<LoadedNovelSource> =
        lnKotatsuRuntime.getAllNovelSources()

    fun getAllScriptNovelProviders(): List<MangaSourceProvider> =
        (scriptNovelProviders.values +
            ireaderExtensionLoader.getAllProviders() +
            aniyomiExtensionLoader.getAllNovelProviders())
            .distinctBy { it.sourceId }

    fun getAllAnymeXMangaProviders(): List<MangaSourceProvider> =
        anymeXMangaProviders.values.toList()

    fun findScriptNovelProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        scriptNovelProviders[extensionId]
            ?: scriptNovelProviders.values.firstOrNull { it.sourceId == sourceId || it.extensionId == extensionId }
            ?: ireaderExtensionLoader.findProvider(extensionId, sourceId)
            ?: aniyomiExtensionLoader.findNovelProvider(extensionId, sourceId)

    fun findAnymeXMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        anymeXMangaProviders[extensionId]
            ?: anymeXMangaProviders.values.firstOrNull { it.sourceId == sourceId || it.extensionId == extensionId }

    suspend fun loadNovelChapterContent(
        provider: MangaSourceProvider,
        chapter: MangaChapter
    ): Result<NovelChapterContent> = when (provider) {
        is LegadoNovelProvider -> provider.loadNovelChapter(chapter)
        is AnymeXMangaNovelAdapter -> provider.getNovelChapterContent(chapter)
        is IReaderNovelProvider -> provider.loadNovelChapterContent(chapter)
        is TsundokuNovelSourceProvider -> provider.loadNovelChapterContent(chapter)
        is SuwattePaperbackAidokuEngine.NovelCapableProvider -> provider.loadNovelChapterContent(chapter)
        else -> Result.failure(IllegalStateException("Unsupported novel provider ${provider.name}"))
    }

    suspend fun loadNovelDetails(
        source: LoadedNovelSource,
        novelUrl: String
    ): Result<MangaDetails> = source.loadDetails(novelUrl)

    suspend fun loadLnChapterContent(
        source: LoadedNovelSource,
        chapter: MangaChapter
    ): Result<NovelChapterContent> = source.loadChapterContent(chapter)

    suspend fun loadScriptNovelDetails(
        provider: MangaSourceProvider,
        cachedSeed: MangaSummary
    ): Result<MangaDetails> = provider.getDetails(cachedSeed)
}
