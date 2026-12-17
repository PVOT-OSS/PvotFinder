// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.identity

import java.security.SecureRandom
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.prauga.finder.pairing.PeerInfo

/**
 * This phone's own row, created with a new device ID, static key and beacon secret on first use.
 */
internal class SelfStore(
    private val dao: SelfDao,
    private val defaultName: () -> String,
    private val clock: () -> Long,
    private val random: SecureRandom,
    private val staticAlias: String,
    private val boxAlias: String,
) {
    private val mutex = Mutex()

    suspend fun get(): SelfEntity = mutex.withLock { dao.self() ?: create() }

    /** Runs [first], then deletes this phone's row and keys, with no new row made meanwhile. */
    suspend fun clear(first: suspend () -> Unit) = mutex.withLock {
        first()
        dao.removeSelf()
        KeystoreStaticKey.delete(staticAlias)
        SecretBox.delete(boxAlias)
    }

    private suspend fun create(): SelfEntity {
        val deviceId = ByteArray(PeerInfo.DEVICE_ID_SIZE).also(random::nextBytes)
        val secret = ByteArray(IdentityRepository.BEACON_SECRET_SIZE).also(random::nextBytes)
        KeystoreStaticKey.getOrCreate(staticAlias)
        val entity =
            SelfEntity(
                deviceId = deviceId,
                name = defaultName().take(PeerInfo.MAX_TEXT),
                sealedBeaconSecret =
                    SecretBox.getOrCreate(boxAlias).seal(secret, SELF_LABEL + deviceId),
                createdAtMillis = clock(),
            )
        secret.fill(0)
        dao.putSelf(entity)
        return entity
    }

    companion object {
        val SELF_LABEL = "self".toByteArray()
    }
}
