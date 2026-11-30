// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaExtensionTestResult
import com.kestrel.domain.model.MangaRepoConfig
import java.util.Locale

private val TvMangaGold = Color(0xFFFDE047)
private val TvMangaGoldBorder = Color(0xFFEAB308)
private val TvMangaCardBg = Color(0xFF1A1E25)
private val TvMangaCardFocusBg = Color(0xFF222731)
private val TvMangaPillBg = Color(0xFF2B303A)

private enum class TvMangaFilterMode { ALL, INSTALLED, NOT_INSTALLED }

@Composable
internal fun TvMangaSourcesScreen(
    state: MangaSourceUiState,
    onBack: () -> Unit,
    onRepoInputChanged: (String) -> Unit,
    onAddRepo: () -> Unit,
    onRefreshRepo: (String) -> Unit,
    onDeleteRepo: (String) -> Unit,
    onRestoreDefaults: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onTestAll: (String) -> Unit,
    onInstallAll: (String) -> Unit,
    onTest: (String) -> Unit,
    onInstall: (MangaExtensionMetadata) -> Unit,
    onUninstall: (String) -> Unit,
    onDismissBanner: () -> Unit
) {
    val repos = state.repos
    var selectedRepoFilterId by remember(repos.map { it.id }) {
        mutableStateOf(state.selectedRepoId?.takeIf { id -> repos.any { it.id == id } })
    }
    var filterMode by remember { mutableStateOf(TvMangaFilterMode.ALL) }
    var showAddRepoDialog by remember { mutableStateOf(false) }

    val selectedRepo: MangaRepoConfig? = remember(repos, selectedRepoFilterId) {
        repos.firstOrNull { it.id == selectedRepoFilterId }
    }
    val actionTargetRepo = selectedRepo ?: repos.firstOrNull()

    val repoFilteredExtensions = remember(state.extensions, selectedRepoFilterId) {
        val rid = selectedRepoFilterId
        if (rid == null) state.extensions else state.extensions.filter { it.repoId == rid }
    }

    val visibleExtensions = remember(repoFilteredExtensions, filterMode, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase(Locale.US)
        repoFilteredExtensions.filter { ext ->
            val matchesFilter = when (filterMode) {
                TvMangaFilterMode.ALL -> true
                TvMangaFilterMode.INSTALLED -> ext.installState == MangaExtensionInstallState.INSTALLED
                TvMangaFilterMode.NOT_INSTALLED -> ext.installState != MangaExtensionInstallState.INSTALLED
            }
            val matchesQuery = q.isEmpty() ||
                ext.name.lowercase(Locale.US).contains(q) ||
                ext.lang.lowercase(Locale.US).contains(q) ||
                ext.packageName.lowercase(Locale.US).contains(q) ||
                ext.sources.any { it.name.lowercase(Locale.US).contains(q) }
            matchesFilter && matchesQuery
        }
    }

    val installedCount = remember(state.extensions) {
        state.extensions.count { it.installState == MangaExtensionInstallState.INSTALLED }
    }
    val pendingInstallCount = remember(visibleExtensions) {
        visibleExtensions.count {
            it.installState == MangaExtensionInstallState.NOT_INSTALLED ||
                it.installState == MangaExtensionInstallState.ERROR
        }
    }
    val repoNameById = remember(repos) { repos.associate { it.id to it.name } }
    val isRefreshingTarget = actionTargetRepo?.id?.let { it in state.refreshingRepoIds } == true
    val isInstallingAll = actionTargetRepo?.id?.let { it in state.installingAllRepoIds } == true
    val isTestingAll = actionTargetRepo?.id?.let { it in state.testingAllRepoIds } == true

    val searchInputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var searchFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF111317))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 36.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row matching TvPluginsScreen
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.08f,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                onClick = onBack
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = selectedRepo?.name ?: "Manga Repositories & Sources",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedRepo?.url
                                ?: "${repos.size} repositories • $installedCount installed sources",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${visibleExtensions.size} sources",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TvMangaGold
                    )
                    if (actionTargetRepo != null) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color.White,
                                    focusedBackground = Color.White.copy(alpha = 0.16f),
                                    unfocusedBackground = Color.White.copy(alpha = 0.07f),
                                    onClick = {
                                        if (selectedRepo != null) {
                                            onRefreshRepo(selectedRepo.id)
                                        } else {
                                            repos.forEach { onRefreshRepo(it.id) }
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRefreshingTarget) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = TvMangaGold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                onClick = onRestoreDefaults
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Defaults",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    Row(
                        modifier = Modifier
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.05f,
                                focusedBorderColor = TvMangaGold,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.White.copy(alpha = 0.09f),
                                onClick = { showAddRepoDialog = true }
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add Repo",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            if (!state.bannerMessage.isNullOrBlank()) {
                val isErr = state.bannerIsError
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusable(
                            shape = RoundedCornerShape(12.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = if (isErr) Color(0xFF7F1D1D) else Color(0xFF14532D),
                            unfocusedBackground = if (isErr) Color(0xFF5C1515) else Color(0xFF103F21),
                            onClick = onDismissBanner
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.bannerMessage.orEmpty(),
                        fontSize = 13.sp,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Dismiss", fontSize = 11.sp, color = Color.White.copy(alpha = 0.72f))
                }
            }

            // Repository Filter Strip + State Filters matching TvPluginsScreen
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (repos.size > 1) {
                    item(key = "tv_manga_repo_all") {
                        TvMangaFilterPill(
                            label = "All Repos (${state.extensions.size})",
                            selected = selectedRepoFilterId == null,
                            onClick = { selectedRepoFilterId = null }
                        )
                    }
                }
                items(repos, key = { it.id }) { repo ->
                    val count = state.extensions.count { it.repoId == repo.id }
                    TvMangaFilterPill(
                        label = "${repo.name} ($count)",
                        selected = selectedRepoFilterId == repo.id,
                        onClick = { selectedRepoFilterId = repo.id }
                    )
                }
                if (selectedRepo != null) {
                    item(key = "tv_manga_repo_delete") {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .tvFocusable(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    focusedBorderColor = Color(0xFFFB7185),
                                    focusedBackground = Color(0xFF7F1D1D),
                                    unfocusedBackground = TvMangaCardBg,
                                    onClick = {
                                        onDeleteRepo(selectedRepo.id)
                                        selectedRepoFilterId = null
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove Repository",
                                tint = Color(0xFFFB7185),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                item(key = "tv_manga_state_all") {
                    TvMangaFilterPill(
                        label = "All",
                        selected = filterMode == TvMangaFilterMode.ALL,
                        onClick = { filterMode = TvMangaFilterMode.ALL }
                    )
                }
                item(key = "tv_manga_state_installed") {
                    TvMangaFilterPill(
                        label = "Installed",
                        selected = filterMode == TvMangaFilterMode.INSTALLED,
                        onClick = { filterMode = TvMangaFilterMode.INSTALLED }
                    )
                }
                item(key = "tv_manga_state_pending") {
                    TvMangaFilterPill(
                        label = "Available",
                        selected = filterMode == TvMangaFilterMode.NOT_INSTALLED,
                        onClick = { filterMode = TvMangaFilterMode.NOT_INSTALLED }
                    )
                }
            }

            // Search Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .tvFocusable(
                        shape = RoundedCornerShape(23.dp),
                        focusedScale = 1.0f,
                        focusedBorderColor = TvMangaGoldBorder,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                        focusedBackground = TvMangaCardFocusBg,
                        unfocusedBackground = TvMangaCardBg,
                        onClick = {
                            searchInputFocusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (searchFocused) TvMangaGold else Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search manga extensions by name or language...",
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.45f)
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChanged,
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(TvMangaGold),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchInputFocusRequester)
                            .onFocusChanged { searchFocused = it.isFocused }
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyUp &&
                                    (ev.key == Key.Enter || ev.key == Key.NumPadEnter)
                                ) {
                                    keyboardController?.hide()
                                    true
                                } else {
                                    false
                                }
                            }
                    )
                }
                if (state.searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .tvFocusable(
                                shape = CircleShape,
                                focusedBorderColor = Color.White,
                                focusedBackground = Color.White.copy(alpha = 0.18f),
                                unfocusedBackground = Color.Transparent,
                                onClick = { onSearchChanged("") }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Full-width "Test all / Refresh" pill + Bright gold "Install all (N)" pill matching TvPluginsScreen
            if (actionTargetRepo != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(23.dp),
                                focusedScale = 1.01f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = TvMangaGoldBorder,
                                focusedBackground = TvMangaCardFocusBg,
                                unfocusedBackground = TvMangaCardBg,
                                onClick = {
                                    if (!isTestingAll) {
                                        onTestAll(actionTargetRepo.id)
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isTestingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = TvMangaGold
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Speed,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Text(
                                text = if (isTestingAll) {
                                    "Testing sources..."
                                } else {
                                    "Test ${selectedRepo?.name ?: "all"} (${repoFilteredExtensions.size})"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .tvFocusable(
                                shape = RoundedCornerShape(23.dp),
                                focusedScale = 1.01f,
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = TvMangaGold,
                                focusedBackground = Color(0xFFFEF08A),
                                unfocusedBackground = TvMangaGold,
                                onClick = {
                                    if (!isInstallingAll) {
                                        onInstallAll(actionTargetRepo.id)
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isInstallingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF141414)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = Color(0xFF141414),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = if (isInstallingAll) {
                                    "Installing all..."
                                } else {
                                    "Install all ($pendingInstallCount)"
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF141414)
                            )
                        }
                    }
                }
            }

            if (visibleExtensions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoStories,
                            contentDescription = null,
                            tint = TvMangaGold,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = if (repos.isEmpty()) "No manga repositories added yet" else "No manga sources match your filter",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Select \"+ Add Repo\" above to install Aniyomi, Keiyoushi, or shortcode repositories.",
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = visibleExtensions,
                        key = { idx, item -> "tv_manga_${item.id}_$idx" }
                    ) { _, ext ->
                        val repoName = repoNameById[ext.repoId] ?: "Manga Repo"
                        val isBusy = ext.id in state.busyIds ||
                            ext.installState == MangaExtensionInstallState.INSTALLING
                        val isTesting = ext.id in state.testingIds
                        val testResult = state.testResults[ext.id]
                        TvMangaExtensionGridCard(
                            extension = ext,
                            repoName = repoName,
                            isBusy = isBusy,
                            isTesting = isTesting,
                            testResult = testResult,
                            onTest = { onTest(ext.id) },
                            onInstall = { onInstall(ext) },
                            onUninstall = { onUninstall(ext.id) }
                        )
                    }
                }
            }
        }

        if (showAddRepoDialog) {
            TvAddMangaRepoDialog(
                repoInput = state.repoInput,
                isAdding = state.isAddingRepo,
                onInputChanged = onRepoInputChanged,
                onSubmit = {
                    onAddRepo()
                    showAddRepoDialog = false
                },
                onDismiss = { showAddRepoDialog = false }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TvMangaExtensionGridCard(
    extension: MangaExtensionMetadata,
    repoName: String,
    isBusy: Boolean,
    isTesting: Boolean,
    testResult: MangaExtensionTestResult?,
    onTest: () -> Unit,
    onInstall: () -> Unit,
    onUninstall: () -> Unit
) {
    val iconReq = rememberKestrelImageRequest(extension.iconUrl, emptyMap(), 120, 120)
    val isInstalled = extension.installState == MangaExtensionInstallState.INSTALLED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(TvMangaCardBg)
            .border(
                width = 1.dp,
                color = if (isInstalled) Color(0xFF22C55E).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF252A34)),
                contentAlignment = Alignment.Center
            ) {
                if (iconReq != null) {
                    AsyncImage(
                        model = iconReq,
                        contentDescription = extension.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = extension.name.take(1).uppercase(Locale.US),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TvMangaGold
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = extension.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$repoName • v${extension.versionName}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(TvMangaPillBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = extension.lang.uppercase(Locale.US),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            if (extension.isNsfw) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF7F1D1D))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("18+", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            if (testResult != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (testResult.isReachable) Color(0xFF14532D) else Color(0xFF7F1D1D))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (testResult.isReachable) "${testResult.latencyMs} ms" else "Err ${testResult.statusCode}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        val sourcesSummary = remember(extension.sources, extension.packageName) {
            if (extension.sources.isNotEmpty()) {
                extension.sources.take(3).joinToString(" • ") { it.name }
            } else {
                extension.packageName
            }
        }
        Text(
            text = extension.lastError?.takeIf { it.isNotBlank() } ?: sourcesSummary,
            fontSize = 12.sp,
            color = if (!extension.lastError.isNullOrBlank()) Color(0xFFFB7185) else Color.White.copy(alpha = 0.64f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .tvFocusable(
                        shape = RoundedCornerShape(10.dp),
                        focusedBorderColor = Color.White,
                        focusedBackground = Color.White.copy(alpha = 0.22f),
                        unfocusedBackground = TvMangaPillBg,
                        onClick = { if (!isTesting) onTest() }
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = TvMangaGold
                    )
                } else {
                    Text(
                        text = "Test",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }

            when (extension.installState) {
                MangaExtensionInstallState.NOT_INSTALLED,
                MangaExtensionInstallState.ERROR -> {
                    var installFocused by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .onFocusChanged { installFocused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedScale = 1.05f,
                                focusedBorderColor = Color.White,
                                focusedBackground = TvMangaGold,
                                unfocusedBackground = TvMangaPillBg,
                                onClick = { if (!isBusy) onInstall() }
                            )
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (extension.installState == MangaExtensionInstallState.ERROR) "Retry" else "+ Install",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (installFocused) Color(0xFF141414) else Color.White
                        )
                    }
                }

                MangaExtensionInstallState.INSTALLING -> {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(TvMangaPillBg)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = TvMangaGold
                        )
                        Text(
                            text = "Installing",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }

                MangaExtensionInstallState.INSTALLED -> {
                    Box(
                        modifier = Modifier
                            .tvFocusable(
                                shape = RoundedCornerShape(10.dp),
                                focusedScale = 1.05f,
                                focusedBorderColor = Color(0xFFFB7185),
                                focusedBackground = Color(0xFF4C0519),
                                unfocusedBackground = TvMangaPillBg,
                                onClick = onUninstall
                            )
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Uninstall",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFFB7185)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvMangaFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .tvFocusable(
                shape = CircleShape,
                focusedScale = 1.04f,
                focusedBorderColor = TvMangaGoldBorder,
                unfocusedBorderColor = if (selected) TvMangaGold else Color.White.copy(alpha = 0.16f),
                focusedBackground = if (selected) TvMangaGold else TvMangaCardFocusBg,
                unfocusedBackground = if (selected) TvMangaGold else TvMangaCardBg,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color(0xFF141414) else Color.White
        )
    }
}

@Composable
private fun TvAddMangaRepoDialog(
    repoInput: String,
    isAdding: Boolean,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val inputFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        initialFocus = inputFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1E25))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add Manga Repository",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                text = "Enter an Aniyomi / Keiyoushi / Tachiyomi repository URL, aniyomi:// link, or shortcode.",
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.72f)
            )
            OutlinedTextField(
                value = repoInput,
                onValueChange = onInputChanged,
                singleLine = true,
                placeholder = { Text("https://... / aniyomi://... / shortcode", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvMangaGold,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = TvMangaGold
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(inputFocus)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.16f),
                            unfocusedBackground = TvMangaPillBg,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = CircleShape,
                            focusedBorderColor = Color.White,
                            focusedBackground = Color(0xFFFEF08A),
                            unfocusedBackground = TvMangaGold,
                            onClick = { if (repoInput.isNotBlank() && !isAdding) onSubmit() }
                        )
                        .padding(horizontal = 22.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (isAdding) "Adding..." else "Install Repo",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF141414)
                    )
                }
            }
        }
    }
}
