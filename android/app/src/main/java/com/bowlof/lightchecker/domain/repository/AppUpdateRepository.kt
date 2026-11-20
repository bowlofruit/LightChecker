package com.bowlof.lightchecker.domain.repository

import com.bowlof.lightchecker.domain.model.AppUpdateInfo
import java.io.File

sealed interface UpdateCheckResult {
    data class Available(val info: AppUpdateInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
}

interface AppUpdateRepository {

    suspend fun checkIfDue(): Result<UpdateCheckResult?>

    suspend fun checkNow(): Result<UpdateCheckResult>

    suspend fun downloadAndVerifyApk(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit,
    ): Result<File>

    suspend fun cleanupOldApks()
}
