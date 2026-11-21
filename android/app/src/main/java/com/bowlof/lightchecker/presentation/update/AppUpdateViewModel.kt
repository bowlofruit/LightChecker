package com.bowlof.lightchecker.presentation.update

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bowlof.lightchecker.R
import com.bowlof.lightchecker.domain.model.AppUpdateInfo
import com.bowlof.lightchecker.domain.repository.AppUpdateRepository
import com.bowlof.lightchecker.domain.repository.UpdateCheckResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import javax.inject.Inject

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(val progress: Float) : UpdateDownloadState
    data class ReadyToInstall(val apkFile: File) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val isDialogVisible: Boolean = false,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
)

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val updateRepository: AppUpdateRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppUpdateUiState())
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    private val snackbarChannel = Channel<String>(Channel.BUFFERED)
    val snackbarMessages = snackbarChannel.receiveAsFlow()

    private var downloadJob: Job? = null
    private var autoCheckStarted = false

    fun checkIfDue() {
        if (autoCheckStarted) return
        autoCheckStarted = true
        viewModelScope.launch {
            updateRepository.checkIfDue()
                .onSuccess { result ->
                    if (result is UpdateCheckResult.Available) {
                        _uiState.update {
                            it.copy(
                                availableUpdate = result.info,
                                isDialogVisible = true,
                                downloadState = UpdateDownloadState.Idle,
                            )
                        }
                    }
                }
                .onFailure { err ->
                    Timber.d(err, "Background update check failed")
                }
        }
    }

    fun checkNow() {
        if (_uiState.value.isChecking) return
        viewModelScope.launch {
            _uiState.update { it.copy(isChecking = true) }
            updateRepository.checkNow()
                .onSuccess { result ->
                    when (result) {
                        is UpdateCheckResult.Available -> {
                            _uiState.update {
                                it.copy(
                                    isChecking = false,
                                    availableUpdate = result.info,
                                    isDialogVisible = true,
                                    downloadState = UpdateDownloadState.Idle,
                                )
                            }
                        }
                        is UpdateCheckResult.UpToDate -> {
                            _uiState.update { it.copy(isChecking = false) }
                            snackbarChannel.trySend(appContext.getString(R.string.update_up_to_date))
                        }
                    }
                }
                .onFailure { err ->
                    Timber.w(err, "Manual update check failed")
                    _uiState.update { it.copy(isChecking = false) }
                    snackbarChannel.trySend(appContext.getString(R.string.update_check_failed))
                }
        }
    }

    fun showUpdateDialog() {
        if (_uiState.value.availableUpdate == null) return
        _uiState.update { it.copy(isDialogVisible = true) }
    }

    fun startDownload() {
        val info = _uiState.value.availableUpdate ?: return
        if (_uiState.value.downloadState is UpdateDownloadState.Downloading) return

        downloadJob?.cancel()
        downloadJob = viewModelScope.launch {
            _uiState.update { it.copy(downloadState = UpdateDownloadState.Downloading(0f)) }
            updateRepository.downloadAndVerifyApk(info) { progress ->
                _uiState.update { it.copy(downloadState = UpdateDownloadState.Downloading(progress)) }
            }.onSuccess { apkFile ->
                _uiState.update { it.copy(downloadState = UpdateDownloadState.ReadyToInstall(apkFile)) }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                Timber.w(err, "APK download or verification failed")
                val msg = if (err is SecurityException) {
                    appContext.getString(R.string.update_verify_failed)
                } else {
                    appContext.getString(R.string.update_download_failed)
                }
                _uiState.update { it.copy(downloadState = UpdateDownloadState.Error(msg)) }
            }
        }
    }

    fun dismissDialog() {
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                isDialogVisible = false,
                downloadState = UpdateDownloadState.Idle,
            )
        }
    }
}
