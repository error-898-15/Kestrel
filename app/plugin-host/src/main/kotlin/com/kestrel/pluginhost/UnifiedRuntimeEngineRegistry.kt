// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost

import com.kestrel.domain.repository.BuiltInRuntimeEngineInfo
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Central inventory and coordinator of Kestrel's Unified Main-App-Architecture Engines.
 * Every supported extension ecosystem runs on its authentic host runtime contract inside Kestrel.
 */
@Singleton
class UnifiedRuntimeEngineRegistry @Inject constructor() {

    val builtInEngines: List<BuiltInRuntimeEngineInfo> = listOf(
        BuiltInRuntimeEngineInfo(
            id = "media3",
            name = "Media3 (ExoPlayer)",
            version = "1.5.1",
            description = "Video, HLS/DASH, and Hi-Res Music playback",
            category = "Playback"
        ),
        BuiltInRuntimeEngineInfo(
            id = "cloudstream",
            name = "CloudStream Library",
            version = "4.6.0",
            description = "Runs .cs3 CloudStream movie, TV, and anime extensions",
            category = "Video"
        ),
        BuiltInRuntimeEngineInfo(
            id = "aniyomi_mihon",
            name = "Aniyomi & Mihon extensions-lib",
            version = "1.6 / 16",
            description = "Runs native Aniyomi anime & Mihon/Keiyoushi manga APKs",
            category = "Video & Manga"
        ),
        BuiltInRuntimeEngineInfo(
            id = "echo",
            name = "Echo Extension Engine",
            version = "1.0",
            description = "Runs Echo .eapk Music, Lyrics, Anime & Movie extensions with smart tab routing",
            category = "Music & Video"
        ),
        BuiltInRuntimeEngineInfo(
            id = "seanime",
            name = "Seanime JS/TS Engine",
            version = "2.9",
            description = "Runs Seanime online stream & manga JS/TS providers",
            category = "Anime & Manga"
        ),
        BuiltInRuntimeEngineInfo(
            id = "suwatte",
            name = "Suwatte Runner Engine",
            version = "6.0",
            description = "Runs Suwatte .stt manga & novel runner packages",
            category = "Manga & Novels"
        ),
        BuiltInRuntimeEngineInfo(
            id = "paperback",
            name = "Paperback Host Engine",
            version = "0.8 / 0.9",
            description = "Runs Paperback v0.8 & v0.9 JS manga & novel sources",
            category = "Manga & Novels"
        ),
        BuiltInRuntimeEngineInfo(
            id = "aidoku",
            name = "Aidoku .aix Engine",
            version = "0.7",
            description = "Runs Aidoku .aix manga extension packages",
            category = "Manga"
        ),
        BuiltInRuntimeEngineInfo(
            id = "lnreader",
            name = "LNReader v3 Engine",
            version = "3.0.0",
            description = "Runs LNReader v3 JavaScript novel plugins with strict WAF handling",
            category = "Novels"
        ),
        BuiltInRuntimeEngineInfo(
            id = "ireader",
            name = "IReader v2.1 Source Engine",
            version = "2.1",
            description = "Runs native IReader .apk novel extensions (SourceFactory, SimpleNovelSource, ParsedHttpSource)",
            category = "Novels"
        ),
        BuiltInRuntimeEngineInfo(
            id = "quickjs",
            name = "QuickJS (quickjs-kt)",
            version = "1.0.18",
            description = "Sandboxed JS runtime for LNReader, Suwatte, Paperback, Seanime, Sora & Nuvio",
            category = "Core Runtime"
        ),
        BuiltInRuntimeEngineInfo(
            id = "okhttp_ktor",
            name = "OkHttp 5 + Ktor 3 + NiceHttp",
            version = "5.3.1 / 3.1.3",
            description = "Unified cookie jar, DoH DNS, and WebView Cloudflare clearance bridge",
            category = "Networking"
        ),
        BuiltInRuntimeEngineInfo(
            id = "jsoup_ksoup",
            name = "Jsoup + Ksoup HTML Parsers",
            version = "1.18.3 / 0.2.6",
            description = "High-speed DOM & CSS selector engines for all scrapers",
            category = "Parsing"
        )
    )
}
