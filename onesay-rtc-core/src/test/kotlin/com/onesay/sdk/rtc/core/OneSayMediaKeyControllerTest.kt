package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.RTCMediaKeyEntry
import com.onesay.sdk.control.generated.RTCMediaKeyGeneration
import com.onesay.sdk.control.generated.RTCMediaKeyReceiver
import com.onesay.sdk.control.generated.RTCMediaKeySender
import com.onesay.sdk.control.generated.RTCMediaKeysResource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class OneSayMediaKeyControllerTest {

    private class RecordingSink : OneSayMediaKeySink {
        val calls = mutableListOf<String>()
        val materials = mutableListOf<ByteArray>()

        override suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray) {
            calls += "install $participantIdentity $keyIndex"
            materials += keyMaterial.copyOf()
        }

        override suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String) {
            calls += "activate $participantIdentity $keyIndex"
        }
    }

    private fun fillFor(identity: String, generation: Long): Byte = ((identity[0].code * 31 + generation.toInt() * 7) and 0x7F).toByte()

    private fun material(identity: String, generation: Long): ByteArray = ByteArray(32) { fillFor(identity, generation) }

    private fun keyBase64(identity: String, generation: Long): String =
        Base64.getEncoder().encodeToString(material(identity, generation))

    private fun currentKey(identity: String, generation: Long, keyIndex: Int = (generation % 16).toInt()) =
        RTCMediaKeyGeneration(keyGeneration = generation, keyIndex = keyIndex, key = keyBase64(identity, generation))

    private fun generationResource(
        senderGeneration: Long?,
        receivers: List<Pair<String, Long>>,
        senderIdentity: String = SENDER,
    ) = RTCMediaKeysResource(
        connectionId = CONNECTION_ID,
        connectionGeneration = 1L,
        mediaEncryption = "e2ee",
        keyModel = "generation",
        rootVersion = "v1",
        issuedAt = ISSUED_AT,
        sender = senderGeneration?.let {
            RTCMediaKeySender(publisherIdentity = senderIdentity, currentKey = currentKey(senderIdentity, it))
        },
        receivers = receivers.map { (identity, generation) ->
            RTCMediaKeyReceiver(publisherIdentity = identity, currentKey = currentKey(identity, generation))
        },
    )

    private fun TestScope.controller(
        sink: OneSayMediaKeySink,
        failed: ((OneSayException) -> Unit)? = null,
        delays: MutableList<Long>? = null,
        localIdentity: (() -> String?)? = null,
        read: suspend () -> RTCMediaKeysResource,
    ) = OneSayMediaKeyController(
        connectionId = CONNECTION_ID,
        roomId = ROOM_ID,
        connectionGeneration = 1L,
        read = read,
        sink = sink,
        scope = backgroundScope,
        localIdentity = localIdentity,
        failed = failed,
        oneShotDelay = { ms ->
            delays?.add(ms)
            delay(ms)
        },
    )

    /** Runs background-scope work, including one-shot backoff delays (advanceUntilIdle ignores backgroundScope). */
    private fun TestScope.drainBackground() {
        advanceTimeBy(600_000L)
        runCurrent()
    }

    private suspend fun refreshError(controller: OneSayMediaKeyController): Throwable? =
        runCatching { controller.refresh() }.exceptionOrNull()

    private fun notice(
        publisherIdentity: String = PEER_A,
        keyGeneration: String = "9",
        roomId: String = ROOM_ID,
        reason: String = "member_revoked",
    ): ByteArray =
        """{"v":1,"room_id":"$roomId","publisher_identity":"$publisherIdentity","key_generation":$keyGeneration,"reason":"$reason"}"""
            .toByteArray(Charsets.UTF_8)

    @Test
    fun `generation keys install every receiver first, the sender last, then activate the sender index`() = runTest {
        val sink = RecordingSink()
        var reads = 0
        val controller = controller(sink) {
            reads += 1
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L, PEER_B to 5L))
        }

        controller.refresh()

        assertEquals(1, reads)
        assertEquals(
            listOf("install $PEER_A 0", "install $PEER_B 5", "install $SENDER 2", "activate $SENDER 2"),
            sink.calls,
        )
        assertEquals(3, sink.materials.size)
        assertArrayEquals(material(PEER_A, 0L), sink.materials[0])
        assertArrayEquals(material(PEER_B, 5L), sink.materials[1])
        assertArrayEquals(material(SENDER, 2L), sink.materials[2])
        sink.materials.forEach { assertEquals(32, it.size) }
        assertEquals(2, controller.activeSenderKeyIndex)
        controller.dispose()
    }

    @Test
    fun `generation responses without a valid current_key fail closed with zero installs`() = runTest {
        val legacyEntry = RTCMediaKeyEntry(
            epoch = 1L,
            keyIndex = 1,
            startsAt = ISSUED_AT,
            endsAt = "2026-12-08T12:00:30Z",
            key = keyBase64(PEER_A, 1L),
        )
        val base = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L, PEER_B to 5L))
        val invalid = mapOf(
            "entries carry only keys" to base.copy(
                sender = RTCMediaKeySender(publisherIdentity = SENDER, keys = listOf(legacyEntry)),
                receivers = listOf(RTCMediaKeyReceiver(publisherIdentity = PEER_A, keys = listOf(legacyEntry))),
            ),
            "receiver has no key at all" to base.copy(
                receivers = listOf(RTCMediaKeyReceiver(publisherIdentity = PEER_A)),
            ),
            "sender has no current_key" to base.copy(sender = RTCMediaKeySender(publisherIdentity = SENDER)),
            "key_index is not key_generation % 16" to base.copy(
                receivers = listOf(RTCMediaKeyReceiver(publisherIdentity = PEER_A, currentKey = currentKey(PEER_A, 17L, keyIndex = 2))),
            ),
            "unknown key_model" to base.copy(keyModel = "epoch"),
            "duplicate receiver" to base.copy(receivers = base.receivers + base.receivers.first()),
            "sender collides with a receiver" to generationResource(2L, listOf(PEER_A to 0L), senderIdentity = PEER_A),
            "key is 31 bytes" to base.copy(
                receivers = listOf(
                    RTCMediaKeyReceiver(
                        publisherIdentity = PEER_A,
                        currentKey = RTCMediaKeyGeneration(0L, 0, Base64.getEncoder().encodeToString(ByteArray(31) { 1 })),
                    ),
                ),
            ),
            "key is not standard base64" to base.copy(
                receivers = listOf(
                    RTCMediaKeyReceiver(
                        publisherIdentity = PEER_A,
                        currentKey = RTCMediaKeyGeneration(0L, 0, Base64.getUrlEncoder().encodeToString(ByteArray(32) { -1 })),
                    ),
                ),
            ),
            "identity is not 32 lowercase hex" to generationResource(2L, listOf("B".repeat(32) to 0L)),
            "negative key_generation" to base.copy(
                receivers = listOf(RTCMediaKeyReceiver(publisherIdentity = PEER_A, currentKey = RTCMediaKeyGeneration(-1L, -1, keyBase64(PEER_A, 0L)))),
            ),
            "key_generation above 2^53-1" to base.copy(
                receivers = listOf(RTCMediaKeyReceiver(publisherIdentity = PEER_A, currentKey = currentKey(PEER_A, 9_007_199_254_740_992L))),
            ),
            "connection id mismatch" to base.copy(connectionId = "conn_" + "9".repeat(26)),
            "connection generation mismatch" to base.copy(connectionGeneration = 2L),
            "media encryption is not e2ee" to base.copy(mediaEncryption = "none"),
            "issued_at is not a timestamp" to base.copy(issuedAt = "2026-02-30T00:00:00Z"),
            "more than 64 receivers" to base.copy(
                receivers = (0 until 65).map { n ->
                    val identity = n.toString(16).padStart(32, 'd')
                    RTCMediaKeyReceiver(publisherIdentity = identity, currentKey = currentKey(identity, 0L))
                },
            ),
        )
        for ((label, resource) in invalid) {
            val sink = RecordingSink()
            val failures = mutableListOf<OneSayException>()
            val controller = controller(sink, failed = { failures += it }) { resource }
            val error = refreshError(controller)
            assertTrue(error is OneSayException, label)
            error as OneSayException
            assertEquals("sdk.rtc_encryption", error.errorType, label)
            assertEquals(OneSayErrorCode.RESOURCE_STATE_INVALID.wireCode, error.wireCode, label)
            assertFalse(error.isRetryable, label)
            assertTrue(sink.calls.isEmpty(), "$label must install nothing")
            assertNull(controller.activeSenderKeyIndex, label)
            assertTrue(failures.isEmpty(), "$label: a join-time refresh reports through its own exception")
            controller.dispose()
        }
    }

    @Test
    fun `an unchanged refresh installs nothing and a receiver bump re-installs and re-activates the sender`() = runTest {
        val sink = RecordingSink()
        var resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L, PEER_B to 5L))
        val controller = controller(sink) { resource }
        controller.refresh()
        sink.calls.clear()

        controller.refresh()
        assertTrue(sink.calls.isEmpty(), "same generations must install nothing")

        resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L, PEER_B to 6L))
        controller.refresh()
        assertEquals(listOf("install $PEER_B 6", "install $SENDER 2", "activate $SENDER 2"), sink.calls)
        assertArrayEquals(material(PEER_B, 6L), sink.materials.last { it.contentEquals(material(PEER_B, 6L)) })

        sink.calls.clear()
        resource = generationResource(senderGeneration = 3L, receivers = listOf(PEER_A to 0L, PEER_B to 6L))
        controller.refresh()
        assertEquals(listOf("install $SENDER 3", "activate $SENDER 3"), sink.calls)
        assertEquals(3, controller.activeSenderKeyIndex)
        controller.dispose()
    }

    @Test
    fun `a valid newer rotation notice reads once and malformed or stale notices read nothing`() = runTest {
        val sink = RecordingSink()
        var reads = 0
        var resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        val controller = controller(sink) {
            reads += 1
            resource
        }
        controller.refresh()
        assertEquals(1, reads)

        resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 1L))
        controller.onRotationNotice(notice(keyGeneration = "1"))
        runCurrent()
        assertEquals(2, reads, "a newer generation triggers exactly one read")
        assertTrue("install $PEER_A 1" in sink.calls)

        val ignored = listOf(
            "same generation" to notice(keyGeneration = "1"),
            "older generation" to notice(keyGeneration = "0"),
            "wrong room" to notice(roomId = "room_" + "2".repeat(26)),
            "bad json" to "{not-json".toByteArray(),
            "extra key" to """{"v":1,"room_id":"$ROOM_ID","publisher_identity":"$PEER_A","key_generation":9,"reason":"member_revoked","x":1}""".toByteArray(),
            "missing key" to """{"v":1,"room_id":"$ROOM_ID","publisher_identity":"$PEER_A","key_generation":9}""".toByteArray(),
            "duplicate key" to """{"v":1,"room_id":"$ROOM_ID","publisher_identity":"$PEER_A","key_generation":9,"reason":"member_revoked","reason":"member_revoked"}""".toByteArray(),
            "bool generation" to notice(keyGeneration = "true"),
            "float generation" to notice(keyGeneration = "9.0"),
            "exponent generation" to notice(keyGeneration = "9e0"),
            "string generation" to notice(keyGeneration = "\"9\""),
            "negative generation" to notice(keyGeneration = "-9"),
            "generation above 2^53-1" to notice(keyGeneration = "9007199254740992"),
            "bad reason" to notice(reason = "rotated"),
            "bad identity" to notice(publisherIdentity = "B".repeat(32)),
            "v is 2" to notice().toString(Charsets.UTF_8).replace("\"v\":1", "\"v\":2").toByteArray(),
            "v is a string" to notice().toString(Charsets.UTF_8).replace("\"v\":1", "\"v\":\"1\"").toByteArray(),
            "trailing content" to (notice().toString(Charsets.UTF_8) + "x").toByteArray(),
            "array root" to "[1]".toByteArray(),
            "nested value" to notice().toString(Charsets.UTF_8).replace("\"reason\":\"member_revoked\"", "\"reason\":{\"a\":1}").toByteArray(),
            "invalid utf-8" to byteArrayOf(0x7B, 0xC3.toByte(), 0x28, 0x7D),
            "empty payload" to ByteArray(0),
            "513 bytes" to ByteArray(513) { 0x20 },
        )
        for ((label, payload) in ignored) {
            controller.onRotationNotice(payload)
            runCurrent()
            assertEquals(2, reads, "$label must not read")
        }

        // Insignificant whitespace and JSON escapes still form a valid notice.
        resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 4L))
        val escaped = "{ \"v\" : 1 , \"room_id\":\"$ROOM_ID\",\"publisher_identity\":\"$PEER_A\",\"key_generation\":4,\"reason\":\"\\u006dember_revoked\" }"
        controller.onRotationNotice(escaped.toByteArray())
        runCurrent()
        assertEquals(3, reads)
        controller.dispose()
    }

    @Test
    fun `a subscribe-only connection ignores notices about its own identity`() = runTest {
        val sink = RecordingSink()
        var reads = 0
        val controller = controller(sink, localIdentity = { SENDER }) {
            reads += 1
            generationResource(senderGeneration = null, receivers = listOf(PEER_A to 0L))
        }
        controller.refresh()
        controller.onRotationNotice(notice(publisherIdentity = SENDER, keyGeneration = "3"))
        runCurrent()
        assertEquals(1, reads)
        assertEquals(listOf("install $PEER_A 0"), sink.calls, "no sender means no activation")
        assertNull(controller.activeSenderKeyIndex)
        controller.dispose()
    }

    @Test
    fun `legacy epoch keys install receivers, then sender epochs reversed, then activate the current epoch`() = runTest {
        val issuedMs = Instant.parse(ISSUED_AT).toEpochMilli()
        val current = Math.floorDiv(issuedMs, 30_000L)
        fun entry(identity: String, epoch: Long) = RTCMediaKeyEntry(
            epoch = epoch,
            keyIndex = (epoch % 16).toInt(),
            startsAt = Instant.ofEpochMilli(epoch * 30_000L).toString(),
            endsAt = Instant.ofEpochMilli(epoch * 30_000L + 30_000L).toString(),
            key = keyBase64(identity, epoch),
        )
        val resource = RTCMediaKeysResource(
            connectionId = CONNECTION_ID,
            connectionGeneration = 1L,
            mediaEncryption = "e2ee",
            rootVersion = "v1",
            issuedAt = ISSUED_AT,
            expiresAt = Instant.ofEpochMilli(issuedMs + 60_000L).toString(),
            sender = RTCMediaKeySender(publisherIdentity = SENDER, keys = listOf(entry(SENDER, current), entry(SENDER, current + 1))),
            receivers = listOf(
                RTCMediaKeyReceiver(publisherIdentity = PEER_A, keys = listOf(entry(PEER_A, current), entry(PEER_A, current + 1))),
            ),
        )
        val sink = RecordingSink()
        val controller = controller(sink) { resource }
        controller.refresh()

        val currentIndex = (current % 16).toInt()
        val nextIndex = ((current + 1) % 16).toInt()
        assertEquals(
            listOf(
                "install $PEER_A $currentIndex",
                "install $PEER_A $nextIndex",
                "install $SENDER $nextIndex",
                "install $SENDER $currentIndex",
                "activate $SENDER $currentIndex",
            ),
            sink.calls,
        )
        assertArrayEquals(material(SENDER, current), sink.materials[3])
        assertEquals(currentIndex, controller.activeSenderKeyIndex)

        sink.calls.clear()
        controller.refresh()
        assertTrue(sink.calls.isEmpty(), "installed epochs are not installed again")
        controller.dispose()

        val tooLong = resource.copy(expiresAt = Instant.ofEpochMilli(issuedMs + 60_001L).toString())
        val shifted = resource.copy(
            receivers = listOf(
                RTCMediaKeyReceiver(
                    publisherIdentity = PEER_A,
                    keys = listOf(entry(PEER_A, current).copy(startsAt = Instant.ofEpochMilli(current * 30_000L + 1L).toString())),
                ),
            ),
        )
        val noExpiry = resource.copy(expiresAt = null)
        for (bad in listOf(tooLong, shifted, noExpiry)) {
            val badSink = RecordingSink()
            val badController = controller(badSink) { bad }
            val error = refreshError(badController) as? OneSayException
            assertEquals("sdk.rtc_encryption", error?.errorType)
            assertTrue(badSink.calls.isEmpty())
            badController.dispose()
        }
    }

    @Test
    fun `background failures back off at 1, 2, 4, 8 and 16 seconds, then report once, and success never schedules`() = runTest {
        val sink = RecordingSink()
        val delays = mutableListOf<Long>()
        val failures = mutableListOf<OneSayException>()
        var reads = 0
        var failing = false
        val controller = controller(sink, failed = { failures += it }, delays = delays) {
            reads += 1
            if (failing) {
                throw OneSayException(
                    errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE,
                    message = "Transient 503",
                    httpStatus = 503,
                    isRetryable = true,
                )
            }
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }
        controller.refresh()
        advanceTimeBy(3_600_000L)
        runCurrent()
        assertEquals(1, reads, "no polling after the join")
        assertTrue(delays.isEmpty(), "nothing is scheduled after a successful refresh")

        failing = true
        controller.onReconnected()
        drainBackground()
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L), delays)
        assertEquals(7, reads, "the reconnect read and five retries")
        assertEquals(1, failures.size)
        assertEquals(OneSayErrorCode.SERVICE_UNAVAILABLE.wireCode, failures.single().wireCode)
        assertEquals(listOf("install $PEER_A 0", "install $SENDER 2", "activate $SENDER 2"), sink.calls, "keys stay installed")

        advanceTimeBy(3_600_000L)
        runCurrent()
        assertEquals(7, reads, "an exhausted backoff never polls")
        controller.dispose()
    }

    @Test
    fun `a non-retryable background failure reports once without retry`() = runTest {
        val delays = mutableListOf<Long>()
        val failures = mutableListOf<OneSayException>()
        var reads = 0
        val denial = OneSayException(
            errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
            message = "denied",
            errorType = "api",
            isRetryable = false,
        )
        val controller = controller(RecordingSink(), failed = { failures += it }, delays = delays) {
            reads += 1
            if (reads > 1) throw denial
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }
        controller.refresh()
        controller.onRotationNotice(notice(keyGeneration = "1"))
        drainBackground()
        assertEquals(2, reads)
        assertTrue(delays.isEmpty())
        assertEquals(1, failures.size)
        assertSame(denial, failures.single())

        controller.onEncryptionError(PEER_A)
        drainBackground()
        assertEquals(3, reads)
        assertEquals(1, failures.size, "reported once per failure episode")
        controller.dispose()
    }

    @Test
    fun `a failed join-time refresh throws and schedules nothing`() = runTest {
        val delays = mutableListOf<Long>()
        val failures = mutableListOf<OneSayException>()
        val unavailable = OneSayException(
            errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE,
            message = "Transient 503",
            isRetryable = true,
        )
        var reads = 0
        val controller = controller(RecordingSink(), failed = { failures += it }, delays = delays) {
            reads += 1
            throw unavailable
        }
        val error = refreshError(controller) as? OneSayException
        assertEquals(unavailable.wireCode, error?.wireCode, "the read's own error fails the join closed")
        assertTrue(error?.isRetryable == true)
        drainBackground()
        assertEquals(1, reads)
        assertTrue(delays.isEmpty())
        assertTrue(failures.isEmpty())
        controller.dispose()
    }

    @Test
    fun `self-heal reads on encryption errors and unknown publishers, bounded to five reads without progress`() = runTest {
        val delays = mutableListOf<Long>()
        var reads = 0
        val controller = controller(RecordingSink(), delays = delays) {
            reads += 1
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }
        controller.refresh()

        controller.onTrackSubscribed(PEER_A)
        controller.onTrackSubscribed("not-an-identity")
        controller.onTrackSubscribed(null)
        runCurrent()
        assertEquals(1, reads, "known or invalid publishers do not read")

        controller.onTrackSubscribed(PEER_B)
        runCurrent()
        assertEquals(2, reads, "an unknown publisher self-heals at once")

        repeat(10) {
            controller.onEncryptionError(PEER_A)
            drainBackground()
        }
        assertEquals(6, reads, "five self-heal reads without progress, then none")
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L), delays)

        controller.onReconnected()
        runCurrent()
        assertEquals(7, reads, "a reconnect resets the self-heal budget")
        controller.dispose()
    }

    @Test
    fun `concurrent refreshes share one read and a notice during the read follows it once`() = runTest {
        val sink = RecordingSink()
        var reads = 0
        val gate = CompletableDeferred<Unit>()
        var resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        val controller = controller(sink) {
            reads += 1
            gate.await()
            resource
        }
        val first = launch { controller.refresh() }
        val second = launch { controller.refresh() }
        runCurrent()
        assertEquals(1, reads)

        controller.onRotationNotice(notice(keyGeneration = "1"))
        runCurrent()
        assertEquals(1, reads, "a notice during a read is queued")

        gate.complete(Unit)
        resource = generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        drainBackground()
        assertTrue(first.isCompleted && second.isCompleted)
        assertEquals(2, reads, "the queued notice target was not yet satisfied, so one follow-up read runs")
        controller.dispose()
    }

    @Test
    fun `dispose stops every read, cancels a pending retry and closes refresh`() = runTest {
        val delays = mutableListOf<Long>()
        var reads = 0
        var failing = false
        val controller = controller(RecordingSink(), delays = delays) {
            reads += 1
            if (failing) throw OneSayException(errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE, message = "503", isRetryable = true)
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }
        controller.refresh()
        failing = true
        controller.onReconnected()
        runCurrent()
        assertEquals(2, reads)
        assertEquals(listOf(1_000L), delays)

        controller.dispose()
        assertTrue(controller.isDisposed)
        drainBackground()
        controller.onRotationNotice(notice(keyGeneration = "5"))
        controller.onReconnected()
        controller.onEncryptionError(null)
        controller.onTrackSubscribed(PEER_B)
        drainBackground()
        assertEquals(2, reads, "a disposed controller never reads")
        val error = refreshError(controller) as? OneSayException
        assertNotNull(error)
        assertEquals("sdk.rtc_encryption", error?.errorType)
    }

    @Test
    fun `server-origin filter accepts only participant-less non-lossy notices on the rotation topic`() {
        val topic = OneSayMediaKeyController.MEDIA_KEY_ROTATION_TOPIC
        assertEquals("onesay.e2ee.rotate", topic)
        assertTrue(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = topic, payloadSize = 1))
        assertTrue(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = topic, payloadSize = 512))
        assertTrue(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = null, topic = topic, payloadSize = 64))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = true, reliable = true, topic = topic, payloadSize = 64))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = false, topic = topic, payloadSize = 64))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = "chat", payloadSize = 64))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = null, payloadSize = 64))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = topic, payloadSize = 0))
        assertFalse(OneSayMediaKeyController.isServerRotationNotice(senderPresent = false, reliable = true, topic = topic, payloadSize = 513))

        assertEquals(16, OneSayMediaKeyController.MEDIA_KEY_RING_SIZE)
        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L), OneSayMediaKeyController.MEDIA_KEY_BACKOFF_MS)
        assertEquals(5, OneSayMediaKeyController.MAX_BACKOFF_RETRIES)
        assertEquals(64, OneSayMediaKeyController.MAX_RECEIVERS)
        assertEquals(512, OneSayMediaKeyController.MAX_ROTATION_NOTICE_BYTES)
    }

    @Test
    fun `RFC 3339 parsing is pure calendar arithmetic`() {
        val parse = OneSayMediaKeyController.Companion::parseRfc3339EpochMillis
        assertEquals(0L, parse("1970-01-01T00:00:00Z"))
        assertEquals(Instant.parse(ISSUED_AT).toEpochMilli(), parse(ISSUED_AT))
        assertEquals(Instant.parse("2024-02-29T23:59:59.123Z").toEpochMilli(), parse("2024-02-29T23:59:59.123456789Z"))
        assertEquals(Instant.parse("2026-12-08T10:30:00Z").toEpochMilli(), parse("2026-12-08T12:00:00+01:30"))
        assertEquals(Instant.parse("1969-12-31T23:59:59Z").toEpochMilli(), parse("1969-12-31T23:59:59Z"))
        assertNull(parse("2026-02-29T00:00:00Z"))
        assertNull(parse("2026-04-31T00:00:00Z"))
        assertNull(parse("2026-12-08T24:00:00Z"))
        assertNull(parse("2026-12-08T12:00:00"))
        assertNull(parse("not a timestamp"))
    }

    @Test
    fun `failed sender activation leaves sender unrecorded and non-OneSay sink exceptions never leak key material`() = runTest {
        val sampleB64 = keyBase64(SENDER, 2L)
        var failActivateOnce = true
        val calls = mutableListOf<String>()
        val flakySink = object : OneSayMediaKeySink {
            override suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray) {
                calls += "install $participantIdentity $keyIndex"
            }

            override suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String) {
                calls += "activate $participantIdentity $keyIndex"
                if (failActivateOnce) {
                    failActivateOnce = false
                    throw IllegalStateException("upstream cryptor rejected key $sampleB64")
                }
            }
        }
        val controller = controller(flakySink) {
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }

        val firstErr = refreshError(controller) as? OneSayException
        assertEquals("sdk.rtc_encryption", firstErr?.errorType)
        assertEquals(OneSayErrorCode.RESOURCE_STATE_INVALID, firstErr?.errorCode)
        assertFalse(firstErr?.isRetryable ?: true)
        assertNull(firstErr?.cause, "no chained cause carrying upstream or key text")
        assertFalse(firstErr?.message.orEmpty().contains(sampleB64.substring(0, 8)))
        assertNull(controller.activeSenderKeyIndex, "sender stays unrecorded when activation fails")
        assertEquals(listOf("install $PEER_A 0", "install $SENDER 2", "activate $SENDER 2"), calls)
        calls.clear()

        // Receiver stays recorded; sender is installed and activated again.
        controller.refresh()
        assertEquals(listOf("install $SENDER 2", "activate $SENDER 2"), calls)
        assertEquals(2, controller.activeSenderKeyIndex)
        calls.clear()

        // Retryable background activation error backs off and retries sender install + activation.
        var failBackgroundActivateOnce = true
        var generation = 2L
        val bgCalls = mutableListOf<String>()
        val bgDelays = mutableListOf<Long>()
        val bgFailures = mutableListOf<OneSayException>()
        val bgSink = object : OneSayMediaKeySink {
            override suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray) {
                bgCalls += "install $participantIdentity $keyIndex"
            }

            override suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String) {
                bgCalls += "activate $participantIdentity $keyIndex"
                if (generation == 3L && failBackgroundActivateOnce) {
                    failBackgroundActivateOnce = false
                    throw OneSayException(
                        errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE,
                        message = "temporary activation failure",
                        errorType = "sdk.rtc_encryption",
                        isRetryable = true,
                    )
                }
            }
        }
        val bgController = controller(bgSink, failed = { bgFailures += it }, delays = bgDelays) {
            generationResource(senderGeneration = generation, receivers = listOf(PEER_A to 0L))
        }
        bgController.refresh()
        bgCalls.clear()

        generation = 3L
        bgController.onRotationNotice(notice(publisherIdentity = SENDER, keyGeneration = "3", reason = "member_revoked"))
        drainBackground()
        assertEquals(listOf(1_000L), bgDelays)
        assertTrue(bgFailures.isEmpty())
        assertEquals(3, bgController.activeSenderKeyIndex)
        assertEquals(
            listOf("install $SENDER 3", "activate $SENDER 3", "install $SENDER 3", "activate $SENDER 3"),
            bgCalls,
        )

        // Raw install exception also maps to fixed non-retryable sdk.rtc_encryption with zero retries and no key leak.
        val rawDelays = mutableListOf<Long>()
        val rawFailures = mutableListOf<OneSayException>()
        val rawInstallSink = object : OneSayMediaKeySink {
            override suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray) {
                throw RuntimeException("jni failure with $sampleB64")
            }

            override suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String) = Unit
        }
        val rawController = controller(rawInstallSink, failed = { rawFailures += it }, delays = rawDelays) {
            generationResource(senderGeneration = 2L, receivers = listOf(PEER_A to 0L))
        }
        val installErr = refreshError(rawController) as? OneSayException
        assertEquals("sdk.rtc_encryption", installErr?.errorType)
        assertFalse(installErr?.isRetryable ?: true)
        assertNull(installErr?.cause)
        assertFalse(installErr?.message.orEmpty().contains(sampleB64.substring(0, 8)))

        rawController.onReconnected()
        drainBackground()
        assertTrue(rawDelays.isEmpty(), "non-retryable sink install failure must not schedule retries")
        assertEquals(1, rawFailures.size)
        assertFalse(rawFailures.single().message.contains(sampleB64.substring(0, 8)))

        controller.dispose()
        bgController.dispose()
        rawController.dispose()
    }

    private companion object {
        const val CONNECTION_ID = "conn_00000000000000000000000000"
        const val ROOM_ID = "room_00000000000000000000000000"
        const val ISSUED_AT = "2026-12-08T12:00:00Z"
        val SENDER = "a".repeat(32)
        val PEER_A = "b".repeat(32)
        val PEER_B = "c".repeat(32)
    }
}
