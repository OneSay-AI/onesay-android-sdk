package com.onesay.sdk.rtc.android

import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.rtc.core.OneSayE2EEKeyPoller
import com.onesay.sdk.rtc.core.OneSayMediaKeySink
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.e2ee.KeyProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import java.util.concurrent.ConcurrentHashMap

/**
 * Opt-in Android [KeyProvider] bridge wiring [OneSayE2EEKeyPoller] into upstream LiveKit
 * [BaseKeyProvider] and `FrameCryptorKeyProvider`.
 *
 * Preserves LiveKit's stock `ratchetSalt` (`"LKFrameEncryptionKey"`) for wire interoperability
 * across Android, iOS, Web, and Agent Workers (`enableSharedKey = false`, `ratchetWindowSize = 0`,
 * `keyRingSize = 16`), and tracks the active per-participant `latestSetIndex` thread-safely so
 * non-zero `epoch % 16` slots encrypt and decrypt cleanly.
 *
 * Pass [e2eeOptions] directly into stock LiveKit `RoomOptions(e2eeOptions = ...)` when E2EE mode
 * is selected. Transient polling failures retain existing keys and never drop the active room.
 */
class OneSayE2EEKeyProvider(
    controlClient: OneSayControlClient,
    connectionId: String,
    connectionGeneration: Long,
    pollIntervalMs: Long = OneSayE2EEKeyPoller.DEFAULT_POLL_INTERVAL_MS,
    onTransientError: ((Throwable) -> Unit)? = null,
    private val baseKeyProvider: BaseKeyProvider = BaseKeyProvider(
        ratchetWindowSize = 0,
        enableSharedKey = false,
        keyRingSize = OneSayE2EEKeyPoller.MEDIA_KEY_RING_SIZE,
    ),
) : KeyProvider by baseKeyProvider {

    private val latestSetIndex = ConcurrentHashMap<String, Int>()

    private val keySink = OneSayMediaKeySink { participantIdentity, keyIndex, keyMaterial ->
        baseKeyProvider.rtcKeyProvider.setKey(participantIdentity, keyIndex, keyMaterial)
        latestSetIndex[participantIdentity] = keyIndex
    }

    val poller: OneSayE2EEKeyPoller = OneSayE2EEKeyPoller(
        controlClient = controlClient,
        connectionId = connectionId,
        connectionGeneration = connectionGeneration,
        keySink = keySink,
        pollIntervalMs = pollIntervalMs,
        onTransientError = onTransientError,
    )

    override fun setKey(key: String, participantId: String?, keyIndex: Int?) {
        baseKeyProvider.setKey(key, participantId, keyIndex)
        if (participantId != null) {
            latestSetIndex[participantId] = keyIndex ?: 0
        }
    }

    override fun getLatestKeyIndex(participantId: String): Int =
        latestSetIndex[participantId] ?: baseKeyProvider.getLatestKeyIndex(participantId)

    fun e2eeOptions(): E2EEOptions = E2EEOptions(keyProvider = this)

    suspend fun refreshOnce() {
        poller.refreshOnce()
    }

    fun startPolling(scope: CoroutineScope, runImmediately: Boolean = true): Job =
        poller.start(scope = scope, runImmediately = runImmediately)

    fun stopPolling() {
        poller.stop()
    }
}
