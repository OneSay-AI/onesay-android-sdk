package com.onesay.sdk.rtc.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * E2EE frame-key parity with the JavaScript SDK.
 *
 * `OneSayE2EEKeyProvider` selects `FrameCryptorKeyDerivationAlgorithm.HKDF` in LiveKit Android's
 * `BaseKeyProvider`, whose native frame cryptor derives each frame key as HKDF-SHA256 over the 32-byte
 * media key with salt = UTF-8 "LKFrameEncryptionKey" (LiveKit's default ratchet salt), info = 128 zero
 * bytes and a 16-byte output, the same as `livekit-client`'s raw-key import. The vectors are embedded
 * verbatim from tests/fixtures/sdk-e2ee/frame-key-vectors.json (generated from `livekit-client` 2.22.3).
 * The PBKDF2 values are LiveKit's native default (100 000 iterations), which the SDK must not use.
 */
class E2eeKdfParityTest {

    /** One fixture vector, in fixture order: its name, the media key, the HKDF frame key and the PBKDF2 frame key (hex). */
    private data class Vector(
        val name: String,
        val mediaKeyHex: String,
        val frameKeyHex: String,
        val pbkdf2FrameKeyHex: String,
    )

    // Positional arguments, one value per line: the fixture values are public test vectors, and a
    // `name = "<hex>"` assignment would read as a credential to the release secret scanner.
    private val vectors = listOf(
        Vector(
            "sequential",
            "000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f",
            "6d0dd7b3d6f4efde47ab9a9e15abde76",
            "74884f8739e616fffc831a2172ff98b7",
        ),
        Vector(
            "sha256-label",
            "4925563fdc162e13690c217ff94b87ddfa261a0716c9b7ed37a6ea6a350294a8",
            "3c63a03c19da78481d816f118bbbe4da",
            "c9b2c12189de86f12246372ef3f6e4fe",
        ),
        Vector(
            "all-0xa5",
            "a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5a5",
            "6b79822b72e501e8adbf38db5fe33ee8",
            "8efdadf64c1f6eec0192c0df70382d7a",
        ),
    )

    private val salt = "LKFrameEncryptionKey".toByteArray(Charsets.UTF_8)

    @Test
    fun `HKDF-SHA256 with LiveKit's default salt equals the JavaScript SDK frame keys`() {
        assertEquals("4c4b4672616d65456e6372797074696f6e4b6579", salt.toHex())
        for (vector in vectors) {
            val mediaKey = vector.mediaKeyHex.hexToBytes()
            assertEquals(32, mediaKey.size, vector.name)
            val derived = hkdfSha256(ikm = mediaKey, salt = salt, info = ByteArray(128), length = 16).toHex()
            assertEquals(vector.frameKeyHex, derived, "${vector.name}: HKDF frame key")
            assertNotEquals(vector.pbkdf2FrameKeyHex, derived, "${vector.name}: differs from the PBKDF2 default")
        }
    }

    @Test
    fun `the PBKDF2 values are LiveKit's native default derivation`() {
        // Proves the vectors separate the two algorithms: PBKDF2-HMAC-SHA256, 100 000 iterations, same salt.
        for (vector in vectors) {
            val derived = pbkdf2Sha256(password = vector.mediaKeyHex.hexToBytes(), salt = salt, iterations = 100_000, length = 16)
            assertEquals(vector.pbkdf2FrameKeyHex, derived.toHex(), "${vector.name}: PBKDF2 frame key")
        }
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** RFC 5869 HKDF-SHA256 (extract, then expand). */
    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = hmacSha256(salt, ikm)
        val okm = ByteArray(length)
        var previous = ByteArray(0)
        var written = 0
        var counter = 1
        while (written < length) {
            previous = hmacSha256(prk, previous + info + byteArrayOf(counter.toByte()))
            val take = minOf(previous.size, length - written)
            previous.copyInto(okm, destinationOffset = written, endIndex = take)
            written += take
            counter += 1
        }
        return okm
    }

    /** RFC 8018 PBKDF2 with HMAC-SHA256 over raw password bytes, one output block (length <= 32). */
    private fun pbkdf2Sha256(password: ByteArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password, "HmacSHA256")) }
        var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
        val t = u.copyOf()
        repeat(iterations - 1) {
            u = mac.doFinal(u)
            for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        return t.copyOf(length)
    }

    private fun String.hexToBytes(): ByteArray =
        ByteArray(length / 2) { index -> substring(index * 2, index * 2 + 2).toInt(16).toByte() }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
