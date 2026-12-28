package com.onesay.sdk.rtc.android

import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayE2ee
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.rtc.core.OneSayMediaKeyController
import com.onesay.sdk.rtc.core.OneSayMediaKeySink
import com.onesay.sdk.rtc.core.OneSaySenderKeyIndexTracker
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.e2ee.E2EEState
import io.livekit.android.e2ee.KeyProvider
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.AudioTrackPublishOptions
import io.livekit.android.room.participant.LocalParticipant
import io.livekit.android.room.participant.VideoTrackPublishOptions
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.LocalTrackPublication
import io.livekit.android.room.track.LocalVideoTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import livekit.org.webrtc.FrameCryptorKeyDerivationAlgorithm
import java.util.concurrent.ConcurrentHashMap

/**
 * Opt-in Android [KeyProvider] that installs OneSay media keys into upstream LiveKit
 * [BaseKeyProvider] (`rtcKeyProvider.setKey`) through [OneSayMediaKeyController].
 *
 * The default [BaseKeyProvider] sets `enableSharedKey = false`, `ratchetWindowSize = 0`,
 * `keyRingSize = 16` and `keyDerivationAlgorithm = FrameCryptorKeyDerivationAlgorithm.HKDF`, so each
 * frame key is derived with HKDF and is the same as the JavaScript SDK's; every other option,
 * including `ratchetSalt`, keeps LiveKit Android's default. A caller-supplied `baseKeyProvider` must
 * also use `FrameCryptorKeyDerivationAlgorithm.HKDF` and the default salt, or its frame keys differ
 * from the other OneSay SDKs' and mixed calls cannot decrypt. Encryption is media only: LiveKit
 * Android encrypts data packets only when `E2EEManager.dataChannelEncryptionEnabled` is set, which
 * this SDK leaves off. [getLatestKeyIndex] returns the local sender's active key index, which
 * LiveKit's `E2EEManager` reads when it creates the frame cryptor of a local track.
 *
 * Usage: pass [e2eeOptions] into stock `RoomOptions(e2eeOptions = ...)`, call [observe] with the
 * stock [Room], call [refresh] before `Room.connect` (a failure must fail the join closed), and
 * connect. Keys are then read again only on a server rotation notice, a reconnect, or a bounded
 * self-heal after an E2EE failure or a track from an unknown publisher; there is no polling.
 * A failed background read keeps the installed keys, never disconnects the Room and reports
 * through `failed` once per failure episode.
 *
 * Sender key rotation: LiveKit Android 2.31.0 reads [getLatestKeyIndex] only when it creates the
 * frame cryptor of a local track (`E2EEManager.addRtpSender`) and has no API to change the cryptor's
 * key index later (upstream pull request 1042 is open). The service moves every remaining E2EE
 * participant to a new key generation when a participant leaves, is revoked or has its permissions
 * reduced. So when such a rotation changes the active sender key index, the observed Room's
 * already published local tracks are published again: each unmuted local track goes through
 * `LocalParticipant.unpublishTrack(track, stopOnUnpublish = false)` and is published again with its
 * original options (`publishAudioTrack` / `publishVideoTrack`), following the unpublish/publish order
 * of upstream's own `LocalParticipant.republishTracks`. One deliberate difference from upstream's
 * `republishTracks`: upstream removes every track from the Room first and leaves muted tracks out
 * of the Room, whereas OneSay leaves a muted publication in the Room and defers its
 * unpublish/republish until local `RoomEvent.TrackUnmuted` (LiveKit cannot publish a muted track). A re-key to the same index
 * needs no new publish. Then participants who join later can decrypt the track, and a removed
 * participant's earlier key no longer does. Subscribers see the track leave and come back under a
 * new track SID, with a short media gap; this happens only when a participant leaves, is revoked or
 * loses permissions. An app that caches a `LocalTrackPublication` object across a rotation holds a
 * stale publication (old SID) and should look publications up again (for example by source). Because
 * upstream `LocalParticipant.unpublishTrack` / `publish*` share no public lock, a narrow concurrent
 * race remains if the app unpublishes or mutes a track at the exact moment a republish runs (OneSay
 * drops stale IDs on `RoomEvent.TrackUnpublished` and re-checks `publication.muted` and
 * `track.enabled` before and after `unpublishTrack` to narrow that window). A track that cannot be
 * published again is left out of the Room (it is not stopped) and is reported through `failed` as a
 * non-retryable `sdk.rtc_encryption` error. `observe(room, republishLocalTracks = false)` turns this
 * off: then an already published local track keeps the previous generation's key until the app
 * publishes it again, later joiners cannot decrypt it, and the rotation does not protect it.
 * [OneSayMediaKeyController.activeSenderKeyIndex] of [controller] is the index that a local track
 * published now uses.
 */
