// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MangaExtensionInstallState {
    NOT_INSTALLED,
    INSTALLING,
    INSTALLED,
    ERROR
}

enum class MangaPluginKind(val badge: String, val appGroupName: String) {
    ANIYOMI("Aniyomi", "Aniyomi"),
    KOTATSU("Kotatsu", "Kotatsu"),
    LNREADER("LNReader", "LNReader"),
    ANYMEX_MANGA("AnymeX Manga", "AnymeX"),
    ANYMEX_NOVEL("AnymeX Novel", "AnymeX"),
    LEGADO("Legado Novel", "Legado"),
    LEGADO_MANGA("Legado Manga", "Legado"),
    IREADER("IReader Novel", "IReader"),
    TSUNDOKU("Tsundoku Novel", "Tsundoku"),
    SUWATTE("Suwatte", "Suwatte"),
    SUWATTE_NOVEL("Suwatte Novel", "Suwatte"),
    PAPERBACK("Paperback", "Paperback"),
    PAPERBACK_NOVEL("Paperback Novel", "Paperback"),
    AIDOKU("Aidoku", "Aidoku"),
    SEANIME_MANGA("Seanime Manga", "Seanime"),
    ECHO_MANGA("Echo Manga", "Echo"),
    ECHO_NOVEL("Echo Novel", "Echo")
}

@Serializable
data class MangaSourceDescriptor(
    val id: String,
    val name: String,
    val lang: String,
    val baseUrl: String = "",
    val isVideo: Boolean = false
)

@Serializable
data class MangaRepoConfig(
    val id: String,
    val url: String,
    val resolvedUrl: String,
    val name: String,
    val description: String = "",
    val badgeLabel: String = "",
    val addedAtEpochMs: Long = 0L,
    val lastCheckedEpochMs: Long? = null,
    val isHealthy: Boolean = true,
    val lastError: String? = null
)

@Serializable
data class MangaExtensionMetadata(
    val id: String,
    val repoId: String,
    val name: String,
    val packageName: String,
    val apkUrl: String,
    val jarUrl: String? = null,
    val iconUrl: String? = null,
    val versionName: String = "1.0",
    val versionCode: Int = 1,
    val lang: String = "en",
    val isNsfw: Boolean = false,
    val sources: List<MangaSourceDescriptor> = emptyList(),
    val localApkPath: String? = null,
    val isEnabled: Boolean = false,
    val installState: MangaExtensionInstallState = MangaExtensionInstallState.NOT_INSTALLED,
    val lastError: String? = null
) {
    val pluginKind: MangaPluginKind
        get() = when {
            packageName.startsWith("suwatte.novel.") || apkUrl.startsWith("suwatte-novel://", ignoreCase = true) ->
                MangaPluginKind.SUWATTE_NOVEL
            packageName.startsWith("suwatte.") || apkUrl.endsWith(".stt", ignoreCase = true) || apkUrl.startsWith("suwatte://", ignoreCase = true) ->
                MangaPluginKind.SUWATTE
            packageName.startsWith("paperback.novel.") || apkUrl.startsWith("paperback-novel://", ignoreCase = true) ->
                MangaPluginKind.PAPERBACK_NOVEL
            packageName.startsWith("paperback.") || apkUrl.startsWith("paperback://", ignoreCase = true) ->
                MangaPluginKind.PAPERBACK
            packageName.startsWith("aidoku.") || apkUrl.endsWith(".aix", ignoreCase = true) || apkUrl.startsWith("aidoku://", ignoreCase = true) ->
                MangaPluginKind.AIDOKU
            packageName.startsWith("seanime.manga.") || apkUrl.startsWith("seanime-manga://", ignoreCase = true) ->
                MangaPluginKind.SEANIME_MANGA
            packageName.startsWith("echo.novel.") || apkUrl.startsWith("echo-novel://", ignoreCase = true) ->
                MangaPluginKind.ECHO_NOVEL
            packageName.startsWith("echo.manga.") || apkUrl.startsWith("echo-manga://", ignoreCase = true) ->
                MangaPluginKind.ECHO_MANGA
            packageName.startsWith("legado.manga.") || apkUrl.startsWith("legado-manga://", ignoreCase = true) ->
                MangaPluginKind.LEGADO_MANGA
            packageName.startsWith("legado.") || apkUrl.startsWith("legado://", ignoreCase = true) ->
                MangaPluginKind.LEGADO
            packageName.startsWith("anymex.novel.") || apkUrl.startsWith("anymex-novel://", ignoreCase = true) ->
                MangaPluginKind.ANYMEX_NOVEL
            packageName.startsWith("anymex.manga.") || apkUrl.startsWith("anymex-manga://", ignoreCase = true) ->
                MangaPluginKind.ANYMEX_MANGA
            packageName.startsWith("lnreader.") || apkUrl.endsWith(".js", ignoreCase = true) ->
                MangaPluginKind.LNREADER
            packageName.startsWith("ireader.", ignoreCase = true) ||
                apkUrl.contains("/ireader-", ignoreCase = true) ||
                apkUrl.contains("IReader-extensions", ignoreCase = true) ->
                MangaPluginKind.IREADER
            packageName.contains(".novelextension.", ignoreCase = true) ||
                packageName.startsWith("app.tsundoku.novelextension.", ignoreCase = true) ||
                apkUrl.contains("NovelSourcery", ignoreCase = true) ->
                MangaPluginKind.TSUNDOKU
            packageName.startsWith("kotatsu.") || apkUrl.contains("kotatsu-parsers", ignoreCase = true) ->
                MangaPluginKind.KOTATSU
            else -> MangaPluginKind.ANIYOMI
        }

    val isNovelExtension: Boolean
        get() = pluginKind == MangaPluginKind.LNREADER ||
            pluginKind == MangaPluginKind.LEGADO ||
            pluginKind == MangaPluginKind.ANYMEX_NOVEL ||
            pluginKind == MangaPluginKind.IREADER ||
            pluginKind == MangaPluginKind.TSUNDOKU ||
            pluginKind == MangaPluginKind.SUWATTE_NOVEL ||
            pluginKind == MangaPluginKind.PAPERBACK_NOVEL ||
            pluginKind == MangaPluginKind.ECHO_NOVEL
}

