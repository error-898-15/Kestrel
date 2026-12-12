// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.MangaChapter
import com.kestrel.domain.model.MangaDetails
import com.kestrel.domain.model.MangaExtensionInstallState
import com.kestrel.domain.model.MangaExtensionMetadata
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSummary
import com.kestrel.domain.model.NovelChapterContent
import com.kestrel.domain.model.NovelReaderSettings
import com.kestrel.domain.repository.MangaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

enum class NovelCategoryChip(val label: String, val searchToken: String?) {
    ALL("All Genres", null),
    FANTASY("Fantasy", "genre:Fantasy"),
    ROMANCE("Romance", "genre:Romance"),
    ACTION("Action", "genre:Action"),
    ADVENTURE("Adventure", "genre:Adventure"),
    MYSTERY("Mystery", "genre:Mystery"),
    SCI_FI("Sci-Fi", "genre:Sci-Fi"),
    MARTIAL_ARTS("Martial Arts", "genre:Martial Arts"),
    XIANXIA("Xianxia", "genre:Xianxia"),
    COMEDY("Comedy", "genre:Comedy"),
    DRAMA("Drama", "genre:Drama"),
    HORROR("Horror", "genre:Horror"),
    HISTORICAL("Historical", "genre:Historical"),
    SLICE_OF_LIFE("Slice of Life", "genre:Slice of Life")
}

