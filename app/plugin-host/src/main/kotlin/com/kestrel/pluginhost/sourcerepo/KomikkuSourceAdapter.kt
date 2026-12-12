// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.model.MangaSourceDescriptor
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.pluginhost.aniyomi.AniyomiExtensionLoader
import com.kestrel.pluginhost.aniyomi.LoadedAniyomiExtension
import com.kestrel.pluginhost.aniyomi.LnReaderAndKotatsuRuntime
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter handling Komikku / Kotatsu (`kotatsu-parsers`) and Aniyomi / Mihon APK manga sources
 * with isolated provider lookup and lifecycle cleanup so switching between Komikku and any other
 * provider never retains stale catalog or summary state.
 */
@Singleton
class KomikkuSourceAdapter @Inject constructor(
    private val lnKotatsuRuntime: LnReaderAndKotatsuRuntime,
    private val aniyomiExtensionLoader: AniyomiExtensionLoader
) {
    fun registerKotatsuParser(ext: MangaExtensionMetadata, parserFile: File?): MangaSourceProvider =
        lnKotatsuRuntime.registerKotatsuParser(ext, parserFile)

    suspend fun loadAniyomiExtension(ext: MangaExtensionMetadata): Result<LoadedAniyomiExtension> =
        aniyomiExtensionLoader.loadExtension(ext)

    fun unload(extensionId: String) {
        lnKotatsuRuntime.unload(extensionId)
        aniyomiExtensionLoader.unloadExtension(extensionId)
    }

    fun getAllProviders(): List<MangaSourceProvider> =
        (aniyomiExtensionLoader.getAllProviders() + lnKotatsuRuntime.getAllKotatsuProviders())
            .distinctBy { it.sourceId }

    fun findProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        aniyomiExtensionLoader.findProvider(extensionId, sourceId)
            ?: lnKotatsuRuntime.findKotatsuProvider(extensionId, sourceId)

    fun buildDescriptorFromProvider(provider: MangaSourceProvider): MangaSourceDescriptor =
        MangaSourceDescriptor(
            id = provider.sourceId,
            name = provider.name,
            lang = provider.lang,
            baseUrl = provider.baseUrl,
            isVideo = false
        )

    fun supports(kind: MangaPluginKind): Boolean =
        kind == MangaPluginKind.KOTATSU || kind == MangaPluginKind.ANIYOMI
}
