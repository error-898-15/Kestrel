// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.domain.model.AppCustomizeSettings
import com.kestrel.domain.model.UiLayoutMode

@Composable
internal fun AppCustomizePage(
    settings: AppCustomizeSettings,
    onBack: () -> Unit,
    onSelectLayoutMode: (UiLayoutMode) -> Unit,
    onToggleTallHero: (Boolean) -> Unit,
    onToggleStreamingServices: (Boolean) -> Unit,
    onToggleVerticalEpisodes: (Boolean) -> Unit,
    onToggleProviderButton: (Boolean) -> Unit
) {
    val navClearance = kestrelNavClearance()
    val cardSurface = Color(0xFF141315)
    val inputSurface = Color(0xFF1B1618)
    val dividerLine = Color(0xFF232024)
    val crimsonAccent = Color(0xFFE53935)
    val crimsonIconBg = Color(0xFF2B1416)
    val inkPrimary = Color(0xFFF5F5F7)
    val inkSecondary = Color(0xFF9C9CA4)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "customize_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = inkPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = "App Customize",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary
                )
            }
        }

        item(key = "customize_ui_mode") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Interface Style",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = inkPrimary
                )
                Text(
                    text = "Choose how Home and Details screens look. Repo install, addons, and library remain unchanged.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = inkSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isModern = settings.uiLayoutMode == UiLayoutMode.MODERN_HUB
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (isModern) crimsonIconBg else inputSurface)
                            .border(
                                width = 1.dp,
                                color = if (isModern) crimsonAccent else dividerLine,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectLayoutMode(UiLayoutMode.MODERN_HUB) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Modern Hub",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Default redesigned UI",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isModern) crimsonAccent else inkSecondary
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (!isModern) crimsonIconBg else inputSurface)
                            .border(
                                width = 1.dp,
                                color = if (!isModern) crimsonAccent else dividerLine,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { onSelectLayoutMode(UiLayoutMode.CLASSIC_KESTREL) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Classic Kestrel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = inkPrimary
                        )
                        Text(
                            text = "Original Home & Details",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!isModern) crimsonAccent else inkSecondary
                        )
                    }
                }
            }
        }

        item(key = "customize_toggles") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardSurface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CustomizeToggleRow(
                    title = "Tall Poster Hero Header",
                    subtitle = "Large cinema backdrop height on Home & Details",
                    checked = settings.tallHeroHeader,
                    onCheckedChange = onToggleTallHero,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    crimsonAccent = crimsonAccent
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Streaming Service Icons Bar",
                    subtitle = "Show Apple TV+, Netflix, Prime Video, Disney+, Max & Anime",
                    checked = settings.showStreamingServices,
                    onCheckedChange = onToggleStreamingServices,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    crimsonAccent = crimsonAccent
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Vertical Episode List",
                    subtitle = "Show full-width episode rows in Details",
                    checked = settings.verticalEpisodeList,
                    onCheckedChange = onToggleVerticalEpisodes,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    crimsonAccent = crimsonAccent
                )
                HorizontalDivider(color = dividerLine)
                CustomizeToggleRow(
                    title = "Bottom Provider Selector Button",
                    subtitle = "Quick provider switcher above bottom navigation",
                    checked = settings.showProviderButton,
                    onCheckedChange = onToggleProviderButton,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                    crimsonAccent = crimsonAccent
                )
            }
        }
    }
}

@Composable
private fun CustomizeToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    inkPrimary: Color,
    inkSecondary: Color,
    crimsonAccent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, color = inkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(text = subtitle, color = inkSecondary, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = crimsonAccent
            )
        )
    }
}
