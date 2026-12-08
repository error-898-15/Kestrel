// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.ProviderLogoBadge
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.domain.model.UniversalScraperPresets
import com.kestrel.domain.model.UniversalScraperSite
import com.kestrel.domain.model.UniversalScraperTestResult
import java.net.URI

@Composable
fun UniversalScraperPage(
    onBack: () -> Unit,
    viewModel: UniversalScraperViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var editingSiteId by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = navClearance + 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                        text = "Universal Scraper",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Scrape any streaming link inside Kestrel with ads and redirects stripped",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!state.bannerMessage.isNullOrBlank()) {
            item(key = "banner") {
                val bg = if (state.bannerIsError) colors.statusErrorDim else colors.accentDim
                val border = if (state.bannerIsError) colors.statusError else colors.accentBorder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(1.dp, border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = state.bannerMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = viewModel::dismissBanner, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        item(key = "add_website_card") {
            val corner = if (liquid.enabled) liquid.cardCornerDp else 22.dp
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(corner))
                    .kestrelSettingsGlass(tokens = liquid, cornerRadius = corner, fast = true)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Language, contentDescription = null, tint = colors.accent)
                    Text(
                        text = "Add Website by Link",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                }

                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = viewModel::onUrlInputChanged,
                    placeholder = { Text("Site name (e.g. animepahe) or full link") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { viewModel.inspectAndAdd() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = state.userAgentInput,
                    onValueChange = viewModel::onUserAgentChanged,
                    placeholder = { Text("Optional User-Agent override") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.borderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.discoverDomains() },
                        enabled = !state.isDiscoveringDomains && !state.isInspecting && state.urlInput.isNotBlank(),
                        modifier = Modifier.weight(0.44f)
                    ) {
                        if (state.isDiscoveringDomains) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Finding...", maxLines = 1)
                        } else {
                            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Find Domain", maxLines = 1)
                        }
                    }

                    Button(
                        onClick = { viewModel.inspectAndAdd() },
                        enabled = !state.isInspecting && !state.isDiscoveringDomains && state.urlInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        modifier = Modifier.weight(0.56f)
                    ) {
                        if (state.isInspecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAccent
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Inspecting...", maxLines = 1)
                        } else {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Auto-Detect & Add", maxLines = 1)
                        }
                    }
                }

                if (state.discoveredDomains.isNotEmpty()) {
                    HorizontalDivider(color = colors.borderSubtle)
                    Text(
                        text = "Discovered Mirrors (${state.discoveredDomains.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                    state.discoveredDomains.forEach { cand ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                .clickable(enabled = !state.isInspecting) {
                                    viewModel.inspectAndAdd(cand.url)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ProviderLogoBadge(
                                name = cand.host,
                                iconUrl = cand.faviconUrl,
                                size = 28.dp,
                                cornerRadius = 7.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cand.host,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${cand.platform} · HTTP ${cand.statusCode} · ${cand.latencyMs}ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Use Domain",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent
                            )
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Text(
                    text = "Quick Inspect Reference Sites",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )

                UniversalScraperPresets.referenceSites.forEach { preset ->
                    val presetLogo = remember(preset.url, preset.iconUrl) {
                        preset.iconUrl ?: resolveFallbackFavicon(preset.url)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable(enabled = !state.isInspecting) {
                                viewModel.inspectAndAdd(preset.url)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProviderLogoBadge(
                            name = preset.name,
                            iconUrl = presetLogo,
                            size = 34.dp,
                            cornerRadius = 9.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${preset.url} • ${preset.description}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item(key = "configured_header") {
            Text(
                text = "CONFIGURED SCRAPER SOURCES (${state.sites.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (state.sites.isEmpty()) {
            item(key = "empty_sites") {
                val corner = if (liquid.enabled) liquid.cardCornerDp else 22.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(corner))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = corner, fast = true)
                        .padding(20.dp)
                ) {
                    Text(
                        text = "No websites added yet. Paste any website link above to integrate its catalog, search, details, and clean ad-free streams into Kestrel.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            items(state.sites, key = { it.id }) { site ->
                ScraperSiteCard(
                    site = site,
                    isTesting = state.testingSiteId == site.id,
                    testResult = state.testResults[site.id],
                    isEditing = editingSiteId == site.id,
                    onToggleEnabled = { enabled -> viewModel.toggleSite(site.id, enabled) },
                    onTest = { viewModel.testSite(site.id) },
                    onToggleEdit = {
                        editingSiteId = if (editingSiteId == site.id) null else site.id
                    },
                    onSaveEdit = { updated ->
                        viewModel.saveEditedSite(updated)
                        editingSiteId = null
                    },
                    onDelete = { viewModel.deleteSite(site.id) }
                )
            }
        }
    }
}

@Composable
private fun ScraperSiteCard(
    site: UniversalScraperSite,
    isTesting: Boolean,
    testResult: UniversalScraperTestResult?,
    isEditing: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onToggleEdit: () -> Unit,
    onSaveEdit: (UniversalScraperSite) -> Unit,
    onDelete: () -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val corner = if (liquid.enabled) liquid.cardCornerDp else 22.dp
    val logoUrl = remember(site.iconUrl, site.baseUrl) {
        site.iconUrl?.takeIf { it.isNotBlank() } ?: resolveFallbackFavicon(site.baseUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .kestrelSettingsGlass(tokens = liquid, cornerRadius = corner, fast = true)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProviderLogoBadge(
                name = site.name,
                iconUrl = logoUrl,
                size = 42.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = site.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${site.baseUrl} • ${site.engineType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = colors.statusSuccess,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = buildString {
                            append(if (site.adBlockEnabled) "Ads blocked" else "Ad-block off")
                            if (site.categories.isNotEmpty()) {
                                append(" • ${site.categories.size} genres")
                            }
                            if (site.lastItemCount > 0) {
                                append(" • ${site.lastItemCount} items")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.statusSuccess,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(
                checked = site.enabled,
                onCheckedChange = onToggleEnabled,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.accent
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onTest,
                enabled = !isTesting,
                modifier = Modifier.weight(1f)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Testing...")
                } else {
                    Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test Scrape")
                }
            }

            OutlinedButton(
                onClick = onToggleEdit,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isEditing) "Hide Rules" else "Selectors")
            }

            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete",
                    tint = colors.statusError
                )
            }
        }

        if (testResult != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (testResult.ok) {
                        "Verified: ${testResult.catalogCount} catalog · ${testResult.searchCount} search · ${testResult.streamsCount} streams (${testResult.durationMs}ms)"
                    } else {
                        "Scrape needs selector adjustment (${testResult.durationMs}ms)"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (testResult.ok) colors.statusSuccess else colors.statusWarning
                )
                testResult.notes.forEach { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }

        if (isEditing) {
            SelectorEditorBlock(site = site, onSave = onSaveEdit)
        }
    }
}

@Composable
private fun SelectorEditorBlock(
    site: UniversalScraperSite,
    onSave: (UniversalScraperSite) -> Unit
) {
    val colors = KestrelTheme.colors
    var name by remember(site) { mutableStateOf(site.name) }
    var iconUrl by remember(site) { mutableStateOf(site.iconUrl.orEmpty()) }
    var searchTemplate by remember(site) { mutableStateOf(site.searchUrlTemplate) }
    var cardSelector by remember(site) { mutableStateOf(site.selectors.cardSelector) }
    var titleSelector by remember(site) { mutableStateOf(site.selectors.titleSelector) }
    var posterSelector by remember(site) { mutableStateOf(site.selectors.posterSelector) }
    var episodeSelector by remember(site) { mutableStateOf(site.selectors.episodeSelector) }
    var adBlockEnabled by remember(site) { mutableStateOf(site.adBlockEnabled) }
    var stripRedirects by remember(site) { mutableStateOf(site.stripRedirects) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surface)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ScraperField("Display Name", name) { name = it }
        ScraperField("Website Logo URL", iconUrl) { iconUrl = it }
        ScraperField("Search URL ({query})", searchTemplate) { searchTemplate = it }
        ScraperField("Card CSS Selector", cardSelector) { cardSelector = it }
        ScraperField("Title CSS Selector", titleSelector) { titleSelector = it }
        ScraperField("Poster CSS Selector", posterSelector) { posterSelector = it }
        ScraperField("Episode / Mirror CSS Selector", episodeSelector) { episodeSelector = it }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Block Ad Scripts & Popups", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(checked = adBlockEnabled, onCheckedChange = { adBlockEnabled = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Strip Redirect Wrappers", style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
            Switch(checked = stripRedirects, onCheckedChange = { stripRedirects = it })
        }

        Spacer(Modifier.height(2.dp))
        Button(
            onClick = {
                onSave(
                    site.copy(
                        name = name.trim().ifBlank { site.name },
                        iconUrl = iconUrl.trim().takeIf { it.isNotBlank() },
                        searchUrlTemplate = searchTemplate.trim(),
                        adBlockEnabled = adBlockEnabled,
                        stripRedirects = stripRedirects,
                        selectors = site.selectors.copy(
                            cardSelector = cardSelector.trim(),
                            titleSelector = titleSelector.trim(),
                            posterSelector = posterSelector.trim(),
                            episodeSelector = episodeSelector.trim()
                        )
                    )
                )
            },
            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save Scraper Rules")
        }
    }
}

@Composable
private fun ScraperField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val colors = KestrelTheme.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.textPrimary,
            unfocusedTextColor = colors.textPrimary,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = colors.borderSubtle
        ),
        modifier = Modifier.fillMaxWidth()
    )
}

private fun resolveFallbackFavicon(rawUrl: String): String? {
    val host = runCatching {
        val normalized = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        URI(normalized).host?.lowercase()?.trim()
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
    return "https://www.google.com/s2/favicons?sz=128&domain=$host"
}
