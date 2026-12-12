package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.RTCMediaKeyEntry
import com.onesay.sdk.control.generated.RTCMediaKeysResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

/**
 * Installs a 32-byte per-participant E2EE frame-encryption key into a native key ring
 * (such as LiveKit Android's `KeyProvider` / `FrameCryptorKeyProvider`).
 */
fun interface OneSayMediaKeySink {
    suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray)
}

/**
 * Opt-in 15-second coroutine poller for OneSay-managed E2EE media keys
 * (`GET /v1/rtc/connections/{connection_id}/media-keys`).
 *
 * - Receiver keys (current and upcoming epoch) are installed immediately because decryption selects
 *   the key slot carried by each incoming media frame.
 * - Sender keys whose `starts_at` is in the future are staged in memory and deferred until their
 *   epoch begins (`startsAtMs <= nowMs`) so outbound encryption never switches prematurely to an
 *   upcoming slot before peers hold the key.
 * - Resilience invariant: transient HTTP, network, or HTTP 429 rate-limit failures during polling
 *   retain all previously installed keys, notify [onTransientError], and NEVER drop the active call.
 */
class OneSayE2EEKeyPoller(
    val connectionId: String,
    val connectionGeneration: Long,
    private val fetchMediaKeys: suspend () -> RTCMediaKeysResource,
    private val keySink: OneSayMediaKeySink,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val delayProvider: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val onTransientError: ((Throwable) -> Unit)? = null,
) {
    constructor(
        controlClient: OneSayControlClient,
        connectionId: String,
        connectionGeneration: Long,
        keySink: OneSayMediaKeySink,
        pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
        onTransientError: ((Throwable) -> Unit)? = null,
    ) : this(
        connectionId = connectionId,
        connectionGeneration = connectionGeneration,
        fetchMediaKeys = { controlClient.getRTCMediaKeys(connectionId).data },
        keySink = keySink,
        pollIntervalMs = pollIntervalMs,
        onTransientError = onTransientError,
    )

    init {
        if (connectionId.isBlank()) {
            throw OneSayException.invalidArgument("E2EE connectionId must not be blank.")
        }
        if (pollIntervalMs < 1L) {
            throw OneSayException.invalidArgument("E2EE pollIntervalMs must be positive.")
        }
    }

    private val lock = Any()
    private val installedEpochs = HashMap<String, MutableSet<Long>>()
    private var pollingScope: CoroutineScope? = null
    private var pollingJob: Job? = null
    private var pendingSender: PlannedKey? = null
    private var pendingSenderJob: Job? = null

    val isRunning: Boolean
        get() = synchronized(lock) { pollingJob?.isActive == true }

    /**
     * Fetches the current media-key set once, installs receiver keys immediately, installs any
     * currently active sender key, and stages future sender epochs (`startsAt > now`) for deferred
     * activation when their epoch begins.
     */
    suspend fun refreshOnce() {
        val resource = fetchMediaKeys()
        validateResource(resource)

        val receiverPlanned = ArrayList<PlannedKey>()
        val senderPlanned = ArrayList<PlannedKey>()
        try {
            for (receiver in resource.receivers) {
                receiverPlanned.addAll(planKeys(receiver.publisherIdentity, receiver.keys.orEmpty()))
            }
            val sender = resource.sender
            if (sender != null) {
                senderPlanned.addAll(planKeys(sender.publisherIdentity, sender.keys.orEmpty()))
            }

            // Receivers may install current and upcoming epoch keys immediately.
            for (entry in receiverPlanned) {
                installIfNew(entry)
            }

            // Sender activates current epoch immediately and defers future epochs until startsAt.
            // Use max(localClock, resource.issuedAt) as a lower bound so minor client clock lag
            // behind the server still activates the currently effective epoch immediately.
            val nowMs = clockMs()
            val effectiveNowMs = parseRfc3339EpochMillis(resource.issuedAt)?.let { maxOf(nowMs, it) } ?: nowMs
            for (entry in senderPlanned) {
                if (entry.startsAtMs <= effectiveNowMs) {
                    installIfNew(entry)
                } else {
                    stageFutureSenderKey(entry, effectiveNowMs)
                }
            }
        } finally {
            for (entry in receiverPlanned) {
                entry.keyMaterial.fill(0)
            }
            for (entry in senderPlanned) {
                entry.keyMaterial.fill(0)
            }
        }
    }

    /**
     * Activates any staged future sender key whose `starts_at` has now been reached.
     * Useful for deterministic callers or tests driving [refreshOnce] without [start].
     */
    suspend fun activateDueSenderKeys() {
        val due = synchronized(lock) {
            val staged = pendingSender
            if (staged != null && staged.startsAtMs <= clockMs()) {
                pendingSender = null
                staged
            } else {
                null
            }
        }
        if (due != null) {
            try {
                installIfNew(due)
            } finally {
                due.keyMaterial.fill(0)
            }
        }
    }

    /**
     * Starts periodic background polling on [scope].
     *
     * Transient HTTP, 429, or network errors are forwarded to [onTransientError]; installed keys
     * remain intact and the polling coroutine continues until [stop] or [scope] cancellation.
     */
    fun start(scope: CoroutineScope, runImmediately: Boolean = true): Job {
        synchronized(lock) {
            pollingJob?.takeIf { it.isActive }?.let { return it }
            pollingScope = scope
            val job = scope.launch {
                if (!runImmediately) {
                    delayProvider(pollIntervalMs)
                }
                while (isActive) {
                    try {
                        activateDueSenderKeys()
                        refreshOnce()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (error: Throwable) {
                        // Retain all previously installed keys and never close or drop the call.
                        runCatching { onTransientError?.invoke(error) }
                    }
                    delayProvider(pollIntervalMs)
                }
            }
            pollingJob = job
            return job
        }
    }

    fun stop() {
        val jobsToCancel = mutableListOf<Job>()
        synchronized(lock) {
            pollingJob?.let { jobsToCancel.add(it) }
            pollingJob = null
            pendingSenderJob?.let { jobsToCancel.add(it) }
            pendingSenderJob = null
            pendingSender?.keyMaterial?.fill(0)
            pendingSender = null
            pollingScope = null
            installedEpochs.clear()
        }
        for (job in jobsToCancel) {
            job.cancel()
        }
    }

    private suspend fun installIfNew(entry: PlannedKey) {
        val alreadyInstalled = synchronized(lock) {
            installedEpochs[entry.participantIdentity]?.contains(entry.epoch) == true
        }
        if (alreadyInstalled) return
        val copy = entry.keyMaterial.copyOf()
        try {
            keySink.installKey(entry.participantIdentity, entry.keyIndex, copy)
        } finally {
            copy.fill(0)
        }
        synchronized(lock) {
            val epochs = installedEpochs.getOrPut(entry.participantIdentity) { LinkedHashSet() }
            epochs.add(entry.epoch)
            while (epochs.size > MAX_TRACKED_EPOCHS_PER_PARTICIPANT) {
                val oldest = epochs.first()
                epochs.remove(oldest)
            }
        }
    }

    private fun stageFutureSenderKey(entry: PlannedKey, nowMs: Long) {
        var oldJobToCancel: Job? = null
        synchronized(lock) {
            if (installedEpochs[entry.participantIdentity]?.contains(entry.epoch) == true) return
            val existing = pendingSender
            if (existing != null && existing.participantIdentity == entry.participantIdentity && existing.epoch == entry.epoch) {
                return
            }
            existing?.keyMaterial?.fill(0)
            oldJobToCancel = pendingSenderJob
            pendingSenderJob = null
            val staged = PlannedKey(
                participantIdentity = entry.participantIdentity,
                epoch = entry.epoch,
                keyIndex = entry.keyIndex,
                startsAtMs = entry.startsAtMs,
                keyMaterial = entry.keyMaterial.copyOf(),
            )
            pendingSender = staged
            val scope = pollingScope
            if (scope != null && pollingJob?.isActive == true) {
                val activationDelayMs = (staged.startsAtMs - nowMs).coerceAtLeast(0L)
                pendingSenderJob = scope.launch {
                    delayProvider(activationDelayMs)
                    val target = synchronized(lock) {
                        if (pendingSender === staged) {
                            pendingSender = null
                            pendingSenderJob = null
                            staged
                        } else {
                            null
                        }
                    }
                    if (target != null) {
                        try {
                            installIfNew(target)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (error: Throwable) {
                            runCatching { onTransientError?.invoke(error) }
                        } finally {
                            target.keyMaterial.fill(0)
                        }
                    }
                }
            }
        }
        oldJobToCancel?.cancel()
    }

    private fun validateResource(resource: RTCMediaKeysResource) {
        if (resource.connectionId != connectionId ||
            resource.connectionGeneration != connectionGeneration ||
            resource.mediaEncryption != "e2ee" ||
            resource.receivers.size > MAX_RECEIVERS
        ) {
            throw OneSayException(
                errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                message = "RTC media key response does not match active E2EE connection.",
                errorType = "sdk.rtc_encryption",
                isRetryable = false,
            )
        }
    }

    private fun planKeys(identity: String, keys: List<RTCMediaKeyEntry>): List<PlannedKey> {
        if (identity.isBlank() || keys.isEmpty() || keys.size > 2) {
            throw OneSayException(
                errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                message = "RTC media key entry list for '$identity' is invalid.",
                errorType = "sdk.rtc_encryption",
                isRetryable = false,
            )
        }
        val planned = ArrayList<PlannedKey>(keys.size)
        try {
            for (entry in keys) {
                val expectedSlot = Math.floorMod(entry.epoch, MEDIA_KEY_RING_SIZE.toLong()).toInt()
                val raw = OneSayBase64.decodeStandard(entry.key)
                val startsAtMs = parseRfc3339EpochMillis(entry.startsAt)
                val endsAtMs = parseRfc3339EpochMillis(entry.endsAt)
                if (entry.epoch < 0L ||
                    entry.keyIndex !in 0 until MEDIA_KEY_RING_SIZE ||
                    entry.keyIndex != expectedSlot ||
                    raw == null ||
                    raw.size != MEDIA_KEY_BYTES ||
                    startsAtMs == null ||
                    endsAtMs == null ||
                    startsAtMs >= endsAtMs
                ) {
                    raw?.fill(0)
                    throw OneSayException(
                        errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                        message = "RTC media key material, window, or slot index for '$identity' is invalid.",
                        errorType = "sdk.rtc_encryption",
                        isRetryable = false,
                    )
                }
                planned.add(PlannedKey(identity, entry.epoch, entry.keyIndex, startsAtMs, raw))
            }
            return planned
        } catch (t: Throwable) {
            for (item in planned) item.keyMaterial.fill(0)
            throw t
        }
    }

    private class PlannedKey(
        val participantIdentity: String,
        val epoch: Long,
        val keyIndex: Int,
        val startsAtMs: Long,
        val keyMaterial: ByteArray,
    )

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS: Long = 15_000L
        const val MEDIA_KEY_RING_SIZE: Int = 16
        const val MEDIA_KEY_BYTES: Int = 32
        private const val MAX_RECEIVERS: Int = 64
        private const val MAX_TRACKED_EPOCHS_PER_PARTICIPANT: Int = 8

        private val RFC3339_PATTERN = Regex(
            "^([0-9]{4})-([0-9]{2})-([0-9]{2})[Tt]([0-9]{2}):([0-9]{2}):([0-9]{2})(?:\\.([0-9]{1,9}))?(?:[Zz]|([+-])([0-9]{2}):([0-9]{2}))$",
        )

        internal fun parseRfc3339EpochMillis(timestamp: String): Long? {
            val m = RFC3339_PATTERN.matchEntire(timestamp) ?: return null
            val year = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt()
            val day = m.groupValues[3].toInt()
            val hour = m.groupValues[4].toInt()
            val minute = m.groupValues[5].toInt()
            val second = m.groupValues[6].toInt()
            val frac = m.groupValues[7]
            val sign = m.groupValues[8]
            val offHour = m.groupValues[9].toIntOrNull() ?: 0
            val offMin = m.groupValues[10].toIntOrNull() ?: 0
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
                return null
            }
            if (offHour !in 0..23 || offMin !in 0..59) return null
            val millis = if (frac.isEmpty()) {
                0
            } else {
                frac.padEnd(3, '0').substring(0, 3).toInt()
            }
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                isLenient = false
                clear()
                set(year, month - 1, day, hour, minute, second)
                set(Calendar.MILLISECOND, millis)
            }
            val utcMs = runCatching { cal.timeInMillis }.getOrNull() ?: return null
            if (sign.isEmpty()) return utcMs
            val offsetMs = ((offHour * 60L) + offMin) * 60_000L
            return if (sign == "+") utcMs - offsetMs else utcMs + offsetMs
        }
    }
}
