// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.parseAccentHex
import com.kestrel.domain.model.AppAppearanceSettings
import com.kestrel.domain.model.AppThemePreset
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun AppAppearancePage(
    settings: AppAppearanceSettings,
    onBack: () -> Unit,
    onSelectPreset: (AppThemePreset) -> Unit,
    onSaveCustomHex: (String) -> Unit,
    onToggleAmoledBlack: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var showCustomDialog by remember { mutableStateOf(false) }

    val customColor = remember(settings.customAccentHex) {
        parseAccentHex(settings.customAccentHex)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = navClearance + 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "appearance_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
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
                Text(
                    text = "App Appearance",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            }
        }

        item(key = "appearance_theme_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "THEME",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val presetRows = AppThemePreset.entries.chunked(4)
                    presetRows.forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            rowPresets.forEach { preset ->
                                val isSelected = settings.themePreset == preset
                                val swatchColor = if (preset == AppThemePreset.CUSTOM) {
                                    customColor
                                } else {
                                    Color(preset.swatchHex)
                                }

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            if (preset == AppThemePreset.CUSTOM) {
                                                showCustomDialog = true
                                            } else {
                                                onSelectPreset(preset)
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (isSelected) 2.5.dp else 1.dp,
                                                color = if (isSelected) Color.White else colors.borderSubtle,
                                                shape = CircleShape
                                            )
                                            .padding(4.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (preset == AppThemePreset.CUSTOM && !isSelected) {
                                                    colors.surfaceHigh
                                                } else {
                                                    swatchColor
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (preset == AppThemePreset.CUSTOM) {
                                            Icon(
                                                imageVector = Icons.Outlined.Edit,
                                                contentDescription = "Custom Color",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = preset.displayName,
                                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "appearance_display_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "DISPLAY",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp)
                        .clickable { onToggleAmoledBlack(!settings.amoledBlack) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = "AMOLED Black",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Use pure black backgrounds for OLED screens",
                            color = colors.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                    Switch(
                        checked = settings.amoledBlack,
                        onCheckedChange = onToggleAmoledBlack,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                            uncheckedTrackColor = colors.surfaceHigh,
                            uncheckedThumbColor = colors.textSecondary
                        )
                    )
                }
            }
        }

        item(key = "appearance_live_preview") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .kestrelSettingsGlass(
                        tokens = liquid,
                        cornerRadius = 22.dp,
                        elevated = true,
                        accentTint = colors.accent
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Global Theme Preview",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentDim)
                            .border(1.dp, colors.accentBorder, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = settings.themePreset.displayName,
                            color = colors.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = "Applies across Manga Reader, Player drawer & controls, Settings, Top Bar, Bottom Dock, Home, Search, and Details.",
                    color = colors.textSecondary,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accent)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Primary CTA", color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accentDim)
                            .border(1.dp, colors.accentBorder, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Active Stream", color = colors.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomColorPickerDialog(
            initialHex = settings.customAccentHex,
            onDismiss = { showCustomDialog = false },
            onSave = { hex ->
                onSaveCustomHex(hex)
                showCustomDialog = false
            }
        )
    }
}

private val QuickCustomDots = listOf(
    "#EC2E47",
    "#3B82F6",
    "#10B981",
    "#F59E0B",
    "#A855F7",
    "#EC4899",
    "#06B6D4"
)

@Composable
private fun CustomColorPickerDialog(
    initialHex: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    val initialColor = remember(initialHex) { parseAccentHex(initialHex) }
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColor.toArgb(), it) }
    }

    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember { mutableFloatStateOf(initialHsv[2]) }
    var hexInput by remember {
        mutableStateOf(
            String.format(Locale.US, "#%06X", initialColor.toArgb() and 0x00FFFFFF)
        )
    }

    val currentColor = remember(hue, sat, brightness) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, brightness)))
    }
    val updateFromHsv: (Float, Float, Float) -> Unit = { h, s, v ->
        hue = h.coerceIn(0f, 360f)
        sat = s.coerceIn(0f, 1f)
        brightness = v.coerceIn(0f, 1f)
        val argb = AndroidColor.HSVToColor(floatArrayOf(hue, sat, brightness))
        hexInput = String.format(Locale.US, "#%06X", argb and 0x00FFFFFF)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceLow
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Your custom color",
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                // Live Preview Card matching reference modal
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.canvas)
                        .border(1.dp, currentColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Preview", color = colors.textSecondary, fontSize = 13.sp)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(currentColor.copy(alpha = 0.14f))
                            .border(1.5.dp, currentColor, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Your accent",
                            color = currentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Quick Color Dots Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    QuickCustomDots.forEach { dotHex ->
                        val dotColor = parseAccentHex(dotHex)
                        val selected = hexInput.equals(dotHex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .then(
                                    if (selected) Modifier.border(2.dp, Color.White, CircleShape)
                                    else Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                )
                                .clickable {
                                    val hsv = FloatArray(3)
                                    AndroidColor.colorToHSV(dotColor.toArgb(), hsv)
                                    updateFromHsv(hsv[0], hsv[1], hsv[2])
                                }
                        )
                    }
                }

                // Hue Slider
                ColorSliderSection(
                    label = "Hue",
                    valueText = "${hue.roundToInt()}°",
                    value = hue,
                    valueRange = 0f..360f,
                    onValueChange = { updateFromHsv(it, sat, brightness) },
                    gradientColors = listOf(
                        Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                    ),
                    thumbColor = currentColor
                )

                // Saturation Slider
                ColorSliderSection(
                    label = "Saturation",
                    valueText = "${(sat * 100f).roundToInt()}%",
                    value = sat,
                    valueRange = 0f..1f,
                    onValueChange = { updateFromHsv(hue, it, brightness) },
                    gradientColors = listOf(
                        Color(AndroidColor.HSVToColor(floatArrayOf(hue, 0f, brightness))),
                        Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, brightness)))
                    ),
                    thumbColor = currentColor
                )

                // Brightness Slider
                ColorSliderSection(
                    label = "Brightness",
                    valueText = "${(brightness * 100f).roundToInt()}%",
                    value = brightness,
                    valueRange = 0f..1f,
                    onValueChange = { updateFromHsv(hue, sat, it) },
                    gradientColors = listOf(
                        Color.Black,
                        Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat, 1f)))
                    ),
                    thumbColor = currentColor
                )

                // Hex Input Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Hex",
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { raw ->
                            hexInput = raw
                            val clean = raw.trim().removePrefix("#")
                            if (clean.length == 6 && clean.toLongOrNull(16) != null) {
                                val parsed = parseAccentHex("#$clean")
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed.toArgb(), hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                brightness = hsv[2]
                            }
                        },
                        singleLine = true,
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(currentColor)
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedBorderColor = currentColor,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Cancel / Save theme
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surface,
                            contentColor = colors.textPrimary
                        )
                    ) {
                        Text("Cancel", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    }
                    Button(
                        onClick = {
                            val formatted = String.format(Locale.US, "#%06X", currentColor.toArgb() and 0x00FFFFFF)
                            onSave(formatted)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = currentColor,
                            contentColor = com.kestrel.core.designsystem.computeOnAccent(currentColor)
                        )
                    ) {
                        Text("Save theme", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorSliderSection(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    gradientColors: List<Color>,
    thumbColor: Color
) {
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = colors.textSecondary, fontSize = 12.sp)
            Text(valueText, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .padding(horizontal = 8.dp)
                    .drawBehind {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(gradientColors),
                            topLeft = Offset.Zero,
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                        )
                    }
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
