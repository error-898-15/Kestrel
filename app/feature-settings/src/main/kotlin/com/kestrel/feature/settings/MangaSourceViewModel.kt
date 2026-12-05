// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.core.designsystem.KestrelPerfGuards
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaExtensionTestResult
import com.kestrel.domain.model.MangaRepoConfig
import com.kestrel.domain.repository.MangaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import javax.inject.Inject

@Immutable
data class MangaSourceUiState(
    val repos: List<MangaRepoConfig> = emptyList(),
    val extensions: List<MangaExtensionMetadata> = emptyList(),
    val repoInput: String = "",
    val searchQuery: String = "",
    val selectedRepoId: String? = null,
    val isAddingRepo: Boolean = false,
    val refreshingRepoIds: Set<String> = emptySet(),
    val installingAllRepoIds: Set<String> = emptySet(),
    val testingAllRepoIds: Set<String> = emptySet(),
    val testResults: Map<String, MangaExtensionTestResult> = emptyMap(),
    val testingIds: Set<String> = emptySet(),
    val busyIds: Set<String> = emptySet(),
    val bannerMessage: String? = null,
    val bannerIsError: Boolean = false
)

/**
 * Drives Settings -> Novels & Manga (LNReader, Kotatsu & Aniyomi/Keiyoushi repositories).
 * Observes the full extension catalog lazily with [SharingStarted.WhileSubscribed] so opening
 * the Settings Hub never collects or maps 1,000+ extensions in the background.
 */
