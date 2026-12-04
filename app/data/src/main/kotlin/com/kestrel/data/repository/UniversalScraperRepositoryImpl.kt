// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.preferences.UniversalScraperStore
import com.kestrel.domain.model.UniversalScraperInspectResult
import com.kestrel.domain.model.UniversalScraperSite
import com.kestrel.domain.model.UniversalScraperTestResult
import com.kestrel.domain.repository.UniversalScraperRepository
import com.kestrel.pluginhost.scraper.UniversalAdBlocker
import com.kestrel.pluginhost.scraper.UniversalHtmlHeuristicEngine
import com.kestrel.pluginhost.scraper.UniversalScraperRuntimeManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UniversalScraperRepositoryImpl @Inject constructor(
    private val store: UniversalScraperStore,
    private val engine: UniversalHtmlHeuristicEngine,
    private val runtimeManager: UniversalScraperRuntimeManager,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : UniversalScraperRepository {

    override val sites: Flow<List<UniversalScraperSite>> = store.sites

    override suspend fun syncActiveScrapers() = withContext(ioDispatcher) {
        val existing = store.getAll()
        // Auto-backfill crisp website logos for sites added prior to this upgrade
        val migrated = existing.map { site ->
            if (site.iconUrl.isNullOrBlank()) {
                val fallback = UniversalAdBlocker.fallbackFaviconUrl(site.baseUrl)
                if (!fallback.isNullOrBlank()) {
                    val updated = site.copy(iconUrl = fallback)
                    runCatching { store.upsert(updated) }
                    updated
                } else {
                    site
                }
            } else {
                site
            }
        }
        runtimeManager.syncSites(migrated, notifyHome = false)
    }

    override suspend fun inspectAndAddSite(
        rawUrl: String,
        customHeaders: Map<String, String>
    ): Result<UniversalScraperInspectResult> = withContext(ioDispatcher) {
        runCatching {
            val inspected = engine.inspectSite(rawUrl, customHeaders)
            store.upsert(inspected.site)
            runtimeManager.syncSites(store.getAll(), notifyHome = true)
            inspected
        }
    }

    override suspend fun saveSite(site: UniversalScraperSite): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            val normalized = if (site.iconUrl.isNullOrBlank()) {
                site.copy(iconUrl = UniversalAdBlocker.fallbackFaviconUrl(site.baseUrl))
            } else {
                site
            }
            store.upsert(normalized)
            runtimeManager.syncSites(store.getAll(), notifyHome = true)
        }
    }

    override suspend fun setSiteEnabled(siteId: String, enabled: Boolean): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            store.setEnabled(siteId, enabled)
            runtimeManager.syncSites(store.getAll(), notifyHome = true)
        }
    }

    override suspend fun removeSite(siteId: String): Result<Unit> = withContext(ioDispatcher) {
        runCatching {
            store.delete(siteId)
            runtimeManager.syncSites(store.getAll(), notifyHome = true)
        }
    }

    override suspend fun testSite(siteId: String): Result<UniversalScraperTestResult> = withContext(ioDispatcher) {
        runCatching {
            val site = store.getAll().firstOrNull { it.id == siteId }
                ?: error("Scraper site not found")
            val result = engine.runDiagnosticTest(site)
            store.upsert(
                site.copy(
                    iconUrl = site.iconUrl?.takeIf { it.isNotBlank() }
                        ?: UniversalAdBlocker.fallbackFaviconUrl(site.baseUrl),
                    lastTestedEpochMs = System.currentTimeMillis(),
                    lastItemCount = result.catalogCount
                )
            )
            runtimeManager.syncSites(store.getAll(), notifyHome = false)
            result
        }
    }
}
