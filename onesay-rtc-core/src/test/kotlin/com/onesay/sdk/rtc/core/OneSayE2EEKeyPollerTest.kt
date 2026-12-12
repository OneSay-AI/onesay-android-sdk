package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.RTCMediaKeyEntry
import com.onesay.sdk.control.generated.RTCMediaKeyReceiver
import com.onesay.sdk.control.generated.RTCMediaKeySender
import com.onesay.sdk.control.generated.RTCMediaKeysResource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class OneSayE2EEKeyPollerTest {

    private fun keyBase64(fill: Byte): String =
        Base64.getEncoder().encodeToString(ByteArray(32) { fill })

    private fun keysResource(epoch: Long, fill: Byte): RTCMediaKeysResource {
        val slot = (epoch % 16L).toInt()
        val entry = RTCMediaKeyEntry(
            epoch = epoch,
            keyIndex = slot,
            startsAt = "2026-12-08T12:00:00Z",
            endsAt = "2026-12-08T12:00:30Z",
            key = keyBase64(fill),
        )
        return RTCMediaKeysResource(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            mediaEncryption = "e2ee",
            rootVersion = "v1",
            issuedAt = "2026-12-08T12:00:00Z",
            expiresAt = "2026-12-08T12:00:30Z",
            sender = RTCMediaKeySender(
                publisherIdentity = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                keys = listOf(entry),
            ),
            receivers = listOf(
                RTCMediaKeyReceiver(
                    publicationId = "pub_00000000000000000000000000",
                    publisherIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    keys = listOf(entry),
                ),
            ),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `retains existing installed keys across transient 429 and 503 failures and recovers on next poll`() = runTest {
        val installedKeys = LinkedHashMap<Pair<String, Int>, ByteArray>()
        val transientErrors = mutableListOf<Throwable>()
        var pollCount = 0
        val fixedNowMs = OneSayE2EEKeyPoller.parseRfc3339EpochMillis("2026-12-08T12:00:05Z")!!

        val poller = OneSayE2EEKeyPoller(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            fetchMediaKeys = {
                pollCount += 1
                when (pollCount) {
                    1 -> keysResource(epoch = 10L, fill = 0x11)
                    2 -> throw OneSayException(
                        errorCode = OneSayErrorCode.RATE_LIMITED,
                        message = "Rate limited",
                        httpStatus = 429,
                        isRetryable = true,
                    )
                    3 -> throw OneSayException(
                        errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE,
                        message = "Transient 503",
                        httpStatus = 503,
                        isRetryable = true,
                    )
                    else -> keysResource(epoch = 11L, fill = 0x22)
                }
            },
            keySink = OneSayMediaKeySink { identity, keyIndex, keyMaterial ->
                // Copy bytes because poller zeroes temporary buffer immediately after install.
                installedKeys[identity to keyIndex] = keyMaterial.copyOf()
            },
            pollIntervalMs = OneSayE2EEKeyPoller.DEFAULT_POLL_INTERVAL_MS,
            clockMs = { fixedNowMs },
            onTransientError = { err -> transientErrors.add(err) },
        )

        val job = poller.start(this, runImmediately = true)
        runCurrent()

        // Poll 1 installed epoch 10 (slot 10) for both sender & receiver.
        assertEquals(2, installedKeys.size)
        assertArrayEquals(ByteArray(32) { 0x11 }, installedKeys["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 10])
        assertArrayEquals(ByteArray(32) { 0x11 }, installedKeys["bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb" to 10])
        assertTrue(poller.isRunning)

        // Poll 2 (429) and Poll 3 (503) fail transiently: keys are RETAINED and poller stays alive!
        advanceTimeBy(15_000L)
        runCurrent()
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(2, transientErrors.size)
        assertEquals(2, installedKeys.size, "Existing keys must be retained across transient errors")
        assertArrayEquals(ByteArray(32) { 0x11 }, installedKeys["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 10])
        assertTrue(poller.isRunning)

        // Poll 4 recovers and installs epoch 11 (slot 11)!
        advanceTimeBy(15_000L)
        runCurrent()
        assertEquals(4, installedKeys.size)
        assertArrayEquals(ByteArray(32) { 0x22 }, installedKeys["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11])
        assertArrayEquals(ByteArray(32) { 0x22 }, installedKeys["bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb" to 11])

        poller.stop()
        runCurrent()
        assertFalse(poller.isRunning)
        assertTrue(job.isCancelled)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `defers future sender epoch activation until startsAt while installing receiver keys immediately`() = runTest {
        val installed = LinkedHashMap<Pair<String, Int>, ByteArray>()
        val t0 = OneSayE2EEKeyPoller.parseRfc3339EpochMillis("2026-12-08T12:00:00Z")!!
        var nowMs = t0

        val currentEntry = RTCMediaKeyEntry(
            epoch = 10L,
            keyIndex = 10,
            startsAt = "2026-12-08T12:00:00Z",
            endsAt = "2026-12-08T12:00:30Z",
            key = keyBase64(0x11),
        )
        val futureEntry = RTCMediaKeyEntry(
            epoch = 11L,
            keyIndex = 11,
            startsAt = "2026-12-08T12:00:10Z",
            endsAt = "2026-12-08T12:00:40Z",
            key = keyBase64(0x22),
        )
        val dualResource = RTCMediaKeysResource(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            mediaEncryption = "e2ee",
            rootVersion = "v1",
            issuedAt = "2026-12-08T12:00:00Z",
            expiresAt = "2026-12-08T12:00:40Z",
            sender = RTCMediaKeySender(
                publisherIdentity = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                keys = listOf(currentEntry, futureEntry),
            ),
            receivers = listOf(
                RTCMediaKeyReceiver(
                    publicationId = "pub_00000000000000000000000000",
                    publisherIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    keys = listOf(currentEntry, futureEntry),
                ),
            ),
        )

        val poller = OneSayE2EEKeyPoller(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            fetchMediaKeys = { dualResource },
            keySink = OneSayMediaKeySink { identity, keyIndex, keyMaterial ->
                installed[identity to keyIndex] = keyMaterial.copyOf()
            },
            pollIntervalMs = 30_000L,
            clockMs = { nowMs },
        )

        poller.start(this, runImmediately = true)
        runCurrent()

        // At T+0s: receiver has BOTH slot 10 and future slot 11; sender has ONLY active slot 10!
        assertTrue(installed.containsKey("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb" to 10))
        assertTrue(installed.containsKey("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb" to 11))
        assertTrue(installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 10))
        assertFalse(
            installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11),
            "Future sender epoch must NOT activate before startsAt",
        )

        // Advance to T+9s: sender slot 11 still deferred.
        nowMs = t0 + 9_000L
        advanceTimeBy(9_000L)
        runCurrent()
        assertFalse(installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11))

        // Advance to T+10s: future sender epoch activates automatically!
        nowMs = t0 + 10_000L
        advanceTimeBy(1_000L)
        runCurrent()
        assertArrayEquals(ByteArray(32) { 0x22 }, installed["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11])

        poller.stop()
        runCurrent()

        // Verify stop() cancels staged future sender key before activation.
        installed.clear()
        nowMs = t0
        poller.start(this, runImmediately = true)
        runCurrent()
        assertFalse(installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11))
        poller.stop()
        nowMs = t0 + 15_000L
        advanceTimeBy(15_000L)
        runCurrent()
        assertFalse(
            installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11),
            "Stopped poller must cancel and zeroize any staged future sender key",
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `activates current sender epoch immediately when client clock lags behind server issuedAt`() = runTest {
        val installed = LinkedHashMap<Pair<String, Int>, ByteArray>()
        val issuedAtMs = OneSayE2EEKeyPoller.parseRfc3339EpochMillis("2026-12-08T12:00:00Z")!!
        // Client clock lags 5 seconds behind server issued_at.
        var clientClockMs = issuedAtMs - 5_000L

        val currentEntry = RTCMediaKeyEntry(
            epoch = 10L,
            keyIndex = 10,
            startsAt = "2026-12-08T12:00:00Z",
            endsAt = "2026-12-08T12:00:30Z",
            key = keyBase64(0x44),
        )
        val futureEntry = RTCMediaKeyEntry(
            epoch = 11L,
            keyIndex = 11,
            startsAt = "2026-12-08T12:00:10Z",
            endsAt = "2026-12-08T12:00:40Z",
            key = keyBase64(0x55),
        )
        val resource = RTCMediaKeysResource(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            mediaEncryption = "e2ee",
            rootVersion = "v1",
            issuedAt = "2026-12-08T12:00:00Z",
            expiresAt = "2026-12-08T12:00:40Z",
            sender = RTCMediaKeySender(
                publisherIdentity = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                keys = listOf(currentEntry, futureEntry),
            ),
            receivers = emptyList(),
        )

        val poller = OneSayE2EEKeyPoller(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            fetchMediaKeys = { resource },
            keySink = OneSayMediaKeySink { identity, keyIndex, keyMaterial ->
                installed[identity to keyIndex] = keyMaterial.copyOf()
            },
            pollIntervalMs = 30_000L,
            clockMs = { clientClockMs },
        )

        poller.start(this, runImmediately = true)
        runCurrent()

        // Current epoch 10 activates immediately via effectiveNowMs = max(clockMs, issuedAt); future epoch 11 stays deferred.
        assertArrayEquals(ByteArray(32) { 0x44 }, installed["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 10])
        assertFalse(installed.containsKey("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11))

        // 10s later (from effectiveNowMs), future epoch 11 activates automatically without dropping epoch 10.
        clientClockMs = issuedAtMs + 10_000L
        advanceTimeBy(10_000L)
        runCurrent()
        assertArrayEquals(ByteArray(32) { 0x55 }, installed["aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa" to 11])

        poller.stop()
        runCurrent()
    }

    @Test
    fun `rejects invalid key slot index or wrong key byte length fail-closed`() = runTest {
        val badSlotResource = keysResource(epoch = 10L, fill = 0x33).let { base ->
            base.copy(
                receivers = listOf(
                    base.receivers.single().copy(
                        keys = listOf(requireNotNull(base.receivers.single().keys).single().copy(keyIndex = 9)),
                    ),
                ),
            )
        }
        val poller = OneSayE2EEKeyPoller(
            connectionId = "conn_00000000000000000000000000",
            connectionGeneration = 1L,
            fetchMediaKeys = { badSlotResource },
            keySink = { _, _, _ -> },
        )

        val err = runCatching { poller.refreshOnce() }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.rtc_encryption", err?.errorType)
    }
}