data class NovelCatalogUiState(
    val installedNovelPlugins: List<MangaExtensionMetadata> = emptyList(),
    val selectedSourceId: String? = null,
    val selectedCategory: NovelCategoryChip = NovelCategoryChip.ALL,
    val query: String = "",
    val trendingNovels: List<MangaSummary> = emptyList(),
    val newReleases: List<MangaSummary> = emptyList(),
    val searchResults: List<MangaSummary> = emptyList(),
    val continueReading: List<MangaProgressInfo> = emptyList(),
    val currentPage: Int = 1,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = true,
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class NovelCatalogViewModel @Inject constructor(
    private val mangaRepository: MangaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(NovelCatalogUiState())
    val uiState: StateFlow<NovelCatalogUiState> = _uiState.asStateFlow()

    private var catalogJob: Job? = null
    private var loadMoreJob: Job? = null
    private val catalogRequestSeq = AtomicLong(0L)

    init {
        viewModelScope.launch {
            mangaRepository.ensureDefaultMangaRepositoriesSeeded()
        }
        viewModelScope.launch {
            var previousIds: Set<String>? = null
            mangaRepository.extensions.collect { exts ->
                val installedNovels = exts.filter { ext ->
                    val pkgLow = ext.packageName.lowercase()
                    val nameLow = ext.name.lowercase().trim()
                    val isTrackerOnly = nameLow in setOf(
                        "anilist", "myanimelist", "kitsu", "mangaupdates", "mangabaka", "shikimori", "simkl"
                    ) || pkgLow.endsWith(".anilist") ||
                        pkgLow.endsWith(".mangabaka") ||
                        pkgLow.endsWith(".myanimelist") ||
                        pkgLow.endsWith(".kitsu") ||
                        pkgLow.endsWith(".mangaupdates")
                    ext.installState == MangaExtensionInstallState.INSTALLED &&
                        ext.isNovelExtension &&
                        !ext.packageName.contains(".animeextension.", ignoreCase = true) &&
                        !isTrackerOnly
                }
                val newIds = installedNovels.map { it.id }.toSet()
                val shouldReload = previousIds == null || previousIds != newIds
                previousIds = newIds
                _uiState.update { cur ->
                    val currentSelected = cur.selectedSourceId
                    val stillValid = currentSelected == null || installedNovels.any { plugin ->
                        plugin.id == currentSelected ||
                            plugin.packageName == currentSelected ||
                            plugin.sources.any { s -> s.id == currentSelected }
                    }
                    cur.copy(
                        installedNovelPlugins = installedNovels,
                        selectedSourceId = if (stillValid) currentSelected else null
                    )
                }
                if (shouldReload) {
                    loadCatalog()
                }
            }
        }
        viewModelScope.launch {
            combine(
                mangaRepository.libraryEntries,
                mangaRepository.extensions
            ) { entries, exts ->
                val novelIds = exts.filter { it.isNovelExtension }.map { it.id }.toSet()
                entries.filter { entry ->
                    entry.extensionId in novelIds ||
                        entry.extensionId.startsWith("lnreader:", ignoreCase = true) ||
                        entry.extensionId.startsWith("lnreader.", ignoreCase = true) ||
                        entry.extensionId.startsWith("legado.novel.", ignoreCase = true) ||
                        entry.extensionId.startsWith("anymex.novel.", ignoreCase = true) ||
                        entry.extensionId.startsWith("ireader.", ignoreCase = true) ||
                        entry.extensionId.contains(".novelextension.", ignoreCase = true) ||
                        entry.sourceId.startsWith("lnreader:", ignoreCase = true) ||
                        entry.sourceId.startsWith("ireader:", ignoreCase = true) ||
                        entry.sourceId.startsWith("legado:", ignoreCase = true)
                }.sortedByDescending { it.updatedAtEpochMs }
            }.collect { novelEntries ->
                _uiState.update { it.copy(continueReading = novelEntries) }
            }
        }
    }

    fun selectSource(sourceId: String?) {
        if (_uiState.value.selectedSourceId == sourceId) return
        catalogJob?.cancel()
        loadMoreJob?.cancel()
        // Immediately clear previous provider's titles so stale items can never remain on screen.
        _uiState.update {
            it.copy(
                selectedSourceId = sourceId,
                trendingNovels = emptyList(),
                newReleases = emptyList(),
                searchResults = emptyList(),
                currentPage = 1,
                hasNextPage = false,
                isLoading = true,
                isSearching = false,
                isLoadingMore = false,
                error = null
            )
        }
        if (_uiState.value.query.isNotBlank()) {
            submitSearch()
        } else {
            loadCatalog()
        }
    }

    fun selectCategory(category: NovelCategoryChip) {
        if (_uiState.value.selectedCategory == category) return
        catalogJob?.cancel()
        loadMoreJob?.cancel()
        _uiState.update {
            it.copy(
                selectedCategory = category,
                trendingNovels = emptyList(),
                newReleases = emptyList(),
                currentPage = 1,
                hasNextPage = false,
                isLoading = true,
                isLoadingMore = false,
                error = null
            )
        }
        loadCatalog()
    }

    fun onQueryChanged(value: String) {
        _uiState.update { it.copy(query = value) }
        if (value.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
        }
    }

    fun submitSearch() {
        val q = _uiState.value.query.trim()
        if (q.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        catalogJob?.cancel()
        loadMoreJob?.cancel()
        val requestId = catalogRequestSeq.incrementAndGet()
        val requestedSourceId = _uiState.value.selectedSourceId
        catalogJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    searchResults = emptyList(),
                    isSearching = true,
                    isLoading = false,
                    error = null
                )
            }
            mangaRepository.searchNovels(q, requestedSourceId, 1)
                .onSuccess { page ->
                    if (catalogRequestSeq.get() != requestId) return@onSuccess
                    val emptyMsg = if (page.items.isEmpty()) {
                        "No novels found for \"$q\" in the selected source."
                    } else null
                    _uiState.update {
                        it.copy(
                            searchResults = page.items,
                            hasNextPage = page.hasNextPage,
                            isSearching = false,
                            error = emptyMsg
                        )
                    }
                }
                .onFailure { err ->
                    if (catalogRequestSeq.get() != requestId) return@onFailure
                    _uiState.update {
                        it.copy(
                            searchResults = emptyList(),
                            isSearching = false,
                            error = err.message ?: "Novel search failed"
                        )
                    }
                }
        }
    }

    fun refresh() {
        if (_uiState.value.query.isNotBlank()) {
            submitSearch()
        } else {
            loadCatalog()
        }
    }

    fun loadCatalog() {
        catalogJob?.cancel()
        loadMoreJob?.cancel()
        val state = _uiState.value
        if (state.installedNovelPlugins.isEmpty()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    trendingNovels = emptyList(),
                    newReleases = emptyList(),
                    searchResults = emptyList(),
                    error = null
                )
            }
            return
        }

        val requestId = catalogRequestSeq.incrementAndGet()
        val requestedSourceId = state.selectedSourceId
        val requestedCategory = state.selectedCategory
        catalogJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val categoryToken = requestedCategory.searchToken
            val result = if (categoryToken != null) {
                mangaRepository.searchNovels(categoryToken, requestedSourceId, 1)
            } else {
                mangaRepository.browseNovelsPopular(requestedSourceId, 1)
            }
            result
                .onSuccess { page ->
                    if (catalogRequestSeq.get() != requestId) return@onSuccess
                    val items = page.items
                    val splitAt = (items.size / 2).coerceAtLeast(minOf(8, items.size))
                    val trending = items.take(splitAt)
                    val releases = if (items.size > splitAt) items.drop(splitAt) else items
                    val emptyMsg = if (items.isEmpty()) {
                        if (requestedCategory != NovelCategoryChip.ALL) {
                            "No ${requestedCategory.label} novels returned by the selected source. Try switching source or choosing All."
                        } else {
                            "This novel source returned no titles right now. Tap Retry or switch to another installed novel source."
                        }
                    } else null
                    _uiState.update {
                        it.copy(
                            trendingNovels = trending,
                            newReleases = releases,
                            currentPage = 1,
                            hasNextPage = page.hasNextPage,
                            isLoading = false,
                            error = emptyMsg
                        )
                    }
                }
                .onFailure { err ->
                    if (catalogRequestSeq.get() != requestId) return@onFailure
                    _uiState.update {
                        it.copy(
                            trendingNovels = emptyList(),
                            newReleases = emptyList(),
                            hasNextPage = false,
                            isLoading = false,
                            error = err.message ?: "Failed to load novel catalog"
                        )
                    }
                }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasNextPage) return
        val requestId = catalogRequestSeq.get()
        val requestedSourceId = state.selectedSourceId
        val requestedCategory = state.selectedCategory
        val requestedQuery = state.query.trim()
        val nextPage = state.currentPage + 1
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val categoryToken = requestedCategory.searchToken
            val result = if (requestedQuery.isNotBlank()) {
                mangaRepository.searchNovels(requestedQuery, requestedSourceId, nextPage)
            } else if (categoryToken != null) {
                mangaRepository.searchNovels(categoryToken, requestedSourceId, nextPage)
            } else {
                mangaRepository.browseNovelsPopular(requestedSourceId, nextPage)
            }
            if (catalogRequestSeq.get() != requestId || _uiState.value.selectedSourceId != requestedSourceId) {
                return@launch
            }
            result
                .onSuccess { page ->
                    _uiState.update { cur ->
                        if (cur.query.isNotBlank()) {
                            cur.copy(
                                searchResults = (cur.searchResults + page.items).distinctBy { it.id },
                                currentPage = nextPage,
                                hasNextPage = page.hasNextPage,
                                isLoadingMore = false
                            )
                        } else {
                            cur.copy(
                                newReleases = (cur.newReleases + page.items).distinctBy { it.id },
                                currentPage = nextPage,
                                hasNextPage = page.hasNextPage,
                                isLoadingMore = false
                            )
                        }
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isLoadingMore = false) }
                }
        }
    }
}

