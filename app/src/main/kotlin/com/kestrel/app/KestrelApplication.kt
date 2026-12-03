// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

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

        // PERF: Register Coil's image loader factory lazily without instantiating OkHttpClient
        // or touching disk caches on the Application main thread.
        KestrelImageLoading.install(this) { okHttpClient.get() }

        // Lightweight (~0.1ms): register before MainActivity starts so onActivityStarted is never missed.
        BackgroundThreadPriority.install(this)

        // PERF: Defer heavy singleton construction (OkHttpClient, Room DB, InjektRegistry,
        // plugin loaders, default repo seeding) off the cold-start critical path so MainActivity
        // draws its first intro frame immediately.
        appScope.launch {
            delay(250L)
            val client = okHttpClient.get()
            Http.init(this@KestrelApplication, client)
            InjektRegistry.ensureInitialized(this@KestrelApplication, client)
        }
        appScope.launch {
            // Defer default repo seeding until after active providers begin loading.
            delay(1_800L)
            extensionRepository.get().ensureDefaultRepositoriesSeeded()
        }
        appScope.launch {
            delay(2_400L)
            val mangaRepo = mangaRepository.get()
            mangaRepo.ensureDefaultMangaRepositoriesSeeded()
            mangaRepo.ensureInstalledExtensionsLoaded()
        }
        appScope.launch {
            delay(3_200L)
            runCatching { smartNotificationRepository.get().scheduleDailySync() }
            delay(3_000L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }
}