@HiltViewModel
class MangaSourceViewModel @Inject constructor(
    private val mangaRepository: MangaRepository
) : ViewModel() {

    private val _localState = MutableStateFlow(MangaSourceUiState())

    val uiState: StateFlow<MangaSourceUiState> = combine(
        _localState,
        mangaRepository.repositories,
        mangaRepository.extensions
    ) { local, repos, exts ->
        local.copy(
            repos = repos,
            extensions = exts,
            selectedRepoId = local.selectedRepoId?.takeIf { id -> repos.any { it.id == id } }
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), MangaSourceUiState())

    /**
     * Lightweight (repoCount, installedCount) summary for the Settings Hub.
     */
    val summaryCounts: StateFlow<Pair<Int, Int>> = combine(
        mangaRepository.repositories,
        mangaRepository.extensions
    ) { repos, exts ->
        repos.size to exts.count { it.installState == MangaExtensionInstallState.INSTALLED }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), 0 to 0)

    init {
        if (KestrelPerfGuards.shouldRunMangaSeed()) {
            viewModelScope.launch(Dispatchers.IO) {
                delay(450L)
                runCatching { mangaRepository.ensureDefaultMangaRepositoriesSeeded() }
            }
        }
    }

    private fun showBanner(message: String, isError: Boolean = false) {
        _localState.update { it.copy(bannerMessage = message, bannerIsError = isError) }
    }

    fun dismissBanner() {
        _localState.update { it.copy(bannerMessage = null, bannerIsError = false) }
    }

    fun onMangaRepoInputChanged(value: String) {
        _localState.update { it.copy(repoInput = value) }
    }

    fun onMangaExtensionSearchChanged(query: String) {
        _localState.update { it.copy(searchQuery = query) }
    }

    fun selectMangaRepo(repoId: String) {
        _localState.update { it.copy(selectedRepoId = repoId.ifBlank { null }, searchQuery = "") }
    }

    fun addMangaRepository() {
        val input = _localState.value.repoInput.trim()
        if (input.isEmpty() || _localState.value.isAddingRepo) return
        viewModelScope.launch {
            _localState.update { it.copy(isAddingRepo = true) }
            val result = mangaRepository.addRepository(input)
            result.onSuccess { repo ->
                _localState.update { it.copy(repoInput = "", isAddingRepo = false) }
                showBanner("Added ${repo.name}")
            }
            result.onFailure { err ->
                _localState.update { it.copy(isAddingRepo = false) }
                showBanner(err.message ?: "Failed to add repository", isError = true)
            }
        }
    }

    fun refreshMangaRepository(repoId: String) {
        if (repoId in _localState.value.refreshingRepoIds) return
        viewModelScope.launch {
            _localState.update { it.copy(refreshingRepoIds = it.refreshingRepoIds + repoId) }
            val result = mangaRepository.refreshRepository(repoId)
            _localState.update { it.copy(refreshingRepoIds = it.refreshingRepoIds - repoId) }
            result.onSuccess { repo -> showBanner("Refreshed ${repo.name}") }
            result.onFailure { err -> showBanner(err.message ?: "Refresh failed", isError = true) }
        }
    }

    fun removeMangaRepository(repoId: String) {
        viewModelScope.launch {
            mangaRepository.removeRepository(repoId)
            showBanner("Repository removed")
        }
    }

    fun refreshAllMangaRepositories() {
        viewModelScope.launch {
            showBanner("Refreshing all repositories...")
            val result = mangaRepository.refreshAllRepositories()
            result.onSuccess { count -> showBanner("Refreshed $count repositories") }
            result.onFailure { err -> showBanner(err.message ?: "Refresh failed", isError = true) }
        }
    }

    fun updateAllMangaExtensions() {
        viewModelScope.launch {
            showBanner("Updating installed plugins...")
            val result = mangaRepository.updateAllExtensions()
            result.onSuccess { count ->
                showBanner(
                    if (count == 0) "All installed plugins are up to date"
                    else "Updated $count plugins"
                )
            }
            result.onFailure { err -> showBanner(err.message ?: "Update failed", isError = true) }
        }
    }

    fun uninstallAllMangaExtensions() {
        viewModelScope.launch {
            val result = mangaRepository.uninstallAllExtensions()
            result.onSuccess { count -> showBanner("Uninstalled $count plugins") }
            result.onFailure { err -> showBanner(err.message ?: "Uninstall failed", isError = true) }
        }
    }

    fun restoreDefaultMangaRepositories() {
        viewModelScope.launch {
            val result = mangaRepository.restoreDefaultMangaRepositories()
            result.onSuccess { added ->
                showBanner(
                    if (added == 0) "Default repositories already present"
                    else "Restored $added default repositories"
                )
            }
            result.onFailure { err ->
                showBanner(err.message ?: "Failed to restore defaults", isError = true)
            }
        }
    }

    fun installMangaExtension(extension: MangaExtensionMetadata) {
        if (extension.id in _localState.value.busyIds) return
        viewModelScope.launch {
            _localState.update { it.copy(busyIds = it.busyIds + extension.id) }
            showBanner("Installing ${extension.name}...")
            val result = mangaRepository.installExtension(extension.id)
            _localState.update { it.copy(busyIds = it.busyIds - extension.id) }
            result.onSuccess { installed ->
                val count = installed.sources.size.coerceAtLeast(1)
                showBanner("Installed ${extension.name} ($count providers)")
            }
            result.onFailure { err ->
                showBanner(err.message ?: "Failed to install ${extension.name}", isError = true)
            }
        }
    }

    fun uninstallMangaExtension(extensionId: String) {
        if (extensionId in _localState.value.busyIds) return
        viewModelScope.launch {
            _localState.update { it.copy(busyIds = it.busyIds + extensionId) }
            mangaRepository.uninstallExtension(extensionId)
            _localState.update { it.copy(busyIds = it.busyIds - extensionId) }
            showBanner("Extension uninstalled")
        }
    }

    fun installAllMangaExtensions(repoId: String) {
        if (repoId in _localState.value.installingAllRepoIds) return
        viewModelScope.launch {
            _localState.update { it.copy(installingAllRepoIds = it.installingAllRepoIds + repoId) }
            showBanner("Installing all extensions...")
            val result = mangaRepository.installAllInRepo(repoId)
            _localState.update { it.copy(installingAllRepoIds = it.installingAllRepoIds - repoId) }
            result.onSuccess { count -> showBanner("Installed $count extensions") }
            result.onFailure { err -> showBanner(err.message ?: "Install all failed", isError = true) }
        }
    }

    fun testMangaExtension(extensionId: String) {
        if (extensionId in _localState.value.testingIds) return
        viewModelScope.launch {
            _localState.update { it.copy(testingIds = it.testingIds + extensionId) }
            val result = mangaRepository.testExtension(extensionId)
            _localState.update {
                it.copy(
                    testingIds = it.testingIds - extensionId,
                    testResults = it.testResults + (extensionId to result)
                )
            }
        }
    }

    fun testAllMangaExtensions(repoId: String) {
        if (repoId in _localState.value.testingAllRepoIds) return
        val targets = uiState.value.extensions.filter { it.repoId == repoId }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _localState.update { it.copy(testingAllRepoIds = it.testingAllRepoIds + repoId) }
            showBanner("Testing ${targets.size} extensions...")
            val semaphore = Semaphore(4)
            coroutineScope {
                targets.map { ext ->
                    async {
                        semaphore.withPermit {
                            _localState.update { it.copy(testingIds = it.testingIds + ext.id) }
                            val result = mangaRepository.testExtension(ext.id)
                            _localState.update {
                                it.copy(
                                    testingIds = it.testingIds - ext.id,
                                    testResults = it.testResults + (ext.id to result)
                                )
                            }
                        }
                    }
                }.awaitAll()
            }
            val results = _localState.value.testResults
            val ok = targets.count { results[it.id]?.isReachable == true }
            _localState.update { it.copy(testingAllRepoIds = it.testingAllRepoIds - repoId) }
            showBanner("Test finished: $ok / ${targets.size} reachable", isError = ok == 0)
        }
    }
}
