// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.os.Process
import com.hikari.app.HikariApp
import com.lagradost.cloudstream3.CloudStreamApp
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
        CloudStreamApp.bindContextOnly(this)

        KestrelImageLoading.install(this) { okHttpClient.get() }
        BackgroundThreadPriority.install(this)

        appScope.launch {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            val client = okHttpClient.get()
            CloudStreamApp.init(this@KestrelApplication)
            Http.init(this@KestrelApplication, client)
            InjektRegistry.ensureInitialized(this@KestrelApplication, client)

            delay(120L)
            listOf(
                async { runCatching { extensionRepository.get().ensureDefaultRepositoriesSeeded() } },
                async {
                    runCatching {
                        val mangaRepo = mangaRepository.get()
                        mangaRepo.ensureDefaultMangaRepositoriesSeeded()
                        mangaRepo.ensureInstalledExtensionsLoaded()
                    }
                }
            ).awaitAll()

            delay(1_200L)
            runCatching { smartNotificationRepository.get().scheduleDailySync() }
            delay(800L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }
}
