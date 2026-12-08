// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.iptv

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kestrel.domain.model.IptvChannel
import com.kestrel.domain.model.IptvGroupMeta
import com.kestrel.domain.model.IptvPlaylistSource
import com.kestrel.domain.model.IptvProgramEntry
import com.kestrel.domain.model.IptvUserPreferences
import com.kestrel.domain.repository.IptvRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

const val RECENT_GROUP_KEY = "__RECENT__"

enum class IptvQuickAction {
    NONE,
    SEARCH,
    GUIDE,
    CALENDAR,
    ON_DEMAND,
    SPORTS
}

@Immutable
data class IptvGroupUi(
    val originalName: String,
    val displayName: String,
    val channelCount: Int,
    val previewLogos: List<String?>,
    val isFavorite: Boolean,
    val isHidden: Boolean,
    val sortOrder: Int
)

@Immutable
data class IptvGuideRow(
    val channel: IptvChannel,
    val nowProgram: IptvProgramEntry,
    val nextProgram: IptvProgramEntry
)

@Immutable
data class IptvUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val totalChannelsCount: Int = 0,
    val visibleChannels: List<IptvChannel> = emptyList(),
    val allChannelsForManage: List<IptvChannel> = emptyList(),
    val groups: List<IptvGroupUi> = emptyList(),
    val allGroupsForManage: List<IptvGroupUi> = emptyList(),
    val channelsByGroup: Map<String, List<IptvChannel>> = emptyMap(),
    val recentlyWatched: List<IptvChannel> = emptyList(),
    val favoriteChannelIds: Set<String> = emptySet(),
    val hiddenChannelIds: Set<String> = emptySet(),
    val playlists: List<IptvPlaylistSource> = emptyList(),
    val expandedGroupKeys: Set<String> = emptySet(),
    val activeAction: IptvQuickAction = IptvQuickAction.NONE,
    val searchQuery: String = "",
    val selectedGroupOriginalName: String? = null,
    val selectedGroupDisplayName: String = "",
    val groupSearchQuery: String = "",
    val selectedGroupChannels: List<IptvChannel> = emptyList(),
    val filteredChannels: List<IptvChannel> = emptyList(),
    val guideRows: List<IptvGuideRow> = emptyList()
)

private data class IptvLocalUiControl(
    val expandedGroupKeys: Set<String> = emptySet(),
    val activeAction: IptvQuickAction = IptvQuickAction.NONE,
    val searchQuery: String = "",
    val selectedGroupOriginalName: String? = null,
    val groupSearchQuery: String = ""
)

