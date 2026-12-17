// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.identity

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Where the paired phones have been: heard by this phone, or reported by themselves online. */
interface PeerHistory {
    /** The newest sighting of each paired phone, by device ID. */
    val newestSeen: Flow<Map<String, LastSeen>>

    /** The newest online report of each paired phone, by device ID. */
    val newestReports: Flow<Map<String, Report>>

    /**
     * Newest first: the latest sighting, then one per hour for [IdentityRepository.LAST_SEEN_DAYS]
     * days.
     */
    fun lastSeen(deviceIdHex: String): Flow<List<LastSeen>>

    /**
     * Records a sighting. A sighting in the same hour as the newest one replaces it, so each hour
     * keeps its last sighting; anything older than [IdentityRepository.LAST_SEEN_DAYS] days is
     * dropped.
     */
    suspend fun recordSeen(deviceIdHex: String, seen: LastSeen)

    fun reports(deviceIdHex: String): Flow<List<Report>>

    /**
     * Stores a report once per event, dropping reports older than
     * [IdentityRepository.LAST_SEEN_DAYS] days. Returns false when the event was already stored.
     */
    suspend fun addReport(deviceIdHex: String, report: Report, nowSeconds: Long): Boolean
}

internal class RoomPeerHistory(
    private val seenDao: LastSeenDao,
    private val reportDao: ReportDao,
    private val io: CoroutineDispatcher,
) : PeerHistory {
    private val mutex = Mutex()

    override val newestSeen: Flow<Map<String, LastSeen>> =
        seenDao.newestSeenPerPeer().map { list ->
            list.associate { it.deviceIdHex to it.toLastSeen() }
        }

    override val newestReports: Flow<Map<String, Report>> =
        reportDao.newestReportPerPeer().map { list ->
            list.associate { it.deviceIdHex to it.toReport() }
        }

    override fun lastSeen(deviceIdHex: String): Flow<List<LastSeen>> =
        seenDao.lastSeen(deviceIdHex).map { list -> list.map { it.toLastSeen() } }

    override suspend fun recordSeen(deviceIdHex: String, seen: LastSeen) =
        withContext(io) {
            mutex.withLock {
                val newest = seenDao.newestSeen(deviceIdHex)
                if (newest != null && newest.seenAtMillis / HOUR == seen.seenAtMillis / HOUR) {
                    seenDao.removeSeen(newest.id)
                }
                seenDao.addSeen(
                    LastSeenEntity(
                        deviceIdHex = deviceIdHex,
                        seenAtMillis = seen.seenAtMillis,
                        latitude = seen.latitude,
                        longitude = seen.longitude,
                        accuracyMetres = seen.accuracyMetres,
                        rssi = seen.rssi,
                    )
                )
                seenDao.removeSeenBefore(
                    seen.seenAtMillis - IdentityRepository.LAST_SEEN_DAYS * DAY_MILLIS
                )
            }
        }

    override fun reports(deviceIdHex: String): Flow<List<Report>> =
        reportDao.reports(deviceIdHex).map { list -> list.map { it.toReport() } }

    override suspend fun addReport(deviceIdHex: String, report: Report, nowSeconds: Long): Boolean =
        withContext(io) {
            val row =
                reportDao.addReport(
                    ReportEntity(
                        deviceIdHex = deviceIdHex,
                        eventId = report.eventId,
                        latitude = report.latitude,
                        longitude = report.longitude,
                        accuracyMetres = report.accuracyMetres,
                        takenAtSeconds = report.takenAtSeconds,
                        battery = report.batteryPercent,
                    )
                )
            reportDao.removeReportsBefore(
                nowSeconds - IdentityRepository.LAST_SEEN_DAYS * DAY_SECONDS
            )
            row != -1L
        }

    suspend fun removeFor(deviceIdHex: String) {
        seenDao.removeSeenFor(deviceIdHex)
        reportDao.removeReportsFor(deviceIdHex)
    }

    suspend fun clear() = mutex.withLock {
        seenDao.removeAllSeen()
        reportDao.removeAllReports()
    }

    private companion object {
        const val HOUR = 60 * 60 * 1_000L
        const val DAY_MILLIS = 24 * HOUR
        const val DAY_SECONDS = 24 * 60 * 60L
    }
}

private fun ReportEntity.toReport() =
    Report(eventId, latitude, longitude, accuracyMetres, takenAtSeconds, battery)

private fun LastSeenEntity.toLastSeen() =
    LastSeen(seenAtMillis, latitude, longitude, accuracyMetres, rssi)
