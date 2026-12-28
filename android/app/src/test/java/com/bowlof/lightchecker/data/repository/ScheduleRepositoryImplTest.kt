package com.bowlof.lightchecker.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.remote.FirestoreScheduleDataSource
import com.bowlof.lightchecker.data.remote.dto.FirestoreScheduleDto
import com.bowlof.lightchecker.domain.time.KyivTime
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScheduleRepositoryImplTest {

    private lateinit var context: Context
    private lateinit var db: LightCheckerDatabase
    private lateinit var remote: FirestoreScheduleDataSource
    private lateinit var repo: ScheduleRepositoryImpl

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, LightCheckerDatabase::class.java).build()
        remote = mockk()
        repo = ScheduleRepositoryImpl(context, db, remote)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `single refresh with today and tomorrow keeps both days in db`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        val tomorrow = KyivTime.tomorrowYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returns listOf(
            FirestoreScheduleDto(1, 1L, today, listOf(0, 60), null),
            FirestoreScheduleDto(1, 1L, tomorrow, listOf(120, 180), null),
        )
        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertEquals(1, db.outageSlotDao().getSlots("reg1", "q1", today).size)
        assertEquals(1, db.outageSlotDao().getSlots("reg1", "q1", tomorrow).size)
    }

    @Test
    fun `second refresh same day replaces slots`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returnsMany listOf(
            listOf(FirestoreScheduleDto(1, 1L, today, listOf(0, 60), null)),
            listOf(FirestoreScheduleDto(1, 2L, today, listOf(300, 360), null)),
        )
        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertTrue(repo.refreshSchedule("reg1", "q1"))
        val slots = db.outageSlotDao().getSlots("reg1", "q1", today)
        assertEquals(1, slots.size)
        assertEquals(300, slots.first().startMinute)
        assertEquals(360, slots.first().endMinute)
    }

    @Test
    fun `refreshSchedule returns false when version and slots are unchanged`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returns listOf(
            FirestoreScheduleDto(1, 5L, today, listOf(0, 60), null),
        )
        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertFalse(repo.refreshSchedule("reg1", "q1"))
    }

    @Test
    fun `syncIfNewerVersion skips fetch when meta version matches`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        val firstDto = listOf(FirestoreScheduleDto(1, 5L, today, listOf(0, 30), null))
        val secondDto = listOf(FirestoreScheduleDto(1, 99L, today, listOf(30, 60), null))
        coEvery { remote.fetchSchedules(any()) } returns firstDto
        repo.refreshSchedule("r", "q")
        coEvery { remote.fetchSchedules(any()) } returns secondDto
        assertFalse(repo.syncIfNewerVersion("r", "q", 5L, today))
        assertEquals(0, db.outageSlotDao().getSlots("r", "q", today).first().startMinute)
        coVerify(exactly = 1) { remote.fetchSchedules(any()) }
    }

    @Test
    fun `refreshSchedules deduplicates pairs and fetches in parallel`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        val dto1 = listOf(FirestoreScheduleDto(1, 1L, today, listOf(0, 60), null))
        val dto2 = listOf(FirestoreScheduleDto(1, 1L, today, listOf(120, 180), null))
        coEvery { remote.fetchSchedules("r1__q1") } returns dto1
        coEvery { remote.fetchSchedules("r2__q2") } returns dto2

        val changed = repo.refreshSchedules(
            listOf("r1" to "q1", "r1" to "q1", "r2" to "q2"),
        )
        assertTrue(changed)
        coVerify(exactly = 1) { remote.fetchSchedules("r1__q1") }
        coVerify(exactly = 1) { remote.fetchSchedules("r2__q2") }
    }

    @Test
    fun `updating today preserves cached tomorrow and vice versa`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        val tomorrow = KyivTime.tomorrowYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returnsMany listOf(
            listOf(FirestoreScheduleDto(1, 1L, tomorrow, listOf(120, 180), null)),
            listOf(FirestoreScheduleDto(1, 2L, today, listOf(0, 60), null)),
            listOf(FirestoreScheduleDto(1, 3L, tomorrow, listOf(240, 300), null)),
        )

        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertEquals(1, db.outageSlotDao().getSlots("reg1", "q1", today).size)
        assertEquals(120, db.outageSlotDao().getSlots("reg1", "q1", tomorrow).first().startMinute)

        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertEquals(0, db.outageSlotDao().getSlots("reg1", "q1", today).first().startMinute)
        assertEquals(240, db.outageSlotDao().getSlots("reg1", "q1", tomorrow).first().startMinute)
    }

    @Test
    fun `lower remote version does not downgrade cached day`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returnsMany listOf(
            listOf(FirestoreScheduleDto(1, 5L, today, listOf(300, 360), null)),
            listOf(FirestoreScheduleDto(1, 4L, today, listOf(0, 60), null)),
        )

        assertTrue(repo.refreshSchedule("reg1", "q1"))
        assertFalse(repo.refreshSchedule("reg1", "q1"))
        val slots = db.outageSlotDao().getSlots("reg1", "q1", today)
        assertEquals(1, slots.size)
        assertEquals(300, slots.first().startMinute)
        assertEquals(5L, db.syncMetaDao().get("reg1", "q1", today)?.cachedVersion)
    }

    @Test
    fun `syncIfNewerVersion checks cached version per day`() = runTest {
        val today = KyivTime.todayYyyymmdd()
        val tomorrow = KyivTime.tomorrowYyyymmdd()
        coEvery { remote.fetchSchedules(any()) } returnsMany listOf(
            listOf(FirestoreScheduleDto(1, 5L, today, listOf(0, 30), null)),
            listOf(FirestoreScheduleDto(1, 1L, tomorrow, listOf(120, 180), null)),
        )

        assertTrue(repo.refreshSchedule("r", "q"))
        assertTrue(repo.syncIfNewerVersion("r", "q", 1L, tomorrow))
        assertEquals(5L, db.syncMetaDao().get("r", "q", today)?.cachedVersion)
        assertEquals(1L, db.syncMetaDao().get("r", "q", tomorrow)?.cachedVersion)
        coVerify(exactly = 2) { remote.fetchSchedules(any()) }
    }
}
