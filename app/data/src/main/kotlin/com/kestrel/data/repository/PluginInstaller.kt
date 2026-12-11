// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.repository

import android.content.Context
import com.kestrel.data.remote.RepoUrlResolver
import com.kestrel.domain.model.PluginMetadata
import com.kestrel.domain.model.RepoType
import com.kestrel.pluginhost.PluginSandbox
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PluginInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val urlResolver: RepoUrlResolver,
    private val json: Json
) {
    private fun pluginDirectory(repoId: String): File =
        File(context.filesDir, "plugins/$repoId").apply { mkdirs() }

    fun targetFile(plugin: PluginMetadata): File {
        val ext = when (plugin.repoType) {
            RepoType.CLOUDSTREAM -> "cs3"
            RepoType.HIKARI -> if (isJsDownloadUrl(plugin.downloadUrl)) "js" else "hiki"
            RepoType.SKYSTREAM -> "sky"
            RepoType.VEGA -> "vega.json"
            RepoType.ZANGETSU,
            RepoType.NUVIO -> "js"
            RepoType.STREMIO -> "json"
            RepoType.ANYMEX -> "js"
            RepoType.ECHO -> "eapk"
            RepoType.SEANIME -> "js"
            RepoType.LEGADO,
            RepoType.HOME_SERVER -> "json"
        }
        val safeName = plugin.internalName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(pluginDirectory(plugin.repoId), "$safeName.$ext")
    }

    fun isInstalledOnDisk(plugin: PluginMetadata): Boolean {
        if (plugin.repoType == RepoType.STREMIO) return true
        val path = plugin.localFilePath ?: return false
        val file = File(path)
        return file.exists() && file.length() > 0L
    }

    fun downloadAndVerify(plugin: PluginMetadata): File {
        if (plugin.repoType == RepoType.CLOUDSTREAM) {
            require(plugin.apiVersion in 0..PluginSandbox.SUPPORTED_CLOUDSTREAM_API_VERSION) {
                "Unsupported plugin API version ${plugin.apiVersion}"
            }
        }

        val destFile = targetFile(plugin)
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        if (tmpFile.exists()) tmpFile.delete()

        if (plugin.repoType == RepoType.VEGA) {
            downloadVegaBundle(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.ECHO) {
            downloadEchoExtensionPackage(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.SEANIME) {
            downloadSeanimeExtensionScript(plugin, tmpFile)
        } else if (plugin.repoType == RepoType.ANYMEX &&
            plugin.downloadUrl.trim().substringBefore('?').endsWith(".json", ignoreCase = true)
        ) {
            downloadSoraModuleScript(plugin, tmpFile)
        } else {
            val candidates = buildDownloadCandidates(plugin)
            var lastError: Throwable? = null
            var downloaded = false

            for (candidateUrl in candidates) {
                for (attempt in 1..2) {
                    try {
                        downloadToFile(candidateUrl, tmpFile)
                        when (plugin.repoType) {
                            RepoType.CLOUDSTREAM -> verifyCs3Archive(tmpFile)
                            RepoType.HIKARI -> if (isJsDownloadUrl(candidateUrl) || destFile.extension.equals("js", true)) verifyJsScript(tmpFile, "HIKARI") else verifyHikiArchive(tmpFile)
                            RepoType.SKYSTREAM -> verifySkyArchive(tmpFile)
                            RepoType.ZANGETSU,
                            RepoType.NUVIO -> verifyJsScript(tmpFile, plugin.repoType.name)
                            RepoType.STREMIO -> require(tmpFile.length() > 0L) { "Empty Stremio manifest" }
                            RepoType.VEGA -> Unit
                            RepoType.ANYMEX,
                            RepoType.SEANIME -> verifyJsScript(tmpFile, plugin.repoType.name)
                            RepoType.ECHO -> require(tmpFile.length() > 64L) { "Empty Echo package" }
                            RepoType.LEGADO,
                            RepoType.HOME_SERVER -> require(tmpFile.length() > 0L) {
                                "Empty ${plugin.repoType.name} download"
                            }
                        }
                        downloaded = true
                        break
                    } catch (t: Throwable) {
                        lastError = t
                        if (tmpFile.exists()) tmpFile.delete()
                    }
                }
                if (downloaded) break
            }

            if (!downloaded) {
                throw lastError ?: IllegalStateException("Download failed for ${plugin.displayName}")
            }
        }

        if (destFile.exists()) {
            destFile.setWritable(true)
            destFile.delete()
        }
        if (!tmpFile.renameTo(destFile)) {
            tmpFile.copyTo(destFile, overwrite = true)
            tmpFile.delete()
        }

        // Required by Android 14+ before loading DEX code via PathClassLoader/DexClassLoader.
        if (plugin.repoType == RepoType.CLOUDSTREAM ||
            plugin.repoType == RepoType.ECHO ||
            (plugin.repoType == RepoType.HIKARI && !destFile.extension.equals("js", true))
        ) {
            destFile.setReadOnly()
        }

        return destFile
    }


    private fun downloadEchoExtensionPackage(plugin: PluginMetadata, outFile: File) {
        val rawUrl = plugin.downloadUrl.trim()
        val assetUrl = if (rawUrl.contains("api.github.com/repos/", ignoreCase = true) &&
            rawUrl.contains("/releases", ignoreCase = true)
        ) {
            val req = Request.Builder()
                .url(rawUrl)
                .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                .header("Accept", "application/vnd.github+json")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} querying Echo release for ${plugin.displayName}")
                val releaseObj = JSONObject(resp.body?.string().orEmpty())
                val assets = releaseObj.optJSONArray("assets")
                var picked: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name").lowercase()
                        val dl = asset.optString("browser_download_url")
                        if (dl.isNotBlank() && (name.endsWith(".eapk") || name.endsWith(".apk"))) {
                            picked = dl
                            if (name.endsWith(".eapk")) break
                        }
                    }
                }
                picked ?: error("No .eapk or .apk asset found in GitHub release for ${plugin.displayName}")
            }
        } else {
            rawUrl
        }
        downloadToFile(assetUrl, outFile)
        val header = ByteArray(2)
        outFile.inputStream().use { it.read(header) }
        require(header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()) {
            "Downloaded Echo extension is not a valid .eapk/.apk archive"
        }
    }

    private fun downloadSeanimeExtensionScript(plugin: PluginMetadata, outFile: File) {
        val manifestBody = fetchModuleWithMirrors(plugin.downloadUrl.trim(), required = true)
            ?: error("Failed to fetch Seanime manifest for ${plugin.displayName}")
        val obj = JSONObject(manifestBody)
        val inlinePayload = obj.optString("payload")
        val scriptBody = if (inlinePayload.isNotBlank()) {
            inlinePayload
        } else {
            val payloadUri = obj.optString("payloadURI").ifBlank {
                error("Seanime manifest missing payload / payloadURI for ${plugin.displayName}")
            }
            fetchModuleWithMirrors(payloadUri, required = true)
                ?: error("Failed to download Seanime script for ${plugin.displayName}")
        }
        outFile.writeText(scriptBody)
        require(outFile.length() > 16L) { "Empty Seanime script for ${plugin.displayName}" }
    }

    private fun downloadSoraModuleScript(plugin: PluginMetadata, outFile: File) {
        val manifestBody = fetchModuleWithMirrors(plugin.downloadUrl.trim(), required = true)
            ?: error("Failed to fetch Sora module manifest for ${plugin.displayName}")
        val obj = json.parseToJsonElement(manifestBody).jsonObject
        val rawScriptUrl = (obj["scriptUrl"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["sourceCodeUrl"] as? JsonPrimitive)?.contentOrNull
            ?: error("Sora manifest missing scriptUrl for ${plugin.displayName}")
        val resolvedScriptUrl = if (rawScriptUrl.startsWith("http://") || rawScriptUrl.startsWith("https://")) {
            rawScriptUrl
        } else {
            val baseDir = plugin.downloadUrl.substringBeforeLast('/')
            "$baseDir/${rawScriptUrl.trimStart('/')}"
        }
        val scriptBody = fetchModuleWithMirrors(resolvedScriptUrl, required = true)
            ?: error("Failed to download Sora JS script for ${plugin.displayName}")
        outFile.writeText(scriptBody)
        verifyJsScript(outFile, "Sora")
    }

    private fun downloadVegaBundle(plugin: PluginMetadata, outFile: File) {
        val raw = plugin.downloadUrl.trim()
        val distBaseUrl = if (raw.startsWith("vega://", ignoreCase = true)) {
            raw.substring("vega://".length).removeSuffix("/")
        } else {
            urlResolver.rewriteGitHostUrl(raw).removeSuffix("/")
        }

        val postsJs = fetchModuleWithMirrors("$distBaseUrl/posts.js", required = true)
            ?: error("Missing posts.js for Vega provider ${plugin.displayName}")
        val metaJs = fetchModuleWithMirrors("$distBaseUrl/meta.js", required = true)
            ?: error("Missing meta.js for Vega provider ${plugin.displayName}")
        val streamJs = fetchModuleWithMirrors("$distBaseUrl/stream.js", required = true)
            ?: error("Missing stream.js for Vega provider ${plugin.displayName}")
        val catalogJs = fetchModuleWithMirrors("$distBaseUrl/catalog.js", required = false).orEmpty()
        val episodesJs = fetchModuleWithMirrors("$distBaseUrl/episodes.js", required = false).orEmpty()

        val bundle = JSONObject()
            .put("value", plugin.internalName)
            .put("displayName", plugin.displayName)
            .put("distBaseUrl", distBaseUrl)
            .put("catalogJs", catalogJs)
            .put("postsJs", postsJs)
            .put("metaJs", metaJs)
            .put("episodesJs", episodesJs)
            .put("streamJs", streamJs)
            .toString()

        outFile.writeText(bundle)
    }

    private fun fetchModuleWithMirrors(url: String, required: Boolean): String? {
        val clean = urlResolver.rewriteGitHostUrl(url).replace(" ", "%20")
        val candidates = buildList {
            add(clean)
            toJsDelivrMirror(clean)?.let { add(it) }
        }.distinct()

        var lastErr: Throwable? = null
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
                    .header("Accept", "*/*")
                    .get()
                    .build()
                okHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 404 && !required) return null
                        error("HTTP ${resp.code} fetching $candidate")
                    }
                    val body = resp.body?.string().orEmpty()
                    val preview = body.trimStart()
                    if (preview.startsWith("<!DOCTYPE html", ignoreCase = true) ||
                        preview.startsWith("<html", ignoreCase = true)
                    ) {
                        error("HTML error page returned for $candidate")
                    }
                    if (body.isBlank()) {
                        if (!required) return null
                        error("Empty module at $candidate")
                    }
                    return body
                }
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        if (required && lastErr != null) throw lastErr
        return null
    }

    private fun buildDownloadCandidates(plugin: PluginMetadata): List<String> {
        val primary = urlResolver.rewriteGitHostUrl(plugin.downloadUrl.trim()).replace(" ", "%20")
        val candidates = mutableListOf(primary)

        // Add jsDelivr CDN fallback when raw.githubusercontent.com is throttled/blocked by ISP.
        toJsDelivrMirror(primary)?.let { candidates.add(it) }

        if (plugin.repoType == RepoType.NUVIO || plugin.repoType == RepoType.ZANGETSU) {
            val base = primary.substringBeforeLast('/')
            val fileName = primary.substringAfterLast('/')
            if (!primary.contains("/providers/", ignoreCase = true) && fileName.isNotBlank()) {
                val alt = "$base/providers/$fileName"
                candidates.add(alt)
                toJsDelivrMirror(alt)?.let { candidates.add(it) }
            }
        }
        return candidates.distinct()
    }

    private fun toJsDelivrMirror(url: String): String? {
        val rawRegex = Regex("^https?://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/(?:refs/heads/)?([^/]+)/(.*)$")
        val match = rawRegex.matchEntire(url) ?: return null
        val (owner, repo, branch, path) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$path"
    }

    private fun downloadToFile(url: String, outFile: File) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", RepoUrlResolver.BROWSER_USER_AGENT)
            .header("Accept", "*/*")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code} downloading $url")
            }
            val body = response.body ?: error("Empty download response from $url")
            outFile.outputStream().use { out ->
                body.byteStream().copyTo(out)
            }
        }
    }

    private fun isJsDownloadUrl(url: String): Boolean =
        url.trim().substringBefore('?').substringBefore('#').endsWith(".js", ignoreCase = true)

    private fun verifyJsScript(file: File, label: String) {
        require(file.exists() && file.length() > 0L) { "Downloaded $label script is empty" }
        val preview = file.bufferedReader().use { reader ->
            val buf = CharArray(512)
            val read = reader.read(buf)
            if (read > 0) String(buf, 0, read).trimStart() else ""
        }
        require(
            !preview.startsWith("<!DOCTYPE html", ignoreCase = true) &&
                !preview.startsWith("<html", ignoreCase = true)
        ) {
            "$label script URL returned an HTML error page instead of JavaScript"
        }
    }

    private fun verifySkyArchive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .sky archive: file is empty" }
        ZipFile(file).use { zip ->
            val scriptEntry = zip.getEntry("plugin.js")
                ?: error("Invalid .sky archive: missing plugin.js")
            require(scriptEntry.size > 0 || scriptEntry.compressedSize > 0) {
                "Invalid .sky archive: empty plugin.js"
            }
        }
    }

    private fun verifyHikiArchive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .hiki archive: file is empty" }
        ZipFile(file).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
                ?: error("Invalid .hiki archive: missing classes.dex")
            require(dexEntry.size > 0 || dexEntry.compressedSize > 0) {
                "Invalid .hiki archive: empty classes.dex"
            }
            val manifestEntry = zip.getEntry("manifest.json")
                ?: error("Invalid .hiki archive: missing manifest.json")
            val manifestText = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
            val manifestObj = json.parseToJsonElement(manifestText).jsonObject
            val mainClass = (manifestObj["mainClass"] as? JsonPrimitive)?.contentOrNull
            require(!mainClass.isNullOrBlank()) {
                "Invalid .hiki manifest.json: missing mainClass"
            }
        }
    }

    fun verifyCs3Archive(file: File) {
        require(file.exists() && file.length() > 4) { "Invalid .cs3 archive: file is empty" }
        ZipFile(file).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
                ?: error("Invalid .cs3 archive: missing classes.dex")
            require(dexEntry.size > 0 || dexEntry.compressedSize > 0) {
                "Invalid .cs3 archive: empty classes.dex"
            }
            val manifestEntry = zip.getEntry("manifest.json")
                ?: error("Invalid .cs3 archive: missing manifest.json")
            val manifestText = zip.getInputStream(manifestEntry).bufferedReader().use { it.readText() }
            val manifestObj = json.parseToJsonElement(manifestText).jsonObject
            val pluginClassName = (manifestObj["pluginClassName"] as? JsonPrimitive)?.contentOrNull
            require(!pluginClassName.isNullOrBlank()) {
                "Invalid .cs3 manifest.json: missing pluginClassName"
            }
        }
    }

    fun deletePluginFile(localFilePath: String?) {
        if (localFilePath.isNullOrBlank()) return
        val file = File(localFilePath)
        if (file.exists()) {
            file.setWritable(true)
            file.delete()
        }
    }

    fun deleteRepoDirectory(repoId: String) {
        val dir = File(context.filesDir, "plugins/$repoId")
        if (dir.exists()) {
            dir.walkBottomUp().forEach { it.setWritable(true) }
            dir.deleteRecursively()
        }
    }
}
