// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.identity

import android.content.Context
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.prauga.finder.noise.Dh25519
import org.prauga.finder.pairing.PairedPeer
import org.prauga.finder.pairing.PeerInfo

/** This phone as its peers know it. */
data class SelfIdentity(val deviceId: ByteArray, val name: String) {
    override fun equals(other: Any?): Boolean =
        other is SelfIdentity && deviceId.contentEquals(other.deviceId) && name == other.name

    override fun hashCode(): Int = 31 * deviceId.contentHashCode() + name.hashCode()
}

/** Where this phone was when it last heard a paired phone. */
data class LastSeen(
    val seenAtMillis: Long,
    val latitude: Double?,
    val longitude: Double?,
    val accuracyMetres: Float?,
    val rssi: Int,
)

/** A location a paired phone reported about itself over the internet. */
data class Report(
    val eventId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Int,
    val takenAtSeconds: Long,
    val batteryPercent: Int?,
)

/** A paired phone, without its secret. */
data class Peer(
    val deviceIdHex: String,
    val name: String,
    val appVersion: String,
    val pairedAtMillis: Long,
)

/**
 * The phone's keys and its paired phones. Beacon secrets are stored sealed under a Keystore key and
 * only opened in memory when needed.
 */
class IdentityRepository
private constructor(
    private val peerDao: PeerDao,
    private val selfDao: SelfDao,
    private val selfStore: SelfStore,
    private val history: RoomPeerHistory,
    private val clock: () -> Long,
    private val io: CoroutineDispatcher,
    private val staticAlias: String,
    private val boxAlias: String,
) : PeerHistory by history {
    constructor(
        database: IdentityDatabase,
        defaultName: () -> String,
        clock: () -> Long = System::currentTimeMillis,
        io: CoroutineDispatcher = Dispatchers.IO,
        staticAlias: String = STATIC_ALIAS,
        boxAlias: String = BOX_ALIAS,
        random: SecureRandom = SecureRandom(),
    ) : this(
        peerDao = database.peerDao(),
        selfDao = database.selfDao(),
        selfStore =
            SelfStore(database.selfDao(), defaultName, clock, random, staticAlias, boxAlias),
        history = RoomPeerHistory(database.lastSeenDao(), database.reportDao(), io),
        clock = clock,
        io = io,
        staticAlias = staticAlias,
        boxAlias = boxAlias,
    )

    private val box: SecretBox
        get() = SecretBox.getOrCreate(boxAlias)

    val peers: Flow<List<Peer>> =
        peerDao.peers().map { list ->
            list.map { Peer(it.deviceIdHex, it.name, it.appVersion, it.pairedAtMillis) }
        }

    suspend fun self(): SelfIdentity =
        withContext(io) { selfStore.get().let { SelfIdentity(it.deviceId, it.name) } }

    suspend fun staticKey(): Dh25519 =
        withContext(io) { KeystoreStaticKey.getOrCreate(staticAlias) }

    suspend fun beaconSecret(): ByteArray =
        withContext(io) {
            val self = selfStore.get()
            box.open(self.sealedBeaconSecret, SelfStore.SELF_LABEL + self.deviceId)
        }

    suspend fun peerInfo(appVersion: String): PeerInfo {
        val self = self()
        return PeerInfo(self.deviceId, self.name, appVersion)
    }

    suspend fun renameSelf(name: String) =
        withContext(io) {
            selfStore.get()
            selfDao.renameSelf(name.trim().take(PeerInfo.MAX_TEXT))
        }

    /** Stores a newly paired phone, replacing an earlier pairing with the same phone. */
    suspend fun addPeer(paired: PairedPeer) =
        withContext(io) {
            val id = paired.info.deviceId.toHex()
            peerDao.putPeer(
                PeerEntity(
                    deviceIdHex = id,
                    name = paired.info.name,
                    appVersion = paired.info.appVersion,
                    staticPublicKey = paired.staticPublicKey,
                    sealedBeaconSecret =
                        box.seal(paired.beaconSecret, PEER_LABEL + paired.info.deviceId),
                    pairedAtMillis = clock(),
                )
            )
        }

    /** Each paired phone's static public key by device ID. */
    suspend fun peerStaticKeys(): Map<String, ByteArray> =
        withContext(io) { peerDao.peerList().associate { it.deviceIdHex to it.staticPublicKey } }

    /** Each paired phone's beacon secret by device ID, opened for deriving its identifiers. */
    suspend fun peerSecrets(): Map<String, ByteArray> =
        withContext(io) {
            peerDao.peerList().associate {
                it.deviceIdHex to
                    box.open(it.sealedBeaconSecret, PEER_LABEL + it.deviceIdHex.hexToBytes())
            }
        }

    suspend fun renamePeer(deviceIdHex: String, name: String) =
        withContext(io) { peerDao.renamePeer(deviceIdHex, name.trim().take(PeerInfo.MAX_TEXT)) }

    suspend fun removePeer(deviceIdHex: String) =
        withContext(io) {
            history.removeFor(deviceIdHex)
            peerDao.removePeer(deviceIdHex)
        }

    /** Forgets every paired phone and creates new keys and a new beacon secret. */
    suspend fun reset() =
        withContext(io) {
            selfStore.clear {
                history.clear()
                peerDao.removeAllPeers()
            }
        }

    companion object {
        const val BEACON_SECRET_SIZE = 32
        const val LAST_SEEN_DAYS = 7L

        fun create(context: Context, defaultName: () -> String): IdentityRepository =
            IdentityRepository(IdentityDatabase.create(context), defaultName)

        private const val STATIC_ALIAS = "finder-static"
        private const val BOX_ALIAS = "finder-box"
        private val PEER_LABEL = "peer".toByteArray()
    }
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

internal fun String.hexToBytes(): ByteArray =
    ByteArray(length / 2) { substring(2 * it, 2 * it + 2).toInt(HEX_RADIX).toByte() }

private const val HEX_RADIX = 16
