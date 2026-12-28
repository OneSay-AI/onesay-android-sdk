package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.RTCMediaKeyEntry
import com.onesay.sdk.control.generated.RTCMediaKeyGeneration
import com.onesay.sdk.control.generated.RTCMediaKeysResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.TreeSet

/**
 * Installs OneSay media keys into a native LiveKit key ring (for example LiveKit Android's
 * `KeyProvider.rtcKeyProvider.setKey`) and pins the local sender's active key index.
 */
interface OneSayMediaKeySink {
    /**
     * Installs one 32-byte key for a native participant identity at a key-ring slot.
     * The controller zeroes [keyMaterial] after this call returns; copy it if it must outlive the call.
     */
    suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray)

    /**
     * Makes [keyIndex] the local sender's active encryption slot. Called once per refresh, right after
     * the last sender key of that refresh was installed.
     */
    suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String)
}

/**
 * OneSay selected-mode E2EE media-key controller.
 *
 * Keys are read once at join ([refresh], before the LiveKit connect; a failure fails the join closed)
 * and read again only on a server-origin rotation notice ([onRotationNotice]), a Room reconnect
 * ([onReconnected]) or bounded self-healing ([onEncryptionError], [onTrackSubscribed] for an unknown
 * publisher). There is no periodic Control call, no timer tied to the call's lifetime and no
 * client-clock read: `issued_at` and `expires_at` are only parsed and compared with each other.
 *
 * Receivers are always installed before the local sender; after any sender install the sink's
 * [OneSayMediaKeySink.activateSenderKeyIndex] receives the active sender slot. A failed background
 * refresh keeps every installed key, never disconnects the Room, retries retryable failures with a
 * bounded one-shot backoff and reports through [failed] once per failure episode.
 *
 * @param read one `getRTCMediaKeys` call for [connectionId].
 * @param scope the scope that runs background refreshes and the one-shot backoff delay.
 * @param localIdentity this connection's native LiveKit identity, used only to ignore notices about
 *   the local identity on a connection without a sender.
 * @param oneShotDelay the one-shot backoff delay (default: [delay]); injectable for tests.
 */