data class NovelDetailsUiState(
    val details: MangaDetails? = null,
    val progress: MangaProgressInfo? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val sortDescending: Boolean = false
)

@HiltViewModel
class NovelDetailsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mangaRepository: MangaRepository
) : ViewModel() {

    val extensionId: String = URLDecoder.decode(savedStateHandle.get<String>("extensionId").orEmpty(), "UTF-8")
    val sourceId: String = URLDecoder.decode(savedStateHandle.get<String>("sourceId").orEmpty(), "UTF-8")
    val novelUrl: String = URLDecoder.decode(savedStateHandle.get<String>("novelUrl").orEmpty(), "UTF-8")

    private val _uiState = MutableStateFlow(NovelDetailsUiState())
    val uiState: StateFlow<NovelDetailsUiState> = _uiState.asStateFlow()

    init {
        load()
        viewModelScope.launch {
            mangaRepository.libraryEntries.collect { entries ->
                val match = entries.firstOrNull {
                    it.extensionId == extensionId && it.url == novelUrl
                }
                _uiState.update { cur ->
                    cur.copy(
                        progress = match,
                        details = cur.details?.copy(isFavorite = match?.isFavorite ?: cur.details.isFavorite)
                    )
                }
            }
        }
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            mangaRepository.loadNovelDetails(extensionId, sourceId, novelUrl)
                .onSuccess { details ->
                    _uiState.update { it.copy(details = details, isLoading = false, error = null) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, error = err.message ?: "Failed to load novel")
                    }
                }
        }
    }

    fun toggleFavorite() {
        val summary = _uiState.value.details?.summary ?: return
        viewModelScope.launch {
            mangaRepository.toggleFavorite(summary)
        }
    }

    fun toggleChapterSort() {
        _uiState.update { it.copy(sortDescending = !it.sortDescending) }
    }
}

data class NovelReaderUiState(
    val novelSummary: MangaSummary? = null,
    val novelTitle: String = "",
    val chapters: List<MangaChapter> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapter: MangaChapter? = null,
    val chapterContent: NovelChapterContent? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val readerSettings: NovelReaderSettings = NovelReaderSettings()
)

