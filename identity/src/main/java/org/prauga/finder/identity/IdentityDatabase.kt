// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.identity

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "self")
class SelfEntity(
    @PrimaryKey val id: Int = 0,
    @ColumnInfo(name = "device_id") val deviceId: ByteArray,
    val name: String,
    @ColumnInfo(name = "beacon_secret") val sealedBeaconSecret: ByteArray,
    @ColumnInfo(name = "created_at") val createdAtMillis: Long,
)

@Entity(tableName = "peers")
class PeerEntity(
    @PrimaryKey @ColumnInfo(name = "device_id") val deviceIdHex: String,
    val name: String,
    @ColumnInfo(name = "app_version") val appVersion: String,
    @ColumnInfo(name = "static_key") val staticPublicKey: ByteArray,
    @ColumnInfo(name = "beacon_secret") val sealedBeaconSecret: ByteArray,
    @ColumnInfo(name = "paired_at") val pairedAtMillis: Long,
)

/** Where this phone was when it heard a paired phone; location is null without permission. */
@Entity(tableName = "last_seen", indices = [Index("device_id")])
class LastSeenEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "device_id") val deviceIdHex: String,
    @ColumnInfo(name = "seen_at") val seenAtMillis: Long,
    val latitude: Double?,
    val longitude: Double?,
    @ColumnInfo(name = "accuracy_m") val accuracyMetres: Float?,
    val rssi: Int,
)

/** A location a paired phone reported about itself over the internet; one row per event. */
@Entity(
    tableName = "reports",
    indices = [Index("device_id"), Index(value = ["event_id"], unique = true)],
)
class ReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "device_id") val deviceIdHex: String,
    @ColumnInfo(name = "event_id") val eventId: String,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyMetres: Int,
    @ColumnInfo(name = "taken_at") val takenAtSeconds: Long,
    val battery: Int?,
)

@Dao
interface SelfDao {
    @Query("SELECT * FROM self WHERE id = 0") suspend fun self(): SelfEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSelf(self: SelfEntity)

    @Query("UPDATE self SET name = :name WHERE id = 0") suspend fun renameSelf(name: String)

    @Query("DELETE FROM self") suspend fun removeSelf()
}

@Dao
interface PeerDao {

    @Query("SELECT * FROM peers ORDER BY paired_at") fun peers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers") suspend fun peerList(): List<PeerEntity>

    @Query("SELECT * FROM peers WHERE device_id = :deviceIdHex")
    suspend fun peer(deviceIdHex: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPeer(peer: PeerEntity)

    @Query("UPDATE peers SET name = :name WHERE device_id = :deviceIdHex")
    suspend fun renamePeer(deviceIdHex: String, name: String)

    @Query("DELETE FROM peers WHERE device_id = :deviceIdHex")
    suspend fun removePeer(deviceIdHex: String)

    @Query("DELETE FROM peers") suspend fun removeAllPeers()
}

@Dao
interface LastSeenDao {
    @Query("SELECT * FROM last_seen WHERE device_id = :deviceIdHex ORDER BY seen_at DESC")
    fun lastSeen(deviceIdHex: String): Flow<List<LastSeenEntity>>

    @Query("SELECT * FROM last_seen WHERE device_id = :deviceIdHex ORDER BY seen_at DESC LIMIT 1")
    suspend fun newestSeen(deviceIdHex: String): LastSeenEntity?

    @Query(
        "SELECT * FROM last_seen AS s WHERE seen_at = " +
            "(SELECT MAX(seen_at) FROM last_seen WHERE device_id = s.device_id)"
    )
    fun newestSeenPerPeer(): Flow<List<LastSeenEntity>>

    @Insert suspend fun addSeen(entry: LastSeenEntity)

    @Query("DELETE FROM last_seen WHERE id = :id") suspend fun removeSeen(id: Long)

    @Query("DELETE FROM last_seen WHERE seen_at < :before")
    suspend fun removeSeenBefore(before: Long)

    @Query("DELETE FROM last_seen WHERE device_id = :deviceIdHex")
    suspend fun removeSeenFor(deviceIdHex: String)

    @Query("DELETE FROM last_seen") suspend fun removeAllSeen()
}

@Dao
interface ReportDao {
    @Query("SELECT * FROM reports WHERE device_id = :deviceIdHex ORDER BY taken_at DESC")
    fun reports(deviceIdHex: String): Flow<List<ReportEntity>>

    @Query(
        "SELECT * FROM reports AS r WHERE taken_at = " +
            "(SELECT MAX(taken_at) FROM reports WHERE device_id = r.device_id)"
    )
    fun newestReportPerPeer(): Flow<List<ReportEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addReport(report: ReportEntity): Long

    @Query("DELETE FROM reports WHERE taken_at < :beforeSeconds")
    suspend fun removeReportsBefore(beforeSeconds: Long)

    @Query("DELETE FROM reports WHERE device_id = :deviceIdHex")
    suspend fun removeReportsFor(deviceIdHex: String)

    @Query("DELETE FROM reports") suspend fun removeAllReports()
}

@Database(
    entities = [SelfEntity::class, PeerEntity::class, LastSeenEntity::class, ReportEntity::class],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class IdentityDatabase : RoomDatabase() {
    abstract fun selfDao(): SelfDao

    abstract fun peerDao(): PeerDao

    abstract fun lastSeenDao(): LastSeenDao

    abstract fun reportDao(): ReportDao

    companion object {
        fun create(context: Context): IdentityDatabase =
            Room.databaseBuilder(context, IdentityDatabase::class.java, "identity.db").build()

        fun inMemory(context: Context): IdentityDatabase =
            Room.inMemoryDatabaseBuilder(context, IdentityDatabase::class.java).build()
    }
}
