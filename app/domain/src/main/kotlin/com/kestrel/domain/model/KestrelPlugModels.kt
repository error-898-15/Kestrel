// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.model

import kotlinx.serialization.Serializable

/**
 * Kestrel Plug — Phone-only downloadable UI & iOS Liquid Glass pack system.
 * Android TV layout always ignores these packs and preserves all TV features untouched.
 */
@Serializable
enum class KestrelPlugCategory(val label: String) {
    UI_PACK("UI"),
    LIQUID_GLASS("Liquid Glass"),
    LOOK_AND_ROUNDING("Look & rounding"),
    DOCK_PRESET("Dock preset")
}

/**
 * Independent UI pack slots inside Kestrel Plug's `UI` section so users can combine
 * Home Layout, Split Spotlight Header, Glass Transparent Player UI, Aura Violet Controls,
 * and Animated Buffering UI — and delete any pack individually to restore the original UI.
 */
@Serializable
enum class KestrelUiSlot(val badgeLabel: String) {
    HOME_LAYOUT("Home UI"),
    HEADER_UI("Header UI"),
    PLAYER_UI("Player UI"),
    PLAYER_CONTROL_UI("Player Controls"),
    BUFFERING_UI("Buffering UI")
}

@Serializable
enum class KestrelUiPack(
    val packId: String,
    val displayName: String,
    val description: String,
    val slot: KestrelUiSlot,
    val swatchHex: Long,
    val iconContainerHex: Long,
    val sizeKb: Int = 128
) {
    AMBIENT_CINEMA(
        packId = "ui_ambient_cinema",
        displayName = "Ambient Cinema UI",
        description = "Dynamic poster-tinted Phone Home UI with top Kestrel icon, multi-scraper genre pills & 4-icon floating glass dock.",
        slot = KestrelUiSlot.HOME_LAYOUT,
        swatchHex = 0xFF2EE59D,
        iconContainerHex = 0xFF153830,
        sizeKb = 128
    ),
    GLASS_TRANSPARENT_PLAYER(
        packId = "ui_player_glass_transparent",
        displayName = "Glass Transparent Player",
        description = "Ultra-transparent crystal glass player HUD with top quality pill, 5 glass orbs, floating settings popover & frosted action pills.",
        slot = KestrelUiSlot.PLAYER_UI,
        swatchHex = 0xFFF8FAFC,
        iconContainerHex = 0xFF1E2433,
        sizeKb = 164
    ),
    AURA_VIOLET_CONTROLS(
        packId = "ui_player_controls_aura_violet",
        displayName = "Aura Violet Controls",
        description = "Glowing neon violet progress bar with swirling plasma flame aura around the transparent glass play/pause sphere.",
        slot = KestrelUiSlot.PLAYER_CONTROL_UI,
        swatchHex = 0xFFA855F7,
        iconContainerHex = 0xFF2B1447,
        sizeKb = 142
    ),
    SOLO_SPOTLIGHT_HEADER(
        packId = "ui_header_solo_spotlight",
        displayName = "Solo Spotlight Header",
        description = "Split wide hero header card with violet Trending badge, star rating, genre chips, white Watch Now CTA & right artwork blend.",
        slot = KestrelUiSlot.HEADER_UI,
        swatchHex = 0xFF6366F1,
        iconContainerHex = 0xFF1E1B4B,
        sizeKb = 116
    ),
    BUFFERING_TORII_MIST(
        packId = "ui_buffering_torii_mist",
        displayName = "Torii Mist Buffering",
        description = "Animated rotating silver-glass ring around misty Mt. Fuji & Torii shrine over shimmering water with drifting clouds & petals.",
        slot = KestrelUiSlot.BUFFERING_UI,
        swatchHex = 0xFFCBD5E1,
        iconContainerHex = 0xFF1E293B,
        sizeKb = 96
    ),
    BUFFERING_ANIME_STARLIGHT(
        packId = "ui_buffering_anime_starlight",
        displayName = "Starlight Ring Buffering",
        description = "Animated dual-tone silver & violet glowing ring with orbiting wind wisps, twinkling stars & skyward anime silhouette.",
        slot = KestrelUiSlot.BUFFERING_UI,
        swatchHex = 0xFFC084FC,
        iconContainerHex = 0xFF291B3E,
        sizeKb = 96
    ),
    BUFFERING_SLEEPING_KITTY(
        packId = "ui_buffering_sleeping_kitty",
        displayName = "Sleeping Kitty Buffering",
        description = "Animated breathing white kitten resting atop a translucent glass capsule progress bar with rising Zzz & soft paw prints.",
        slot = KestrelUiSlot.BUFFERING_UI,
        swatchHex = 0xFFF1F5F9,
        iconContainerHex = 0xFF252A36,
        sizeKb = 104
    ),
    BUFFERING_SAKURA_TORII(
        packId = "ui_buffering_sakura_torii",
        displayName = "Sakura Torii Buffering",
        description = "Animated glowing 12-petal radiant spinner inside a moonlit Torii gate with swaying cherry blossom branches & water ripples.",
        slot = KestrelUiSlot.BUFFERING_UI,
        swatchHex = 0xFFE879F9,
        iconContainerHex = 0xFF331B3B,
        sizeKb = 108
    );

    companion object {
        fun fromPackId(id: String?): KestrelUiPack? =
            entries.firstOrNull { it.packId == id }
    }
}

