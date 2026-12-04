// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.di

import android.os.Process
import com.kestrel.core.network.DisguisedHlsMediaInterceptor
import com.kestrel.core.network.KestrelCookieJar
import com.kestrel.core.network.KestrelDohDns
import com.kestrel.core.perf.BackgroundThreadPriority
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        // PERF: the default OkHttp dispatcher allows only 64 calls / 5 per host for EVERY provider,
        // catalog and addon call together, and runs them at UI-thread priority. Providers now get
        // a doubled limit (128 / 12) on their own low-priority threads. Posters have a separate
        // client + dispatcher (see KestrelImageLoading), so they never wait behind providers.
        .dispatcher(
            Dispatcher(lowPriorityHttpExecutor()).apply {
                maxRequests = 128
                maxRequestsPerHost = 12
            }
        )
        .dns(KestrelDohDns)
        .cookieJar(KestrelCookieJar)
        .addInterceptor(DisguisedHlsMediaInterceptor)
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /**
     * PERF: provider scraping, JSON / HTML parsing and plugin code all run on this dispatcher.
     * On Dispatchers.IO those threads run at the SAME priority as the UI thread, so while a
     * provider was loading its catalog the CPU was shared 50/50 with scrolling and the list
     * stuttered. These threads run slightly below normal priority (nice 9: still on the big cores
     * when the CPU is free, but the UI / render thread always wins when it is busy).
     * Pool size is the same as Dispatchers.IO (64 threads, idle threads are released).
     */
    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher {
        val counter = AtomicInteger(0)
        val factory = ThreadFactory { task ->
            Thread(
                {
                    runCatching {
                        Process.setThreadPriority(
                            Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE
                        )
                    }
                    task.run()
                },
                "kestrel-io-${counter.incrementAndGet()}"
            ).apply { isDaemon = true }
        }
        val executor = ThreadPoolExecutor(
            64, 64, 30L, TimeUnit.SECONDS, LinkedBlockingQueue(), factory
        ).apply { allowCoreThreadTimeOut(true) }
        return executor.asCoroutineDispatcher()
    }

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    /** Same shape as OkHttp's own executor (grows on demand, idle threads die), but low priority. */
    private fun lowPriorityHttpExecutor(): ExecutorService {
        val counter = AtomicInteger(0)
        return ThreadPoolExecutor(
            0, Int.MAX_VALUE, 60L, TimeUnit.SECONDS, SynchronousQueue(),
            ThreadFactory { task ->
                Thread(
                    {
                        BackgroundThreadPriority.lowerCurrentThread()
                        task.run()
                    },
                    "kestrel-http-${counter.incrementAndGet()}"
                ).apply { isDaemon = true }
            }
        )
    }
}