@HiltViewModel
class NovelReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mangaRepository: MangaRepository
) : ViewModel() {

    private val extensionId: String = URLDecoder.decode(savedStateHandle.get<String>("extensionId").orEmpty(), "UTF-8")
    private val sourceId: String = URLDecoder.decode(savedStateHandle.get<String>("sourceId").orEmpty(), "UTF-8")
    private val novelUrl: String = URLDecoder.decode(savedStateHandle.get<String>("novelUrl").orEmpty(), "UTF-8")
    private val initialChapterUrl: String = URLDecoder.decode(savedStateHandle.get<String>("chapterUrl").orEmpty(), "UTF-8")

    private val _uiState = MutableStateFlow(NovelReaderUiState())
    val uiState: StateFlow<NovelReaderUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            mangaRepository.novelReaderSettings.collect { settings ->
                _uiState.update { it.copy(readerSettings = settings) }
            }
        }
        viewModelScope.launch {
            mangaRepository.loadNovelDetails(extensionId, sourceId, novelUrl)
                .onSuccess { details ->
                    val chapters = details.chapters
                    val targetIdx = chapters.indexOfFirst { it.url == initialChapterUrl }
                        .takeIf { it >= 0 }
                        ?: 0
                    _uiState.update {
                        it.copy(
                            novelSummary = details.summary,
                            novelTitle = details.summary.title,
                            chapters = chapters
                        )
                    }
                    if (chapters.isNotEmpty()) {
                        selectChapter(targetIdx)
                    } else if (initialChapterUrl.isNotBlank()) {
                        loadDirectChapter(
                            MangaChapter(
                                id = initialChapterUrl,
                                name = "Chapter 1",
                                url = initialChapterUrl,
                                chapterNumber = 1f
                            )
                        )
                    } else {
                        _uiState.update { it.copy(isLoading = false, error = "No chapters found for this novel") }
                    }
                }
                .onFailure { err ->
                    if (initialChapterUrl.isNotBlank()) {
                        loadDirectChapter(
                            MangaChapter(
                                id = initialChapterUrl,
                                name = "Chapter",
                                url = initialChapterUrl,
                                chapterNumber = 1f
                            )
                        )
                    } else {
                        _uiState.update {
                            it.copy(isLoading = false, error = err.message ?: "Failed to load novel chapter")
                        }
                    }
                }
        }
    }

    fun selectChapter(index: Int) {
        val chapter = _uiState.value.chapters.getOrNull(index) ?: return
        _uiState.update {
            it.copy(
                currentChapterIndex = index,
                currentChapter = chapter,
                isLoading = true,
                error = null,
                chapterContent = null
            )
        }
        loadDirectChapter(chapter)
    }

    private fun loadDirectChapter(chapter: MangaChapter) {
        viewModelScope.launch {
            mangaRepository.loadNovelChapterContent(extensionId, sourceId, chapter)
                .onSuccess { content ->
                    _uiState.update {
                        it.copy(
                            currentChapter = chapter,
                            chapterContent = content,
                            isLoading = false,
                            error = null
                        )
                    }
                    val summary = _uiState.value.novelSummary
                    if (summary != null) {
                        mangaRepository.saveChapterProgress(
                            manga = summary,
                            chapter = chapter,
                            pageIndex = 0,
                            totalPages = content.paragraphs.size.coerceAtLeast(1)
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            error = err.message ?: "Failed to load chapter text"
                        )
                    }
                }
        }
    }

    fun saveReadProgress(progressFraction: Float) {
        val st = _uiState.value
        val summary = st.novelSummary ?: return
        val chapter = st.currentChapter ?: return
        val total = st.chapterContent?.paragraphs?.size?.coerceAtLeast(1) ?: 100
        val currentParagraph = (progressFraction.coerceIn(0f, 1f) * total).toInt()
        viewModelScope.launch {
            mangaRepository.saveChapterProgress(summary, chapter, currentParagraph, total)
        }
    }

    fun reload() {
        val chapter = _uiState.value.currentChapter ?: return
        _uiState.update { it.copy(isLoading = true, error = null) }
        loadDirectChapter(chapter)
    }

    fun nextChapter() {
        val next = _uiState.value.currentChapterIndex + 1
        if (next < _uiState.value.chapters.size) selectChapter(next)
    }

    fun previousChapter() {
        val prev = _uiState.value.currentChapterIndex - 1
        if (prev >= 0) selectChapter(prev)
    }

    fun updateSettings(transform: (NovelReaderSettings) -> NovelReaderSettings) {
        viewModelScope.launch {
            mangaRepository.updateNovelReaderSettings(transform)
        }
    }
}
