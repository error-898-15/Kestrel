// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.notifications

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.domain.model.CatalogRow
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.MediaType
import com.kestrel.domain.model.NotificationCategory
import com.kestrel.domain.model.NotificationHistoryItem
import com.kestrel.domain.model.PluginInstallState
import com.kestrel.domain.repository.AppUpdateRepository
import com.kestrel.domain.repository.CatalogRepository
import com.kestrel.domain.repository.ExtensionRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.kestrel.domain.repository.SmartSyncReport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SmartNotificationManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val extensionRepository: ExtensionRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val catalogRepository: CatalogRepository,
    private val appPreferences: AppPreferences,
    private val notificationHelper: KestrelNotificationHelper,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : SmartNotificationRepository {

    private val syncMutex = Mutex()
    private val _notificationEvents = MutableSharedFlow<NotificationHistoryItem>(extraBufferCapacity = 16)
    override val notificationEvents: Flow<NotificationHistoryItem> = _notificationEvents.asSharedFlow()

    override fun scheduleDailySync() {
        notificationHelper.ensureChannels()
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<KestrelDailySyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            DAILY_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    override suspend fun runAutoCheckIfDue(minIntervalMs: Long): SmartSyncReport? =
        withContext(ioDispatcher) {
            val prefs = appPreferences.notificationPreferences.first()
            if (!prefs.enabled) return@withContext null
            val elapsed = System.currentTimeMillis() - prefs.lastSyncEpochMs
            if (prefs.lastSyncEpochMs > 0L && elapsed < minIntervalMs) {
                return@withContext null
            }
            runSmartCheck(manual = false)
        }

    override suspend fun runSmartCheck(manual: Boolean): SmartSyncReport =
        withContext(ioDispatcher) {
            syncMutex.withLock {
                val prefs = appPreferences.notificationPreferences.first()
                if (!prefs.enabled && !manual) {
                    return@withLock SmartSyncReport()
                }
                val now = System.currentTimeMillis()
                val emittedItems = ArrayList<NotificationHistoryItem>()
                val errors = ArrayList<String>()
                var newExtTotal = 0
                var pluginUpdateCount = 0
                var appUpdateVer: String? = null
                var newContentCount = 0

                // 1. Refresh healthy repositories to detect genuinely new extensions & plugin updates
                val repos = extensionRepository.repositories.first()
                for (repo in repos) {
                    runCatching { extensionRepository.refreshRepository(repo.id) }
                        .onFailure { err ->
                            if (err is CancellationException) throw err
                            errors.add("${repo.name}: ${err.message ?: "Refresh failed"}")
                        }
                }

                val allPlugins = extensionRepository.plugins.first()
                val currentPluginIds = allPlugins.mapTo(HashSet()) { it.id }
                val knownPluginIds = appPreferences.getKnownRepoPlugins()

                if (knownPluginIds.isEmpty()) {
                    // Establish clean baseline without flooding notifications on initial setup
                    appPreferences.saveKnownRepoPlugins(currentPluginIds)
                } else {
                    val newlyAdded = allPlugins.filter { it.id !in knownPluginIds }
                    if (newlyAdded.isNotEmpty() && prefs.notifyRepoExtensions) {
                        val repoById = repos.associateBy { it.id }
                        newlyAdded.groupBy { it.repoId }.forEach { (repoId, pluginsInRepo) ->
                            val repoName = repoById[repoId]?.name ?: "Repository"
                            newExtTotal += pluginsInRepo.size
                            emittedItems.add(
                                NotificationHistoryItem(
                                    id = "repo_ext_${repoId}_${pluginsInRepo.size}_${now / 3_600_000L}",
                                    category = NotificationCategory.REPO_EXTENSIONS,
                                    title = "$repoName updated",
                                    message = "${pluginsInRepo.size} new extension(s) available: ${pluginsInRepo.take(2).joinToString { it.displayName }}",
                                    timestampEpochMs = now,
                                    targetRoute = "repo_detail:$repoId",
                                    count = pluginsInRepo.size
                                )
                            )
                        }
                    }
                    appPreferences.saveKnownRepoPlugins(knownPluginIds + currentPluginIds)
                }

                // 2. Installed plugin updates (deduped per pluginId + version)
                if (prefs.notifyPluginUpdates) {
                    val notifiedVersions = appPreferences.getNotifiedPluginVersions().toMutableMap()
                    val updatable = allPlugins.filter { it.installState == PluginInstallState.UPDATE_AVAILABLE }
                    for (plugin in updatable) {
                        val prevNotified = notifiedVersions[plugin.id]
                        if (manual || prevNotified == null || prevNotified < plugin.version) {
                            pluginUpdateCount++
                            notifiedVersions[plugin.id] = plugin.version
                            emittedItems.add(
                                NotificationHistoryItem(
                                    id = "plugin_upd_${plugin.id}_v${plugin.version}",
                                    category = NotificationCategory.PLUGIN_UPDATES,
                                    title = "Plugin update available",
                                    message = "${plugin.displayName} v${plugin.version} is ready to update",
                                    timestampEpochMs = now,
                                    targetRoute = "plugins"
                                )
                            )
                        }
                    }
                    appPreferences.saveNotifiedPluginVersions(notifiedVersions)
                }

                // 3. Official application release updates via GitHub Releases
                if (prefs.notifyAppUpdates) {
                    val latestRelease = try {
                        appUpdateRepository.checkForUpdates(manual = false).getOrNull()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors.add("App update check: ${e.message ?: "Network error"}")
                        null
                    }
                    if (latestRelease != null) {
                        val prevAppVer = appPreferences.getNotifiedAppVersion()
                        if (manual || prevAppVer != latestRelease.versionName) {
                            appUpdateVer = latestRelease.versionName
                            appPreferences.setNotifiedAppVersion(latestRelease.versionName)
                            emittedItems.add(
                                NotificationHistoryItem(
                                    id = "app_upd_${latestRelease.versionName}",
                                    category = NotificationCategory.APP_UPDATES,
                                    title = "Kestrel ${latestRelease.versionName} Available",
                                    message = "A new Kestrel build is ready to download & install.",
                                    timestampEpochMs = now,
                                    targetRoute = "app_update"
                                )
                            )
                        }
                    }
                }

                // 4. New movies, series & anime detected across enabled plugins & TMDB
                if (prefs.notifyNewContent) {
                    val emittedTitleKeys = HashSet<String>()

                    // 4a. Scan active enabled plugins' home catalogs for newly added titles
                    runCatching { catalogRepository.syncEnabledPlugins(force = false) }
                        .onFailure { err -> if (err is CancellationException) throw err }

                    val catalogProviders = catalogRepository.activeProviders.first()
                        .filter { it.hasCatalog }
                        .take(24)

                    if (catalogProviders.isNotEmpty()) {
                        val knownByProvider = appPreferences.getKnownProviderTitles().toMutableMap()
                        var titlesChanged = false
                        val semaphore = Semaphore(4)

                        val fetchedCatalogs = coroutineScope {
                            catalogProviders.map { provider ->
                                async {
                                    semaphore.withPermit {
                                        val rows = try {
                                            withTimeoutOrNull(12_000L) {
                                                provider.getCatalog(page = 1).getOrNull()
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) {
                                            null
                                        }
                                        provider to rows
                                    }
                                }
                            }.awaitAll()
                        }

                        var providerNotificationsEmitted = 0
                        for ((provider, rows) in fetchedCatalogs) {
                            if (rows.isNullOrEmpty()) continue
                            val catalogItems = rows.flattenDistinctTitles()
                            if (catalogItems.isEmpty()) continue

                            val currentKeys = catalogItems.map { mediaDedupeKey(it) }
                            val prevKeys = knownByProvider[provider.providerId]?.toSet()

                            if (prevKeys == null) {
                                // First baseline for this provider: store silently to avoid notification flood
                                knownByProvider[provider.providerId] = currentKeys.take(200)
                                titlesChanged = true
                            } else {
                                val freshForProvider = catalogItems.filter { item ->
                                    mediaDedupeKey(item) !in prevKeys
                                }
                                if (freshForProvider.isNotEmpty()) {
                                    for (item in freshForProvider.take(2)) {
                                        if (providerNotificationsEmitted >= 6) break
                                        val cleanTitleKey = normalizeTitleKey(item.title)
                                        if (!emittedTitleKeys.add("${provider.providerId}:$cleanTitleKey")) continue

                                        newContentCount++
                                        providerNotificationsEmitted++
                                        val yearLabel = item.year?.toString()?.let { " ($it)" }.orEmpty()
                                        val kindLabel = mediaKindLabel(item.type)
                                        emittedItems.add(
                                            NotificationHistoryItem(
                                                id = "plugin_content_${provider.providerId}_${cleanTitleKey.hashCode()}",
                                                category = NotificationCategory.NEW_CONTENT,
                                                title = "${item.title}$yearLabel",
                                                message = "New $kindLabel in ${provider.name}",
                                                timestampEpochMs = now,
                                                targetRoute = "media_details|${Uri.encode(item.providerId)}|${Uri.encode(item.url)}",
                                                imageUrl = item.backdropUrl ?: item.posterUrl
                                            )
                                        )
                                    }
                                    knownByProvider[provider.providerId] = (currentKeys + prevKeys).distinct().take(200)
                                    titlesChanged = true
                                }
                            }
                        }

                        if (titlesChanged) {
                            appPreferences.saveKnownProviderTitles(knownByProvider)
                        }
                    }

                    // 4b. Verified recent TMDB movie & series releases (deduped against plugin alerts)
                    val releases = try {
                        catalogRepository.fetchVerifiedNewReleases()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        errors.add("New content check: ${e.message ?: "TMDB error"}")
                        emptyList()
                    }
                    if (releases.isNotEmpty()) {
                        val notifiedIds = appPreferences.getNotifiedContentIds().toMutableSet()
                        if (notifiedIds.isEmpty() && !manual) {
                            notifiedIds.addAll(releases.map { it.id })
                            appPreferences.saveNotifiedContentIds(notifiedIds)
                        } else {
                            val freshTitles = releases
                                .filter { it.id !in notifiedIds }
                                .filter { item ->
                                    val titleNorm = normalizeTitleKey(item.title)
                                    emittedTitleKeys.none { it.endsWith(":$titleNorm") }
                                }
                                .take(2)
                            for (item in freshTitles) {
                                newContentCount++
                                notifiedIds.add(item.id)
                                val yearLabel = item.year?.toString()?.let { " ($it)" }.orEmpty()
                                val kindLabel = mediaKindLabel(item.type)
                                val sourceSuffix = item.providerName
                                    .takeIf { it.isNotBlank() }
                                    ?.let { " in $it" }
                                    ?: " now streaming"
                                emittedItems.add(
                                    NotificationHistoryItem(
                                        id = "content_${item.id}",
                                        category = NotificationCategory.NEW_CONTENT,
                                        title = "${item.title}$yearLabel",
                                        message = "New $kindLabel$sourceSuffix",
                                        timestampEpochMs = now,
                                        targetRoute = "media_details|${Uri.encode(item.providerId)}|${Uri.encode(item.url)}",
                                        imageUrl = item.backdropUrl ?: item.posterUrl
                                    )
                                )
                            }
                            if (freshTitles.isNotEmpty()) {
                                appPreferences.saveNotifiedContentIds(notifiedIds)
                            }
                        }
                    }
                }

                if (emittedItems.isNotEmpty()) {
                    appPreferences.appendNotificationHistory(emittedItems)
                    for (item in emittedItems) {
                        notificationHelper.postSystemNotification(item)
                        _notificationEvents.tryEmit(item)
                    }
                }

                appPreferences.updateNotificationPreferences { it.copy(lastSyncEpochMs = now) }

                SmartSyncReport(
                    newRepoExtensionsCount = newExtTotal,
                    updatedPluginsCount = pluginUpdateCount,
                    newAppReleaseVersion = appUpdateVer,
                    newContentCount = newContentCount,
                    generatedNotifications = emittedItems,
                    errors = errors
                )
            }
        }

    private fun List<CatalogRow>.flattenDistinctTitles(): List<MediaSummary> {
        val seen = HashSet<String>()
        val result = ArrayList<MediaSummary>()
        for (row in this) {
            for (item in row.items) {
                if (item.title.isBlank() || item.url.isBlank()) continue
                val key = mediaDedupeKey(item)
                if (seen.add(key)) {
                    result.add(item)
                }
            }
        }
        return result
    }

    private fun mediaDedupeKey(item: MediaSummary): String {
        val cleanUrl = item.url.trim().substringBefore('#')
        val cleanTitle = normalizeTitleKey(item.title)
        return "${item.id.trim()}|$cleanTitle|$cleanUrl"
    }

    private fun normalizeTitleKey(title: String): String =
        title.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    private fun mediaKindLabel(type: MediaType): String = when (type) {
        MediaType.ANIME -> "anime"
        MediaType.TV_SERIES -> "series"
        MediaType.MOVIE -> "movie"
        MediaType.OVA -> "OVA"
        MediaType.CARTOON -> "cartoon"
        MediaType.DOCUMENTARY -> "documentary"
        MediaType.LIVE -> "live channel"
        MediaType.OTHER -> "release"
    }

    companion object {
        private const val DAILY_SYNC_WORK_NAME = "kestrel_daily_smart_sync"
    }
}