class OneSayMediaKeyController(
    val connectionId: String,
    val roomId: String,
    val connectionGeneration: Long,
    private val read: suspend () -> RTCMediaKeysResource,
    private val sink: OneSayMediaKeySink,
    scope: CoroutineScope,
    private val localIdentity: (() -> String?)? = null,
    private val failed: ((OneSayException) -> Unit)? = null,
    private val oneShotDelay: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
    /** Reads keys through [OneSayControlClient.getRTCMediaKeys]. */
    constructor(
        controlClient: OneSayControlClient,
        connectionId: String,
        roomId: String,
        connectionGeneration: Long,
        sink: OneSayMediaKeySink,
        scope: CoroutineScope,
        localIdentity: (() -> String?)? = null,
        failed: ((OneSayException) -> Unit)? = null,
    ) : this(
        connectionId = connectionId,
        roomId = roomId,
        connectionGeneration = connectionGeneration,
        read = { controlClient.getRTCMediaKeys(connectionId).data },
        sink = sink,
        scope = scope,
        localIdentity = localIdentity,
        failed = failed,
    )

    init {
        if (connectionId.isBlank()) {
            throw OneSayException.invalidArgument("E2EE connectionId must not be blank.")
        }
        if (roomId.isBlank()) {
            throw OneSayException.invalidArgument("E2EE roomId must not be blank.")
        }
    }

    private enum class Trigger { NOTICE, RECONNECTED, SELF_HEAL, RETRY }

    private class Flight(val backgroundTrigger: Trigger?) {
        val result = CompletableDeferred<Boolean>()
        var settled = false
    }

    private sealed class PlannedKey(val identity: String, val keyIndex: Int, val material: ByteArray)

    private class PlannedGenerationKey(
        identity: String,
        val keyGeneration: Long,
        keyIndex: Int,
        material: ByteArray,
    ) : PlannedKey(identity, keyIndex, material)

    private class PlannedLegacyKey(
        identity: String,
        val epoch: Long,
        keyIndex: Int,
        material: ByteArray,
    ) : PlannedKey(identity, keyIndex, material)

    private val workJob = SupervisorJob(scope.coroutineContext[Job])
    private val workScope = CoroutineScope(scope.coroutineContext + workJob)

    private val lock = Any()
    private val installedGenerations = HashMap<String, Long>()
    private val installedLegacyEpochs = HashMap<String, TreeSet<Long>>()
    private val knownPeers = HashSet<String>()
    private val pendingNoticeTargets = HashMap<String, Long>()
    private var inflight: Flight? = null
    private var pendingGeneralRefresh = false
    private var observedResponse = false
    private var hasLocalSender = false
    private var disposed = false
    private var reported = false
    private var consecutiveFailures = 0
    private var noProgressRetries = 0
    private var retryTimer: Job? = null
    private var activeIndex: Int? = null

    /** The sender key index last passed to [OneSayMediaKeySink.activateSenderKeyIndex], or null. */
    val activeSenderKeyIndex: Int?
        get() = synchronized(lock) { activeIndex }

    val isDisposed: Boolean
        get() = synchronized(lock) { disposed }

    /**
     * Reads and installs the current keys (single flight: concurrent callers share one read).
     * Call it once before the LiveKit connect; it throws the `sdk.rtc_encryption` [OneSayException]
     * (or the read's own error) on failure, which must fail the join closed.
     */
    suspend fun refresh() {
        val (flight, mustLaunch) = synchronized(lock) {
            if (disposed) throw unavailable("RTC media keys are closed.")
            joinOrStartFlightLocked(null)
        }
        if (mustLaunch) launchFlight(flight)
        val progressed = try {
            flight.result.await()
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw unavailable("RTC media keys are closed.")
        }
        synchronized(lock) {
            if (disposed) return
            consecutiveFailures = 0
            if (progressed) {
                noProgressRetries = 0
                reported = false
                cancelRetryTimerLocked()
            }
        }
        if (takePendingWork()) triggerBackground(Trigger.NOTICE)
    }

    /**
     * Handles the payload of a server-origin rotation notice (already accepted by
     * [isServerRotationNotice]). Anything malformed, for another room, or not newer than the
     * installed generation is ignored without a read.
     */
    fun onRotationNotice(payload: ByteArray) {
        val notice = parseRotationNotice(payload, roomId) ?: return
        val checkSelf = synchronized(lock) {
            if (disposed) return
            observedResponse && !hasLocalSender
        }
        if (checkSelf && localIdentity?.invoke() == notice.publisherIdentity) return
        synchronized(lock) {
            if (disposed) return
            val installed = installedGenerations[notice.publisherIdentity]
            if (installed != null && installed >= notice.keyGeneration) return
            consecutiveFailures = 0
            noProgressRetries = 0
            reported = false
            cancelRetryTimerLocked()
        }
        triggerBackground(Trigger.NOTICE, notice.publisherIdentity, notice.keyGeneration)
    }

    /** LiveKit reported an encryption or decryption failure; schedules a bounded self-heal read. */
    @Suppress("UNUSED_PARAMETER")
    fun onEncryptionError(participantIdentity: String? = null) {
        scheduleSelfHeal()
    }

    /** LiveKit subscribed a track; a publisher without installed keys schedules a bounded self-heal read. */
    fun onTrackSubscribed(publisherIdentity: String?) {
        if (publisherIdentity == null || !IDENTITY_PATTERN.matches(publisherIdentity)) return
        synchronized(lock) {
            if (disposed || publisherIdentity in knownPeers) return
        }
        scheduleSelfHeal()
    }

    /** The LiveKit Room reconnected; reads the keys again. */
    fun onReconnected() {
        synchronized(lock) {
            if (disposed) return
            consecutiveFailures = 0
            noProgressRetries = 0
            reported = false
            cancelRetryTimerLocked()
        }
        triggerBackground(Trigger.RECONNECTED)
    }

    /** Stops all further reads and clears the controller's bookkeeping (call on Room disconnect). */
    fun dispose() {
        synchronized(lock) {
            disposed = true
            clearPendingWorkLocked()
            cancelRetryTimerLocked()
            installedGenerations.clear()
            installedLegacyEpochs.clear()
            knownPeers.clear()
            activeIndex = null
        }
        workJob.complete()
    }

    // --- single flight -------------------------------------------------------------------------

    /** Returns the in-flight [Flight] or a new one; the Boolean is true when the caller must launch it. */
    private fun joinOrStartFlightLocked(backgroundTrigger: Trigger?): Pair<Flight, Boolean> {
        inflight?.let { return it to false }
        val flight = Flight(backgroundTrigger)
        inflight = flight
        return flight to true
    }

    private fun launchFlight(flight: Flight) {
        val job = workScope.launch {
            val outcome = try {
                Result.success(refreshOnce())
            } catch (error: Throwable) {
                Result.failure(error)
            }
            settle(flight, outcome)
        }
        job.invokeOnCompletion { cause ->
            if (cause != null) settle(flight, Result.failure(cause))
        }
    }

    private fun settle(flight: Flight, outcome: Result<Boolean>) {
        synchronized(lock) {
            if (flight.settled) return
            flight.settled = true
            if (inflight === flight) inflight = null
        }
        flight.backgroundTrigger?.let { onBackgroundSettled(it, outcome) }
        outcome.fold(
            onSuccess = { flight.result.complete(it) },
            onFailure = { flight.result.completeExceptionally(it) },
        )
    }

    private suspend fun refreshOnce(): Boolean {
        val value = read()
        if (isDisposed) return false
        val issuedAtMs = parseRfc3339EpochMillis(value.issuedAt)
        if (value.connectionId != connectionId ||
            value.connectionGeneration != connectionGeneration ||
            value.mediaEncryption != "e2ee" ||
            issuedAtMs == null ||
            value.receivers.size > MAX_RECEIVERS
        ) {
            throw unavailable("RTC media key response is invalid.")
        }
        val generationMode = when (value.keyModel) {
            null -> false
            KEY_MODEL_GENERATION -> true
            else -> throw unavailable("RTC media key response is invalid.")
        }

        val allPlanned = ArrayList<PlannedKey>()
        val receivers = ArrayList<PlannedKey>()
        var sender: List<PlannedKey> = emptyList()
        try {
            val seenReceivers = HashSet<String>()
            if (generationMode) {
                for (receiver in value.receivers) {
                    if (!seenReceivers.add(receiver.publisherIdentity)) {
                        throw unavailable("RTC media key response contains duplicate receiver identities.")
                    }
                    val planned = planGeneration(receiver.publisherIdentity, receiver.currentKey)
                    allPlanned.add(planned)
                    receivers.add(planned)
                }
                val localSender = value.sender
                if (localSender != null) {
                    if (localSender.publisherIdentity in seenReceivers) {
                        throw unavailable("RTC media key response sender collides with receiver.")
                    }
                    val planned = planGeneration(localSender.publisherIdentity, localSender.currentKey)
                    allPlanned.add(planned)
                    sender = listOf(planned)
                }
            } else {
                val windowEndMs = value.expiresAt?.let(::parseRfc3339EpochMillis)
                if (windowEndMs == null || windowEndMs <= issuedAtMs ||
                    windowEndMs - issuedAtMs > 2 * MEDIA_KEY_LEGACY_EPOCH_MS
                ) {
                    throw unavailable("RTC media key response is invalid.")
                }
                for (receiver in value.receivers) {
                    if (!seenReceivers.add(receiver.publisherIdentity)) {
                        throw unavailable("RTC media key response contains duplicate receiver identities.")
                    }
                    val planned = planLegacy(receiver.publisherIdentity, receiver.keys, issuedAtMs, windowEndMs)
                    allPlanned.addAll(planned)
                    receivers.addAll(planned)
                }
                val localSender = value.sender
                if (localSender != null) {
                    if (localSender.publisherIdentity in seenReceivers) {
                        throw unavailable("RTC media key response sender collides with receiver.")
                    }
                    val planned = planLegacy(localSender.publisherIdentity, localSender.keys, issuedAtMs, windowEndMs)
                    allPlanned.addAll(planned)
                    // The current epoch (position 0) is installed LAST so it is the active sender slot.
                    sender = planned.reversed()
                }
            }
        } catch (error: Throwable) {
            for (key in allPlanned) key.material.fill(0)
            throw error
        }

        var progressed = false
        var installedReceivers = 0
        try {
            // Every receiver is installed before the local sender.
            for (key in receivers) {
                val install = synchronized(lock) {
                    when {
                        disposed -> false
                        isInstalledLocked(key) -> {
                            knownPeers.add(key.identity)
                            false
                        }
                        else -> true
                    }
                }
                if (!install) {
                    key.material.fill(0)
                    continue
                }
                installKey(key)
                synchronized(lock) { recordInstalledLocked(key, isReceiver = true) }
                installedReceivers += 1
                progressed = true
            }

            synchronized(lock) {
                observedResponse = true
                hasLocalSender = sender.isNotEmpty()
            }
            // The sender is (re)installed LAST whenever anything was installed in this refresh.
            var installedAny = installedReceivers > 0
            val installedSender = ArrayList<PlannedKey>(sender.size)
            for (key in sender) {
                val (isClosed, fresh) = synchronized(lock) { disposed to !isInstalledLocked(key) }
                if (isClosed || (!fresh && !installedAny)) {
                    key.material.fill(0)
                    continue
                }
                installKey(key)
                installedAny = true
                installedSender.add(key)
                if (fresh) progressed = true
            }
            val activated = installedSender.lastOrNull()
            if (activated != null && !synchronized(lock) { disposed }) {
                // Native LiveKit SDKs keep the sender's active key index apart from setKey. The sender's
                // keys count as installed only after activation returns, so a refresh after a failed
                // activation installs and activates them again.
                activateSender(activated)
                synchronized(lock) {
                    if (!disposed) {
                        for (key in installedSender) {
                            recordInstalledLocked(key, isReceiver = false)
                        }
                        activeIndex = activated.keyIndex
                    }
                }
            }
            return progressed
        } finally {
            for (key in allPlanned) key.material.fill(0)
        }
    }

    private suspend fun installKey(key: PlannedKey) {
        try {
            sink.installKey(key.identity, key.keyIndex, key.material)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: OneSayException) {
            throw error
        } catch (_: Exception) {
            throw unavailable("RTC media key could not be installed.")
        }
    }

    private suspend fun activateSender(key: PlannedKey) {
        try {
            sink.activateSenderKeyIndex(key.keyIndex, key.identity)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: OneSayException) {
            throw error
        } catch (_: Exception) {
            throw unavailable("RTC media key index could not be activated.")
        }
    }

    private fun isInstalledLocked(key: PlannedKey): Boolean = when (key) {
        is PlannedGenerationKey -> {
            val current = installedGenerations[key.identity]
            current != null && current >= key.keyGeneration
        }
        is PlannedLegacyKey -> installedLegacyEpochs[key.identity]?.contains(key.epoch) == true
    }

    private fun recordInstalledLocked(key: PlannedKey, isReceiver: Boolean) {
        when (key) {
            is PlannedGenerationKey -> {
                val previous = installedGenerations[key.identity]
                if (previous == null || key.keyGeneration > previous) {
                    installedGenerations[key.identity] = key.keyGeneration
                }
            }
            is PlannedLegacyKey -> {
                val epochs = installedLegacyEpochs.getOrPut(key.identity) { TreeSet() }
                epochs.add(key.epoch)
                // Bounded bookkeeping: at most the 16 ring slots of epochs per identity.
                while (epochs.size > MEDIA_KEY_RING_SIZE) epochs.pollFirst()
            }
        }
        if (isReceiver) knownPeers.add(key.identity)
    }

    private fun planGeneration(identity: String, currentKey: RTCMediaKeyGeneration?): PlannedGenerationKey {
        if (!IDENTITY_PATTERN.matches(identity) || currentKey == null) {
            throw unavailable("RTC media key response is invalid.")
        }
        val keyGeneration = currentKey.keyGeneration
        if (keyGeneration < 0L || keyGeneration > MAX_SAFE_INTEGER ||
            currentKey.keyIndex.toLong() != keyGeneration % MEDIA_KEY_RING_SIZE
        ) {
            throw unavailable("RTC media key response is invalid.")
        }
        val material = decodeKey(currentKey.key) ?: throw unavailable("RTC media key response is invalid.")
        return PlannedGenerationKey(identity, keyGeneration, currentKey.keyIndex, material)
    }

    private fun planLegacy(
        identity: String,
        keys: List<RTCMediaKeyEntry>?,
        issuedAtMs: Long,
        windowEndMs: Long,
    ): List<PlannedLegacyKey> {
        if (!IDENTITY_PATTERN.matches(identity) || keys == null || keys.isEmpty() || keys.size > 2) {
            throw unavailable("RTC media key response is invalid.")
        }
        val current = Math.floorDiv(issuedAtMs, MEDIA_KEY_LEGACY_EPOCH_MS)
        val out = ArrayList<PlannedLegacyKey>(keys.size)
        for ((position, key) in keys.withIndex()) {
            val startsAtMs = parseRfc3339EpochMillis(key.startsAt)
            val endsAtMs = parseRfc3339EpochMillis(key.endsAt)
            val material = decodeKey(key.key)
            val valid = key.epoch == current + position &&
                key.keyIndex.toLong() == key.epoch % MEDIA_KEY_RING_SIZE &&
                startsAtMs != null && startsAtMs == key.epoch * MEDIA_KEY_LEGACY_EPOCH_MS &&
                endsAtMs != null && endsAtMs == startsAtMs + MEDIA_KEY_LEGACY_EPOCH_MS &&
                startsAtMs < windowEndMs &&
                material != null
            if (!valid) {
                material?.fill(0)
                for (previous in out) previous.material.fill(0)
                throw unavailable("RTC media key response is invalid.")
            }
            out.add(PlannedLegacyKey(identity, key.epoch, key.keyIndex, material!!))
        }
        return out
    }

    // --- background triggers -------------------------------------------------------------------

    private fun triggerBackground(trigger: Trigger, noticeIdentity: String? = null, noticeGeneration: Long = 0L) {
        val flight = synchronized(lock) {
            if (disposed) return
            if (inflight != null) {
                if (noticeIdentity != null) {
                    val previous = pendingNoticeTargets[noticeIdentity]
                    if (previous == null || noticeGeneration > previous) {
                        pendingNoticeTargets[noticeIdentity] = noticeGeneration
                    }
                } else {
                    pendingGeneralRefresh = true
                }
                return
            }
            joinOrStartFlightLocked(trigger).first
        }
        launchFlight(flight)
    }

    private fun onBackgroundSettled(trigger: Trigger, outcome: Result<Boolean>) {
        val progressed = outcome.getOrNull()
        if (progressed != null) {
            val retriesLeft = synchronized(lock) {
                if (disposed) return
                consecutiveFailures = 0
                if (progressed) {
                    noProgressRetries = 0
                    reported = false
                    cancelRetryTimerLocked()
                } else if (trigger == Trigger.SELF_HEAL) {
                    noProgressRetries += 1
                }
                noProgressRetries < MAX_BACKOFF_RETRIES
            }
            if (takePendingWork() && (progressed || retriesLeft)) {
                triggerBackground(Trigger.NOTICE)
            }
            return
        }
        val error = outcome.exceptionOrNull() ?: return
        var report = false
        val timer = synchronized(lock) {
            if (disposed || error is CancellationException) return
            clearPendingWorkLocked()
            if (error is OneSayException && !error.isRetryable) {
                report = true
                null
            } else {
                consecutiveFailures += 1
                if (consecutiveFailures <= MAX_BACKOFF_RETRIES) {
                    scheduleBackoffLocked(Trigger.RETRY, consecutiveFailures - 1)
                } else {
                    report = true
                    null
                }
            }
        }
        timer?.start()
        if (report) reportFailure(error)
    }

    /** Creates (not started) the one one-shot backoff timer, or returns null when one is already pending. */
    private fun scheduleBackoffLocked(trigger: Trigger, attemptIndex: Int): Job? {
        if (disposed || retryTimer != null) return null
        val delayMs = MEDIA_KEY_BACKOFF_MS[attemptIndex.coerceIn(0, MEDIA_KEY_BACKOFF_MS.size - 1)]
        val timer = workScope.launch(start = CoroutineStart.LAZY) {
            oneShotDelay(delayMs)
            val self = coroutineContext[Job]
            val fire = synchronized(lock) {
                if (retryTimer !== self) {
                    false
                } else {
                    retryTimer = null
                    !disposed
                }
            }
            if (fire) triggerBackground(trigger)
        }
        retryTimer = timer
        return timer
    }

    private fun scheduleSelfHeal() {
        var startNow = false
        val timer = synchronized(lock) {
            if (disposed) return
            if (inflight != null) {
                if (noProgressRetries < MAX_BACKOFF_RETRIES && consecutiveFailures < MAX_BACKOFF_RETRIES) {
                    pendingGeneralRefresh = true
                }
                return
            }
            if (retryTimer != null) return
            if (noProgressRetries >= MAX_BACKOFF_RETRIES || consecutiveFailures >= MAX_BACKOFF_RETRIES) return
            if (noProgressRetries == 0 && consecutiveFailures == 0) {
                startNow = true
                null
            } else {
                scheduleBackoffLocked(Trigger.SELF_HEAL, maxOf(noProgressRetries, consecutiveFailures) - 1)
            }
        }
        timer?.start()
        if (startNow) triggerBackground(Trigger.SELF_HEAL)
    }

    /** Prunes satisfied notice targets; when work remains, clears it and returns true. */
    private fun takePendingWork(): Boolean {
        val needLocalIdentity = synchronized(lock) { observedResponse && !hasLocalSender }
        val localId = if (needLocalIdentity) localIdentity?.invoke() else null
        synchronized(lock) {
            val iterator = pendingNoticeTargets.entries.iterator()
            while (iterator.hasNext()) {
                val (identity, targetGeneration) = iterator.next()
                if (!localId.isNullOrEmpty() && identity == localId) {
                    iterator.remove()
                    continue
                }
                val installed = installedGenerations[identity]
                if (installed != null && installed >= targetGeneration) iterator.remove()
            }
            val hasWork = pendingGeneralRefresh || pendingNoticeTargets.isNotEmpty()
            if (hasWork) clearPendingWorkLocked()
            return hasWork
        }
    }

    private fun clearPendingWorkLocked() {
        pendingGeneralRefresh = false
        pendingNoticeTargets.clear()
    }

    private fun cancelRetryTimerLocked() {
        retryTimer?.cancel()
        retryTimer = null
    }

    private fun reportFailure(error: Throwable) {
        synchronized(lock) {
            if (reported || disposed) return
            reported = true
        }
        val sdkError = error as? OneSayException ?: unavailable("RTC media keys could not be refreshed.")
        runCatching { failed?.invoke(sdkError) }
    }

    private fun unavailable(message: String): OneSayException = OneSayException(
        errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
        message = message,
        errorType = "sdk.rtc_encryption",
        httpStatus = null,
        isRetryable = false,
    )

    private class RotationNotice(val publisherIdentity: String, val keyGeneration: Long)

    companion object {
        const val MEDIA_KEY_RING_SIZE: Int = 16
        const val MEDIA_KEY_BYTES: Int = 32
        const val MEDIA_KEY_ROTATION_TOPIC: String = "onesay.e2ee.rotate"
        const val MAX_ROTATION_NOTICE_BYTES: Int = 512
        const val MAX_BACKOFF_RETRIES: Int = 5
        const val MAX_RECEIVERS: Int = 64

        /** One-shot backoff delays: 1, 2, 4, 8, 16 and 30 seconds. */
        @JvmField
        val MEDIA_KEY_BACKOFF_MS: List<Long> = listOf(1_000L, 2_000L, 4_000L, 8_000L, 16_000L, 30_000L)

        private const val KEY_MODEL_GENERATION = "generation"
        private const val MEDIA_KEY_LEGACY_EPOCH_MS: Long = 30_000L
        private const val MAX_SAFE_INTEGER: Long = 9_007_199_254_740_991L
        private val IDENTITY_PATTERN = Regex("^[a-f0-9]{32}$")
        private val INTEGER_LITERAL = Regex("^(?:0|[1-9][0-9]*)$")
        private val NOTICE_KEYS = setOf("v", "room_id", "publisher_identity", "key_generation", "reason")
        private val NOTICE_REASONS = setOf("member_revoked", "permission_downgraded", "publisher_joined")

        /**
         * Server-origin filter for LiveKit data packets: accepts only a packet with no sender
         * participant (LiveKit server `RoomService.SendData` delivers with no participant and an empty
         * participant identity; every peer `publishData` carries one), on the exact topic
         * [MEDIA_KEY_ROTATION_TOPIC], with a 1..[MAX_ROTATION_NOTICE_BYTES]-byte payload, and not LOSSY.
         *
         * @param reliable whether the packet kind is RELIABLE; null when the LiveKit SDK does not report
         *   the kind (LiveKit Android `RoomEvent.DataReceived`), false (LOSSY) always rejects.
         */
        @JvmStatic
        fun isServerRotationNotice(senderPresent: Boolean, reliable: Boolean?, topic: String?, payloadSize: Int): Boolean =
            !senderPresent && reliable != false && topic == MEDIA_KEY_ROTATION_TOPIC &&
                payloadSize in 1..MAX_ROTATION_NOTICE_BYTES

        private fun decodeKey(value: String): ByteArray? {
            if (value.length != 44) return null
            val bytes = OneSayBase64.decodeStandard(value) ?: return null
            if (bytes.size != MEDIA_KEY_BYTES) {
                bytes.fill(0)
                return null
            }
            return bytes
        }

        private fun parseRotationNotice(payload: ByteArray, expectedRoomId: String): RotationNotice? {
            if (payload.isEmpty() || payload.size > MAX_ROTATION_NOTICE_BYTES) return null
            val fields = StrictFlatJsonObject.parse(payload) ?: return null
            if (fields.size != NOTICE_KEYS.size || fields.keys != NOTICE_KEYS) return null
            val v = fields["v"] as? StrictFlatJsonObject.Literal ?: return null
            val noticeRoomId = fields["room_id"] as? StrictFlatJsonObject.Text ?: return null
            val identity = fields["publisher_identity"] as? StrictFlatJsonObject.Text ?: return null
            val generation = fields["key_generation"] as? StrictFlatJsonObject.Literal ?: return null
            val reason = fields["reason"] as? StrictFlatJsonObject.Text ?: return null
            if (v.raw != "1" ||
                noticeRoomId.value != expectedRoomId ||
                !IDENTITY_PATTERN.matches(identity.value) ||
                !INTEGER_LITERAL.matches(generation.raw) || generation.raw.length > 16 ||
                reason.value !in NOTICE_REASONS
            ) {
                return null
            }
            val keyGeneration = generation.raw.toLong()
            if (keyGeneration > MAX_SAFE_INTEGER) return null
            return RotationNotice(identity.value, keyGeneration)
        }

        private val RFC3339_PATTERN = Regex(
            "^([0-9]{4})-([0-9]{2})-([0-9]{2})[Tt]([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\\.([0-9]{1,9}))?(?:[Zz]|([+-])([0-9]{2}):([0-9]{2}))$",
        )

        /**
         * Parses an RFC 3339 timestamp into epoch milliseconds with pure calendar arithmetic
         * (no clock or time-zone database read). Returns null when the text is not a valid timestamp.
         */
        internal fun parseRfc3339EpochMillis(timestamp: String): Long? {
            val m = RFC3339_PATTERN.matchEntire(timestamp) ?: return null
            val year = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val day = m.groupValues[3].toInt()
            val hour = m.groupValues[4].toInt()
            val minute = m.groupValues[5].toInt()
            val second = m.groupValues[6].toInt()
            val fraction = m.groupValues[7]
            val sign = m.groupValues[8]
            val offsetHours = m.groupValues[9].toIntOrNull() ?: 0
            val offsetMinutes = m.groupValues[10].toIntOrNull() ?: 0
            if (month !in 1..12 || day !in 1..daysInMonth(year, month) ||
                hour !in 0..23 || minute !in 0..59 || second !in 0..59 ||
                offsetHours !in 0..23 || offsetMinutes !in 0..59
            ) {
                return null
            }
            val millis = if (fraction.isEmpty()) 0 else fraction.padEnd(3, '0').substring(0, 3).toInt()
            val days = daysFromCivil(year, month, day)
            val utcMs = (((days * 24L + hour) * 60L + minute) * 60L + second) * 1_000L + millis
            if (sign.isEmpty()) return utcMs
            val offsetMs = (offsetHours * 60L + offsetMinutes) * 60_000L
            return if (sign == "+") utcMs - offsetMs else utcMs + offsetMs
        }

        private fun daysInMonth(year: Int, month: Int): Int = when (month) {
            2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }

        /** Days since 1970-01-01 of a proleptic Gregorian date. */
        private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
            val y = if (month <= 2) year - 1 else year
            val era = Math.floorDiv(y, 400)
            val yearOfEra = y - era * 400
            val shiftedMonth = (month + 9) % 12
            val dayOfYear = (153 * shiftedMonth + 2) / 5 + day - 1
            val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
            return era.toLong() * 146_097L + dayOfEra - 719_468L
        }
    }
}