@Serializable
enum class LiquidGlassColorPack(
    val packId: String,
    val displayName: String,
    val description: String,
    val swatchHex: Long,
    val glassFillHex: Long,
    val rimHighlightHex: Long,
    val ambientGlowHex: Long,
    val iconContainerHex: Long
) {
    WHITE(
        packId = "glass_white",
        displayName = "White Liquid Glass",
        description = "Pure frosted iOS white liquid glass with bright specular edges.",
        swatchHex = 0xFFFFFFFF,
        glassFillHex = 0xFFEAF0F8,
        rimHighlightHex = 0xFFFFFFFF,
        ambientGlowHex = 0xFFDCE6F7,
        iconContainerHex = 0xFF2B3140
    ),
    RED(
        packId = "glass_red",
        displayName = "Crimson Red Glass",
        description = "Vibrant crimson ruby liquid glass with warm luminous highlights.",
        swatchHex = 0xFFEF4444,
        glassFillHex = 0xFFEF4444,
        rimHighlightHex = 0xFFFCA5A5,
        ambientGlowHex = 0xFFDC2626,
        iconContainerHex = 0xFF3E1519
    ),
    ORANGE(
        packId = "glass_orange",
        displayName = "Amber Orange Glass",
        description = "Warm sunset amber liquid glass with glowing citrus rims.",
        swatchHex = 0xFFF97316,
        glassFillHex = 0xFFF97316,
        rimHighlightHex = 0xFFFDBA74,
        ambientGlowHex = 0xFFEA580C,
        iconContainerHex = 0xFF3D210E
    ),
    YELLOW(
        packId = "glass_yellow",
        displayName = "Solar Yellow Glass",
        description = "Premium golden-yellow liquid glass with warm sunlit reflections.",
        swatchHex = 0xFFFACC15,
        glassFillHex = 0xFFFACC15,
        rimHighlightHex = 0xFFFEF08A,
        ambientGlowHex = 0xFFEAB308,
        iconContainerHex = 0xFF3A310F
    ),
    GREEN(
        packId = "glass_green",
        displayName = "Emerald Green Glass",
        description = "Fresh emerald mint liquid glass with crisp crystalline edges.",
        swatchHex = 0xFF22C55E,
        glassFillHex = 0xFF22C55E,
        rimHighlightHex = 0xFF86EFAC,
        ambientGlowHex = 0xFF16A34A,
        iconContainerHex = 0xFF103622
    ),
    BLUE(
        packId = "glass_blue",
        displayName = "Sky Blue Glass",
        description = "Cool oceanic sky-blue liquid glass with refractive ice rims.",
        swatchHex = 0xFF38BDF8,
        glassFillHex = 0xFF38BDF8,
        rimHighlightHex = 0xFFBAE6FD,
        ambientGlowHex = 0xFF0284C7,
        iconContainerHex = 0xFF0F2B42
    ),
    BROWN(
        packId = "glass_brown",
        displayName = "Espresso Brown Glass",
        description = "Rich smoked bronze & espresso liquid glass with copper sheen.",
        swatchHex = 0xFFA16207,
        glassFillHex = 0xFF9A5B25,
        rimHighlightHex = 0xFFE6C29F,
        ambientGlowHex = 0xFF78350F,
        iconContainerHex = 0xFF332114
    ),
    BLACK(
        packId = "glass_black",
        displayName = "Obsidian Black Glass",
        description = "Stealth smoked obsidian liquid glass with crisp silver-white rims.",
        swatchHex = 0xFF18181B,
        glassFillHex = 0xFF111318,
        rimHighlightHex = 0xFFE4E4E7,
        ambientGlowHex = 0xFF52525B,
        iconContainerHex = 0xFF1C1D24
    ),
    LILAC(
        packId = "glass_lilac",
        displayName = "Lilac Violet Glass",
        description = "Calm luminous lilac liquid glass with soft violet edge refraction.",
        swatchHex = 0xFFA855F7,
        glassFillHex = 0xFFA855F7,
        rimHighlightHex = 0xFFE9D5FF,
        ambientGlowHex = 0xFF9333EA,
        iconContainerHex = 0xFF2E1745
    );

    companion object {
        fun fromPackId(id: String?): LiquidGlassColorPack? =
            entries.firstOrNull { it.packId == id }
    }
}

