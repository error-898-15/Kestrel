// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.os.LocaleListCompat
import com.hikari.app.HikariApp
import com.kestrel.app.navigation.KestrelAppShell
import com.kestrel.app.ui.FirstLaunchDisclaimerDialog
import com.kestrel.app.ui.KestrelIntroOverlay
import com.kestrel.core.designsystem.KestrelImageLoading
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.TvDisplayPerformanceController
import com.kestrel.core.designsystem.detectAndroidTv
import com.kestrel.core.designsystem.kestrelColorTokensFor
import com.kestrel.core.designsystem.kestrelTypographyFor
import com.kestrel.core.designsystem.liquidGlassTokensFor
import com.kestrel.core.designsystem.rememberIsTvLayout
import com.kestrel.data.notifications.KestrelNotificationHelper
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.domain.model.KestrelPlugState
import com.lagradost.cloudstream3.CommonActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : com.hikari.app.MainActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    private var deepLinkTargetState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this
        TvDisplayPerformanceController.applyTvHighRefreshRate(
            activity = this,
            isTv = detectAndroidTv(this, resources.configuration)
        )
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        val initialAppearance = appPreferences.getCachedAppearanceSettings()
        val initialCustomize = appPreferences.getCachedCustomizeSettings()
        deepLinkTargetState.value = intent?.getStringExtra(KestrelNotificationHelper.EXTRA_NAV_TARGET)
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
            val isTvLayout = rememberIsTvLayout(customize.appDeviceMode)
            val liquidGlass = remember(plugState, isTvLayout) {
                liquidGlassTokensFor(plugState = plugState, isTv = isTvLayout)
            }
            // Strictly Phone-only: TV always receives an empty KestrelPlugState so TV UI is 100% untouched.
            val phonePlugState = remember(plugState, isTvLayout) {
                if (isTvLayout) KestrelPlugState() else plugState
            }
            val themeColors = remember(appearance) { kestrelColorTokensFor(appearance) }
            val themeTypography = remember(appearance.tvAppFont) {
                kestrelTypographyFor(appearance.tvAppFont)
            }
            var showIntro by rememberSaveable { mutableStateOf(true) }
            // PERF: Defer mounting KestrelAppShell (3 Hilt ViewModels + NavHost + HomeScreen)
            // until AFTER KestrelIntroOverlay has rendered its first frames on screen.
            // This eliminates the 8-10 second black screen during cold launch so the intro
            // starts immediately (~0.3s) while Home loads smoothly in the background!
            var mountAppShell by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                if (!mountAppShell) {
                    androidx.compose.runtime.withFrameNanos { }
                    kotlinx.coroutines.delay(180L)
                    mountAppShell = true
                }
            }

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
                Box(modifier = Modifier.fillMaxSize()) {
                    if (mountAppShell) {
                        val pendingTarget by deepLinkTargetState
                        KestrelAppShell(
                            pendingNavTarget = pendingTarget,
                            onConsumeNavTarget = { deepLinkTargetState.value = null }
                        )
                    }
                    if (!disclaimerAccepted && !showIntro) {
                        FirstLaunchDisclaimerDialog(
                            onAccept = {
                                scope.launch { appPreferences.acceptDisclaimer() }
                            }
                        )
                    }
                    if (showIntro) {
                        KestrelIntroOverlay(
                            isTvLayout = isTvLayout,
                            onFinished = {
                                mountAppShell = true
                                showIntro = false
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
    }

    override fun onResume() {
        super.onResume()
        CommonActivity.setActivityInstance(this)
        HikariApp.mainActivity = this
        TvDisplayPerformanceController.applyTvHighRefreshRate(
            activity = this,
            isTv = detectAndroidTv(this, resources.configuration)
        )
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