/**
 * Bounded strict parser for a flat JSON object (the rotation notice): strict UTF-8, a single root
 * object, no empty or duplicate keys, string values and the literals `true`, `false`, `null` and
 * non-negative integers without sign, fraction or exponent; nested values and trailing content are
 * rejected.
 */
internal object StrictFlatJsonObject {
    sealed class Value
    class Text(val value: String) : Value()
    class Literal(val raw: String) : Value()

    private const val MAX_FIELDS = 15
    private val LITERAL = Regex("^(?:true|false|null|0|[1-9][0-9]*)$")

    fun parse(payload: ByteArray): Map<String, Value>? {
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(payload))
                .toString()
        } catch (_: CharacterCodingException) {
            return null
        }
        return Cursor(text).parseRoot()
    }

    private class Cursor(private val text: String) {
        private var index = 0

        fun parseRoot(): Map<String, Value>? {
            skipSpace()
            if (peek() != '{') return null
            index += 1
            val fields = LinkedHashMap<String, Value>()
            skipSpace()
            if (peek() == '}') {
                index += 1
            } else {
                while (true) {
                    skipSpace()
                    val key = readString() ?: return null
                    if (key.isEmpty() || fields.containsKey(key) || fields.size >= MAX_FIELDS) return null
                    skipSpace()
                    if (peek() != ':') return null
                    index += 1
                    skipSpace()
                    val value = readValue() ?: return null
                    fields[key] = value
                    skipSpace()
                    when (peek()) {
                        ',' -> index += 1
                        '}' -> {
                            index += 1
                            break
                        }
                        else -> return null
                    }
                }
            }
            skipSpace()
            return if (index == text.length) fields else null
        }

        private fun readValue(): Value? {
            if (peek() == '"') return readString()?.let { Text(it) }
            val start = index
            while (index < text.length && text[index] !in " \t\r\n,}]") index += 1
            val raw = text.substring(start, index)
            return if (LITERAL.matches(raw)) Literal(raw) else null
        }

        private fun readString(): String? {
            if (peek() != '"') return null
            index += 1
            val out = StringBuilder()
            while (index < text.length) {
                val ch = text[index++]
                when {
                    ch == '"' -> {
                        val decoded = out.toString()
                        return if (isAcceptable(decoded)) decoded else null
                    }
                    ch == '\\' -> {
                        if (index >= text.length) return null
                        when (val escape = text[index++]) {
                            '"', '\\', '/' -> out.append(escape)
                            'b' -> out.append(BACKSPACE)
                            'f' -> out.append(FORM_FEED)
                            'n' -> out.append(LINE_FEED)
                            'r' -> out.append(CARRIAGE_RETURN)
                            't' -> out.append(TAB)
                            'u' -> {
                                if (index + 4 > text.length) return null
                                val hex = text.substring(index, index + 4)
                                if (hex.any { it !in HEX_DIGITS }) return null
                                out.append(hex.toInt(16).toChar())
                                index += 4
                            }
                            else -> return null
                        }
                    }
                    ch.code < 0x20 -> return null
                    else -> out.append(ch)
                }
            }
            return null
        }

        /** Rejects NUL and unpaired UTF-16 surrogates in a decoded string. */
        private fun isAcceptable(value: String): Boolean {
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c.code == 0) return false
                if (Character.isHighSurrogate(c)) {
                    if (i + 1 >= value.length || !Character.isLowSurrogate(value[i + 1])) return false
                    i += 2
                    continue
                }
                if (Character.isLowSurrogate(c)) return false
                i += 1
            }
            return true
        }

        private fun skipSpace() {
            while (index < text.length && text[index] in " \t\r\n") index += 1
        }

        private fun peek(): Char? = if (index < text.length) text[index] else null
    }

    private const val HEX_DIGITS = "0123456789abcdefABCDEF"
    private val BACKSPACE = 8.toChar()
    private val TAB = 9.toChar()
    private val LINE_FEED = 10.toChar()
    private val FORM_FEED = 12.toChar()
    private val CARRIAGE_RETURN = 13.toChar()
}
