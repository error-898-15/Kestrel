// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.metaaddons

/**
 * Built-in Stremio addons used ONLY for catalogs and metadata (never for playback).
 *
 * Playback servers always come from the Providers the user installed in Settings → Extensions.
 *
 * To switch an addon (for example to a personally configured AIOMetadata install link), change the
 * url below. Every addon is read through its manifest.json, so an addon is only used for what its
 * manifest declares: `catalog` for service catalogs, `meta` for metadata, `stream` for ratings.
 */
object MetaAddonConfig {

    /** Streaming Catalogs: Netflix / HBO Max / Disney+ / Prime Video / Apple TV+ trending rows. */
    const val STREAMING_CATALOGS_URL: String =
        "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club/manifest.json"

    /** The Movie Database addon: catalogs + rich metadata (cast with photos, trailers, episodes). */
    const val TMDB_ADDON_URL: String =
        "https://94c8cb9f702d-tmdb-addon.baby-beamup.club/manifest.json"

    /**
     * AIOMetadata. The public link below is the unconfigured stub (its manifest declares no
     * resources), so it is skipped automatically until it is replaced with a configured install
     * link of the form https://aiometadata.elfhosted.com/stremio/<your-id>/manifest.json
     */
    const val AIO_METADATA_URL: String =
        "https://aiometadata.elfhosted.com/manifest.json"

    /** Ratings addon: scores and age ratings (reads its `stream` resource). */
    const val RATINGS_URL: String =
        "https://72059fbbd1e5-stremio-addon-ratings.baby-beamup.club/manifest.json"

    /** Streaming Catalogs Plus: per-service popular / top rated / most recent rows + metadata. */
    const val STREAMING_CATALOGS_PLUS_URL: String =
        "https://scplus.duckdns.org/manifest.json"

    /** Last-resort metadata source (Stremio's public Cinemeta). */
    const val CINEMETA_BASE_URL: String = "https://v3-cinemeta.strem.io"

    /** Metadata is requested from these, in this order (first answer wins field by field). */
    val METADATA_ADDON_URLS: List<String> = listOf(
        AIO_METADATA_URL,
        TMDB_ADDON_URL,
        STREAMING_CATALOGS_PLUS_URL
    )
}
