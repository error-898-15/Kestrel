// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.HomeServerType
import com.kestrel.domain.model.IntegrationService
import com.kestrel.domain.model.RepoEcosystemCategory
import java.util.Locale

internal fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Unable to open browser for $url", Toast.LENGTH_SHORT).show()
    }
}

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}

/**
 * Exact Kestrel native circular glass orb button matching `Installs` top bar.
 */
@Composable
internal fun KestrelOrbIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color? = null
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = size / 2, elevated = true, fast = true)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: colors.textPrimary,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * Exact Kestrel native page header (with `statusBarsPadding()` so it never overlaps the status bar!).
 */
@Composable
internal fun KestrelSubPageHeader(
    title: String,
    subtitle: String,
    headerTextColor: Color,
    headerSubtextColor: Color,
    onBack: () -> Unit,
    trailingActions: @Composable () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KestrelOrbIconButton(
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back",
                onClick = onBack
            )
            Text(
                text = title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = headerTextColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            trailingActions()
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = headerSubtextColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/**
 * Exact Kestrel native 2-column glass stats card matching `Installs` ("6 Repositories | 0 Installed Plugins").
 */
@Composable
internal fun KestrelStatsSplitCard(
    leftIcon: ImageVector,
    leftValue: String,
    leftLabel: String,
    leftTint: Color = KestrelTheme.colors.accent,
    rightIcon: ImageVector,
    rightValue: String,
    rightLabel: String,
    rightTint: Color = Color(0xFF4ADE80)
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 22.dp, elevated = true)
            .padding(vertical = 16.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterHorizontally)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(leftTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(leftIcon, contentDescription = null, tint = leftTint, modifier = Modifier.size(20.dp))
            }
            Column {
                Text(leftValue, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Text(leftLabel, fontSize = 11.5.sp, color = colors.textSecondary, maxLines = 1)
            }
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(40.dp)
                .background(colors.borderSubtle)
        )
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp, Alignment.CenterHorizontally)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(rightTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(rightIcon, contentDescription = null, tint = rightTint, modifier = Modifier.size(20.dp))
            }
            Column {
                Text(rightValue, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                Text(rightLabel, fontSize = 11.5.sp, color = colors.textSecondary, maxLines = 1)
            }
        }
    }
}

/**
 * Exact Kestrel native action glass pill button (non-wrapping text, never squishes!).
 */
@Composable
internal fun KestrelGlassPillButton(
    label: String,
    icon: ImageVector? = null,
    busy: Boolean = false,
    accentTint: Color? = null,
    filled: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val bgModifier = if (filled) {
        val fillColor = accentTint ?: colors.accent
        Modifier
            .clip(CircleShape)
            .background(fillColor)
    } else {
        Modifier
            .clip(CircleShape)
            .kestrelSettingsGlass(
                tokens = liquid,
                cornerRadius = 21.dp,
                elevated = true,
                accentTint = accentTint,
                fast = true
            )
    }
    val contentColor = if (filled) colors.onAccent else (accentTint ?: colors.textPrimary)

    Row(
        modifier = modifier
            .height(40.dp)
            .then(bgModifier)
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = contentColor
            )
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(15.dp))
        }
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Exact Kestrel native pill filter chip (fixes the white-on-white blank chip bug permanently!).
 */
@Composable
internal fun KestrelGlassChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) colors.accentDim else colors.surface)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.borderSubtle,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) colors.accent else colors.textPrimary,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Exact Kestrel native glass search bar matching `Installs`.
 */
@Composable
internal fun KestrelGlassSearchInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSearchAction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 25.dp, elevated = value.isNotEmpty(), fast = true)
    ) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxSize(),
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.5.sp, color = colors.textPrimary),
            placeholder = {
                Text(
                    text = placeholder,
                    color = colors.textSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(19.dp)
                )
            },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearchAction() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = colors.accent
            )
        )
    }
}

