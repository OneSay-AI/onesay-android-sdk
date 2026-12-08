package com.onesay.sdk.rtc.android

import com.onesay.sdk.rtc.core.OneSayConsentSnapshot
import com.onesay.sdk.rtc.core.OneSayConsentStateMachine
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Non-intrusive observer that attaches to an unmodified upstream LiveKit [Room] and feeds
 * `onesay.consent.content_delivery` / `onesay.consent.epoch` local-participant attributes into
 * [OneSayConsentStateMachine].
 *
 * Preserves all subscriptions and listeners across `RoomEvent.Reconnecting` /
 * `RoomEvent.SignalReconnecting`.
 */
class OneSayConsentObserver(
    val stateMachine: OneSayConsentStateMachine = OneSayConsentStateMachine(),
) {
    val state: StateFlow<OneSayConsentSnapshot>
        get() = stateMachine.state

    /**
     * Collects [Room.events] on [scope] until the scope or returned [Job] is cancelled.
     */
    fun observe(room: Room, scope: CoroutineScope): Job {
        stateMachine.observeParticipantAttributes(room.localParticipant.attributes)
        return scope.launch(start = CoroutineStart.UNDISPATCHED) {
            room.events.collect { event ->
                when (event) {
                    is RoomEvent.Connected -> {
                        stateMachine.observeParticipantAttributes(room.localParticipant.attributes)
                    }
                    is RoomEvent.Reconnected -> {
                        stateMachine.observeParticipantAttributes(room.localParticipant.attributes)
                    }
                    is RoomEvent.ParticipantAttributesChanged -> {
                        if (event.participant == room.localParticipant) {
                            stateMachine.observeParticipantAttributes(event.participant.attributes)
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}
