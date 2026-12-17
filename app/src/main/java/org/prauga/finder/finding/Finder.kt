// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.finding

import android.bluetooth.BluetoothDevice
import android.os.SystemClock
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.prauga.finder.bluetooth.DiagnosticEvent
import org.prauga.finder.bluetooth.DiagnosticsLog
import org.prauga.finder.bluetooth.DiscoveryController
import org.prauga.finder.bluetooth.NearbyKey
import org.prauga.finder.bluetooth.gatt.GattMessageClient
import org.prauga.finder.bluetooth.gatt.MessageLink
import org.prauga.finder.bluetooth.protocol.TemporaryId
import org.prauga.finder.identity.IdentityRepository

sealed interface FindState {
    data object Working : FindState

    data class Verified(val atElapsedMillis: Long) : FindState

    data object Ringing : FindState

    data object RingStopped : FindState

    data class Failed(val reason: Reason) : FindState

    enum class Reason {
        NOT_NEARBY,
        UNREACHABLE,
        NOT_VERIFIED,
        REFUSED,
    }
}

/** Connects to a nearby paired phone to verify it or make it ring. */
class Finder(
    private val scope: CoroutineScope,
    private val discovery: DiscoveryController,
    private val identity: IdentityRepository,
    private val client: GattMessageClient,
    private val log: DiagnosticsLog,
) {
    private val _states = MutableStateFlow<Map<String, FindState>>(emptyMap())
    val states: StateFlow<Map<String, FindState>> = _states.asStateFlow()

    fun verify(deviceIdHex: String) = run(deviceIdHex, Command.Ping)

    fun ring(deviceIdHex: String) = run(deviceIdHex, Command.Ring(RING_SECONDS))

    fun stopRing(deviceIdHex: String) = run(deviceIdHex, Command.StopRing)

    private fun run(deviceIdHex: String, command: Command) {
        if (_states.value[deviceIdHex] == FindState.Working) return
        set(deviceIdHex, FindState.Working)
        scope.launch {
            val result = session(deviceIdHex, command)
            set(deviceIdHex, result)
            if (result == FindState.Ringing) {
                delay(RING_SECONDS.seconds)
                if (_states.value[deviceIdHex] == FindState.Ringing) {
                    set(deviceIdHex, FindState.RingStopped)
                }
            }
        }
    }

    private suspend fun session(deviceIdHex: String, command: Command): FindState {
        val nearby = discovery.nearby.value.firstOrNull { it.key == NearbyKey.Peer(deviceIdHex) }
        val device = nearby?.device
        val peerKey = identity.peerStaticKeys()[deviceIdHex]
        if (nearby == null || device == null || peerKey == null) {
            return FindState.Failed(FindState.Reason.NOT_NEARBY)
        }
        return connect(device)?.let { link ->
            try {
                exchange(link, peerKey, nearby.advertisedId, command)
            } finally {
                link.close()
            }
        } ?: FindState.Failed(FindState.Reason.UNREACHABLE)
    }

    private suspend fun connect(device: BluetoothDevice): MessageLink? =
        try {
            client.connect(
                device,
                FindingProtocol.SERVICE_UUID,
                FindingProtocol.MESSAGE_CHARACTERISTIC_UUID,
            )
        } catch (e: IOException) {
            log.add(DiagnosticEvent.Kind.ERROR, "Finding connect: ${e.message}")
            null
        } catch (_: TimeoutCancellationException) {
            log.add(DiagnosticEvent.Kind.ERROR, "Finding connect timed out")
            null
        }

    private suspend fun exchange(
        link: MessageLink,
        peerKey: ByteArray,
        advertisedId: TemporaryId,
        command: Command,
    ): FindState =
        try {
            val reply =
                withTimeout(ANSWER_TIMEOUT_MILLIS) {
                    FindingClient.open(link, identity.staticKey(), peerKey, advertisedId)
                        .request(command)
                }
            log.add(DiagnosticEvent.Kind.SCANNER, "Paired phone answered $command with $reply")
            when {
                reply != Reply.OK -> FindState.Failed(FindState.Reason.REFUSED)
                command is Command.Ring -> FindState.Ringing
                command == Command.StopRing -> FindState.RingStopped
                else -> FindState.Verified(SystemClock.elapsedRealtime())
            }
        } catch (e: FindingException) {
            log.add(DiagnosticEvent.Kind.ERROR, "Finding handshake: ${e.message}")
            FindState.Failed(FindState.Reason.NOT_VERIFIED)
        } catch (_: TimeoutCancellationException) {
            log.add(DiagnosticEvent.Kind.ERROR, "Paired phone did not answer")
            FindState.Failed(FindState.Reason.NOT_VERIFIED)
        } catch (e: IOException) {
            log.add(DiagnosticEvent.Kind.ERROR, "Finding link: ${e.message}")
            FindState.Failed(FindState.Reason.UNREACHABLE)
        }

    private fun set(deviceIdHex: String, state: FindState) {
        _states.update { it + (deviceIdHex to state) }
    }

    companion object {
        const val RING_SECONDS = 30

        /** A phone that does not accept us closes without answering; do not wait forever. */
        private const val ANSWER_TIMEOUT_MILLIS = 10_000L
    }
}
