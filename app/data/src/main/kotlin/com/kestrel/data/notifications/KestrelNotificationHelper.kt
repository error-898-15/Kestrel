// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kestrel.domain.model.NotificationCategory
import com.kestrel.domain.model.NotificationHistoryItem
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KestrelNotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_REPO_EXTENSIONS,
                "Repository Extensions",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when repositories add new providers or extensions"
            },
            NotificationChannel(
                CHANNEL_PLUGIN_UPDATES,
                "Plugin Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when installed plugins have updates available"
            },
            NotificationChannel(
                CHANNEL_APP_UPDATES,
                "App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when a new Kestrel release is available"
            },
            NotificationChannel(
                CHANNEL_NEW_CONTENT,
                "New Movies, Series & Anime",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "New movies, series & anime added across plugins and providers"
            }
        )
        manager.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun postSystemNotification(item: NotificationHistoryItem) {
        if (!hasNotificationPermission()) return
        ensureChannels()

        val channelId = when (item.category) {
            NotificationCategory.REPO_EXTENSIONS -> CHANNEL_REPO_EXTENSIONS
            NotificationCategory.PLUGIN_UPDATES -> CHANNEL_PLUGIN_UPDATES
            NotificationCategory.APP_UPDATES -> CHANNEL_APP_UPDATES
            NotificationCategory.NEW_CONTENT -> CHANNEL_NEW_CONTENT
        }

        val appLabel = context.applicationInfo.loadLabel(context.packageManager).toString()
            .ifBlank { "Kestrel" }
        val appIconRes = context.applicationInfo.icon
        val largeBitmap = item.imageUrl?.let { fetchPosterBitmap(it) }

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_NAV_TARGET, item.targetRoute)
        }

        val pendingIntent = launchIntent?.let { intent ->
            PendingIntent.getActivity(
                context,
                item.id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(appIconRes)
            .setContentTitle(item.title)
            .setContentText(item.message)
            .setSubText("$appLabel • ${item.category.displayName}")
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(
                if (item.category == NotificationCategory.APP_UPDATES) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                }
            )

        if (pendingIntent != null) {
            builder.setContentIntent(pendingIntent)
            if (item.category == NotificationCategory.APP_UPDATES) {
                builder.addAction(appIconRes, "Update Now", pendingIntent)
            }
        }

        if (largeBitmap != null) {
            builder.setLargeIcon(largeBitmap)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(largeBitmap)
                    .setSummaryText(item.message)
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), builder.build())
        }
    }

    fun cancelAllNotifications() {
        runCatching {
            NotificationManagerCompat.from(context).cancelAll()
        }
    }

    private fun fetchPosterBitmap(url: String): Bitmap? {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return null
        return runCatching {
            val client = okHttpClient.newBuilder()
                .callTimeout(5, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body.bytes()
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }
        }.getOrNull()
    }

    companion object {
        const val CHANNEL_REPO_EXTENSIONS = "kestrel_repo_extensions"
        const val CHANNEL_PLUGIN_UPDATES = "kestrel_plugin_updates"
        const val CHANNEL_APP_UPDATES = "kestrel_app_updates"
        const val CHANNEL_NEW_CONTENT = "kestrel_new_content"
        const val EXTRA_NAV_TARGET = "kestrel_nav_target"
    }
}
