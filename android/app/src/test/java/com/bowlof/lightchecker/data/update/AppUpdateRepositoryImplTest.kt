package com.bowlof.lightchecker.data.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.bowlof.lightchecker.domain.model.AppUpdateInfo
import com.bowlof.lightchecker.domain.repository.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var prefs: AppUpdatePreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.cacheDir, AppUpdateRepositoryImpl.UPDATES_DIR_NAME).deleteRecursively()
        val dsFile = File(tempFolder.newFolder(), "update_prefs.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create(produceFile = { dsFile })
        prefs = AppUpdatePreferences(dataStore)
    }

    @Test
    fun `checkNow returns Available when remote versionCode is newer`() = runTest {
        val apkBytes = "fake-apk-payload".toByteArray()
        val sha = sha256(apkBytes)
        val manifest = manifestJson(versionCode = 2, versionName = "1.1.0", sha256 = sha)
        val repo = createRepo(currentVersionCode = 1) { streamOf(manifest.toByteArray()) }

        val res = repo.checkNow()
        assertTrue(res.isSuccess)
        val result = res.getOrThrow()
        assertTrue(result is UpdateCheckResult.Available)
        assertEquals("1.1.0", (result as UpdateCheckResult.Available).info.versionName)
    }

    @Test
    fun `checkNow returns UpToDate when remote versionCode equals current`() = runTest {
        val sha = sha256("apk".toByteArray())
        val manifest = manifestJson(versionCode = 3, versionName = "1.2.0", sha256 = sha)
        val repo = createRepo(currentVersionCode = 3) { streamOf(manifest.toByteArray()) }

        val res = repo.checkNow()
        assertEquals(UpdateCheckResult.UpToDate, res.getOrThrow())
    }

    @Test
    fun `checkIfDue skips network within 24 hours of last check`() = runTest {
        var now = 1_000_000L
        var hits = 0
        val sha = sha256("apk".toByteArray())
        val manifest = manifestJson(versionCode = 2, versionName = "1.1.0", sha256 = sha)
        val repo = createRepo(currentVersionCode = 1, nowProvider = { now }) {
            hits++
            streamOf(manifest.toByteArray())
        }

        assertTrue(repo.checkIfDue().getOrThrow() is UpdateCheckResult.Available)
        assertEquals(1, hits)

        now += 60_000L
        assertNull(repo.checkIfDue().getOrThrow())
        assertEquals(1, hits)

        now += AppUpdateRepositoryImpl.CHECK_INTERVAL_MS
        assertTrue(repo.checkIfDue().getOrThrow() is UpdateCheckResult.Available)
        assertEquals(2, hits)
    }

    @Test
    fun `downloadAndVerifyApk verifies sha256 and cleans up on mismatch`() = runTest {
        val validBytes = "valid-release-apk".toByteArray()
        val validSha = sha256(validBytes)
        val info = AppUpdateInfo(
            versionCode = 5,
            versionName = "1.5.0",
            apkUrl = "https://github.com/owner/repo/releases/download/v1.5.0/app.apk",
            sha256 = validSha,
            changelog = "Fixes",
        )

        val badRepo = createRepo(currentVersionCode = 1) { streamOf("tampered".toByteArray()) }
        val badRes = badRepo.downloadAndVerifyApk(info) {}
        assertTrue(badRes.isFailure)
        assertTrue(badRes.exceptionOrNull() is SecurityException)
        val updatesDir = File(context.cacheDir, AppUpdateRepositoryImpl.UPDATES_DIR_NAME)
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty())

        val goodRepo = createRepo(currentVersionCode = 1) { streamOf(validBytes) }
        var lastProgress = 0f
        val goodRes = goodRepo.downloadAndVerifyApk(info) { lastProgress = it }
        assertTrue(goodRes.isSuccess)
        val apkFile = goodRes.getOrThrow()
        assertTrue(apkFile.exists())
        assertEquals(1f, lastProgress, 0.001f)

        goodRepo.cleanupOldApks()
        assertTrue(updatesDir.listFiles().orEmpty().isEmpty())
    }

    private fun createRepo(
        currentVersionCode: Int,
        nowProvider: () -> Long = { 10_000L },
        opener: (String) -> RemoteStream,
    ): AppUpdateRepositoryImpl = AppUpdateRepositoryImpl(
        context = context,
        updatePreferences = prefs,
        ioDispatcher = Dispatchers.IO,
        manifestUrl = "https://github.com/owner/repo/releases/latest/download/version.json",
        currentVersionCode = currentVersionCode,
        nowMillisProvider = nowProvider,
        streamOpener = opener,
    )

    private fun streamOf(bytes: ByteArray): RemoteStream = RemoteStream(
        contentLength = bytes.size.toLong(),
        inputStream = ByteArrayInputStream(bytes),
        onClose = {},
    )

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun manifestJson(versionCode: Int, versionName: String, sha256: String): String =
        """
        {
          "versionCode": $versionCode,
          "versionName": "$versionName",
          "apkUrl": "https://github.com/owner/repo/releases/download/v$versionName/LightChecker-v$versionName.apk",
          "sha256": "$sha256",
          "changelog": "• Стабільність\n• Нові міста"
        }
        """.trimIndent()
}
