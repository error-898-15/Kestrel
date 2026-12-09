// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import com.hikari.app.HikariApp
import com.kestrel.app.navigation.KestrelAppShell
import com.kestrel.app.ui.FirstLaunchDisclaimerDialog
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelShaderPrewarmHost
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.kestrelColorTokensFor
import com.kestrel.core.designsystem.kestrelTypographyFor
import com.kestrel.core.designsystem.liquidGlassTokensFor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.data.notifications.KestrelNotificationHelper
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.domain.model.KestrelPlugState
import android.widget.Toast
import com.kestrel.domain.repository.IntegrationRepository
import com.kestrel.domain.repository.SmartNotificationRepository
import com.lagradost.cloudstream3.CommonActivity
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : com.hikari.app.MainActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    lateinit var smartNotificationRepository: Lazy<SmartNotificationRepository>

    @Inject
    lateinit var integrationRepository: Lazy<IntegrationRepository>

    private var deepLinkTargetState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this

        // Unlock native 120Hz / 144Hz / 160Hz display mode on BOTH phones and Android TV.
        TvDisplayPerformanceController.applyHighRefreshRate(this)
        // Some phones fall back to 60Hz after the app was in the background or the system switched
        // display mode, so ask for the top refresh rate again every time the app comes back.
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    TvDisplayPerformanceController.applyHighRefreshRate(this)
                }
            }
        )

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val initialAppearance = appPreferences.getCachedAppearanceSettings()
        val initialCustomize = appPreferences.getCachedCustomizeSettings()
        deepLinkTargetState.value = intent?.getStringExtra(KestrelNotificationHelper.EXTRA_NAV_TARGET)
        handleAuthDeepLink(intent)

        setContent {
            val appearance by appPreferences.appAppearanceSettings.collectAsState(
                initial = initialAppearance
            )
            val customize by appPreferences.appCustomizeSettings.collectAsState(
                initial = initialCustomize
            )
            val plugState by appPreferences.kestrelPlugState.collectAsState(
                initial = KestrelPlugState()
            )
            val systemDark = isSystemInDarkTheme()
            val isTvLayout = rememberIsTvLayout(customize.appDeviceMode)
            val liquidGlass = remember(plugState, isTvLayout) {
                liquidGlassTokensFor(plugState = plugState, isTv = isTvLayout)
            }
            val phonePlugState = remember(plugState, isTvLayout) {
                if (isTvLayout) KestrelPlugState() else plugState
            }
            val themeColors = remember(appearance, systemDark) {
                kestrelColorTokensFor(appearance, systemInDarkTheme = systemDark)
            }
            val themeTypography = remember(appearance.tvAppFont) {
                kestrelTypographyFor(appearance.tvAppFont)
            }

            // Dynamically adapt system status/navigation bar icon colors when switching to White Theme.
            LaunchedEffect(themeColors.isLightTheme) {
                if (themeColors.isLightTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                    )
                }
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) {}
            LaunchedEffect(customize.tvRgb565ImageDecoding) {
                KestrelImageLoading.rgb565DecodingEnabled = customize.tvRgb565ImageDecoding
            }

            LaunchedEffect(appearance.tvAppLanguage) {
                val targetTag = appearance.tvAppLanguage.languageTag
                val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
                if (targetTag != currentTags) {
                    val locales = if (targetTag.isBlank()) {
                        LocaleListCompat.getEmptyLocaleList()
                    } else {
                        LocaleListCompat.forLanguageTags(targetTag)
                    }
                    runCatching { AppCompatDelegate.setApplicationLocales(locales) }
                }
            }

            KestrelTheme(
                colors = themeColors,
                typography = themeTypography,
                liquidGlass = liquidGlass,
                plugState = phonePlugState
            ) {
                val disclaimerAccepted by appPreferences.disclaimerAccepted.collectAsState(initial = true)
                val scope = rememberCoroutineScope()

                LaunchedEffect(disclaimerAccepted, isTvLayout) {
                    if (disclaimerAccepted && !isTvLayout && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted && !appPreferences.hasPromptedNotificationPermission()) {
                            appPreferences.markNotificationPermissionPrompted()
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    val pendingTarget by deepLinkTargetState
                    KestrelAppShell(
                        pendingNavTarget = pendingTarget,
                        onConsumeNavTarget = { deepLinkTargetState.value = null }
                    )
                    if (!disclaimerAccepted) {
                        FirstLaunchDisclaimerDialog(
                            onAccept = {
                                scope.launch { appPreferences.acceptDisclaimer() }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(KestrelNotificationHelper.EXTRA_NAV_TARGET)?.let { target ->
            deepLinkTargetState.value = target
        }
        handleAuthDeepLink(intent)
    }

    private fun handleAuthDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("kestrel", ignoreCase = true) && data.host.equals("auth", ignoreCase = true)) {
            lifecycleScope.launch(Dispatchers.IO) {
                val res = integrationRepository.get().handleOAuthCallback(data.toString())
                launch(Dispatchers.Main) {
                    res.onSuccess { acc ->
                        val label = acc.username.takeIf { it.isNotBlank() }?.let { " as $it" }.orEmpty()
                        Toast.makeText(
                            this@MainActivity,
                            "${acc.service.displayName} authenticated$label",
                            Toast.LENGTH_LONG
                        ).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            this@MainActivity,
                            err.message ?: "OAuth sign-in failed",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            TvDisplayPerformanceController.applyHighRefreshRate(this)
        }
    }

    override fun onResume() {
        super.onResume()
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this
        TvDisplayPerformanceController.applyHighRefreshRate(this)
        lifecycleScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(6_000L)
            runCatching { smartNotificationRepository.get().runAutoCheckIfDue() }
        }
    }

    override fun onDestroy() {
        if (CommonActivity.activity === this) {
            CommonActivity.setActivityInstance(null)
        }
        if (HikariApp.mainActivity === this) {
            HikariApp.mainActivity = null
        }
        super.onDestroy()
    }
}
