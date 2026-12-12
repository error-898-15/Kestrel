// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.MangaCatalogPage
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPage
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.pluginhost.suwatte.SuwattePaperbackAidokuEngine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Aidoku ecosystem adapter routing `.aix` WASM packages through [SuwattePaperbackAidokuEngine]
 * with isolated per-source identity and strict error surfacing.
 */
@Singleton
class AidokuSourceAdapter @Inject constructor(
    private val suwattePaperbackAidokuEngine: SuwattePaperbackAidokuEngine
) {
    fun registerExtension(ext: MangaExtensionMetadata, aixFile: File): MangaSourceProvider {
        require(aixFile.exists() && aixFile.length() > 64L) {
            "Aidoku .aix archive is missing or corrupted for ${ext.name}"
        }
        return suwattePaperbackAidokuEngine.registerExtension(ext, aixFile)
    }

    fun unload(extensionId: String) {
        suwattePaperbackAidokuEngine.unload(extensionId)
    }

    fun getAllProviders(): List<MangaSourceProvider> =
        suwattePaperbackAidokuEngine.getAllMangaProviders()
            .filter { it.sourceId.startsWith("aidoku:") }

    fun findProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        suwattePaperbackAidokuEngine.findMangaProvider(extensionId, sourceId)
            ?.takeIf { it.sourceId.startsWith("aidoku:") }

    suspend fun getPopular(provider: MangaSourceProvider, page: Int): Result<MangaCatalogPage> =
        provider.getPopular(page)

    suspend fun getLatest(provider: MangaSourceProvider, page: Int): Result<MangaCatalogPage> =
        provider.getLatest(page)

    suspend fun search(provider: MangaSourceProvider, query: String, page: Int): Result<MangaCatalogPage> =
        provider.search(query, page)

    suspend fun getDetails(provider: MangaSourceProvider, manga: MangaSummary): Result<MangaDetails> =
        provider.getDetails(manga)

    suspend fun getPages(provider: MangaSourceProvider, chapter: MangaChapter): Result<List<MangaPage>> =
        provider.getPages(chapter)
}