class OneSayE2EEKeyProvider(
    controlClient: OneSayControlClient,
    connectionId: String,
    roomId: String,
    connectionGeneration: Long,
    private val scope: CoroutineScope,
    failed: ((OneSayException) -> Unit)? = null,
    private val baseKeyProvider: BaseKeyProvider = newBaseKeyProvider(),
) : KeyProvider by baseKeyProvider {

    init {
        // This release refuses E2EE media calls (see OneSayE2ee): no key provider is built, also when
        // the caller passes a base key provider of its own.
        OneSayE2ee.ensureSupported()
    }

    private val latestSetIndex = ConcurrentHashMap<String, Int>()

    @Volatile
    private var localIdentity: () -> String? = { null }

    /** Reports a local track that could not be published again after a sender rotation. */
    private val republishFailed: ((OneSayException) -> Unit)? = failed

    private val senderKeyIndexTracker = OneSaySenderKeyIndexTracker()

    @Volatile
    private var observedRoom: Room? = null

    @Volatile
    private var republishLocalTracks = true

    private val republishRequests = Channel<Unit>(Channel.CONFLATED)

    private val keySink = object : OneSayMediaKeySink {
        override suspend fun installKey(participantIdentity: String, keyIndex: Int, keyMaterial: ByteArray) {
            val installed = try {
                baseKeyProvider.rtcKeyProvider.setKey(participantIdentity, keyIndex, keyMaterial)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: OneSayException) {
                throw error
            } catch (_: Exception) {
                false
            }
            if (!installed) {
                throw OneSayException(
                    errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                    message = "RTC media key could not be installed.",
                    errorType = "sdk.rtc_encryption",
                    httpStatus = null,
                    isRetryable = false,
                )
            }
            latestSetIndex[participantIdentity] = keyIndex
        }

        override suspend fun activateSenderKeyIndex(keyIndex: Int, participantIdentity: String) {
            latestSetIndex[participantIdentity] = keyIndex
            onSenderKeyIndexActivated(keyIndex)
        }
    }

    val controller: OneSayMediaKeyController = OneSayMediaKeyController(
        controlClient = controlClient,
        connectionId = connectionId,
        roomId = roomId,
        connectionGeneration = connectionGeneration,
        sink = keySink,
        scope = scope,
        localIdentity = { localIdentity() },
        failed = failed,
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

    /** Reads and installs the join-time keys; call it before `Room.connect` and fail the join if it throws. */
    suspend fun refresh() {
        controller.refresh()
    }

    /**
     * Feeds the stock [Room]'s own events into the controller until the Room disconnects:
     * `RoomEvent.DataReceived` from the LiveKit server (no participant, empty participant identity)
     * on topic `onesay.e2ee.rotate` -> rotation notice; `RoomEvent.TrackE2EEStateEvent` failure
     * states -> self-heal; `RoomEvent.TrackSubscribed` -> self-heal for an unknown publisher;
     * `RoomEvent.Reconnected` -> read again; `RoomEvent.Disconnected` -> [dispose].
     *
     * With [republishLocalTracks] (the default), a sender rotation that changes the active key index
     * publishes the Room's already published local tracks again (see the class documentation); a
     * muted one when `RoomEvent.TrackUnmuted` reports it unmuted, and any still waiting after a
     * `RoomEvent.Reconnected`.
     */
    fun observe(room: Room, scope: CoroutineScope = this.scope, republishLocalTracks: Boolean = true): Job {
        localIdentity = { room.localParticipant.identity?.value }
        this.republishLocalTracks = republishLocalTracks
        observedRoom = room
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (republishLocalTracks) {
                launch {
                    for (request in republishRequests) {
                        republishStaleSenderTracks(room)
                    }
                }
            }
            room.events.collect { event ->
                when (event) {
                    is RoomEvent.DataReceived -> {
                        // LiveKit Android's DataReceived does not report the packet kind.
                        val senderPresent = event.participant != null || event.participantIdentity.isNotEmpty()
                        if (OneSayMediaKeyController.isServerRotationNotice(
                                senderPresent = senderPresent,
                                reliable = null,
                                topic = event.topic,
                                payloadSize = event.data.size,
                            )
                        ) {
                            controller.onRotationNotice(event.data)
                        }
                    }
                    is RoomEvent.TrackE2EEStateEvent -> {
                        if (event.state in FAILURE_STATES) {
                            controller.onEncryptionError(event.participant.identity?.value)
                        }
                    }
                    is RoomEvent.TrackSubscribed -> controller.onTrackSubscribed(event.participant.identity?.value)
                    is RoomEvent.TrackUnmuted -> {
                        if (republishLocalTracks &&
                            event.participant is LocalParticipant &&
                            senderKeyIndexTracker.isStale(event.publication.sid)
                        ) {
                            republishRequests.trySend(Unit)
                        }
                    }
                    is RoomEvent.TrackUnpublished -> {
                        if (republishLocalTracks && event.participant is LocalParticipant) {
                            senderKeyIndexTracker.forget(event.publication.sid)
                        }
                    }
                    is RoomEvent.Reconnected -> {
                        controller.onReconnected()
                        if (republishLocalTracks && senderKeyIndexTracker.staleTrackIds().isNotEmpty()) {
                            republishRequests.trySend(Unit)
                        }
                    }
                    is RoomEvent.Disconnected -> {
                        dispose()
                        cancel()
                    }
                    else -> Unit
                }
            }
        }
    }

    /** Stops all further key reads (also done automatically on `RoomEvent.Disconnected`). */
    fun dispose() {
        controller.dispose()
        senderKeyIndexTracker.clear()
        observedRoom = null
    }

    /**
     * Runs right after the active sender index became visible through [getLatestKeyIndex]. Upstream adds
     * a publication to `trackPublications` before it creates the publication's frame cryptor, so every
     * local track whose cryptor read an earlier index is in this snapshot.
     */
    private fun onSenderKeyIndexActivated(keyIndex: Int) {
        if (!republishLocalTracks) return
        val room = observedRoom
        val anyStale = senderKeyIndexTracker.onSenderKeyIndexActivated(keyIndex) {
            room?.localParticipant?.trackPublications
                ?.filterValues { it is LocalTrackPublication }
                ?.keys
                .orEmpty()
        }
        if (anyStale && room != null) {
            republishRequests.trySend(Unit)
        }
    }

    /**
     * Publishes each stale local track again with its original options, following the unpublish/publish
     * order of upstream's `LocalParticipant.republishTracks`. Deliberate difference from upstream: a
     * muted track stays in the Room and waits for local `RoomEvent.TrackUnmuted` instead of being
     * removed and left out of the Room. A track that is gone (removed by the app, or already published
     * again under a new SID by a full reconnect) is dropped. Re-checking `trackPublications`,
     * `publication.muted` and `track.enabled` narrows (but cannot eliminate, because upstream exposes no
     * public publish lock) a concurrent race with an app's own unpublish or mute. Nothing runs while the
     * Room is not connected; `RoomEvent.Reconnected` asks again.
     */
    private suspend fun republishStaleSenderTracks(room: Room) {
        for (trackId in senderKeyIndexTracker.staleTrackIds()) {
            if (room.state != Room.State.CONNECTED) return
            val participant = room.localParticipant
            val publication = participant.trackPublications[trackId] as? LocalTrackPublication
            val track = publication?.track
            if (publication == null || track == null) {
                senderKeyIndexTracker.forget(trackId)
                continue
            }
            if (publication.muted || !track.enabled) continue
            if (track !is LocalAudioTrack && track !is LocalVideoTrack) {
                senderKeyIndexTracker.forget(trackId)
                continue
            }
            if (participant.trackPublications[trackId] !== publication || publication.muted || !track.enabled) {
                continue
            }
            senderKeyIndexTracker.forget(trackId)
            val published: Boolean? = try {
                participant.unpublishTrack(track, stopOnUnpublish = false)
                if (publication.muted || !track.enabled || room.state != Room.State.CONNECTED) {
                    null
                } else {
                    when (track) {
                        is LocalAudioTrack -> {
                            val options = publication.options as? AudioTrackPublishOptions
                            if (options != null) {
                                participant.publishAudioTrack(track, options)
                            } else {
                                participant.publishAudioTrack(track)
                            }
                        }
                        is LocalVideoTrack -> {
                            val options = publication.options as? VideoTrackPublishOptions
                            if (options != null) {
                                participant.publishVideoTrack(track, options)
                            } else {
                                participant.publishVideoTrack(track)
                            }
                        }
                        else -> false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                false
            }
            if (published == false) reportRepublishFailure()
        }
    }

    private fun reportRepublishFailure() {
        val error = OneSayException(
            errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
            message = "A local track could not be published again with the new media key.",
            errorType = "sdk.rtc_encryption",
            httpStatus = null,
            isRetryable = false,
        )
        runCatching { republishFailed?.invoke(error) }
    }

    private companion object {
        val FAILURE_STATES = setOf(
            E2EEState.MISSING_KEY,
            E2EEState.ENCRYPTION_FAILED,
            E2EEState.DECRYPTION_FAILED,
            E2EEState.INTERNAL_ERROR,
        )
    }
}

/**
 * The default LiveKit key provider of [OneSayE2EEKeyProvider]. It asks the E2EE gate first: building
 * LiveKit's `BaseKeyProvider` calls native code, and a refused E2EE call fails with the gate's own
 * `sdk.rtc_encryption` error before that.
 */
private fun newBaseKeyProvider(): BaseKeyProvider {
    OneSayE2ee.ensureSupported()
    return BaseKeyProvider(
        ratchetWindowSize = 0,
        enableSharedKey = false,
        keyRingSize = OneSayMediaKeyController.MEDIA_KEY_RING_SIZE,
        keyDerivationAlgorithm = FrameCryptorKeyDerivationAlgorithm.HKDF,
    )
}
