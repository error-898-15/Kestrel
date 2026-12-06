// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

/**
 * Every customizable button/control slot inside Kestrel's video player.
 */
@Serializable
enum class PlayerIconSlot(
    val displayName: String,
    val category: String
) {
    PLAY("Play Button", "Player Controls"),
    PAUSE("Pause Button", "Player Controls"),
    NEXT("Next Button", "Player Controls"),
    PREVIOUS("Previous Button", "Player Controls"),
    REWIND_10("Rewind 10s", "Player Controls"),
    FORWARD_10("Forward 10s", "Player Controls"),
    VOLUME("Volume", "Audio"),
    MUTE("Mute", "Audio"),
    BRIGHTNESS("Brightness", "Display"),
    SUBTITLES("CC / Subtitles", "Media"),
    SETTINGS("Settings", "System"),
    SERVER("Server / Sources", "Server"),
    CAST("Cast", "Devices"),
    PIP("Mini Player / PiP", "Display"),
    FULLSCREEN("Fullscreen", "Display"),
    LOCK("Lock Controls", "Security"),
    WATCH_PARTY("Watch Party", "Media"),
    MORE("More Options", "Navigation")
}

@Serializable
enum class IconRenderStyle(val displayName: String) {
    OUTLINE("Outline"),
    FILLED("Filled"),
    ROUNDED("Rounded"),
    BOLD("Bold"),
    MINIMAL("Minimal"),
    BROKEN_LINE("Broken Line"),
    DUAL_TONE("Dual Tone"),
    SHARP_GEOMETRIC("Geometric"),
    DOUBLE_CONTOUR("Double Line"),
    CIRCLE_BADGE("Circle Badge"),
    SQUIRCLE_BADGE("Squircle"),
    SYMMETRY("Balanced")
}

@Serializable
enum class IconStrokeCapStyle(val displayName: String) {
    ROUND("Round"),
    BUTT("Flat"),
    SQUARE("Square")
}

@Serializable
enum class PlayerIconPackStyle(val displayName: String) {
    DEFAULT("Default"),
    OUTLINE("Outline"),
    ROUNDED("Rounded"),
    FILLED("Filled"),
    MINIMAL("Minimal")
}

@Serializable
enum class ProgressBarStyle(val displayName: String) {
    SOLID("Solid"),
    DASHED("Dashed"),
    GRADIENT("Gradient")
}

@Serializable
enum class SideBarSliderStyle(val displayName: String) {
    TEARDROP("Tapered Cone"),
    PILL("Slim Pill"),
    CLASSIC("Classic Line")
}

@Serializable
enum class ControlsPosition(val displayName: String) {
    BOTTOM("Bottom"),
    CENTER("Center"),
    TOP("Top")
}

@Serializable
enum class PlayerPreviewTheme(val displayName: String) {
    DARK("Dark"),
    DARKER("Darker"),
    AMOLED("AMOLED")
}

/**
 * Normalized (0f..1f) 2D coordinate used both for vector canvas points and
 * free-placed icon positions on the video player screen.
 */
@Serializable
data class VectorPoint(
    val x: Float,
    val y: Float
)

/**
 * Single polyline/bezier path stroke inside a custom vector icon.
 */
@Serializable
data class CustomVectorStroke(
    val points: List<VectorPoint>,
    val closed: Boolean = false,
    val filled: Boolean = false,
    val strokeWidthScale: Float = 1.0f,
    val dashed: Boolean = false,
    val alpha: Float = 1.0f
)

/**
 * Complete scalable vector icon definition saved per player slot or exported in an icon pack.
 */
@Serializable
data class CustomPlayerIcon(
    val id: String,
    val name: String,
    val category: String = "Player Controls",
    val strokes: List<CustomVectorStroke>,
    val style: IconRenderStyle = IconRenderStyle.OUTLINE,
    val strokeWidthDp: Float = 2.4f,
    val capStyle: IconStrokeCapStyle = IconStrokeCapStyle.ROUND,
    val colorHex: String? = null,
    val sizeDp: Int = 28
)

