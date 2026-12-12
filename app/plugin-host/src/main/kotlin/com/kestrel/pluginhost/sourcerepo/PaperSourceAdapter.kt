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
 * Paperback v0.8 / v0.9 ecosystem adapter inside [SourceRepoHandlerEngine].
 * Handles both Manga (`PAPERBACK`) and Novel (`PAPERBACK_NOVEL`) Paperback extensions
 * through isolated QuickJS contexts and persistent per-source Application state.
 */
@Singleton
class PaperSourceAdapter @Inject constructor(
    private val suwattePaperbackAidokuEngine: SuwattePaperbackAidokuEngine
) {
    fun supports(ext: MangaExtensionMetadata): Boolean =
        ext.pluginKind == MangaPluginKind.PAPERBACK || ext.pluginKind == MangaPluginKind.PAPERBACK_NOVEL

    fun registerExtension(ext: MangaExtensionMetadata, jsFile: File): MangaSourceProvider {
        require(jsFile.exists() && jsFile.length() > 32L) {
            "Paperback bundle missing for ${ext.name}"
        }
        return suwattePaperbackAidokuEngine.registerExtension(ext, jsFile)
    }

    fun unload(extensionId: String) {
        suwattePaperbackAidokuEngine.unload(extensionId)
    }

    fun getAllMangaProviders(): List<MangaSourceProvider> =
        suwattePaperbackAidokuEngine.getAllMangaProviders()
            .filter { it.sourceId.startsWith("paperback:") }

    fun getAllNovelProviders(): List<SuwattePaperbackAidokuEngine.NovelCapableProvider> =
        suwattePaperbackAidokuEngine.getAllNovelProviders()
            .filter { it.sourceId.startsWith("paperback:") }

    fun findMangaProvider(extensionId: String, sourceId: String): MangaSourceProvider? =
        suwattePaperbackAidokuEngine.findMangaProvider(extensionId, sourceId)
            ?.takeIf { it.sourceId.startsWith("paperback:") }

    fun findNovelProvider(extensionId: String, sourceId: String): SuwattePaperbackAidokuEngine.NovelCapableProvider? =
        suwattePaperbackAidokuEngine.findNovelProvider(extensionId, sourceId)
            ?.takeIf { it.sourceId.startsWith("paperback:") }
}
