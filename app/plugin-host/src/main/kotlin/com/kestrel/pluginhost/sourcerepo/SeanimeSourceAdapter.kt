// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.domain.model.ResolvedLinks
import com.kestrel.domain.model.ServerSearchTarget
import com.kestrel.domain.model.StreamSource
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.domain.provider.SourceProvider
import com.kestrel.pluginhost.AdapterRegistry
import com.kestrel.pluginhost.seanime.SeanimeDirectResolution
import com.kestrel.pluginhost.seanime.SeanimeDirectResolver
import com.kestrel.pluginhost.seanime.SeanimeProviderCapabilities
import com.kestrel.pluginhost.seanime.SeanimeRuntimeEngine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Isolated Seanime ecosystem adapter bridging both Seanime Video (`AnimeTorrentProvider`,
 * `OnlineStreamingProvider`, `CustomSourceProvider`) and Seanime Manga (`MangaProvider`)
 * extensions inside [SourceRepoHandlerEngine].
 *
 * Implements [SeanimeDirectResolver] on [IsolatedVideoSourceProvider] so multi-server
 * orchestration routes directly into Seanime's native `smartSearch` / `search` /
 * `findEpisodes` / `findEpisodeServer` / `getTorrentMagnetLink` workflows with provider-scoped locks.
 */
@Singleton
class SeanimeSourceAdapter @Inject constructor(
    private val seanimeRuntimeEngine: SeanimeRuntimeEngine,
    private val adapterRegistry: AdapterRegistry
) {
    private val videoLocks = ConcurrentHashMap<String, Mutex>()
    private val mangaLocks = ConcurrentHashMap<String, Mutex>()

    fun registerMangaProvider(ext: MangaExtensionMetadata, scriptFile: File): MangaSourceProvider {
        val delegate = seanimeRuntimeEngine.registerMangaProvider(ext, scriptFile)
        return IsolatedMangaSourceProvider(
            delegate = delegate,
            mutex = mangaLocks.computeIfAbsent(delegate.sourceId) { Mutex() }
        )
    }

    fun registerVideoProvider(plugin: PluginMetadata, scriptFile: File): SourceProvider {
        val delegate = seanimeRuntimeEngine.createVideoProvider(plugin, scriptFile)
        val isolated = IsolatedVideoSourceProvider(
            delegate = delegate,
            mutex = videoLocks.computeIfAbsent(delegate.providerId) { Mutex() }
        )
        adapterRegistry.register(isolated)
        return isolated
    }

    fun unloadManga(extensionId: String) {
        val existing = seanimeRuntimeEngine.getAllMangaProviders().firstOrNull { it.extensionId == extensionId }
        if (existing != null) mangaLocks.remove(existing.sourceId)
        seanimeRuntimeEngine.unloadManga(extensionId)
    }

    fun unloadVideo(pluginId: String) {
        seanimeRuntimeEngine.unloadVideo(pluginId)
        adapterRegistry.unregisterByPlugin(pluginId)
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> =
        seanimeRuntimeEngine.getAllMangaProviders().map { delegate ->
            IsolatedMangaSourceProvider(
                delegate = delegate,
                mutex = mangaLocks.computeIfAbsent(delegate.sourceId) { Mutex() }
            )
        }

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        seanimeRuntimeEngine.findMangaProvider(extensionId, sourceId)?.let { delegate ->
            IsolatedMangaSourceProvider(
                delegate = delegate,
                mutex = mangaLocks.computeIfAbsent(delegate.sourceId) { Mutex() }
            )
        }

    private class IsolatedMangaSourceProvider(
        private val delegate: MangaSourceProvider,
        private val mutex: Mutex
    ) : MangaSourceProvider {
        override val sourceId: String get() = delegate.sourceId
        override val extensionId: String get() = delegate.extensionId
        override val name: String get() = delegate.name
        override val lang: String get() = delegate.lang
        override val baseUrl: String get() = delegate.baseUrl
        override val supportsLatest: Boolean get() = delegate.supportsLatest

        override suspend fun getPopular(page: Int): Result<MangaCatalogPage> = mutex.withLock {
            delegate.getPopular(page).map { p ->
                p.copy(items = p.items.map { it.copy(sourceId = sourceId, extensionId = extensionId, sourceName = name) })
            }
        }

        override suspend fun getLatest(page: Int): Result<MangaCatalogPage> = mutex.withLock {
            delegate.getLatest(page).map { p ->
                p.copy(items = p.items.map { it.copy(sourceId = sourceId, extensionId = extensionId, sourceName = name) })
            }
        }

        override suspend fun search(query: String, page: Int): Result<MangaCatalogPage> = mutex.withLock {
            delegate.search(query, page).map { p ->
                p.copy(items = p.items.map { it.copy(sourceId = sourceId, extensionId = extensionId, sourceName = name) })
            }
        }

        override suspend fun getDetails(manga: MangaSummary): Result<MangaDetails> = mutex.withLock {
            delegate.getDetails(manga)
        }

        override suspend fun getChapters(manga: MangaSummary): Result<List<MangaChapter>> = mutex.withLock {
            delegate.getChapters(manga)
        }

        override suspend fun getPages(chapter: MangaChapter): Result<List<MangaPage>> = mutex.withLock {
            delegate.getPages(chapter)
        }
    }

    private class IsolatedVideoSourceProvider(
        private val delegate: SourceProvider,
        private val mutex: Mutex
    ) : SourceProvider by delegate, SeanimeDirectResolver {
        override val repoType: RepoType get() = delegate.repoType

        override suspend fun getCatalog(page: Int): Result<List<CatalogRow>> = mutex.withLock {
            delegate.getCatalog(page)
        }

        override suspend fun search(query: String, page: Int): Result<List<MediaSummary>> = mutex.withLock {
            delegate.search(query, page)
        }

        override suspend fun load(url: String): Result<MediaDetails> = mutex.withLock {
            delegate.load(url)
        }

        override suspend fun getLinks(data: String): Result<ResolvedLinks> = mutex.withLock {
            delegate.getLinks(data)
        }

        override suspend fun probeCapabilities(): SeanimeProviderCapabilities = mutex.withLock {
            (delegate as? SeanimeDirectResolver)?.probeCapabilities() ?: SeanimeProviderCapabilities()
        }

        override suspend fun resolveDirectForTarget(
            target: ServerSearchTarget,
            timeoutMs: Long
        ): Result<SeanimeDirectResolution> = mutex.withLock {
            val resolver = delegate as? SeanimeDirectResolver
                ?: return@withLock Result.failure(IllegalStateException("Provider does not support direct Seanime resolution"))
            resolver.resolveDirectForTarget(target, timeoutMs)
        }

        override suspend fun resolveTorrentPlaybackUrl(
            stream: StreamSource,
            timeoutMs: Long
        ): Result<StreamSource> = mutex.withLock {
            val resolver = delegate as? SeanimeDirectResolver ?: return@withLock Result.success(stream)
            resolver.resolveTorrentPlaybackUrl(stream, timeoutMs)
        }
    }
}