@Serializable
enum class GlassRoundingPack(
    val packId: String,
    val displayName: String,
    val description: String,
    val cardCornerDp: Int,
    val pillCornerDp: Int,
    val buttonCornerDp: Int
) {
    IOS_SOFT(
        packId = "rounding_ios_soft",
        displayName = "iOS Soft Glass",
        description = "Smooth 22dp iOS liquid glass curves across cards, sheets, and bars.",
        cardCornerDp = 22,
        pillCornerDp = 50,
        buttonCornerDp = 18
    ),
    LIQUID_PILL(
        packId = "rounding_liquid_pill",
        displayName = "Liquid Pill Extra",
        description = "Ultra-rounded 28dp organic liquid capsules across Phone UI.",
        cardCornerDp = 28,
        pillCornerDp = 50,
        buttonCornerDp = 24
    ),
    COMPACT(
        packId = "rounding_compact",
        displayName = "Crisp Minimal",
        description = "Tight 14dp architectural glass corners for higher density.",
        cardCornerDp = 14,
        pillCornerDp = 24,
        buttonCornerDp = 12
    );

    companion object {
        fun fromPackId(id: String?): GlassRoundingPack? =
            entries.firstOrNull { it.packId == id }
    }
}

@Serializable
enum class GlassDockPreset(
    val packId: String,
    val displayName: String,
    val description: String,
    val dockHeightDp: Int,
    val horizontalInsetDp: Int
) {
    IOS_FLOATING_CAPSULE(
        packId = "dock_ios_capsule",
        displayName = "iOS Floating Capsule",
        description = "Suspended liquid glass floating capsule with magnified lens slider.",
        dockHeightDp = 64,
        horizontalInsetDp = 16
    ),
    FROSTED_ELEVATED(
        packId = "dock_frosted_elevated",
        displayName = "Frosted Wide Dock",
        description = "Wider low-profile frosted bar with crisp top glass rim.",
        dockHeightDp = 60,
        horizontalInsetDp = 10
    ),
    MINIMAL_PILL(
        packId = "dock_minimal_pill",
        displayName = "Compact Air Pill",
        description = "Slimmer centered pill dock leaving maximum vertical space.",
        dockHeightDp = 56,
        horizontalInsetDp = 24
    );

    companion object {
        fun fromPackId(id: String?): GlassDockPreset? =
            entries.firstOrNull { it.packId == id }
    }
}

data class KestrelPlugPack(
    val id: String,
    val title: String,
    val version: String = "v1.0.0",
    val category: KestrelPlugCategory,
    val description: String,
    val swatchHex: Long,
    val iconContainerHex: Long,
    val sizeKb: Int,
    val uiPack: KestrelUiPack? = null,
    val colorPack: LiquidGlassColorPack? = null,
    val roundingPack: GlassRoundingPack? = null,
    val dockPreset: GlassDockPreset? = null
) {
    val subCategoryLabel: String
        get() = uiPack?.slot?.badgeLabel ?: category.label
}

