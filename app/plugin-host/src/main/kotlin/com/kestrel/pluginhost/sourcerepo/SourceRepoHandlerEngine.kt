// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.aniyomi.LoadedNovelSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Universal SourceRepoHandlerEngine coordinating external provider ecosystems inside Kestrel
 * through dedicated ecosystem adapters while preserving Kestrel's own architecture, DB, UI,
 * readers, and playback pipeline.
 *
 * Guarantees strict provider isolation:
 * - Separate adapter per ecosystem ([SeanimeSourceAdapter], [AidokuSourceAdapter],
 *   [PaperSourceAdapter], [SuwatteSourceAdapter], [KomikkuSourceAdapter], [NovelEcosystemAdapters])
 * - Composite cache keys (`sourceId||url`) so two providers never share/leak catalog or summary rows
 * - Independent loaded-extension tracking and clean per-provider unload/eviction
 */
@Singleton
class SourceRepoHandlerEngine @Inject constructor(
    val seanimeAdapter: SeanimeSourceAdapter,
    val aidokuAdapter: AidokuSourceAdapter,
    val paperAdapter: PaperSourceAdapter,
    val suwatteAdapter: SuwatteSourceAdapter,
    val komikkuAdapter: KomikkuSourceAdapter,
    val novelAdapters: NovelEcosystemAdapters
) {
    enum class SourceEcosystem {
        SEANIME_ANIME,
        SEANIME_MANGA,
        AIDOKU,
        PAPERBACK,
        SUWATTE,
        KOMIKKU_KOTATSU,
        ANIYOMI,
        LNREADER,
        IREADER,
        TSUNDOKU,
        ANYMEX,
        LEGADO,
        ECHO
    }

    /**
     * Composite key cache enforcing strict per-provider isolation (`sourceId||url`).
     */
    private val summaryIsolationCache = ConcurrentHashMap<String, MangaSummary>()
    private val sourceLocks = ConcurrentHashMap<String, Mutex>()

    fun resolveEcosystem(ext: MangaExtensionMetadata): SourceEcosystem = when (ext.pluginKind) {
        MangaPluginKind.SEANIME_MANGA -> SourceEcosystem.SEANIME_MANGA
        MangaPluginKind.AIDOKU -> SourceEcosystem.AIDOKU
        MangaPluginKind.PAPERBACK, MangaPluginKind.PAPERBACK_NOVEL -> SourceEcosystem.PAPERBACK
        MangaPluginKind.SUWATTE, MangaPluginKind.SUWATTE_NOVEL -> SourceEcosystem.SUWATTE
        MangaPluginKind.KOTATSU -> SourceEcosystem.KOMIKKU_KOTATSU
        MangaPluginKind.ANIYOMI -> SourceEcosystem.ANIYOMI
        MangaPluginKind.LNREADER -> SourceEcosystem.LNREADER
        MangaPluginKind.IREADER -> SourceEcosystem.IREADER
        MangaPluginKind.TSUNDOKU -> SourceEcosystem.TSUNDOKU
        MangaPluginKind.ANYMEX_MANGA, MangaPluginKind.ANYMEX_NOVEL -> SourceEcosystem.ANYMEX
        MangaPluginKind.LEGADO, MangaPluginKind.LEGADO_MANGA -> SourceEcosystem.LEGADO
        MangaPluginKind.ECHO_MANGA, MangaPluginKind.ECHO_NOVEL -> SourceEcosystem.ECHO
    }

    fun summaryCacheKey(sourceId: String, itemUrl: String): String = "${sourceId}||${itemUrl}"

    fun cacheSummaries(items: List<MangaSummary>) {
        items.forEach { item ->
            summaryIsolationCache[summaryCacheKey(item.sourceId, item.url)] = item
        }
    }

    fun getCachedSummary(sourceId: String, itemUrl: String): MangaSummary? =
        summaryIsolationCache[summaryCacheKey(sourceId, itemUrl)]

    fun clearSourceCache(sourceId: String) {
        val prefix = "${sourceId}||"
        summaryIsolationCache.keys.removeIf { it.startsWith(prefix) }
        sourceLocks.remove(sourceId)
    }

    fun clearAllCaches() {
        summaryIsolationCache.clear()
    }

    fun registerVideoPlugin(plugin: PluginMetadata, scriptFile: File): SourceProvider? =
        when (plugin.repoType) {
            RepoType.SEANIME -> seanimeAdapter.registerVideoProvider(plugin, scriptFile)
            else -> null
        }

    suspend fun loadMangaOrNovelFromDisk(
        ext: MangaExtensionMetadata,
        localFile: File?
    ): Result<List<MangaSourceDescriptor>> = runCatching {
        when (resolveEcosystem(ext)) {
            SourceEcosystem.AIDOKU -> {
                val f = localFile ?: error("Missing local .aix file for ${ext.name}")
                val p = aidokuAdapter.registerExtension(ext, f)
                listOf(descriptorOf(p))
            }
            SourceEcosystem.PAPERBACK -> {
                val f = localFile ?: error("Missing local Paperback bundle for ${ext.name}")
                val p = paperAdapter.registerExtension(ext, f)
                listOf(descriptorOf(p))
            }
            SourceEcosystem.SUWATTE -> {
                val f = localFile ?: error("Missing local Suwatte bundle for ${ext.name}")
                val p = suwatteAdapter.registerExtension(ext, f)
                listOf(descriptorOf(p))
            }
            SourceEcosystem.SEANIME_MANGA -> {
                val f = localFile ?: error("Missing local Seanime script for ${ext.name}")
                val p = seanimeAdapter.registerMangaProvider(ext, f)
                listOf(descriptorOf(p))
            }
            SourceEcosystem.KOMIKKU_KOTATSU -> {
                val p = komikkuAdapter.registerKotatsuParser(ext, localFile)
                listOf(descriptorOf(p))
            }
            SourceEcosystem.LNREADER -> {
                val f = localFile ?: error("Missing local LNReader script for ${ext.name}")
                val src = novelAdapters.registerLnReaderPlugin(ext, f)
                listOf(
                    MangaSourceDescriptor(
                        id = src.sourceId,
                        name = src.name,
                        lang = src.lang,
                        baseUrl = src.baseUrl,
                        isVideo = false
                    )
                )
            }
            SourceEcosystem.ANYMEX, SourceEcosystem.LEGADO -> {
                val p = novelAdapters.loadAnymeXOrLegado(ext).getOrThrow()
                listOf(descriptorOf(p))
            }
            SourceEcosystem.IREADER -> {
                val loaded = novelAdapters.loadIReaderExtension(ext).getOrThrow()
                if (loaded.descriptors.isNotEmpty()) loaded.descriptors
                else loaded.providers.map { descriptorOf(it) }
            }
            SourceEcosystem.ANIYOMI, SourceEcosystem.TSUNDOKU -> {
                val loaded = if (ext.pluginKind == MangaPluginKind.TSUNDOKU) {
                    novelAdapters.loadTsundokuExtension(ext).getOrThrow()
                } else {
                    komikkuAdapter.loadAniyomiExtension(ext).getOrThrow()
                }
                val resolved = (loaded.mangaProviders + loaded.novelProviders).map { descriptorOf(it) }
                if (resolved.isNotEmpty()) resolved else loaded.descriptors
            }
            else -> emptyList()
        }
    }

    fun unloadExtension(ext: MangaExtensionMetadata) {
        ext.sources.forEach { clearSourceCache(it.id) }
        clearSourceCache(ext.packageName)
        clearSourceCache(ext.id)
        seanimeAdapter.unloadManga(ext.id)
        aidokuAdapter.unload(ext.id)
        paperAdapter.unload(ext.id)
        suwatteAdapter.unload(ext.id)
        komikkuAdapter.unload(ext.id)
        novelAdapters.unload(ext.id)
    }

    fun unloadVideoPlugin(pluginId: String, repoType: RepoType) {
        if (repoType == RepoType.SEANIME) {
            seanimeAdapter.unloadVideo(pluginId)
        }
    }

    fun getAllLoadedMangaProviders(): List<MangaSourceProvider> =
        (komikkuAdapter.getAllProviders() +
            novelAdapters.getAllAnymeXMangaProviders() +
            aidokuAdapter.getAllProviders() +
            paperAdapter.getAllMangaProviders() +
            suwatteAdapter.getAllMangaProviders() +
            seanimeAdapter.getAllMangaProviders())
            .distinctBy { it.sourceId }

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        komikkuAdapter.findProvider(extensionId, sourceId)
            ?: aidokuAdapter.findProvider(extensionId, sourceId)
            ?: paperAdapter.findMangaProvider(extensionId, sourceId)
            ?: suwatteAdapter.findMangaProvider(extensionId, sourceId)
            ?: seanimeAdapter.findMangaProvider(extensionId, sourceId)
            ?: novelAdapters.findAnymeXMangaProvider(extensionId, sourceId)

    fun getAllLoadedScriptNovelProviders(): List<MangaSourceProvider> =
        (novelAdapters.getAllScriptNovelProviders() +
            paperAdapter.getAllNovelProviders() +
            suwatteAdapter.getAllNovelProviders())
            .distinctBy { it.sourceId }

    fun findScriptNovelProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        novelAdapters.findScriptNovelProvider(extensionId, sourceId)
            ?: paperAdapter.findNovelProvider(extensionId, sourceId)
            ?: suwatteAdapter.findNovelProvider(extensionId, sourceId)

    fun getAllLnReaderSources(): List<LoadedNovelSource> =
        novelAdapters.getAllLnReaderSources()

    fun findLnReaderSource(extensionId: String, sourceId: String): LoadedNovelSource? =
        novelAdapters.findLnReaderSource(extensionId, sourceId)

    suspend fun getPopularIsolated(provider: MangaSourceProvider, page: Int): Result<MangaCatalogPage> =
        withSourceLock(provider.sourceId) {
            provider.getPopular(page).onSuccess { cacheSummaries(it.items) }
        }

    suspend fun getLatestIsolated(provider: MangaSourceProvider, page: Int): Result<MangaCatalogPage> =
        withSourceLock(provider.sourceId) {
            provider.getLatest(page).onSuccess { cacheSummaries(it.items) }
        }

    suspend fun searchIsolated(provider: MangaSourceProvider, query: String, page: Int): Result<MangaCatalogPage> =
        withSourceLock(provider.sourceId) {
            provider.search(query, page).onSuccess { cacheSummaries(it.items) }
        }

    suspend fun loadDetailsIsolated(
        provider: MangaSourceProvider,
        extensionId: String,
        sourceId: String,
        mangaUrl: String
    ): Result<MangaDetails> = withSourceLock(provider.sourceId) {
        val seed = getCachedSummary(sourceId, mangaUrl)
            ?: getCachedSummary(provider.sourceId, mangaUrl)
            ?: MangaSummary(
                id = "${sourceId}:${mangaUrl}",
                extensionId = extensionId,
                sourceId = sourceId,
                sourceName = provider.name,
                title = "",
                url = mangaUrl
            )
        provider.getDetails(seed)
    }

    suspend fun loadPagesIsolated(
        provider: MangaSourceProvider,
        chapter: MangaChapter
    ): Result<List<MangaPage>> = withSourceLock(provider.sourceId) {
        provider.getPages(chapter)
    }

    suspend fun loadNovelChapterContent(
        provider: MangaSourceProvider,
        chapter: MangaChapter
    ): Result<NovelChapterContent> = withSourceLock(provider.sourceId) {
        novelAdapters.loadNovelChapterContent(provider, chapter)
    }

    private suspend inline fun <T> withSourceLock(sourceId: String, crossinline block: suspend () -> T): T {
        val lock = sourceLocks.computeIfAbsent(sourceId) { Mutex() }
        return lock.withLock { block() }
    }

    private fun descriptorOf(provider: MangaSourceProvider): MangaSourceDescriptor =
        MangaSourceDescriptor(
            id = provider.sourceId,
            name = provider.name,
            lang = provider.lang,
            baseUrl = provider.baseUrl,
            isVideo = false
        )
}
