// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.bluetooth.protocol

sealed interface DecodeResult {
    data class Valid(val payload: AdvertisementPayload) : DecodeResult

    data class Invalid(val reason: Reason) : DecodeResult

    enum class Reason {
        WRONG_LENGTH,
        UNSUPPORTED_VERSION,
    }
}

object AdvertisementCodec {
    fun encode(payload: AdvertisementPayload): ByteArray =
        byteArrayOf(payload.version.toByte(), payload.flags.toByte()) +
            payload.temporaryId.toByteArray()

    fun decode(data: ByteArray): DecodeResult =
        when {
            data.size != FinderProtocol.PAYLOAD_SIZE ->
                DecodeResult.Invalid(DecodeResult.Reason.WRONG_LENGTH)
            data[0].toUByte().toInt() != FinderProtocol.VERSION ->
                DecodeResult.Invalid(DecodeResult.Reason.UNSUPPORTED_VERSION)
            else ->
                DecodeResult.Valid(
                    AdvertisementPayload(
                        temporaryId = TemporaryId(data.copyOfRange(2, data.size)),
                        version = FinderProtocol.VERSION,
                        flags = data[1].toUByte().toInt(),
                    )
                )
        }
}
