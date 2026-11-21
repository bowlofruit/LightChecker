package com.bowlof.lightchecker.presentation.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.bowlof.lightchecker.R
import java.io.File
import kotlin.math.roundToInt
import androidx.core.net.toUri

@Composable
fun AppUpdateDialog(
    uiState: AppUpdateUiState,
    onStartDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!uiState.isDialogVisible) return
    val info = uiState.availableUpdate ?: return
    val context = LocalContext.current
    var canInstall by remember {
        mutableStateOf(context.packageManager.canRequestPackageInstalls())
    }
    var autoLaunchedForFile by remember { mutableStateOf<File?>(null) }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        canInstall = context.packageManager.canRequestPackageInstalls()
        val ready = uiState.downloadState as? UpdateDownloadState.ReadyToInstall
        if (canInstall && ready != null) {
            launchApkInstaller(context, ready.apkFile)
        }
    }

    val readyState = uiState.downloadState as? UpdateDownloadState.ReadyToInstall
    LaunchedEffect(readyState?.apkFile, canInstall) {
        val file = readyState?.apkFile ?: return@LaunchedEffect
        if (canInstall && autoLaunchedForFile != file) {
            autoLaunchedForFile = file
            launchApkInstaller(context, file)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_dialog_title, info.versionName)) },
        text = {
            UpdateDialogBody(
                changelog = info.changelog,
                downloadState = uiState.downloadState,
                canInstall = canInstall,
            )
        },
        confirmButton = {
            UpdateDialogConfirmButton(
                downloadState = uiState.downloadState,
                canInstall = canInstall,
                onStartDownload = onStartDownload,
                onInstallOrRequestPermission = { apkFile ->
                    canInstall = context.packageManager.canRequestPackageInstalls()
                    if (canInstall) {
                        launchApkInstaller(context, apkFile)
                    } else {
                        val settingsIntent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            "package:${context.packageName}".toUri(),
                        )
                        unknownSourcesLauncher.launch(settingsIntent)
                    }
                },
            )
        },
        dismissButton = {
            UpdateDialogDismissButton(
                isDownloading = uiState.downloadState is UpdateDownloadState.Downloading,
                onDismiss = onDismiss,
            )
        },
    )
}

@Composable
private fun UpdateDialogBody(
    changelog: String,
    downloadState: UpdateDownloadState,
    canInstall: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (changelog.isNotEmpty()) {
            Text(
                text = changelog,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }

        when (downloadState) {
            is UpdateDownloadState.Downloading -> UpdateDownloadProgress(downloadState.progress)
            is UpdateDownloadState.ReadyToInstall -> UpdateReadyHint(canInstall)
            is UpdateDownloadState.Error -> {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            is UpdateDownloadState.Idle -> Unit
        }
    }
}

@Composable
private fun UpdateDownloadProgress(progress: Float) {
    if (progress >= 0f) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(
                R.string.update_downloading_percent,
                (progress * 100f).roundToInt(),
            ),
            style = MaterialTheme.typography.labelMedium,
        )
    } else {
        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Text(
            text = stringResource(R.string.update_downloading),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun UpdateReadyHint(canInstall: Boolean) {
    val hintRes = if (canInstall) {
        R.string.update_ready_to_install
    } else {
        R.string.update_permission_required
    }
    Text(
        text = stringResource(hintRes),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun UpdateDialogConfirmButton(
    downloadState: UpdateDownloadState,
    canInstall: Boolean,
    onStartDownload: () -> Unit,
    onInstallOrRequestPermission: (File) -> Unit,
) {
    when (downloadState) {
        is UpdateDownloadState.Idle -> {
            Button(onClick = onStartDownload) {
                Text(stringResource(R.string.update_action_download))
            }
        }
        is UpdateDownloadState.Error -> {
            Button(onClick = onStartDownload) {
                Text(stringResource(R.string.update_action_retry))
            }
        }
        is UpdateDownloadState.Downloading -> {
            Button(onClick = {}, enabled = false) {
                Text(stringResource(R.string.update_downloading))
            }
        }
        is UpdateDownloadState.ReadyToInstall -> {
            val labelRes = if (canInstall) {
                R.string.update_action_install
            } else {
                R.string.update_action_allow_and_install
            }
            Button(onClick = { onInstallOrRequestPermission(downloadState.apkFile) }) {
                Text(stringResource(labelRes))
            }
        }
    }
}

@Composable
private fun UpdateDialogDismissButton(
    isDownloading: Boolean,
    onDismiss: () -> Unit,
) {
    val labelRes = if (isDownloading) {
        R.string.update_action_cancel
    } else {
        R.string.update_action_later
    }
    TextButton(onClick = onDismiss) {
        Text(stringResource(labelRes))
    }
}

private fun launchApkInstaller(context: Context, apkFile: File) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        apkFile,
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}