@Serializable
data class MangaExtensionTestResult(
    val extensionId: String,
    val isReachable: Boolean,
    val statusCode: Int,
    val latencyMs: Long,
    val checkedUrl: String,
    val error: String? = null,
    val summary: String? = null,
    val catalogCount: Int = 0,
    val chapterCount: Int = 0,
    val pageCount: Int = 0
)

@Serializable
data class MangaSummary(
    val id: String,
    val extensionId: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val url: String,
    val coverUrl: String? = null,
    val coverHeaders: Map<String, String> = emptyMap(),
    val author: String? = null,
    val status: String? = null,
    val description: String? = null,
    val rating: Double? = null
)

@Serializable
enum class MangaBrowseMode {
    POPULAR,
    LATEST
}

@Serializable
data class MangaCatalogPage(
    val items: List<MangaSummary> = emptyList(),
    val hasNextPage: Boolean = false
)

@Serializable
data class MangaSectionRow(
    val id: String,
    val title: String,
    val sourceId: String?,
    val sourceName: String,
    val browseMode: MangaBrowseMode,
    val items: List<MangaSummary>,
    val hasNextPage: Boolean = false
)

@Serializable
data class MangaChapter(
    val id: String,
    val name: String,
    val url: String,
    val chapterNumber: Float = 0f,
    val scanlator: String? = null,
    val dateUploadEpochMs: Long = 0L,
    val isRead: Boolean = false,
    val lastPageRead: Int = 0
)

@Serializable
data class MangaDetails(
    val summary: MangaSummary,
    val artist: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val chapters: List<MangaChapter> = emptyList(),
    val isFavorite: Boolean = false
)

