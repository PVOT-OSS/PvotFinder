// SPDX-FileCopyrightText: 2026 Saalim Quadri <danascape@gmail.com>
// SPDX-License-Identifier: AGPL-3.0-or-later

package org.prauga.finder.nostr

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import org.prauga.finder.nostr.Secp256k1.G
import org.prauga.finder.nostr.Secp256k1.N
import org.prauga.finder.nostr.Secp256k1.P

/**
 * BIP-340 Schnorr signatures on secp256k1, as Nostr uses them.
 *
 * Not constant time: only for throwaway keys made for a single event, which have nothing to leak.
 */
object Schnorr {
    private const val KEY_SIZE = 32
    private const val SIGNATURE_SIZE = 2 * KEY_SIZE

    /** A new private key, 32 bytes. */
    fun newPrivateKey(random: SecureRandom = SecureRandom()): ByteArray {
        while (true) {
            val key = ByteArray(KEY_SIZE).also(random::nextBytes)
            val d = BigInteger(1, key)
            if (d.signum() > 0 && d < N) return key
        }
    }

    /** The 32-byte x-only public key for [privateKey]. */
    fun publicKey(privateKey: ByteArray): ByteArray {
        val d = scalar(privateKey)
        return bytes32(Secp256k1.multiplyG(d).x)
    }

    fun sign(
        privateKey: ByteArray,
        message: ByteArray,
        auxRand: ByteArray = ByteArray(KEY_SIZE).also(SecureRandom()::nextBytes),
    ): ByteArray {
        require(auxRand.size == KEY_SIZE)
        val d0 = scalar(privateKey)
        val publicPoint = Secp256k1.multiplyG(d0)
        val d = if (publicPoint.y.testBit(0)) N - d0 else d0
        val masked = xor(bytes32(d), taggedHash("BIP0340/aux", auxRand))
        val px = bytes32(publicPoint.x)
        val k0 = BigInteger(1, taggedHash("BIP0340/nonce", masked + px + message)).mod(N)
        require(k0.signum() != 0) { "Nonce is zero" }
        val r = Secp256k1.multiplyG(k0)
        val k = if (r.y.testBit(0)) N - k0 else k0
        val rx = bytes32(r.x)
        val e = BigInteger(1, taggedHash("BIP0340/challenge", rx + px + message)).mod(N)
        return rx + bytes32(k.add(e.multiply(d)).mod(N))
    }

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val point =
            if (publicKey.size == KEY_SIZE && signature.size == SIGNATURE_SIZE) {
                Secp256k1.liftX(BigInteger(1, publicKey))
            } else {
                null
            }
        return point != null && verify(point, publicKey, message, signature)
    }

    private fun verify(
        point: Secp256k1.Point,
        publicKey: ByteArray,
        message: ByteArray,
        signature: ByteArray,
    ): Boolean {
        val rBytes = signature.copyOfRange(0, KEY_SIZE)
        val r = BigInteger(1, rBytes)
        val s = BigInteger(1, signature.copyOfRange(KEY_SIZE, SIGNATURE_SIZE))
        if (r >= P || s >= N) return false
        val e = BigInteger(1, taggedHash("BIP0340/challenge", rBytes + publicKey + message)).mod(N)
        val result = Secp256k1.add(Secp256k1.multiply(G, s), Secp256k1.multiply(point, N - e))
        return result != null && !result.y.testBit(0) && result.x == r
    }

    private fun scalar(privateKey: ByteArray): BigInteger {
        require(privateKey.size == KEY_SIZE) { "Private key must be 32 bytes" }
        val d = BigInteger(1, privateKey)
        require(d.signum() > 0 && d < N) { "Private key out of range" }
        return d
    }

    internal fun taggedHash(tag: String, data: ByteArray): ByteArray {
        val tagHash = MessageDigest.getInstance("SHA-256").digest(tag.toByteArray(Charsets.UTF_8))
        return MessageDigest.getInstance("SHA-256").run {
            update(tagHash)
            update(tagHash)
            digest(data)
        }
    }

    private fun bytes32(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return when {
            raw.size == KEY_SIZE -> raw
            raw.size > KEY_SIZE -> raw.copyOfRange(raw.size - KEY_SIZE, raw.size)
            else -> ByteArray(KEY_SIZE - raw.size) + raw
        }
    }

    private fun xor(a: ByteArray, b: ByteArray): ByteArray =
        ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() }
}

/** Affine point arithmetic on secp256k1; `null` is the point at infinity. */
@Suppress("MagicNumber") // The curve's published constants and the textbook point formulas.
internal object Secp256k1 {
    val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    val G =
        Point(
            BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16),
            BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16),
        )
    private val SEVEN = BigInteger.valueOf(7)
    private val THREE = BigInteger.valueOf(3)

    data class Point(val x: BigInteger, val y: BigInteger)

    /** The point with x-coordinate [x] and even y, or null when there is none. */
    fun liftX(x: BigInteger): Point? {
        if (x >= P) return null
        val c = x.modPow(THREE, P).add(SEVEN).mod(P)
        val y = c.modPow(P.add(BigInteger.ONE).shiftRight(2), P)
        return if (y.modPow(BigInteger.TWO, P) == c) Point(x, if (y.testBit(0)) P - y else y)
        else null
    }

    fun add(a: Point?, b: Point?): Point? =
        when {
            a == null -> b
            b == null -> a
            a.x == b.x && a.y != b.y -> null
            else -> addFinite(a, b)
        }

    private fun addFinite(a: Point, b: Point): Point {
        val lambda =
            if (a == b) {
                THREE.multiply(a.x.pow(2))
                    .multiply(BigInteger.TWO.multiply(a.y).modInverse(P))
                    .mod(P)
            } else {
                b.y.subtract(a.y).multiply(b.x.subtract(a.x).modInverse(P)).mod(P)
            }
        val x = lambda.pow(2).subtract(a.x).subtract(b.x).mod(P)
        return Point(x, lambda.multiply(a.x.subtract(x)).subtract(a.y).mod(P))
    }

    /** [k] is in 1 until N here, so k·G is never the point at infinity. */
    fun multiplyG(k: BigInteger): Point = checkNotNull(multiply(G, k)) { "k·G at infinity" }

    fun multiply(point: Point, k: BigInteger): Point? {
        var result: Point? = null
        var addend: Point? = point
        for (i in 0 until k.bitLength()) {
            if (k.testBit(i)) result = add(result, addend)
            addend = add(addend, addend)
        }
        return result
    }
}