/**
 * Serializable export/import bundle for sharing custom Kestrel player icon packs.
 */
@Serializable
data class CustomIconPackExport(
    val packName: String = "Kestrel Custom Pack",
    val version: Int = 1,
    val icons: Map<PlayerIconSlot, CustomPlayerIcon> = emptyMap(),
    val positions: Map<PlayerIconSlot, VectorPoint> = emptyMap()
)

/**
 * Content advisory line rendered in the top-left of the player when enabled.
 */
@Serializable
data class ContentAdvisoryItem(
    val category: String,
    val severity: String
)

/**
 * Complete persisted Player UI Customization configuration.
 * All color hex fields default to empty so Kestrel's active theme colors apply automatically.
 * [customIconPositions] maps any [PlayerIconSlot] to a normalized (0.06..0.94) screen coordinate
 * set interactively by dragging or tapping on the Live Player Preview.
 */
@Serializable
data class PlayerCustomizationSettings(
    val iconScale: Float = 1.0f,
    val iconPackStyle: PlayerIconPackStyle = PlayerIconPackStyle.DEFAULT,
    val iconColorHex: String = "",
    val accentColorHex: String = "",
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.SOLID,
    val progressBarThicknessDp: Float = 5.0f,
    val controlsPosition: ControlsPosition = ControlsPosition.BOTTOM,
    val previewTheme: PlayerPreviewTheme = PlayerPreviewTheme.DARK,
    val sideBarSliderStyle: SideBarSliderStyle = SideBarSliderStyle.TEARDROP,
    val sideBarColorHex: String = "",
    val swapSideBars: Boolean = false,
    val showBrightnessControl: Boolean = true,
    val showVolumeControl: Boolean = true,
    val showSkipButtons: Boolean = true,
    val showNextPrevious: Boolean = true,
    val showTimeOnSeek: Boolean = true,
    val showContentAdvisory: Boolean = true,
    val customIcons: Map<PlayerIconSlot, CustomPlayerIcon> = emptyMap(),
    val customIconPositions: Map<PlayerIconSlot, VectorPoint> = emptyMap()
)

// ---------------------------------------------------------------------------------------------
// Watch Party Domain Models
// ---------------------------------------------------------------------------------------------

@Serializable
data class WatchPartyParticipant(
    val userId: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val avatarColorHex: Long = 0xFFE53935L,
    val isHost: Boolean = false,
    val statusText: String = "Watching",
    val lastSeenEpochMs: Long = 0L
)

@Serializable
data class WatchPartyChatMessage(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderAvatarUrl: String? = null,
    val senderColorHex: Long = 0xFFE53935L,
    val text: String,
    val timestampMs: Long
)

@Serializable
enum class WatchPartyConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ERROR
}

@Serializable
data class WatchPartySharedStream(
    val title: String,
    val streamUrl: String,
    val qualityLabel: String = "",
    val extractorName: String = "",
    val posterUrl: String? = null
)

data class WatchPartyPlaybackCommand(
    val nonce: Long,
    val senderId: String,
    val isPlaying: Boolean,
    val positionMs: Long,
    val playbackSpeed: Float = 1.0f,
    val sentAtEpochMs: Long = System.currentTimeMillis()
)

data class WatchPartyUiState(
    val roomCode: String? = null,
    val localUserId: String = "",
    val isHost: Boolean = false,
    val maxSeats: Int = 8,
    val onlyHostCanControl: Boolean = false,
    val shareMyStream: Boolean = false,
    val connectionStatus: WatchPartyConnectionStatus = WatchPartyConnectionStatus.DISCONNECTED,
    val statusMessage: String? = null,
    val participants: List<WatchPartyParticipant> = emptyList(),
    val messages: List<WatchPartyChatMessage> = emptyList(),
    val sharedStream: WatchPartySharedStream? = null,
    val latestPlaybackCommand: WatchPartyPlaybackCommand? = null,
    val unreadChatCount: Int = 0
) {
    val isInParty: Boolean get() = !roomCode.isNullOrBlank()
    val canControlPlayback: Boolean get() = !isInParty || isHost || !onlyHostCanControl
}