@Serializable
data class MangaProgressInfo(
    val mangaId: String,
    val extensionId: String,
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val url: String,
    val coverUrl: String? = null,
    val isFavorite: Boolean = false,
    val lastChapterId: String? = null,
    val lastChapterName: String? = null,
    val lastPageRead: Int = 0,
    val totalPages: Int = 0,
    val readChapterIds: Set<String> = emptySet(),
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class MangaPage(
    val index: Int,
    val imageUrl: String,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
data class NovelChapterContent(
    val chapterId: String,
    val chapterTitle: String,
    val chapterNumberLabel: String = "",
    val paragraphs: List<String> = emptyList()
)

@Serializable
enum class NovelReaderTheme(
    val label: String,
    val bgHex: Long,
    val textHex: Long,
    val accentHex: Long,
    val panelHex: Long
) {
    MIDNIGHT_PURPLE("Midnight", 0xFF0A0912, 0xFFE5E4EE, 0xFFA855F7, 0xFF171526),
    WARM_SEPIA("Sepia", 0xFFF3E6CE, 0xFF2D2218, 0xFF8B5E34, 0xFFE6D4B5),
    CHARCOAL("Charcoal", 0xFF1C1D22, 0xFFE6E8EF, 0xFFA855F7, 0xFF262830),
    FOREST_DARK("Forest", 0xFF131D17, 0xFFD9E6DC, 0xFF4ADE80, 0xFF1D2B22),
    ESPRESSO("Espresso", 0xFF1D1510, 0xFFEBDCD0, 0xFFD97706, 0xFF2A1F18)
}

@Serializable
enum class NovelFontFamily(val label: String) {
    SERIF("Editorial Serif"),
    SANS("Clean Sans"),
    MONO("Monospace")
}

@Serializable
data class NovelReaderSettings(
    val fontSizeSp: Int = 18,
    val lineHeightMultiplier: Float = 1.68f,
    val paragraphSpacingDp: Int = 16,
    val horizontalPaddingDp: Int = 22,
    val theme: NovelReaderTheme = NovelReaderTheme.MIDNIGHT_PURPLE,
    val fontFamily: NovelFontFamily = NovelFontFamily.SERIF,
    val keepScreenOn: Boolean = true
)

@Serializable
data class DownloadedChapterManifest(
    val chapterId: String,
    val mangaId: String,
    val pagePaths: List<String>
)

@Serializable
enum class MangaReadingLayout { CONTINUOUS, PAGED }

@Serializable
enum class MangaReadingDirection { UP, DOWN, LEFT, RIGHT }

@Serializable
enum class MangaDualPageMode { SINGLE, DUAL, SPLIT }

@Serializable
enum class MangaReaderBackground { BLACK, DARK_GRAY, WHITE, SEPIA }

@Serializable
enum class MangaControlTheme { DEFAULT, LAVENDER, CRIMSON, OLED_MINIMAL }

@Serializable
enum class MangaImageQuality { LOW, MEDIUM, HIGH, ORIGINAL }

@Serializable
enum class MangaTapZonePreset { DEFAULT, L_SHAPED, KINDLE, EDGE }

@Serializable
data class MangaReaderSettings(
    val layout: MangaReadingLayout = MangaReadingLayout.CONTINUOUS,
    val direction: MangaReadingDirection = MangaReadingDirection.DOWN,
    val dualPageMode: MangaDualPageMode = MangaDualPageMode.SINGLE,
    val tapZonePreset: MangaTapZonePreset = MangaTapZonePreset.DEFAULT,
    val spacedPages: Boolean = false,
    val overscroll: Boolean = true,
    val autoWebtoonMode: Boolean = false,
    val navigateByNumber: Boolean = false,
    val fitToScreenWidth: Boolean = true,
    val controlTheme: MangaControlTheme = MangaControlTheme.DEFAULT,
    val background: MangaReaderBackground = MangaReaderBackground.BLACK,
    val imageFilterQuality: MangaImageQuality = MangaImageQuality.MEDIUM,
    val persistentPageIndicator: Boolean = false,
    val cropBorders: Boolean = false,
    val keepScreenOn: Boolean = true,
    val alwaysShowChapterTransition: Boolean = false,
    val longPressForPageActions: Boolean = true,
    val eInkDisplayRefresh: Boolean = false,
    val volumeKeysNavigation: Boolean = false,
    val invertVolumeKeys: Boolean = false,
    val autoScroll: Boolean = false,
    val autoScrollSpeed: Float = 1.0f,
    val preloadPages: Int = 3,
    val customBrightness: Boolean = false,
    val brightnessLevel: Float = 0.85f,
    val enhanceColors: Boolean = false,
    val colorFilterEnabled: Boolean = false,
    val colorFilterArgb: Long = 0x4DF5A623L,
    val grayscale: Boolean = false,
    val invertColors: Boolean = false,
    val superResolution: Boolean = false
)