@HiltViewModel
class IptvViewModel @Inject constructor(
    private val repository: IptvRepository,
    val okHttpClient: OkHttpClient
) : ViewModel() {

    private val localControl = MutableStateFlow(IptvLocalUiControl())

    val uiState: StateFlow<IptvUiState> = combine(
        repository.channels,
        repository.preferences,
        repository.isLoading,
        repository.errorMessage,
        localControl
    ) { channels, prefs, loading, error, control ->
        buildUiState(
            allChannels = channels,
            prefs = prefs,
            loading = loading,
            error = error,
            control = control
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = IptvUiState(isLoading = true)
        )

    init {
        viewModelScope.launch {
            repository.ensureLoaded()
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            repository.refreshAll(force = true)
        }
    }

    fun addPlaylist(name: String, url: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val res = repository.addPlaylist(name, url)
            onResult(res)
        }
    }

    fun removePlaylist(playlistId: String) {
        viewModelScope.launch {
            repository.removePlaylist(playlistId)
        }
    }

    fun togglePlaylistEnabled(playlistId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.togglePlaylistEnabled(playlistId, enabled)
        }
    }

    fun recordRecentlyWatched(channelId: String) {
        viewModelScope.launch {
            repository.recordRecentlyWatched(channelId)
        }
    }

    fun toggleGroupExpanded(groupKey: String) {
        localControl.update { current ->
            val next = if (groupKey in current.expandedGroupKeys) {
                current.expandedGroupKeys - groupKey
            } else {
                current.expandedGroupKeys + groupKey
            }
            current.copy(expandedGroupKeys = next)
        }
    }

    fun setQuickAction(action: IptvQuickAction) {
        localControl.update { current ->
            val resolved = if (current.activeAction == action) IptvQuickAction.NONE else action
            current.copy(
                activeAction = resolved,
                searchQuery = if (resolved == IptvQuickAction.SEARCH) current.searchQuery else ""
            )
        }
    }

    fun clearQuickAction() {
        localControl.update { it.copy(activeAction = IptvQuickAction.NONE, searchQuery = "") }
    }

    fun setSearchQuery(query: String) {
        localControl.update { it.copy(searchQuery = query) }
    }

    fun openGroup(groupOriginalName: String) {
        localControl.update {
            it.copy(
                selectedGroupOriginalName = groupOriginalName,
                groupSearchQuery = ""
            )
        }
    }

    fun closeGroup() {
        localControl.update {
            it.copy(
                selectedGroupOriginalName = null,
                groupSearchQuery = ""
            )
        }
    }

    fun setGroupSearchQuery(query: String) {
        localControl.update { it.copy(groupSearchQuery = query) }
    }

    fun toggleGroupFavorite(groupOriginalName: String) {
        viewModelScope.launch {
            repository.toggleGroupFavorite(groupOriginalName)
        }
    }

    fun toggleGroupHidden(groupOriginalName: String) {
        viewModelScope.launch {
            repository.toggleGroupHidden(groupOriginalName)
        }
    }

    fun renameGroup(groupOriginalName: String, newName: String) {
        viewModelScope.launch {
            repository.renameGroup(groupOriginalName, newName)
        }
    }

    fun moveGroup(fromIndex: Int, toIndex: Int) {
        val current = uiState.value.allGroupsForManage
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val mutable = current.map { it.originalName }.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        viewModelScope.launch {
            repository.setGroupOrder(mutable)
        }
    }

    fun toggleChannelHidden(channelId: String) {
        viewModelScope.launch {
            repository.toggleChannelHidden(channelId)
        }
    }

    fun toggleChannelFavorite(channelId: String) {
        viewModelScope.launch {
            repository.toggleChannelFavorite(channelId)
        }
    }

    fun findChannelById(channelId: String?): IptvChannel? {
        if (channelId.isNullOrBlank()) return uiState.value.visibleChannels.firstOrNull()
        return uiState.value.visibleChannels.firstOrNull { it.id == channelId }
            ?: uiState.value.allChannelsForManage.firstOrNull { it.id == channelId }
    }

    fun nextChannelAfter(channelId: String): IptvChannel? {
        val list = uiState.value.visibleChannels
        if (list.isEmpty()) return null
        val idx = list.indexOfFirst { it.id == channelId }
        return if (idx < 0) list.first() else list[(idx + 1) % list.size]
    }

    private fun buildUiState(
        allChannels: List<IptvChannel>,
        prefs: IptvUserPreferences,
        loading: Boolean,
        error: String?,
        control: IptvLocalUiControl
    ): IptvUiState {
        val hiddenGroupNames = prefs.groupMetas.values
            .filter { it.isHidden }
            .mapTo(HashSet()) { it.originalName }
        val hiddenIds = prefs.hiddenChannelIds

        val groupedAll = allChannels.groupBy { it.groupTitle }
        val allGroupUis = groupedAll.entries.map { (origName, items) ->
            val meta: IptvGroupMeta? = prefs.groupMetas[origName]
            val visibleItemsInGroup = items.filterNot { it.id in hiddenIds }
            IptvGroupUi(
                originalName = origName,
                displayName = meta?.displayName?.ifBlank { origName } ?: origName,
                channelCount = visibleItemsInGroup.size,
                previewLogos = visibleItemsInGroup.asSequence()
                    .mapNotNull { it.logoUrl?.takeIf(String::isNotBlank) }
                    .take(4)
                    .toList(),
                isFavorite = meta?.isFavorite == true,
                isHidden = meta?.isHidden == true,
                sortOrder = meta?.sortOrder ?: Int.MAX_VALUE
            )
        }.sortedWith(
            compareByDescending<IptvGroupUi> { it.isFavorite }
                .thenBy { it.sortOrder }
                .thenBy { it.displayName.lowercase() }
        )

        val visibleGroups = allGroupUis.filterNot { it.originalName in hiddenGroupNames || it.channelCount == 0 }

        val channelLookup = HashMap<String, IptvChannel>(allChannels.size)
        for (ch in allChannels) {
            channelLookup[ch.id] = ch
        }

        val visibleChannels = allChannels.filter {
            it.id !in hiddenIds && it.groupTitle !in hiddenGroupNames
        }

        val visibleByGroup = LinkedHashMap<String, List<IptvChannel>>(visibleGroups.size)
        for (grp in visibleGroups) {
            visibleByGroup[grp.originalName] = groupedAll[grp.originalName]
                .orEmpty()
                .filterNot { it.id in hiddenIds }
        }

        val recents = prefs.recentlyWatchedIds.mapNotNull { id ->
            channelLookup[id]?.takeIf { it.id !in hiddenIds }
        }

        val q = control.searchQuery.trim()
        val filtered = when (control.activeAction) {
            IptvQuickAction.SEARCH -> {
                if (q.isEmpty()) visibleChannels.take(150)
                else visibleChannels.filter {
                    it.name.contains(q, ignoreCase = true) ||
                        it.groupTitle.contains(q, ignoreCase = true) ||
                        it.number.toString() == q
                }.take(250)
            }
            IptvQuickAction.SPORTS -> visibleChannels.filter { it.isSports }
            IptvQuickAction.ON_DEMAND -> visibleChannels.filter { it.isVod }
            else -> emptyList()
        }

        val guideSource = when (control.activeAction) {
            IptvQuickAction.GUIDE, IptvQuickAction.CALENDAR -> {
                val base = if (control.activeAction == IptvQuickAction.CALENDAR) {
                    val sportsFirst = visibleChannels.filter { it.isSports }
                    (sportsFirst + visibleChannels).distinctBy { it.id }
                } else {
                    visibleChannels
                }
                val matching = if (q.isBlank()) base else base.filter {
                    it.name.contains(q, ignoreCase = true) || it.groupTitle.contains(q, ignoreCase = true)
                }
                buildGuideRows(matching.take(80))
            }
            else -> emptyList()
        }

        val selectedGroupKey = control.selectedGroupOriginalName
        val selectedGroupDisplayName = when (selectedGroupKey) {
            null -> ""
            RECENT_GROUP_KEY -> "Recently watched"
            else -> visibleGroups.firstOrNull { it.originalName == selectedGroupKey }?.displayName ?: selectedGroupKey
        }
        val baseSelectedGroupChannels = when (selectedGroupKey) {
            null -> emptyList()
            RECENT_GROUP_KEY -> recents
            else -> visibleByGroup[selectedGroupKey].orEmpty()
        }
        val groupQuery = control.groupSearchQuery.trim()
        val selectedGroupChannels = if (groupQuery.isEmpty()) {
            baseSelectedGroupChannels
        } else {
            baseSelectedGroupChannels.filter {
                it.name.contains(groupQuery, ignoreCase = true) ||
                    it.number.toString() == groupQuery
            }
        }

        return IptvUiState(
            isLoading = loading,
            errorMessage = error,
            totalChannelsCount = visibleChannels.size,
            visibleChannels = visibleChannels,
            allChannelsForManage = allChannels,
            groups = visibleGroups,
            allGroupsForManage = allGroupUis,
            channelsByGroup = visibleByGroup,
            recentlyWatched = recents,
            favoriteChannelIds = prefs.favoriteChannelIds,
            hiddenChannelIds = hiddenIds,
            playlists = prefs.playlists,
            expandedGroupKeys = control.expandedGroupKeys,
            activeAction = control.activeAction,
            searchQuery = control.searchQuery,
            selectedGroupOriginalName = selectedGroupKey,
            selectedGroupDisplayName = selectedGroupDisplayName,
            groupSearchQuery = control.groupSearchQuery,
            selectedGroupChannels = selectedGroupChannels,
            filteredChannels = filtered,
            guideRows = guideSource
        )
    }

    private fun buildGuideRows(channels: List<IptvChannel>): List<IptvGuideRow> {
        val nowMs = System.currentTimeMillis()
        val slotMs = 60L * 60L * 1000L
        val slotStart = (nowMs / slotMs) * slotMs
        return channels.map { ch ->
            val groupLabel = ch.groupTitle
            val nowTitle = when {
                ch.isSports -> "${ch.name} • Live Match Coverage"
                ch.groupTitle.contains("News", ignoreCase = true) -> "${ch.name} • Live World Desk"
                ch.groupTitle.contains("Movie", ignoreCase = true) -> "${ch.name} • Feature Presentation"
                ch.groupTitle.contains("Music", ignoreCase = true) -> "${ch.name} • Non-Stop Hits"
                else -> "${ch.name} • Live Broadcast"
            }
            val nextTitle = when {
                ch.isSports -> "Post-Match Highlights & Analysis"
                ch.groupTitle.contains("News", ignoreCase = true) -> "Evening Headlines Bulletin"
                ch.groupTitle.contains("Movie", ignoreCase = true) -> "Late Cinema Showcase"
                else -> "$groupLabel • Up Next"
            }
            IptvGuideRow(
                channel = ch,
                nowProgram = IptvProgramEntry(
                    channelId = ch.id,
                    channelName = ch.name,
                    title = nowTitle,
                    description = "$groupLabel Live Feed",
                    startTimeMs = slotStart,
                    endTimeMs = slotStart + slotMs,
                    isLiveNow = true
                ),
                nextProgram = IptvProgramEntry(
                    channelId = ch.id,
                    channelName = ch.name,
                    title = nextTitle,
                    description = "Scheduled next hour",
                    startTimeMs = slotStart + slotMs,
                    endTimeMs = slotStart + slotMs * 2L,
                    isLiveNow = false
                )
            )
        }
    }
}