@Composable
internal fun KestrelBannerAlert(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val accent = if (isError) Color(0xFFEF4444) else Color(0xFF4ADE80)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .clickable(onClick = onDismiss)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = KestrelTheme.colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Outlined.Close,
            contentDescription = "Dismiss",
            tint = KestrelTheme.colors.textSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Step-by-step interactive Setup Guide card with 1-tap direct portal link & redirect URI copy.
 */
@Composable
internal fun KestrelSetupGuideCard(
    title: String,
    steps: List<String>,
    portalUrl: String? = null,
    portalButtonLabel: String = "Open Developer Portal",
    redirectUri: String? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    onCopyRedirect: ((String) -> Unit)? = null
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Outlined.HelpOutline, contentDescription = null, tint = colors.accent, modifier = Modifier.size(17.dp))
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
        }
        steps.forEachIndexed { idx, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(colors.accentDim),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.accent)
                }
                Text(
                    text = step,
                    fontSize = 12.5.sp,
                    color = colors.textSecondary,
                    lineHeight = 17.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (!redirectUri.isNullOrBlank() && onCopyRedirect != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .clickable { onCopyRedirect(redirectUri) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Redirect URI (tap to copy)", fontSize = 10.5.sp, color = colors.textMuted)
                    Text(redirectUri, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                }
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = colors.accent, modifier = Modifier.size(16.dp))
            }
        }
        if (!portalUrl.isNullOrBlank() && onOpenUrl != null) {
            KestrelGlassPillButton(
                label = portalButtonLabel,
                icon = Icons.AutoMirrored.Outlined.OpenInNew,
                accentTint = colors.accent,
                onClick = { onOpenUrl(portalUrl) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Authentic Brand Logo badges for every Integration Service (AniList AL, MAL, Trakt, Simkl, TMDB, OMDb, TVDB, Fanart, MDBList).
 */
@Composable
internal fun IntegrationBrandLogo(
    service: IntegrationService,
    size: Dp = 46.dp
) {
    val shape = RoundedCornerShape(14.dp)
    when (service) {
        IntegrationService.ANILIST -> {
            // Iconic AniList dark-navy rounded square with crisp blue/white AL mark
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF151F2E))
                    .border(1.dp, Color(0xFF02A9FF).copy(alpha = 0.55f), shape),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("A", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text("L", fontSize = 18.sp, fontWeight = FontWeight.Black, color = Color(0xFF02A9FF))
                }
            }
        }
        IntegrationService.MYANIMELIST -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF2E51A2)),
                contentAlignment = Alignment.Center
            ) {
                Text("MAL", fontSize = 13.5.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = (-0.5).sp)
            }
        }
        IntegrationService.TRAKT -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFED1C24)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.55f)) {
                    drawCircle(color = Color.White.copy(alpha = 0.25f), radius = this.size.minDimension / 2f)
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(this.size.width * 0.22f, this.size.height * 0.25f),
                        size = Size(this.size.width * 0.56f, this.size.height * 0.14f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(this.size.width * 0.43f, this.size.height * 0.25f),
                        size = Size(this.size.width * 0.14f, this.size.height * 0.54f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }
        }
        IntegrationService.SIMKL -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF0E1117))
                    .border(1.dp, Color(0xFF00B4D8).copy(alpha = 0.6f), shape),
                contentAlignment = Alignment.Center
            ) {
                Text("S", fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color(0xFF00B4D8))
            }
        }
        IntegrationService.TMDB -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF032541))
                    .border(1.dp, Color(0xFF01B4E4).copy(alpha = 0.55f), shape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("TMDB", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(0xFF90CEA1))
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(Color(0xFF90CEA1), Color(0xFF01B4E4))))
                    )
                }
            }
        }
        IntegrationService.OMDB -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFF5C518)),
                contentAlignment = Alignment.Center
            ) {
                Text("IMDb", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color(0xFF111111))
            }
        }
        IntegrationService.TVDB -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF0E2B1E))
                    .border(1.dp, Color(0xFF6CD591).copy(alpha = 0.6f), shape),
                contentAlignment = Alignment.Center
            ) {
                Text("TVDB", fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color(0xFF6CD591))
            }
        }
        IntegrationService.FANART_TV -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF0B2230))
                    .border(1.dp, Color(0xFF2CC5E9).copy(alpha = 0.6f), shape),
                contentAlignment = Alignment.Center
            ) {
                Text("ART", fontSize = 12.5.sp, fontWeight = FontWeight.Black, color = Color(0xFF2CC5E9))
            }
        }
        IntegrationService.MDBLIST -> {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF1E3A8A)),
                contentAlignment = Alignment.Center
            ) {
                Text("MDB", fontSize = 12.sp, fontWeight = FontWeight.Black, color = Color.White)
            }
        }
    }
}

