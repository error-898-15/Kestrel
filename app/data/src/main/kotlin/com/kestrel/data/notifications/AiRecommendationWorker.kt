// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kestrel.domain.repository.AiCuratorRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager job that asks the user's configured AI Curator to inspect latest releases
 * against their watch history/ratings and send a "Maybe you'll like..." notification.
 */
class AiRecommendationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface AiWorkerEntryPoint {
        fun aiCuratorRepository(): AiCuratorRepository
    }

    override suspend fun doWork(): Result = try {
        val ep = EntryPointAccessors.fromApplication(applicationContext, AiWorkerEntryPoint::class.java)
        ep.aiCuratorRepository().generateProactiveRecommendations(triggerNotification = true)
        Result.success()
    } catch (_: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.failure()
    }

    companion object {
        private const val WORK_NAME = "kestrel_ai_proactive_recommendations"

        fun schedule(context: Context, intervalHours: Long = 12L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<AiRecommendationWorker>(
                intervalHours.coerceAtLeast(6L),
                TimeUnit.HOURS
            ).setConstraints(constraints).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}
