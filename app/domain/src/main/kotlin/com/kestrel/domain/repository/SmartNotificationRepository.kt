// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import com.kestrel.domain.model.NotificationHistoryItem
import kotlinx.coroutines.flow.Flow

data class SmartSyncReport(
    val newRepoExtensionsCount: Int = 0,
    val updatedPluginsCount: Int = 0,
    val newAppReleaseVersion: String? = null,
    val newContentCount: Int = 0,
    val generatedNotifications: List<NotificationHistoryItem> = emptyList(),
    val errors: List<String> = emptyList()
)

interface SmartNotificationRepository {
    val notificationEvents: Flow<NotificationHistoryItem>

    fun scheduleDailySync()

    suspend fun runSmartCheck(manual: Boolean = false): SmartSyncReport

    suspend fun runAutoCheckIfDue(
        minIntervalMs: Long = DEFAULT_AUTO_CHECK_INTERVAL_MS
    ): SmartSyncReport? = null

    companion object {
        const val DEFAULT_AUTO_CHECK_INTERVAL_MS = 2L * 60L * 60L * 1000L
    }
}
