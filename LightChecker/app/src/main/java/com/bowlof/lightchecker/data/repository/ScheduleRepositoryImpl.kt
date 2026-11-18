package com.bowlof.lightchecker.data.repository

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.room.withTransaction
import com.bowlof.lightchecker.data.local.db.LightCheckerDatabase
import com.bowlof.lightchecker.data.local.db.OutageSlotEntity
import com.bowlof.lightchecker.data.local.db.SyncEventEntity
import com.bowlof.lightchecker.data.local.db.SyncHistoryEntity
import com.bowlof.lightchecker.data.local.db.SyncMetaEntity
import com.bowlof.lightchecker.data.local.toDomain
import com.bowlof.lightchecker.data.remote.FirestoreScheduleDataSource
import com.bowlof.lightchecker.data.remote.dto.FirestoreScheduleDto
import com.bowlof.lightchecker.domain.ids.ScheduleDocumentIds
import com.bowlof.lightchecker.domain.model.DaySchedule
import com.bowlof.lightchecker.domain.model.OutageInterval
import com.bowlof.lightchecker.domain.model.SyncException
import com.bowlof.lightchecker.domain.repository.ScheduleRepository
import com.bowlof.lightchecker.domain.time.KyivTime
import com.bowlof.lightchecker.domain.usecase.ValidateSchedulePayload
import com.bowlof.lightchecker.widget.OutageGlanceAppWidget
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.supervisorScope
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScheduleRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LightCheckerDatabase,
    private val remote: FirestoreScheduleDataSource,
) : ScheduleRepository {

    private val outageDao get() = database.outageSlotDao()
    private val syncDao get() = database.syncMetaDao()
    private val historyDao get() = database.syncHistoryDao()
    private val eventDao get() = database.syncEventDao()

    override fun observeIntervals(
        regionId: String,
        queueId: String,
        effectiveDateYyyymmdd: Long,
    ): Flow<List<OutageInterval>> {
        return outageDao.observeSlots(regionId, queueId, effectiveDateYyyymmdd)
            .map { list -> list.map { it.toDomain() } }
    }

    override fun observeDaySchedule(
        regionId: String,
        queueId: String,
        effectiveDateYyyymmdd: Long,
    ): Flow<DaySchedule> {
        return combine(
            outageDao.observeSlots(regionId, queueId, effectiveDateYyyymmdd)
                .map { list -> list.map { it.toDomain() } },
            syncDao.observeMeta(regionId, queueId, effectiveDateYyyymmdd),
        ) { intervals, meta ->
            DaySchedule(
                effectiveDateYyyymmdd = effectiveDateYyyymmdd,
                cachedVersion = meta?.cachedVersion,
                intervals = intervals,
                lastSyncAtEpochMillis = meta?.lastSyncSuccessAtEpochMillis,
            )
        }.distinctUntilChanged()
    }

    override suspend fun refreshSchedule(regionId: String, queueId: String): Boolean {
        return refreshScheduleInternal(
            regionId = regionId,
            queueId = queueId,
            updateWidget = true,
            pruneLogs = true,
        )
    }

    override suspend fun refreshSchedules(regionQueues: List<Pair<String, String>>): Boolean {
        val distinct = regionQueues.distinct()
        if (distinct.isEmpty()) return false

        val anyChanged = supervisorScope {
            distinct.map { (regionId, queueId) ->
                async {
                    runCatching {
                        refreshScheduleInternal(
                            regionId = regionId,
                            queueId = queueId,
                            updateWidget = false,
                            pruneLogs = false,
                        )
                    }.onFailure { e ->
                        Timber.w(e, "batch refresh failed r=%s q=%s", regionId, queueId)
                    }.getOrDefault(false)
                }
            }.awaitAll().any { it }
        }

        val purged = purgeStaleCacheInternal()
        if (anyChanged) {
            historyDao.pruneOldEntries()
            eventDao.pruneOldEntries()
        }
        if (anyChanged || purged) {
            runCatching { OutageGlanceAppWidget().updateAll(context) }
                .onFailure { Timber.w(it, "glance update") }
        }
        return anyChanged
    }

    private suspend fun refreshScheduleInternal(
        regionId: String,
        queueId: String,
        updateWidget: Boolean,
        pruneLogs: Boolean,
    ): Boolean {
        val dtos = fetchAndValidateSchedules(regionId, queueId)
        if (dtos.isEmpty()) return false

        val syncedDays = dtos.map { it.d }.toSet()
        val oldMetas = dtos.associate { dto -> dto.d to syncDao.get(regionId, queueId, dto.d) }
        val oldSlotsByDay = dtos.associate { dto -> dto.d to outageDao.getSlots(regionId, queueId, dto.d) }

        var anyContentChanged = false
        val changedDtos = mutableListOf<FirestoreScheduleDto>()

        database.withTransaction {
            if (clearStaleWindowDays(regionId, queueId, syncedDays)) {
                anyContentChanged = true
            }
            val nowMillis = System.currentTimeMillis()
            for (dto in dtos) {
                val changed = upsertDaySchedule(
                    regionId = regionId,
                    queueId = queueId,
                    dto = dto,
                    oldMeta = oldMetas[dto.d],
                    oldSlots = oldSlotsByDay[dto.d].orEmpty(),
                    nowMillis = nowMillis,
                )
                if (changed) {
                    anyContentChanged = true
                    changedDtos.add(dto)
                }
            }
        }

        if (changedDtos.isNotEmpty()) {
            recordSyncChanges(regionId, queueId, changedDtos, oldMetas, pruneLogs)
        }

        val purged = updateWidget && purgeStaleCacheInternal()
        if (updateWidget && (anyContentChanged || purged)) {
            runCatching { OutageGlanceAppWidget().updateAll(context) }
                .onFailure { Timber.w(it, "glance update") }
        }
        return anyContentChanged
    }

    private suspend fun fetchAndValidateSchedules(
        regionId: String,
        queueId: String,
    ): List<FirestoreScheduleDto> {
        val docId = ScheduleDocumentIds.firestoreDocumentId(regionId, queueId)
        val dtos = try {
            remote.fetchSchedules(docId)
        } catch (e: FirebaseFirestoreException) {
            Timber.w(e, "firestore fetch")
            throw SyncException.Unknown(e)
        } catch (e: Exception) {
            Timber.w(e, "firestore fetch")
            throw SyncException.Network(e)
        }
        for (dto in dtos) {
            ValidateSchedulePayload.validate(dto.f, dto.v, dto.d, dto.s).getOrThrow()
        }
        return dtos
    }

    private suspend fun clearStaleWindowDays(
        regionId: String,
        queueId: String,
        syncedDays: Set<Long>,
    ): Boolean {
        val window = setOf(KyivTime.todayYyyymmdd(), KyivTime.tomorrowYyyymmdd())
        var clearedAny = false
        for (d in window) {
            if (d in syncedDays) continue
            val hadMeta = syncDao.get(regionId, queueId, d) != null
            val hadSlots = outageDao.getSlots(regionId, queueId, d).isNotEmpty()
            if (hadMeta || hadSlots) {
                clearedAny = true
            }
            outageDao.deleteForDay(regionId, queueId, d)
            syncDao.deleteForDay(regionId, queueId, d)
        }
        return clearedAny
    }

    private suspend fun upsertDaySchedule(
        regionId: String,
        queueId: String,
        dto: FirestoreScheduleDto,
        oldMeta: SyncMetaEntity?,
        oldSlots: List<OutageSlotEntity>,
        nowMillis: Long,
    ): Boolean {
        val newSlots = slotsFromDto(regionId, queueId, dto)
        val versionChanged = oldMeta == null || oldMeta.cachedVersion != dto.v
        val slotsChanged = oldSlots != newSlots
        val contentChanged = versionChanged || slotsChanged

        if (contentChanged) {
            outageDao.deleteForDay(regionId, queueId, dto.d)
            if (newSlots.isNotEmpty()) {
                outageDao.insertAll(newSlots)
            }
        }
        syncDao.upsert(
            SyncMetaEntity(
                regionId = regionId,
                queueId = queueId,
                effectiveDateYyyymmdd = dto.d,
                cachedVersion = dto.v,
                lastSyncSuccessAtEpochMillis = nowMillis,
            ),
        )
        return contentChanged
    }

    private suspend fun recordSyncChanges(
        regionId: String,
        queueId: String,
        changedDtos: List<FirestoreScheduleDto>,
        oldMetas: Map<Long, SyncMetaEntity?>,
        pruneLogs: Boolean,
    ) {
        val cityName = database.savedLocationDao().getAllSnapshot()
            .firstOrNull { it.regionId == regionId }
            ?.cityDisplayName
            .orEmpty()
        val nowMillis = System.currentTimeMillis()
        for (dto in changedDtos) {
            historyDao.insert(
                SyncHistoryEntity(
                    regionId = regionId,
                    queueId = queueId,
                    dateYyyymmdd = dto.d,
                    oldVersion = oldMetas[dto.d]?.cachedVersion,
                    newVersion = dto.v,
                    syncedAtEpochMillis = nowMillis,
                    cityDisplayName = cityName,
                ),
            )
            eventDao.insert(
                SyncEventEntity(
                    timestampMillis = nowMillis,
                    eventType = "SYNC_SUCCESS",
                    regionId = regionId,
                    queueId = queueId,
                    details = "v=${dto.v} day=${dto.d}",
                ),
            )
        }
        if (pruneLogs) {
            historyDao.pruneOldEntries()
            eventDao.pruneOldEntries()
        }
    }

    private fun slotsFromDto(
        regionId: String,
        queueId: String,
        dto: FirestoreScheduleDto,
    ): List<OutageSlotEntity> {
        return buildList {
            var pairIndex = 0
            var i = 0
            while (i + 1 < dto.s.size) {
                add(
                    OutageSlotEntity(
                        regionId = regionId,
                        queueId = queueId,
                        effectiveDateYyyymmdd = dto.d,
                        slotIndex = pairIndex,
                        startMinute = dto.s[i],
                        endMinute = dto.s[i + 1],
                    ),
                )
                pairIndex++
                i += 2
            }
        }
    }

    override suspend fun syncIfNewerVersion(
        regionId: String,
        queueId: String,
        remoteVersion: Long?,
        remoteDay: Long?,
    ): Boolean {
        if (remoteVersion != null && remoteDay != null) {
            val meta = syncDao.get(regionId, queueId, remoteDay)
            if (meta != null && meta.cachedVersion >= remoteVersion) {
                Timber.d("sync skip up-to-date r=$regionId q=$queueId d=$remoteDay v=$remoteVersion")
                eventDao.insert(
                    SyncEventEntity(
                        timestampMillis = System.currentTimeMillis(),
                        eventType = "SYNC_SKIPPED",
                        regionId = regionId,
                        queueId = queueId,
                        details = "cached v=$remoteVersion d=$remoteDay",
                    ),
                )
                return false
            }
        }
        return refreshSchedule(regionId, queueId)
    }

    override suspend fun purgeStaleCache() {
        purgeStaleCacheInternal()
    }

    private suspend fun purgeStaleCacheInternal(): Boolean {
        val today = KyivTime.todayYyyymmdd()
        val deletedSlots = outageDao.deleteOlderThan(today)
        val deletedMeta = syncDao.deleteOlderThan(today)
        return deletedSlots > 0 || deletedMeta > 0
    }
}
