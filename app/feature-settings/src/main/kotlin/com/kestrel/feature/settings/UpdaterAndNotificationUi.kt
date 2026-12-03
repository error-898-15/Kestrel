// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.domain.model.AppReleaseInfo
import com.kestrel.domain.model.AppUpdateDownloadState
import com.kestrel.domain.model.NotificationCategory
import com.kestrel.domain.model.NotificationHistoryItem
import com.kestrel.domain.model.NotificationPreferences
import com.kestrel.domain.repository.SmartSyncReport
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Reusable GitHub Releases In-App Update Modal Dialog with adaptive app icon header,
 * expandable changelog, streaming progress bar, SHA-256 verification status, and APK installer trigger.
 */
@Composable
fun InAppUpdateDialog(
    currentVersionName: String,
    updateState: AppUpdateDownloadState,
    canInstallPackages: () -> Boolean,
    createInstallPermissionIntent: () -> Intent,
    createApkInstallIntent: (String) -> Result<Intent>,
    onStartDownload: (AppReleaseInfo) -> Unit,
    onDismissForVersion: (String) -> Unit,
    onCloseDialog: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val context = LocalContext.current
    var changelogExpanded by remember { mutableStateOf(false) }

    val release: AppReleaseInfo? = when (updateState) {
        is AppUpdateDownloadState.Available -> updateState.release
        is AppUpdateDownloadState.Downloading -> updateState.release
        is AppUpdateDownloadState.ReadyToInstall -> updateState.release
        else -> null
    }
    if (release == null && updateState !is AppUpdateDownloadState.Error) return

    val appIconBitmap = remember(context) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(context.applicationInfo)
            val width = drawable.intrinsicWidth.coerceAtLeast(96)
            val height = drawable.intrinsicHeight.coerceAtLeast(96)
            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        }.getOrNull()
    }

    Dialog(
        onDismissRequest = onCloseDialog,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .clip(RoundedCornerShape(26.dp))
                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 26.dp, elevated = true),
            shape = RoundedCornerShape(26.dp),
            color = Color(0xF0141418)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap,
                            contentDescription = "Kestrel App Icon",
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accentDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SystemUpdate,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (updateState is AppUpdateDownloadState.Error) "Update Error" else "Update Available",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        if (release != null) {
                            Text(
                                text = "Latest v${release.versionName} • Current v$currentVersionName",
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                            if (release.releaseDate.isNotBlank()) {
                                Text(
                                    text = "Released ${release.releaseDate}",
                                    fontSize = 11.5.sp,
                                    color = colors.textMuted
                                )
                            }
                        }
                    }
                }

                when (updateState) {
                    is AppUpdateDownloadState.Error -> {
                        Text(
                            text = updateState.message,
                            fontSize = 13.5.sp,
                            color = Color(0xFFEF4444)
                        )
                        Button(
                            onClick = onCloseDialog,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            )
                        ) {
                            Text("Close", fontWeight = FontWeight.Bold)
                        }
                    }

                    is AppUpdateDownloadState.Downloading -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Downloading ${updateState.release.assetName.ifBlank { "APK" }}...",
                                    fontSize = 12.5.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${updateState.progressPercent}%",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape),
                                color = colors.accent,
                                trackColor = Color.White.copy(alpha = 0.12f)
                            )
                            val mbDone = updateState.downloadedBytes / (1024f * 1024f)
                            val mbTotal = (updateState.totalBytes.takeIf { it > 0L } ?: updateState.release.assetSizeBytes) / (1024f * 1024f)
                            Text(
                                text = String.format(Locale.US, "%.1f MB / %.1f MB", mbDone, mbTotal),
                                fontSize = 11.5.sp,
                                color = colors.textSecondary
                            )
                        }
                    }

                    is AppUpdateDownloadState.ReadyToInstall -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x1C4ADE80))
                                .border(1.dp, Color(0x664ADE80), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.VerifiedUser,
                                    contentDescription = null,
                                    tint = Color(0xFF4ADE80),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "APK verified & signature matched",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF4ADE80)
                                )
                            }
                            Text(
                                text = "SHA-256: ${updateState.sha256.take(18)}...",
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }

                        val needsInstallPermission = !canInstallPackages()
                        Button(
                            onClick = {
                                if (needsInstallPermission) {
                                    context.startActivity(createInstallPermissionIntent())
                                } else {
                                    createApkInstallIntent(updateState.apkPath).getOrNull()?.let { context.startActivity(it) }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            )
                        ) {
                            Text(
                                text = if (needsInstallPermission) "Allow Install Unknown Apps" else "Install Update",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        TextButton(
                            onClick = onCloseDialog,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text("Later", color = colors.textSecondary)
                        }
                    }

                    is AppUpdateDownloadState.Available -> {
                        if (release != null) {
                            if (release.changelog.isNotBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color.White.copy(alpha = 0.05f))
                                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                                        .clickable { changelogExpanded = !changelogExpanded }
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Release Notes",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Icon(
                                            imageVector = if (changelogExpanded) {
                                                Icons.Outlined.KeyboardArrowUp
                                            } else {
                                                Icons.Outlined.KeyboardArrowDown
                                            },
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    AnimatedVisibility(visible = changelogExpanded) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(140.dp)
                                                .verticalScroll(rememberScrollState())
                                        ) {
                                            Text(
                                                text = release.changelog,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = colors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { onDismissForVersion(release.versionName) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.surfaceHigh,
                                        contentColor = colors.textPrimary
                                    )
                                ) {
                                    Text("Later", fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { onStartDownload(release) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accent,
                                        contentColor = colors.onAccent
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Update Now", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

/**
 * Smart Notifications & 24h Background Sync Settings Screen.
 */
@Composable
internal fun NotificationsSettingsPage(
    state: SettingsUiState,
    onBack: () -> Unit,
    onUpdatePrefs: ((NotificationPreferences) -> NotificationPreferences) -> Unit,
    onRunSmartSyncNow: () -> Unit,
    onClearHistory: () -> Unit,
    onOpenNotificationTarget: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    val context = LocalContext.current
    val prefs = state.notificationPrefs

    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
        if (granted) {
            onUpdatePrefs { it.copy(enabled = true) }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "notif_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 21.dp, elevated = true)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Notifications & Sync",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Automated checks every 6h + launch across repos, plugins & new titles",
                        fontSize = 12.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
        }

        if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item(key = "notif_permission_card") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .kestrelSettingsGlass(
                            tokens = liquid,
                            cornerRadius = 18.dp,
                            elevated = true,
                            accentTint = colors.accent
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Notification permission required",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Allow Android notifications for plugin updates and app releases.",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        )
                    ) {
                        Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (!state.actions.bannerMessage.isNullOrBlank()) {
            item(key = "notif_banner") {
                val accent = if (state.actions.bannerIsError) Color(0xFFEF4444) else Color(0xFF4ADE80)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                        .clickable(onClick = onDismissBanner)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.actions.bannerMessage,
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Master Switch & Channel Toggles
        item(key = "notif_channels_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NotifToggleRow(
                    title = "Enable Smart Notifications",
                    subtitle = "Checks run automatically on launch & every 6 hours with deduplication",
                    checked = prefs.enabled,
                    onCheckedChange = { enabled ->
                        if (enabled && !hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onUpdatePrefs { it.copy(enabled = enabled) }
                        }
                    }
                )
                HorizontalDivider(color = colors.borderSubtle)
                NotifToggleRow(
                    title = "Repository Extensions",
                    subtitle = "Batched alerts when added repos publish new extensions",
                    checked = prefs.notifyRepoExtensions,
                    enabled = prefs.enabled,
                    onCheckedChange = { checked -> onUpdatePrefs { it.copy(notifyRepoExtensions = checked) } }
                )
                HorizontalDivider(color = colors.borderSubtle)
                NotifToggleRow(
                    title = "Plugin Updates",
                    subtitle = "Notify when installed plugins have a newer version available",
                    checked = prefs.notifyPluginUpdates,
                    enabled = prefs.enabled,
                    onCheckedChange = { checked -> onUpdatePrefs { it.copy(notifyPluginUpdates = checked) } }
                )
                HorizontalDivider(color = colors.borderSubtle)
                NotifToggleRow(
                    title = "Application Updates",
                    subtitle = "Alert when a new GitHub Release APK of Kestrel is published",
                    checked = prefs.notifyAppUpdates,
                    enabled = prefs.enabled,
                    onCheckedChange = { checked -> onUpdatePrefs { it.copy(notifyAppUpdates = checked) } }
                )
                HorizontalDivider(color = colors.borderSubtle)
                NotifToggleRow(
                    title = "Movies, Series & Anime",
                    subtitle = "Alert when plugins/providers add new titles or new verified releases drop",
                    checked = prefs.notifyNewContent,
                    enabled = prefs.enabled,
                    onCheckedChange = { checked -> onUpdatePrefs { it.copy(notifyNewContent = checked) } }
                )
            }
        }

        // Run Smart Sync Now Card
        item(key = "notif_sync_action") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart Sync Engine",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                        val lastSyncText = if (prefs.lastSyncEpochMs > 0L) {
                            "Last synced: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(prefs.lastSyncEpochMs))}"
                        } else {
                            "Not synced yet"
                        }
                        Text(
                            text = lastSyncText,
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Button(
                        onClick = onRunSmartSyncNow,
                        enabled = !state.actions.isRunningSmartSync,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        )
                    ) {
                        if (state.actions.isRunningSmartSync) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAccent
                            )
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Check Now", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                val report: SmartSyncReport? = state.actions.lastSmartSyncReport
                if (report != null) {
                    Text(
                        text = "Checked repos (+${report.newRepoExtensionsCount} new), plugin updates (${report.updatedPluginsCount}), " +
                            "releases (${report.newContentCount}), app release (${report.newAppReleaseVersion ?: "latest"}).",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // Notification History Header
        item(key = "notif_history_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "RECENT ALERTS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = colors.textSecondary
                )
                if (state.notificationHistory.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClick = onClearHistory)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text("Clear", fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
            }
        }

        if (state.notificationHistory.isEmpty()) {
            item(key = "notif_history_empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                        .padding(22.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No recent notification alerts yet.",
                        fontSize = 13.5.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            items(state.notificationHistory, key = { "nh_${it.id}" }) { item ->
                NotificationHistoryRow(
                    item = item,
                    onClick = {
                        if (item.targetRoute.isNotBlank()) {
                            onOpenNotificationTarget(item.targetRoute)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun NotificationHistoryRow(
    item: NotificationHistoryItem,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val (icon, tint) = when (item.category) {
        NotificationCategory.REPO_EXTENSIONS -> Icons.Outlined.Extension to colors.accent
        NotificationCategory.PLUGIN_UPDATES -> Icons.Outlined.SystemUpdate to Color(0xFF4ADE80)
        NotificationCategory.APP_UPDATES -> Icons.Outlined.SystemUpdate to Color(0xFF60A5FA)
        NotificationCategory.NEW_CONTENT -> Icons.Outlined.Movie to Color(0xFFF59E0B)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.message,
                fontSize = 12.sp,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.timestampEpochMs)),
                fontSize = 11.sp,
                color = colors.textMuted
            )
        }
    }
}

@Composable
private fun NotifToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) colors.textPrimary else colors.textMuted
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent
            )
        )
    }
}
