// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.report

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt
import org.prauga.finder.bluetooth.protocol.RotatingId
import org.prauga.finder.nostr.Event
import org.prauga.finder.nostr.Filter

/** Where a phone says it was, as its paired phones read it. */
data class ReportedLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMetres: Int,
    val takenAtSeconds: Long,
    val batteryPercent: Int?,
)

/**
 * A phone's report of its own location, readable and writable only with its beacon secret
 * (docs/relay.md §1b).
 */
object SelfReport {
    const val KIND = 3971
    const val TAG = "y"
    const val INTERVAL_SECONDS = 30 * 60L
    const val KEEP_SECONDS = 7 * 24 * 60 * 60L

    private const val PLAINTEXT_SIZE = 16
    private const val NONCE_SIZE = 12
    private const val TAG_SIZE = 16
    const val SIZE = NONCE_SIZE + PLAINTEXT_SIZE + TAG_SIZE
    private val LABEL = "PvotFinder self v1".toByteArray(Charsets.US_ASCII)

    fun tag(beaconSecret: ByteArray, period: Long): ByteArray =
        hmac(seed(beaconSecret, period), "tag".toByteArray()).copyOf(TAG_SIZE)

    fun seal(
        beaconSecret: ByteArray,
        period: Long,
        location: ReportedLocation,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        val seed = seed(beaconSecret, period)
        val nonce = ByteArray(NONCE_SIZE).also(random::nextBytes)
        val cipher = cipher()
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(hmac(seed, "key".toByteArray()), "ChaCha20"),
            IvParameterSpec(nonce),
        )
        cipher.updateAAD(hmac(seed, "tag".toByteArray()).copyOf(TAG_SIZE))
        return nonce + cipher.doFinal(LocationCodec.encode(location))
    }

    /** Null when [report] was not made with [beaconSecret] for [period], or is damaged. */
    fun open(beaconSecret: ByteArray, period: Long, report: ByteArray): ReportedLocation? {
        if (report.size != SIZE) return null
        val seed = seed(beaconSecret, period)
        return try {
            val cipher = cipher()
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(hmac(seed, "key".toByteArray()), "ChaCha20"),
                IvParameterSpec(report.copyOf(NONCE_SIZE)),
            )
            cipher.updateAAD(hmac(seed, "tag".toByteArray()).copyOf(TAG_SIZE))
            LocationCodec.decode(cipher.doFinal(report, NONCE_SIZE, report.size - NONCE_SIZE))
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    /** The Nostr event carrying this phone's location at [nowSeconds]. */
    fun event(beaconSecret: ByteArray, nowSeconds: Long, location: ReportedLocation): Event {
        val period = RotatingId.period(nowSeconds)
        return Event.create(
            kind = KIND,
            tags =
                listOf(
                    listOf(TAG, tag(beaconSecret, period).toHex()),
                    listOf("expiration", (nowSeconds + KEEP_SECONDS).toString()),
                ),
            content = Base64.getEncoder().encodeToString(seal(beaconSecret, period, location)),
            createdAt = nowSeconds,
        )
    }

    /**
     * Every tag a phone with [beaconSecret] may have used between [fromSeconds] and [toSeconds].
     */
    fun tags(beaconSecret: ByteArray, fromSeconds: Long, toSeconds: Long): Map<String, Long> =
        (RotatingId.period(fromSeconds)..RotatingId.period(toSeconds)).associateBy {
            tag(beaconSecret, it).toHex()
        }

    fun filter(tagValues: Collection<String>, sinceSeconds: Long): Filter =
        Filter(
            kinds = listOf(KIND),
            tags = mapOf(TAG[0] to tagValues.toList()),
            since = sinceSeconds,
        )

    /** Opens [event] if one of [tagPeriods] (from [tags]) matches it. */
    fun open(
        beaconSecret: ByteArray,
        tagPeriods: Map<String, Long>,
        event: Event,
    ): ReportedLocation? {
        val period =
            event
                .takeIf { it.kind == KIND }
                ?.tagValues(TAG)
                ?.firstNotNullOfOrNull { tagPeriods[it] }
        val report = period?.let { base64OrNull(event.content) }
        return if (period != null && report != null) open(beaconSecret, period, report) else null
    }

    private fun seed(beaconSecret: ByteArray, period: Long): ByteArray {
        require(period in 0..UInt.MAX_VALUE.toLong())
        return hmac(
            beaconSecret,
            LABEL + ByteBuffer.allocate(Int.SIZE_BYTES).putInt(period.toInt()).array(),
        )
    }

    private fun cipher(): Cipher =
        try {
            Cipher.getInstance("ChaCha20-Poly1305")
        } catch (_: GeneralSecurityException) {
            Cipher.getInstance("ChaCha20/Poly1305/NoPadding")
        }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }
}

/**
 * The 16-byte plaintext: version, latitude and longitude in 1e-7 degrees, accuracy, time, battery.
 */
private object LocationCodec {
    private const val VERSION: Byte = 1
    private const val SIZE = 16
    private const val DEGREE_SCALE = 1e7
    private const val MAX_LATITUDE = 90.0
    private const val MAX_LONGITUDE = 180.0
    private const val FULL_BATTERY = 100
    private const val UNKNOWN_BATTERY = 0xFF

    fun encode(location: ReportedLocation): ByteArray =
        ByteBuffer.allocate(SIZE)
            .put(VERSION)
            .putInt((location.latitude * DEGREE_SCALE).roundToInt())
            .putInt((location.longitude * DEGREE_SCALE).roundToInt())
            .putShort(location.accuracyMetres.coerceIn(0, UShort.MAX_VALUE.toInt()).toShort())
            .putInt(location.takenAtSeconds.coerceIn(0, UInt.MAX_VALUE.toLong()).toInt())
            .put((location.batteryPercent?.coerceIn(0, FULL_BATTERY) ?: UNKNOWN_BATTERY).toByte())
            .array()

    fun decode(bytes: ByteArray): ReportedLocation? {
        if (bytes.size != SIZE || bytes[0] != VERSION) return null
        val buffer = ByteBuffer.wrap(bytes, 1, SIZE - 1)
        val latitude = buffer.getInt() / DEGREE_SCALE
        val longitude = buffer.getInt() / DEGREE_SCALE
        val location =
            ReportedLocation(
                latitude = latitude,
                longitude = longitude,
                accuracyMetres = buffer.getShort().toUShort().toInt(),
                takenAtSeconds = buffer.getInt().toUInt().toLong(),
                batteryPercent = buffer.get().toUByte().toInt().takeIf { it <= FULL_BATTERY },
            )
        val valid =
            latitude in -MAX_LATITUDE..MAX_LATITUDE && longitude in -MAX_LONGITUDE..MAX_LONGITUDE
        return location.takeIf { valid }
    }
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

private fun base64OrNull(text: String): ByteArray? =
    try {
        Base64.getDecoder().decode(text)
    } catch (_: IllegalArgumentException) {
        null
    }
