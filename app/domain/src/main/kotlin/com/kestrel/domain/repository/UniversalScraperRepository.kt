// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.UniversalDomainCandidate
import com.kestrel.domain.model.UniversalScraperInspectResult
import com.kestrel.domain.model.UniversalScraperSite
import com.kestrel.domain.model.UniversalScraperTestResult
import kotlinx.coroutines.flow.Flow

interface UniversalScraperRepository {
    val sites: Flow<List<UniversalScraperSite>>

    suspend fun syncActiveScrapers()

    suspend fun discoverDomains(rawQuery: String): Result<List<UniversalDomainCandidate>>

    suspend fun inspectAndAddSite(
        rawUrl: String,
        customHeaders: Map<String, String> = emptyMap()
    ): Result<UniversalScraperInspectResult>

    suspend fun saveSite(site: UniversalScraperSite): Result<Unit>
    suspend fun setSiteEnabled(siteId: String, enabled: Boolean): Result<Unit>
    suspend fun removeSite(siteId: String): Result<Unit>
    suspend fun testSite(siteId: String): Result<UniversalScraperTestResult>
}