@Composable
internal fun HomeServerBrandLogo(
    type: HomeServerType,
    size: Dp = 46.dp
) {
    val shape = RoundedCornerShape(14.dp)
    val (bg, accent, label) = when (type) {
        HomeServerType.JELLYFIN -> Triple(Color(0xFF17132A), Color(0xFFAA5CC3), "JF")
        HomeServerType.EMBY -> Triple(Color(0xFF0E2414), Color(0xFF52B54B), "EM")
        HomeServerType.PLEX -> Triple(Color(0xFF241A08), Color(0xFFE5A00D), "PLX")
        HomeServerType.KOMGA_KAVITA -> Triple(Color(0xFF0E2130), Color(0xFF38BDF8), "KM")
        HomeServerType.WEBDAV -> Triple(Color(0xFF1F1F26), Color(0xFF94A3B8), "DAV")
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.Black, color = accent)
    }
}

@Composable
internal fun EcosystemRepoLogoBadge(
    name: String,
    ecosystem: RepoEcosystemCategory,
    iconUrl: String?,
    size: Dp = 48.dp
) {
    val tint = when (ecosystem) {
        RepoEcosystemCategory.CLOUDSTREAM -> Color(0xFF3B82F6)
        RepoEcosystemCategory.NUVIO -> Color(0xFFA855F7)
        RepoEcosystemCategory.STREMIO -> Color(0xFF8B5CF6)
        RepoEcosystemCategory.SORA -> Color(0xFFEC4899)
        RepoEcosystemCategory.ANYMEX -> Color(0xFFF43F5E)
        RepoEcosystemCategory.LEGADO -> Color(0xFFD97706)
        RepoEcosystemCategory.VEGA -> Color(0xFFEF4444)
        RepoEcosystemCategory.ZANGETSU -> Color(0xFFEAB308)
        RepoEcosystemCategory.SKYSTREAM -> Color(0xFF0EA5E9)
        RepoEcosystemCategory.HIKARI -> Color(0xFF6366F1)
        RepoEcosystemCategory.ECHO -> Color(0xFF8B5CF6)
        RepoEcosystemCategory.SEANIME -> Color(0xFF06B6D4)
        RepoEcosystemCategory.SUWATTE -> Color(0xFF10B981)
        RepoEcosystemCategory.PAPERBACK -> Color(0xFFEC4899)
        RepoEcosystemCategory.AIDOKU -> Color(0xFFEF4444)
        RepoEcosystemCategory.LNREADER -> Color(0xFF6D28D9)
        RepoEcosystemCategory.IREADER -> Color(0xFF2563EB)
        RepoEcosystemCategory.MANGA_ANIYOMI -> Color(0xFF10B981)
        RepoEcosystemCategory.ALL -> KestrelTheme.colors.accent
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = 0.16f))
            .border(1.dp, tint.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center
    ) {
        val req = rememberKestrelImageRequest(iconUrl, emptyMap(), 96, 96)
        if (req != null) {
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase(Locale.US).ifEmpty { "R" },
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = tint
            )
        }
    }
}
