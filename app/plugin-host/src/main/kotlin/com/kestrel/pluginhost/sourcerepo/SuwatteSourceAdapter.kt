// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.sourcerepo

import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaPluginKind
import com.kestrel.domain.provider.MangaSourceProvider
import com.kestrel.pluginhost.suwatte.SuwattePaperbackAidokuEngine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Suwatte V5 / V6 / V7 (`.stt` archive & Daisuke runner JS) ecosystem adapter.
 * Routes Manga (`SUWATTE`) and Novel (`SUWATTE_NOVEL`) extensions through isolated per-source
 * QuickJS runtimes with Suwatte's ObjectStore, SecureStore, HttpClient, and NetworkClient hosts.
 */
@Singleton
class SuwatteSourceAdapter @Inject constructor(
    private val suwattePaperbackAidokuEngine: SuwattePaperbackAidokuEngine
) {
    fun supports(ext: MangaExtensionMetadata): Boolean =
        ext.pluginKind == MangaPluginKind.SUWATTE || ext.pluginKind == MangaPluginKind.SUWATTE_NOVEL

    fun registerExtension(ext: MangaExtensionMetadata, sttFile: File): MangaSourceProvider {
        require(sttFile.exists() && sttFile.length() > 32L) {
            "Suwatte runner file missing for ${ext.name}"
        }
        return suwattePaperbackAidokuEngine.registerExtension(ext, sttFile)
    }

    fun unload(extensionId: String) {
        suwattePaperbackAidokuEngine.unload(extensionId)
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> =
        suwattePaperbackAidokuEngine.getAllMangaProviders()
            .filter { it.sourceId.startsWith("suwatte:") }

    fun getAllNovelProviders(): List<SuwattePaperbackAidokuEngine.NovelCapableProvider> =
        suwattePaperbackAidokuEngine.getAllNovelProviders()
            .filter { it.sourceId.startsWith("suwatte:") }

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        suwattePaperbackAidokuEngine.findMangaProvider(extensionId, sourceId)
            ?.takeIf { it.sourceId.startsWith("suwatte:") }

    fun findNovelProvider(extensionId: String, sourceId: String): SuwattePaperbackAidokuEngine.NovelCapableProvider? =
        suwattePaperbackAidokuEngine.findNovelProvider(extensionId, sourceId)
            ?.takeIf { it.sourceId.startsWith("suwatte:") }
}
