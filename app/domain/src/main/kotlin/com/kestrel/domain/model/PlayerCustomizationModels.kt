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
enum class DefaultPlaybackQuality(
    val displayName: String,
    val targetHeight: Int
) {
    AUTO("Auto (adaptive)", 0),
    UHD_4K("2160p (4K)", 2160),
    QHD_1440("1440p", 1440),
    FHD_1080("1080p", 1080),
    HD_720("720p", 720),
    SD_480("480p", 480),
    LOW_360("360p", 360)
}

@Serializable
enum class PreferredAudioLanguage(
    val displayName: String,
    val isoCodes: List<String>,
    val keywords: List<String>
) {
    STREAM_DEFAULT("Stream default", emptyList(), emptyList()),
    ENGLISH("English", listOf("en", "eng"), listOf("english", "eng", "en-us", "en-gb", "dub")),
    BENGALI("Bengali (Bangla)", listOf("bn", "ben"), listOf("bengali", "bangla", "ben", "bn")),
    HINDI("Hindi", listOf("hi", "hin"), listOf("hindi", "hin", "dual audio", "bollywood")),
    JAPANESE("Japanese", listOf("ja", "jpn"), listOf("japanese", "jpn", "jap", "sub", "orig")),
    KOREAN("Korean", listOf("ko", "kor"), listOf("korean", "kor")),
    SPANISH("Spanish", listOf("es", "spa"), listOf("spanish", "espanol", "latino", "castellano", "spa")),
    FRENCH("French", listOf("fr", "fra", "fre"), listOf("french", "francais", "vf", "vostfr")),
    GERMAN("German", listOf("de", "deu", "ger"), listOf("german", "deutsch")),
    ARABIC("Arabic", listOf("ar", "ara"), listOf("arabic", "ara")),
    TAMIL("Tamil", listOf("ta", "tam"), listOf("tamil", "tam")),
    TELUGU("Telugu", listOf("te", "tel"), listOf("telugu", "tel")),
    RUSSIAN("Russian", listOf("ru", "rus"), listOf("russian", "rus")),
    INDONESIAN("Indonesian", listOf("id", "ind"), listOf("indonesian", "indo")),
    TURKISH("Turkish", listOf("tr", "tur"), listOf("turkish", "turkce")),
    PORTUGUESE("Portuguese", listOf("pt", "por"), listOf("portuguese", "portugues", "pt-br", "dublado"))
}

/**
 * Pure domain helper that picks the best matching [StreamSource] for a user's preferred
 * [DefaultPlaybackQuality], primary [PreferredAudioLanguage], and fallback [PreferredAudioLanguage].
 */
object StreamAutoSelector {

    private val heightRegex = Regex("(2160|1440|1080|720|480|360)p?", RegexOption.IGNORE_CASE)

    fun extractHeight(source: StreamSource): Int {
        val text = "${source.qualityLabel} ${source.extractorName} ${source.url}"
        if (text.contains("4k", ignoreCase = true) || text.contains("uhd", ignoreCase = true)) {
            return 2160
        }
        val match = heightRegex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (match != null) return match
        return when {
            source.qualityScore >= 2000 -> 2160
            source.qualityScore >= 1400 -> 1440
            source.qualityScore >= 1000 -> 1080
            source.qualityScore >= 700 -> 720
            source.qualityScore >= 450 -> 480
            source.qualityScore >= 300 -> 360
            else -> 0
        }
    }

    fun matchesAudioLanguage(text: String, lang: PreferredAudioLanguage): Boolean {
        if (lang == PreferredAudioLanguage.STREAM_DEFAULT) return false
        val lower = text.lowercase()
        return lang.keywords.any { kw -> lower.contains(kw) } ||
            lang.isoCodes.any { code ->
                Regex("(^|[^a-z])${Regex.escape(code)}([^a-z]|$)").containsMatchIn(lower)
            }
    }

    fun pickBestSource(
        sources: List<StreamSource>,
        quality: DefaultPlaybackQuality,
        primaryAudio: PreferredAudioLanguage,
        fallbackAudio: PreferredAudioLanguage
    ): StreamSource? {
        if (sources.isEmpty()) return null
        if (quality == DefaultPlaybackQuality.AUTO &&
            primaryAudio == PreferredAudioLanguage.STREAM_DEFAULT &&
            fallbackAudio == PreferredAudioLanguage.STREAM_DEFAULT
        ) {
            return sources.first()
        }
        return sources.maxByOrNull { src ->
            var score = 0
            val descriptor = "${src.extractorName} ${src.qualityLabel} ${src.providerName} ${src.url}"

            // 1. Audio language preference (primary > fallback)
            if (primaryAudio != PreferredAudioLanguage.STREAM_DEFAULT &&
                matchesAudioLanguage(descriptor, primaryAudio)
            ) {
                score += 5_000
            } else if (fallbackAudio != PreferredAudioLanguage.STREAM_DEFAULT &&
                matchesAudioLanguage(descriptor, fallbackAudio)
            ) {
                score += 2_500
            }

            // 2. Quality resolution match (exact > closest lower/higher)
            if (quality != DefaultPlaybackQuality.AUTO) {
                val h = extractHeight(src)
                if (h == quality.targetHeight) {
                    score += 4_000
                } else if (h > 0) {
                    val diff = kotlin.math.abs(h - quality.targetHeight)
                    val closeness = (3_000 - diff).coerceAtLeast(0)
                    val underBonus = if (h < quality.targetHeight) 180 else 0
                    score += closeness + underBonus
                } else {
                    if (src.format == StreamFormat.HLS || src.qualityLabel.contains("auto", ignoreCase = true)) {
                        score += 2_600
                    }
                }
            } else {
                score += src.qualityScore.coerceIn(0, 2200)
            }
            score
        }
    }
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
    val showContentAdvisory: Boolean = false,
    val customIcons: Map<PlayerIconSlot, CustomPlayerIcon> = emptyMap(),
    val customIconPositions: Map<PlayerIconSlot, VectorPoint> = emptyMap(),
    val volumeBoosterEnabled: Boolean = false,
    val subtitlesOnByDefault: Boolean = false,
    val defaultPlaybackQuality: DefaultPlaybackQuality = DefaultPlaybackQuality.AUTO,
    val defaultAudioLanguage: PreferredAudioLanguage = PreferredAudioLanguage.STREAM_DEFAULT,
    val fallbackAudioLanguage: PreferredAudioLanguage = PreferredAudioLanguage.STREAM_DEFAULT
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

@Serializable
data class PublicWatchPartyRoom(
    val roomCode: String,
    val roomName: String,
    val hostName: String = "Host",
    val mediaTitle: String = "",
    val memberCount: Int = 1,
    val maxSeats: Int = 8,
    val updatedAtEpochMs: Long = 0L
)

data class WatchPartyUiState(
    val roomCode: String? = null,
    val roomName: String = "",
    val isPublic: Boolean = false,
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
    val unreadChatCount: Int = 0,
    val publicRooms: List<PublicWatchPartyRoom> = emptyList(),
    val isLoadingPublicRooms: Boolean = false
) {
    val isInParty: Boolean get() = !roomCode.isNullOrBlank()
    val canControlPlayback: Boolean get() = !isInParty || isHost || !onlyHostCanControl
}
