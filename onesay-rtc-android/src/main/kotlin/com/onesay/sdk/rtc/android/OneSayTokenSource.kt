package com.onesay.sdk.rtc.android

import com.onesay.sdk.control.JvmHttpUrlConnectionTransport
import com.onesay.sdk.control.OneSayHttpTransport
import com.onesay.sdk.control.generated.DeviceAgentCallListResponse
import com.onesay.sdk.control.generated.VisitorConsentResponse
import com.onesay.sdk.rtc.core.OneSayConsentStateMachine
import com.onesay.sdk.rtc.core.OneSayTokenResponse
import com.onesay.sdk.rtc.core.OneSayTokenSourceConfig
import com.onesay.sdk.rtc.core.OneSayTokenSourceCore
import io.livekit.android.token.ConfigurableTokenSource
import io.livekit.android.token.TokenRequestOptions
import io.livekit.android.token.TokenSourceResponse
import kotlinx.coroutines.CancellationException

/**
 * Thin Android adapter implementing upstream `io.livekit.android.token.ConfigurableTokenSource`
 * and bridging [OneSayTokenSourceCore] directly into `TokenSourceResponse`.
 *
 * Applications pass this instance (or [asLiveKitTokenSource], or the returned [TokenSourceResponse])
 * straight into unmodified LiveKit `Room` / `Session` / `RoomScope` APIs. LiveKit's stock
 * `AudioSwitchHandler` remains the sole owner of Android audio routing and audio focus; echo
 * cancellation is WebRTC's, as LiveKit sets it up.
 */
class OneSayTokenSource(
    val core: OneSayTokenSourceCore,
) : ConfigurableTokenSource {
    constructor(
        config: OneSayTokenSourceConfig,
        transport: OneSayHttpTransport = JvmHttpUrlConnectionTransport(),
        consentStateMachine: OneSayConsentStateMachine? = null,
    ) : this(
        OneSayTokenSourceCore(
            config = config,
            transport = transport,
            consentStateMachine = consentStateMachine,
        ),
    )

    val consentStateMachine: OneSayConsentStateMachine?
        get() = core.consentStateMachine

    val isCleared: Boolean
        get() = core.isCleared

    val latestConnectionId: String?
        get() = core.latestConnectionId

    val latestConnectionGeneration: Long?
        get() = core.latestConnectionGeneration

    /**
     * Implements upstream [ConfigurableTokenSource.fetch], returning a LiveKit [TokenSourceResponse].
     */
    override suspend fun fetch(options: TokenRequestOptions): Result<TokenSourceResponse> =
        fetchTokenResponse()

    /**
     * Fetches OneSay admission material and converts it directly into an upstream LiveKit
     * [TokenSourceResponse]. Never hides or wraps LiveKit `Room` or `Session`.
     */
    suspend fun fetchTokenResponse(isRejoin: Boolean = false): Result<TokenSourceResponse> =
        try {
            val raw: OneSayTokenResponse = core.fetch(isRejoin = isRejoin)
            Result.success(
                TokenSourceResponse(
                    serverUrl = raw.serverUrl,
                    participantToken = raw.participantToken,
                    participantName = raw.participantName,
                    roomName = raw.roomName,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }

    /**
     * Exposes this adapter directly as an upstream LiveKit [ConfigurableTokenSource].
     */
    fun asLiveKitTokenSource(): ConfigurableTokenSource = this

    suspend fun grantVisitorContentConsent(
        noticeVersion: String? = null,
        idempotencyKey: String? = null,
    ): VisitorConsentResponse = core.grantVisitorContentConsent(
        noticeVersion = noticeVersion,
        idempotencyKey = idempotencyKey,
    )

    suspend fun withdrawVisitorContentConsent(
        idempotencyKey: String? = null,
    ): VisitorConsentResponse = core.withdrawVisitorContentConsent(
        idempotencyKey = idempotencyKey,
    )

    /**
     * Optional post-disconnect diagnostic helper for Device mode. Call only after LiveKit
     * disconnects to inspect OneSay business `end_reason` values.
     */
    suspend fun fetchDeviceCallEndReason(): DeviceAgentCallListResponse =
        core.fetchDeviceCallEndReason()

    /**
     * Immediately zeroes in-memory guest secrets and cancels any in-flight admission fetch.
     * Create a fresh [OneSayTokenSource] instance for subsequent calls.
     */
    fun clearSecrets() {
        core.clearSecrets()
    }
}
