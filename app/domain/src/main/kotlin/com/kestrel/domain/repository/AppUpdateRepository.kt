// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

import android.content.Intent
import com.kestrel.domain.model.AppReleaseInfo
import com.kestrel.domain.model.AppUpdateDownloadState
import kotlinx.coroutines.flow.StateFlow

interface AppUpdateRepository {
    val state: StateFlow<AppUpdateDownloadState>
    val currentVersionName: String

    suspend fun checkForUpdates(manual: Boolean = false): Result<AppReleaseInfo?>
    suspend fun downloadAndVerifyUpdate(release: AppReleaseInfo): Result<String>
    fun createInstallIntent(apkPath: String): Result<Intent>
    fun canRequestPackageInstalls(): Boolean
    fun createInstallPermissionIntent(): Intent
    suspend fun dismissUpdateForVersion(versionName: String)
    fun resetStatus()
}