object KestrelPlugCatalog {
    val allPacks: List<KestrelPlugPack> = buildList {
        KestrelUiPack.entries.forEach { pack ->
            add(
                KestrelPlugPack(
                    id = pack.packId,
                    title = pack.displayName,
                    version = "v1.0.0",
                    category = KestrelPlugCategory.UI_PACK,
                    description = pack.description,
                    swatchHex = pack.swatchHex,
                    iconContainerHex = pack.iconContainerHex,
                    sizeKb = pack.sizeKb,
                    uiPack = pack
                )
            )
        }
        LiquidGlassColorPack.entries.forEach { pack ->
            add(
                KestrelPlugPack(
                    id = pack.packId,
                    title = pack.displayName,
                    version = "v1.0.0",
                    category = KestrelPlugCategory.LIQUID_GLASS,
                    description = pack.description,
                    swatchHex = pack.swatchHex,
                    iconContainerHex = pack.iconContainerHex,
                    sizeKb = 48,
                    colorPack = pack
                )
            )
        }
        GlassRoundingPack.entries.forEach { pack ->
            add(
                KestrelPlugPack(
                    id = pack.packId,
                    title = pack.displayName,
                    version = "v1.0.0",
                    category = KestrelPlugCategory.LOOK_AND_ROUNDING,
                    description = pack.description,
                    swatchHex = 0xFFE2E8F0,
                    iconContainerHex = 0xFF202636,
                    sizeKb = 24,
                    roundingPack = pack
                )
            )
        }
        GlassDockPreset.entries.forEach { pack ->
            add(
                KestrelPlugPack(
                    id = pack.packId,
                    title = pack.displayName,
                    version = "v1.0.0",
                    category = KestrelPlugCategory.DOCK_PRESET,
                    description = pack.description,
                    swatchHex = 0xFFCBD5E1,
                    iconContainerHex = 0xFF1E2433,
                    sizeKb = 32,
                    dockPreset = pack
                )
            )
        }
    }

    fun findById(id: String): KestrelPlugPack? = allPacks.firstOrNull { it.id == id }
}

