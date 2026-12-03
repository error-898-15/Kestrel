// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.kestrel.core.di.IoDispatcher
import com.kestrel.data.preferences.AppPreferences
import com.kestrel.domain.model.AppReleaseInfo
import com.kestrel.domain.model.AppUpdateDownloadState
import com.kestrel.domain.repository.AppUpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val appPreferences: AppPreferences,
    private val json: Json,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : AppUpdateRepository {

    private val _state = MutableStateFlow<AppUpdateDownloadState>(AppUpdateDownloadState.Idle)
    override val state: StateFlow<AppUpdateDownloadState> = _state.asStateFlow()

    override val currentVersionName: String by lazy {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName?.takeIf { it.isNotBlank() } ?: "0.2.1"
        }.getOrDefault("0.2.1")
    }

    override suspend fun checkForUpdates(manual: Boolean): Result<AppReleaseInfo?> =
        withContext(ioDispatcher) {
            if (manual) {
                _state.value = AppUpdateDownloadState.Checking
            }
            try {
                val releaseJson = fetchLatestReleaseJson()
                    ?: run {
                        if (manual) {
                            _state.value = AppUpdateDownloadState.UpToDate
                        }
                        return@withContext Result.success(null)
                    }

                val release = parseRelease(releaseJson)
                    ?: run {
                        if (manual) {
                            _state.value = AppUpdateDownloadState.UpToDate
                        }
                        return@withContext Result.success(null)
                    }

                val isNewer = compareVersions(release.versionName, currentVersionName) > 0
                if (!isNewer) {
                    if (manual) {
                        _state.value = AppUpdateDownloadState.UpToDate
                    }
                    return@withContext Result.success(null)
                }

                if (!manual) {
                    val dismissed = appPreferences.getDismissedAppVersion()
                    if (dismissed != null && normalizeVersion(dismissed) == normalizeVersion(release.versionName)) {
                        return@withContext Result.success(release)
                    }
                }

                _state.value = AppUpdateDownloadState.Available(release)
                Result.success(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "Unable to check GitHub releases"
                if (manual) {
                    _state.value = AppUpdateDownloadState.Error(msg)
                }
                Result.failure(e)
            }
        }

    override suspend fun downloadAndVerifyUpdate(release: AppReleaseInfo): Result<String> =
        withContext(ioDispatcher) {
            if (release.downloadUrl.isBlank()) {
                val err = "No installable APK asset found for release ${release.versionName}"
                _state.value = AppUpdateDownloadState.Error(err)
                return@withContext Result.failure(IllegalStateException(err))
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeVer = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val targetApk = File(updatesDir, "kestrel-$safeVer.apk")
            val partFile = File(updatesDir, "kestrel-$safeVer.apk.part")

            try {
                _state.value = AppUpdateDownloadState.Downloading(
                    release = release,
                    progressPercent = 0,
                    downloadedBytes = 0L,
                    totalBytes = release.assetSizeBytes
                )

                val client = okHttpClient.newBuilder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(90, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .build()

                val request = Request.Builder()
                    .url(release.downloadUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/octet-stream")
                    .get()
                    .build()

                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${resp.code})")
                    }
                    val body = resp.body
                    val expectedLen = body.contentLength().takeIf { it > 0L } ?: release.assetSizeBytes
                    val digest = MessageDigest.getInstance("SHA-256")
                    var totalRead = 0L
                    var lastEmittedPct = -1

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, false).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                totalRead += read
                                val pct = if (expectedLen > 0L) {
                                    ((totalRead * 100L) / expectedLen).toInt().coerceIn(0, 99)
                                } else {
                                    0
                                }
                                if (pct != lastEmittedPct) {
                                    lastEmittedPct = pct
                                    _state.value = AppUpdateDownloadState.Downloading(
                                        release = release,
                                        progressPercent = pct,
                                        downloadedBytes = totalRead,
                                        totalBytes = expectedLen
                                    )
                                }
                            }
                            output.flush()
                        }
                    }

                    val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                    val expectedSha = release.expectedSha256?.lowercase(Locale.US)
                    if (!expectedSha.isNullOrBlank() && actualSha256 != expectedSha) {
                        partFile.delete()
                        throw SecurityException("APK SHA-256 integrity verification failed")
                    }

                    if (targetApk.exists()) targetApk.delete()
                    if (!partFile.renameTo(targetApk)) {
                        partFile.copyTo(targetApk, overwrite = true)
                        partFile.delete()
                    }

                    verifyDownloadedApkArchive(targetApk)

                    _state.value = AppUpdateDownloadState.ReadyToInstall(
                        release = release,
                        apkPath = targetApk.absolutePath,
                        sha256 = actualSha256
                    )
                    Result.success(targetApk.absolutePath)
                }
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                val msg = e.message ?: "Update download interrupted"
                _state.value = AppUpdateDownloadState.Error(msg)
                Result.failure(e)
            }
        }

    override fun createInstallIntent(apkPath: String): Result<Intent> = runCatching {
        val file = File(apkPath)
        require(file.exists() && file.length() > 0L) { "Downloaded APK not found" }
        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, file)
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    override fun createInstallPermissionIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override suspend fun dismissUpdateForVersion(versionName: String) {
        appPreferences.setDismissedAppVersion(versionName)
        if (_state.value is AppUpdateDownloadState.Available) {
            _state.value = AppUpdateDownloadState.Idle
        }
    }

    override fun resetStatus() {
        _state.value = AppUpdateDownloadState.Idle
    }

    private fun fetchLatestReleaseJson(): JsonObject? {
        val latest = getJsonObject(GITHUB_LATEST_RELEASE_URL)
        if (latest != null) return latest
        val list = getJsonArray(GITHUB_RELEASES_LIST_URL) ?: return null
        return list.firstOrNull { el ->
            val obj = el as? JsonObject ?: return@firstOrNull false
            jBool(obj, "draft") != true
        } as? JsonObject
    }

    private fun getJsonObject(url: String): JsonObject? {
        val el = getJsonElement(url) ?: return null
        return el as? JsonObject
    }

    private fun getJsonArray(url: String): JsonArray? {
        val el = getJsonElement(url) ?: return null
        return el as? JsonArray
    }

    private fun getJsonElement(url: String): JsonElement? {
        val client = okHttpClient.newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body.string()
            json.parseToJsonElement(body)
        }
    }

    private fun parseRelease(obj: JsonObject): AppReleaseInfo? {
        val tagName = jStr(obj, "tag_name") ?: return null
        val versionName = normalizeVersion(tagName).ifBlank { return null }
        val assets = obj["assets"] as? JsonArray
        val chosenAsset = selectBestApkAsset(assets)
        val downloadUrl = chosenAsset?.let { jStr(it, "browser_download_url") }.orEmpty()
        val assetName = chosenAsset?.let { jStr(it, "name") }.orEmpty()
        val assetSize = chosenAsset?.let { jLong(it, "size") } ?: 0L
        val bodyText = jStr(obj, "body").orEmpty()
        val digestHeader = chosenAsset?.let { jStr(it, "digest") }
            ?.removePrefix("sha256:")
            ?.trim()
            ?.takeIf { Regex("^[a-fA-F0-9]{64}$").matches(it) }
        val bodySha = Regex("(?i)(?:sha256|sha-256)[:\\s`]+([a-f0-9]{64})")
            .find(bodyText)?.groupValues?.get(1)
        return AppReleaseInfo(
            versionName = versionName,
            tagName = tagName,
            releaseDate = jStr(obj, "published_at")?.take(10).orEmpty(),
            changelog = bodyText,
            downloadUrl = downloadUrl,
            assetName = assetName,
            assetSizeBytes = assetSize,
            expectedSha256 = digestHeader ?: bodySha,
            htmlUrl = jStr(obj, "html_url").orEmpty()
        )
    }

    private fun selectBestApkAsset(assets: JsonArray?): JsonObject? {
        if (assets == null || assets.isEmpty()) return null
        val apks = assets.mapNotNull { it as? JsonObject }
            .filter { jStr(it, "name")?.endsWith(".apk", ignoreCase = true) == true }
        if (apks.isEmpty()) return null
        for (abi in Build.SUPPORTED_ABIS) {
            val match = apks.firstOrNull {
                jStr(it, "name")?.contains(abi, ignoreCase = true) == true
            }
            if (match != null) return match
        }
        return apks.firstOrNull {
            jStr(it, "name")?.contains("universal", ignoreCase = true) == true
        } ?: apks.first()
    }

    @Suppress("DEPRECATION")
    private fun verifyDownloadedApkArchive(apkFile: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo: PackageInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: throw SecurityException("Downloaded file is not a valid Android APK package")
        if (archiveInfo.packageName != context.packageName) {
            apkFile.delete()
            throw SecurityException("APK package ID mismatch (${archiveInfo.packageName})")
        }
        val installedInfo = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
        val installedSigs = extractCertHashes(installedInfo)
        val archiveSigs = extractCertHashes(archiveInfo)
        if (installedSigs.isNotEmpty() && archiveSigs.isNotEmpty()) {
            val match = installedSigs.any { it in archiveSigs }
            if (!match) {
                apkFile.delete()
                throw SecurityException("APK signing certificate does not match installed Kestrel build")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertHashes(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V")

    private fun compareVersions(a: String, b: String): Int {
        val cleanA = normalizeVersion(a).substringBefore('-')
        val cleanB = normalizeVersion(b).substringBefore('-')
        val partsA = cleanA.split('.').mapNotNull { it.toIntOrNull() }
        val partsB = cleanB.split('.').mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        // Stable release is newer than pre-release suffix of same numeric tuple
        val aIsPre = normalizeVersion(a).contains('-')
        val bIsPre = normalizeVersion(b).contains('-')
        return when {
            !aIsPre && bIsPre -> 1
            aIsPre && !bIsPre -> -1
            else -> 0
        }
    }

    private fun jStr(o: JsonObject, key: String): String? {
        val p = o[key] as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun jLong(o: JsonObject, key: String): Long? = jStr(o, key)?.toLongOrNull()
    private fun jBool(o: JsonObject, key: String): Boolean? = jStr(o, key)?.toBooleanStrictOrNull()

    companion object {
        private const val GITHUB_LATEST_RELEASE_URL =
            "https://api.github.com/repos/error-898-15/Kestrel/releases/latest"
        private const val GITHUB_RELEASES_LIST_URL =
            "https://api.github.com/repos/error-898-15/Kestrel/releases?per_page=5"
        private const val USER_AGENT = "Kestrel-Android-Updater/1.0"
    }
}
