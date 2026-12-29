package com.bowlof.lightchecker.data.update

import android.content.Context
import com.bowlof.lightchecker.BuildConfig
import com.bowlof.lightchecker.di.IoDispatcher
import com.bowlof.lightchecker.domain.model.AppUpdateInfo
import com.bowlof.lightchecker.domain.repository.AppUpdateRepository
import com.bowlof.lightchecker.domain.repository.UpdateCheckResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

internal class RemoteStream(
    val contentLength: Long,
    val inputStream: InputStream,
    private val onClose: () -> Unit,
) : Closeable {
    override fun close() {
        runCatching { inputStream.close() }
            .onFailure { Timber.d(it, "Failed to close update input stream") }
        runCatching { onClose() }
            .onFailure { Timber.d(it, "Failed to close update connection") }
    }
}

@Singleton
class AppUpdateRepositoryImpl internal constructor(
    private val context: Context,
    private val updatePreferences: AppUpdatePreferences,
    private val ioDispatcher: CoroutineDispatcher,
    private val manifestUrl: String,
    private val currentVersionCode: Int,
    private val nowMillisProvider: () -> Long,
    private val streamOpener: (String) -> RemoteStream,
) : AppUpdateRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        updatePreferences: AppUpdatePreferences,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ) : this(
        context = context,
        updatePreferences = updatePreferences,
        ioDispatcher = ioDispatcher,
        manifestUrl = BuildConfig.UPDATE_MANIFEST_URL,
        currentVersionCode = BuildConfig.VERSION_CODE,
        nowMillisProvider = System::currentTimeMillis,
        streamOpener = ::openHttpsStream,
    )

    private val checkMutex = Mutex()
    private val downloadMutex = Mutex()

    override suspend fun checkIfDue(): Result<UpdateCheckResult?> = checkMutex.withLock {
        val lastCheck = updatePreferences.getLastCheckAtMillis()
        val now = nowMillisProvider()
        if (lastCheck > 0L && now - lastCheck < CHECK_INTERVAL_MS) {
            return@withLock Result.success(null)
        }
        checkNowInternal()
    }

    override suspend fun checkNow(): Result<UpdateCheckResult> = checkMutex.withLock {
        checkNowInternal()
    }

    private suspend fun checkNowInternal(): Result<UpdateCheckResult> = withContext(ioDispatcher) {
        runCatching {
            val json = streamOpener(manifestUrl).use { remote ->
                remote.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }
            val info = parseManifest(json)
            updatePreferences.setLastCheckAtMillis(nowMillisProvider())
            if (info.versionCode > currentVersionCode) {
                UpdateCheckResult.Available(info)
            } else {
                UpdateCheckResult.UpToDate
            }
        }
    }

    override suspend fun downloadAndVerifyApk(
        info: AppUpdateInfo,
        onProgress: (Float) -> Unit,
    ): Result<File> = downloadMutex.withLock {
        withContext(ioDispatcher) {
            runCatching {
                require(info.apkUrl.startsWith("https://")) { "APK URL must use HTTPS" }
                val expectedHash = info.sha256.trim().lowercase()
                require(SHA256_REGEX.matches(expectedHash)) { "Invalid SHA-256 checksum in manifest" }

                val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
                val targetFile = File(updatesDir, "lightchecker-${info.versionCode}.apk")
                if (targetFile.exists() && sha256Hex(targetFile) == expectedHash) {
                    onProgress(1f)
                    return@runCatching targetFile
                }

                val tempFile = File(updatesDir, "lightchecker-${info.versionCode}.apk.tmp")
                tempFile.delete()
                downloadToTempAndVerify(info.apkUrl, tempFile, expectedHash, onProgress)

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                targetFile
            }
        }
    }

    private suspend fun downloadToTempAndVerify(
        apkUrl: String,
        tempFile: File,
        expectedHash: String,
        onProgress: (Float) -> Unit,
    ) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            streamOpener(apkUrl).use { remote ->
                tempFile.outputStream().use { output ->
                    copyStreamWithDigest(remote, output, digest, onProgress)
                }
            }

            val actualHash = digest.digest().toHexString()
            if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                throw SecurityException("SHA-256 verification failed: expected=$expectedHash actual=$actualHash")
            }
            onProgress(1f)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private suspend fun copyStreamWithDigest(
        remote: RemoteStream,
        output: OutputStream,
        digest: MessageDigest,
        onProgress: (Float) -> Unit,
    ) {
        val totalBytes = remote.contentLength
        var downloaded = 0L
        var lastReportedPercent = -1
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)

        if (totalBytes <= 0L) onProgress(-1f) else onProgress(0f)

        while (true) {
            currentCoroutineContext().ensureActive()
            val read = remote.inputStream.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
            digest.update(buffer, 0, read)
            downloaded += read
            lastReportedPercent = emitProgressIfChanged(
                downloaded = downloaded,
                totalBytes = totalBytes,
                lastReportedPercent = lastReportedPercent,
                onProgress = onProgress,
            )
        }
        output.flush()
    }

    private fun emitProgressIfChanged(
        downloaded: Long,
        totalBytes: Long,
        lastReportedPercent: Int,
        onProgress: (Float) -> Unit,
    ): Int {
        if (totalBytes <= 0L) return lastReportedPercent
        val percent = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
        if (percent == lastReportedPercent) return lastReportedPercent
        onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
        return percent
    }

    override suspend fun cleanupOldApks() {
        withContext(ioDispatcher) {
            val updatesDir = File(context.cacheDir, UPDATES_DIR_NAME)
            if (!updatesDir.exists()) return@withContext
            updatesDir.listFiles()?.forEach { file ->
                if (file.isFile && !file.delete()) {
                    Timber.w("Failed to delete cached update file: %s", file.name)
                }
            }
        }
    }

    internal fun parseManifest(json: String): AppUpdateInfo {
        val root = JSONObject(json)
        val versionCode = root.getInt("versionCode")
        val versionName = root.getString("versionName").trim()
        val apkUrl = root.getString("apkUrl").trim()
        val sha256 = root.getString("sha256").trim().lowercase()
        val changelog = root.optString("changelog", "").trim()

        require(versionCode > 0) { "Invalid versionCode=$versionCode" }
        require(versionName.isNotEmpty()) { "Empty versionName" }
        require(apkUrl.startsWith("https://")) { "apkUrl must use HTTPS" }
        require(SHA256_REGEX.matches(sha256)) { "Invalid sha256 format" }

        return AppUpdateInfo(
            versionCode = versionCode,
            versionName = versionName,
            apkUrl = apkUrl,
            sha256 = sha256,
            changelog = changelog,
        )
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHexString()
    }

    private fun ByteArray.toHexString(): String =
        joinToString(separator = "") { byte -> "%02x".format(byte) }

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val NETWORK_TIMEOUT_MS = 10_000
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val SHA256_REGEX = Regex("^[0-9a-fA-F]{64}$")

        private fun openHttpsStream(urlString: String): RemoteStream {
            var currentUrl = URI.create(urlString).toURL()
            require(currentUrl.protocol.equals("https", ignoreCase = true)) {
                "Only HTTPS URLs are allowed"
            }
            var redirectsLeft = MAX_REDIRECTS
            while (redirectsLeft >= 0) {
                redirectsLeft--
                val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = NETWORK_TIMEOUT_MS
                    readTimeout = NETWORK_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("Accept", "application/json, application/vnd.android.package-archive")
                }
                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    val location = conn.getHeaderField("Location").orEmpty()
                    conn.disconnect()
                    require(location.isNotBlank()) { "Redirect without Location header" }
                    val nextUrl = currentUrl.toURI().resolve(location).toURL()
                    require(nextUrl.protocol.equals("https", ignoreCase = true)) {
                        "Unsafe redirect protocol: ${nextUrl.protocol}"
                    }
                    currentUrl = nextUrl
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    conn.disconnect()
                    throw IOException("HTTP $code for $currentUrl")
                }
                return RemoteStream(
                    contentLength = conn.contentLengthLong,
                    inputStream = conn.inputStream,
                    onClose = { conn.disconnect() },
                )
            }
            throw IOException("Too many redirects for $urlString")
        }
    }
}
