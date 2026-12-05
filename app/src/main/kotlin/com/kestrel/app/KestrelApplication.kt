// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.os.Process
import com.hikari.app.HikariApp
import com.hikari.app.net.Http
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.perf.BackgroundThreadPriority
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.MangaRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import uy.kohesive.injekt.InjektRegistry
import javax.inject.Inject

@HiltAndroidApp
class KestrelApplication : HikariApp() {

    @Inject
    lateinit var okHttpClient: Lazy<OkHttpClient>

    @Inject
    lateinit var extensionRepository: Lazy<ExtensionRepository>

    @Inject
    lateinit var mangaRepository: Lazy<MangaRepository>

    @Inject
    lateinit var smartNotificationRepository: Lazy<SmartNotificationRepository>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        HikariApp.instance = this

        // PERF: Zero blocking work on Application.onCreate() main thread.
        KestrelImageLoading.install(this) { okHttpClient.get() }
        BackgroundThreadPriority.install(this)

        // PERF: Stagger cold-start background tasks sequentially with background thread priority
        // so first-open UI hydration and 160Hz Home scroll never fight CPU/IO locks.
        appScope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            delay(650L)
            val client = okHttpClient.get()
            Http.init(this@KestrelApplication, client)
            InjektRegistry.ensureInitialized(this@KestrelApplication, client)

            // Wait until Home screen has settled its first frame batch before seeding repos.
            delay(2_200L)
            runCatching { extensionRepository.get().ensureDefaultRepositoriesSeeded() }

            delay(1_800L)
            runCatching {
                val mangaRepo = mangaRepository.get()
                mangaRepo.ensureDefaultMangaRepositoriesSeeded()
                mangaRepo.ensureInstalledExtensionsLoaded()
            }

            delay(2_800L)
            runCatching { smartNotificationRepository.get().scheduleDailySync() }
            delay(3_200L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }
}