@Serializable
data class KestrelPlugState(
    val downloadedPackIds: Set<String> = emptySet(),
    val activeUiPackId: String? = null,
    val activeHeaderUiPackId: String? = null,
    val activePlayerUiPackId: String? = null,
    val activePlayerControlPackId: String? = null,
    val activeBufferingUiPackId: String? = null,
    val activeGlassPackId: String? = null,
    val activeRoundingPackId: String? = null,
    val activeDockPresetId: String? = null,
    val enabled: Boolean = false,
    val frostIntensity: Float = 0.85f
) {
    val activeUiPack: KestrelUiPack?
        get() = KestrelUiPack.fromPackId(activeUiPackId)

    val isAmbientCinemaUiActive: Boolean
        get() = activeUiPack == KestrelUiPack.AMBIENT_CINEMA

    val activeHeaderUiPack: KestrelUiPack?
        get() = KestrelUiPack.fromPackId(activeHeaderUiPackId)

    val isSoloSpotlightHeaderActive: Boolean
        get() = activeHeaderUiPack == KestrelUiPack.SOLO_SPOTLIGHT_HEADER

    val activePlayerUiPack: KestrelUiPack?
        get() = KestrelUiPack.fromPackId(activePlayerUiPackId)

    val isGlassTransparentPlayerActive: Boolean
        get() = activePlayerUiPack == KestrelUiPack.GLASS_TRANSPARENT_PLAYER

    val activePlayerControlPack: KestrelUiPack?
        get() = KestrelUiPack.fromPackId(activePlayerControlPackId)

    val isAuraVioletControlsActive: Boolean
        get() = activePlayerControlPack == KestrelUiPack.AURA_VIOLET_CONTROLS

    val activeBufferingUiPack: KestrelUiPack?
        get() = KestrelUiPack.fromPackId(activeBufferingUiPackId)

    val activeColorPack: LiquidGlassColorPack?
        get() = if (enabled) LiquidGlassColorPack.fromPackId(activeGlassPackId) else null

    val activeRoundingPack: GlassRoundingPack?
        get() = GlassRoundingPack.fromPackId(activeRoundingPackId)

    val activeDockPreset: GlassDockPreset?
        get() = GlassDockPreset.fromPackId(activeDockPresetId)

    fun isPackActive(pack: KestrelPlugPack): Boolean = when (pack.category) {
        KestrelPlugCategory.UI_PACK -> when (pack.uiPack?.slot) {
            KestrelUiSlot.HOME_LAYOUT -> activeUiPackId == pack.id
            KestrelUiSlot.HEADER_UI -> activeHeaderUiPackId == pack.id
            KestrelUiSlot.PLAYER_UI -> activePlayerUiPackId == pack.id
            KestrelUiSlot.PLAYER_CONTROL_UI -> activePlayerControlPackId == pack.id
            KestrelUiSlot.BUFFERING_UI -> activeBufferingUiPackId == pack.id
            null -> false
        }
        KestrelPlugCategory.LIQUID_GLASS -> enabled && activeGlassPackId == pack.id
        KestrelPlugCategory.LOOK_AND_ROUNDING -> activeRoundingPackId == pack.id
        KestrelPlugCategory.DOCK_PRESET -> activeDockPresetId == pack.id
    }

    fun withPackApplied(pack: KestrelPlugPack): KestrelPlugState {
        val updatedDownloaded = downloadedPackIds + pack.id
        return when (pack.category) {
            KestrelPlugCategory.UI_PACK -> when (pack.uiPack?.slot) {
                KestrelUiSlot.HOME_LAYOUT -> copy(
                    downloadedPackIds = updatedDownloaded,
                    activeUiPackId = pack.id
                )
                KestrelUiSlot.HEADER_UI -> copy(
                    downloadedPackIds = updatedDownloaded,
                    activeHeaderUiPackId = pack.id
                )
                KestrelUiSlot.PLAYER_UI -> copy(
                    downloadedPackIds = updatedDownloaded,
                    activePlayerUiPackId = pack.id
                )
                KestrelUiSlot.PLAYER_CONTROL_UI -> copy(
                    downloadedPackIds = updatedDownloaded,
                    activePlayerControlPackId = pack.id
                )
                KestrelUiSlot.BUFFERING_UI -> copy(
                    downloadedPackIds = updatedDownloaded,
                    activeBufferingUiPackId = pack.id
                )
                null -> copy(downloadedPackIds = updatedDownloaded)
            }
            KestrelPlugCategory.LIQUID_GLASS -> copy(
                downloadedPackIds = updatedDownloaded,
                activeGlassPackId = pack.id,
                enabled = true
            )
            KestrelPlugCategory.LOOK_AND_ROUNDING -> copy(
                downloadedPackIds = updatedDownloaded,
                activeRoundingPackId = pack.id
            )
            KestrelPlugCategory.DOCK_PRESET -> copy(
                downloadedPackIds = updatedDownloaded,
                activeDockPresetId = pack.id
            )
        }
    }

    fun withPackUninstalled(packId: String): KestrelPlugState {
        val nextGlass = if (activeGlassPackId == packId) null else activeGlassPackId
        return copy(
            downloadedPackIds = downloadedPackIds - packId,
            activeUiPackId = if (activeUiPackId == packId) null else activeUiPackId,
            activeHeaderUiPackId = if (activeHeaderUiPackId == packId) null else activeHeaderUiPackId,
            activePlayerUiPackId = if (activePlayerUiPackId == packId) null else activePlayerUiPackId,
            activePlayerControlPackId = if (activePlayerControlPackId == packId) null else activePlayerControlPackId,
            activeBufferingUiPackId = if (activeBufferingUiPackId == packId) null else activeBufferingUiPackId,
            activeGlassPackId = nextGlass,
            enabled = if (nextGlass == null) false else enabled,
            activeRoundingPackId = if (activeRoundingPackId == packId) null else activeRoundingPackId,
            activeDockPresetId = if (activeDockPresetId == packId) null else activeDockPresetId
        )
    }
}
