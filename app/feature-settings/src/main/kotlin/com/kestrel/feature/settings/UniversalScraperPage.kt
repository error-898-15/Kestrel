// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.domain.model.UniversalScraperPresets
import com.kestrel.domain.model.UniversalScraperSite
import java.net.URI

@Composable
fun UniversalScraperPage(
    onBack: () -> Unit,
    isTvLayout: Boolean = false,
    viewModel: UniversalScraperViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var selectedRepoId by remember { mutableStateOf<String?>(null) }
    var editingSiteId by remember { mutableStateOf<String?>(null) }

    val siteByUrl = remember(state.sites) {
        state.sites.associateBy { it.baseUrl.trimEnd('/').lowercase() }
    }
    val siteById = remember(state.sites) {
        state.sites.associateBy { it.id }
    }

    val repoItems = remember(state.sites, state.discoveredDomains, state.isInspecting) {
        val addedRepos = state.sites.map { site ->
            UnifiedRepoCardItem(
                id = "site_${site.id}",
                name = site.name,
                url = site.baseUrl,
                countLabel = "${site.lastItemCount} items",
                versionLabel = site.engineType,
                iconUrl = site.iconUrl ?: resolveFallbackFavicon(site.baseUrl),
                canInstallAll = false,
                canDelete = true
            )
        }
        val discoveredRepos = state.discoveredDomains.mapIndexed { idx, d ->
            UnifiedRepoCardItem(
                id = "mirror_${idx}_${d.host}",
                name = d.host,
                url = d.url,
                countLabel = "HTTP ${d.statusCode}",
                versionLabel = "${d.latencyMs}ms",
                iconUrl = d.faviconUrl,
                isInstallingAll = state.isInspecting,
                canInstallAll = true,
                canDelete = false
            )
        }
        addedRepos + discoveredRepos
    }

    val presetItems = remember(state.sites, state.isInspecting) {
        UniversalScraperPresets.referenceSites.map { preset ->
            val matched = siteByUrl[preset.url.trimEnd('/').lowercase()]
            val logo = preset.iconUrl ?: resolveFallbackFavicon(preset.url)
            UnifiedCatalogCardItem(
                id = matched?.id ?: "preset_${preset.url}",
                title = preset.name,
                subtitle = preset.url,
                description = preset.description,
                typeLabel = matched?.engineType ?: "Reference",
                versionLabel = if (matched != null) "Active" else "Preset",
                installedOnLabel = if (matched != null) "${matched.lastItemCount} items" else "Web",
                sizeLabel = if (matched?.adBlockEnabled != false) "Ad-Block" else "Direct",
                repoName = "Universal Scraper",
                packageName = preset.url,
                iconUrl = matched?.iconUrl ?: logo,
                badges = listOfNotNull("Web", if (matched != null) matched.engineType else "Preset", "Ad-Block"),
                categoryTags = listOf("All", "Presets", "Anime", "Movies"),
                isInstalled = matched != null,
                isEnabled = matched?.enabled ?: true,
                hasUpdate = false,
                isBusy = state.isInspecting,
                isConfigurable = matched != null,
                canDisable = matched != null,
                canDelete = matched != null
            )
        }
    }

    val customSiteItems = remember(state.sites, state.testingSiteId) {
        val presetUrls = UniversalScraperPresets.referenceSites.map { it.url.trimEnd('/').lowercase() }.toSet()
        state.sites
            .filterNot { it.baseUrl.trimEnd('/').lowercase() in presetUrls }
            .map { site ->
                UnifiedCatalogCardItem(
                    id = site.id,
                    title = site.name,
                    subtitle = "${site.baseUrl} • ${site.engineType}",
                    description = "Ads blocked: ${site.adBlockEnabled} • Redirects stripped: ${site.stripRedirects} • ${site.lastItemCount} items cached.",
                    typeLabel = site.engineType,
                    versionLabel = if (site.enabled) "Active" else "Paused",
                    installedOnLabel = "${site.lastItemCount} items",
                    sizeLabel = if (site.adBlockEnabled) "Ad-Block" else "Direct",
                    repoName = site.baseUrl,
                    packageName = site.id,
                    iconUrl = site.iconUrl ?: resolveFallbackFavicon(site.baseUrl),
                    badges = listOf("Custom", site.engineType, if (site.adBlockEnabled) "Ad-Block" else "Raw"),
                    categoryTags = listOf("All", "Custom Sites", site.engineType),
                    isInstalled = true,
                    isEnabled = site.enabled,
                    hasUpdate = false,
                    isBusy = state.testingSiteId == site.id,
                    isConfigurable = true,
                    canDisable = true,
                    canDelete = true
                )
            }
    }

    val allCatalogItems = remember(presetItems, customSiteItems) {
        customSiteItems + presetItems
    }

    val categories = remember(allCatalogItems) {
        listOf("All", "Presets", "Custom Sites", "Anime", "Movies")
    }

    UnifiedRepoPluginsScaffold(
        pageTitle = "Universal Scraper",
        exploreSubtitle = "Explore & add any website link with ads & redirects stripped",
        manageSubtitle = "Manage scraped websites, CSS selectors & test extraction",
        repositoriesTabLabel = "Explore",
        itemsTabLabel = "Sites",
        installedSectionTitle = "Scraped Sites",
        rightSectionTitle = "Web Sources",
        headerIcon = Icons.Outlined.Language,
        isTvLayout = isTvLayout,
        initialTab = UnifiedRepoTab.REPOSITORIES,
        repositories = repoItems,
        catalogItems = allCatalogItems,
        categories = categories,
        selectedCategory = selectedCategory,
        onSelectCategory = { selectedCategory = it },
        searchQuery = searchQuery,
        onSearchQueryChange = { searchQuery = it },
        selectedRepoId = selectedRepoId,
        onSelectRepoFilter = { selectedRepoId = it },
        bannerMessage = state.bannerMessage,
        bannerIsError = state.bannerIsError,
        onDismissBanner = viewModel::dismissBanner,
        addRepoTitle = "Add Website Link",
        addRepoPlaceholder = "https://example.com or site name",
        addRepoInput = state.urlInput,
        isAddingRepo = state.isInspecting || state.isDiscoveringDomains,
        onAddRepoInputChange = viewModel::onUrlInputChanged,
        onSubmitAddRepo = { viewModel.inspectAndAdd() },
        onRefreshAll = {
            state.sites.firstOrNull()?.let { viewModel.testSite(it.id) }
        },
        onUpdateAll = { viewModel.discoverDomains() },
        updateAllLabel = "Find Mirrors",
        onUninstallAll = {
            state.sites.forEach { viewModel.deleteSite(it.id) }
        },
        uninstallAllLabel = "Clear All",
        onRefreshRepo = { rid ->
            val cleanId = rid.removePrefix("site_")
            if (siteById.containsKey(cleanId)) {
                viewModel.testSite(cleanId)
            }
        },
        onInstallAllInRepo = { rid ->
            repoItems.firstOrNull { it.id == rid }?.let { repo ->
                viewModel.inspectAndAdd(repo.url)
            }
        },
        onDeleteRepo = { rid ->
            val cleanId = rid.removePrefix("site_")
            if (siteById.containsKey(cleanId)) {
                viewModel.deleteSite(cleanId)
            }
        },
        onInstallOrUpdateItem = { item ->
            if (item.id.startsWith("preset_")) {
                viewModel.inspectAndAdd(item.subtitle)
            } else {
                viewModel.testSite(item.id)
            }
        },
        onUninstallItem = { item -> viewModel.deleteSite(item.id) },
        onToggleEnabledItem = { item, enabled -> viewModel.toggleSite(item.id, enabled) },
        onOpenSettingsItem = { item ->
            editingSiteId = if (editingSiteId == item.id) null else item.id
        },
        onCheckUpdatesOrTestItem = { item -> viewModel.testSite(item.id) },
        checkUpdateLabel = "Test Scrape",
        extraDetailContent = { item ->
            val site = siteById[item.id]
            val testResult = state.testResults[item.id]
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (testResult != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF151A26))
                            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (testResult.ok) {
                                "Verified: ${testResult.catalogCount} catalog • ${testResult.searchCount} search • ${testResult.streamsCount} streams (${testResult.durationMs}ms)"
                            } else {
                                "Scrape needs selector adjustment (${testResult.durationMs}ms)"
                            },
                            color = if (testResult.ok) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        testResult.notes.forEach { note ->
                            Text(note, color = Color(0xFFA6ACBE), fontSize = 11.5.sp)
                        }
                    }
                }
                if (site != null && editingSiteId == site.id) {
                    SelectorEditorBlock(
                        site = site,
                        onSave = { updated ->
                            viewModel.saveEditedSite(updated)
                            editingSiteId = null
                        }
                    )
                }
            }
        },
        onBack = onBack
    )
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
            .background(Color(0xFF151923))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Selector & Ad-Block Rules", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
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
            Text("Block Ad Scripts & Popups", color = Color.White, fontSize = 12.5.sp)
            Switch(checked = adBlockEnabled, onCheckedChange = { adBlockEnabled = it })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Strip Redirect Wrappers", color = Color.White, fontSize = 12.5.sp)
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
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6D4AFF), contentColor = Color.White),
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
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = colors.accent,
            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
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
