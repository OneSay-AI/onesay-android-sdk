package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.JvmHttpUrlConnectionTransport
import com.onesay.sdk.control.OneSayAuthConfig
import com.onesay.sdk.control.OneSayControlClient
import com.onesay.sdk.control.OneSayControlConfig
import com.onesay.sdk.control.OneSayE2ee
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.OneSayHttpTransport
import com.onesay.sdk.control.OneSayIdempotency
import com.onesay.sdk.control.OneSayTokenProvider
import com.onesay.sdk.control.RTCConnectionCreateOutcome
import com.onesay.sdk.control.DeviceAgentCallStartOutcome
import com.onesay.sdk.control.generated.AgentCallJoinRequest
import com.onesay.sdk.control.generated.DeviceAgentCallListResponse
import com.onesay.sdk.control.generated.DeviceAgentCallStartRequest
import com.onesay.sdk.control.generated.OneSayContractProtocol
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.RTCConnectionAgentOptions
import com.onesay.sdk.control.generated.RTCConnectionCreateRequest
import com.onesay.sdk.control.generated.RTCConnectionMaterial
import com.onesay.sdk.control.generated.VisitorConsentRequest
import com.onesay.sdk.control.generated.VisitorConsentResponse
import com.onesay.sdk.control.generated.VisitorConsentWithdrawRequest
import com.onesay.sdk.control.generated.VisitorContentConsentDecisionInput
import com.onesay.sdk.control.generated.VisitorContentConsentState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.net.URI

/**
 * Platform-independent token response returned by [OneSayTokenSourceCore], designed to map
 * 1:1 into LiveKit Android's `TokenSourceResponse`.
 */
data class OneSayTokenResponse(
    val serverUrl: String,
    val participantToken: String,
    val participantName: String? = null,
    val roomName: String? = null,
    val connectionId: String? = null,
    val roomId: String? = null,
    val participantId: String? = null,
    val connectionGeneration: Long? = null,
    val agentCallLinkId: String? = null,
    val contentConsentState: VisitorContentConsentState? = null,
    val contentConsentEpoch: Long? = null,
)

sealed interface OneSayTokenSourceConfig {
    val environment: OneSayEnvironment
    val httpTimeoutMs: Long

    /**
     * Mode A — Anonymous shareable Agent call link (`POST /v1/agent-calls/join`).
     * Caches `rejoin_secret` strictly in memory for reconnects and zeroes it on `clearSecrets()`.
     */
    data class Guest(
        override val environment: OneSayEnvironment = OneSayEnvironment.Production,
        val joinSecret: String,
        val displayName: String,
        val initialRejoinSecret: String? = null,
        val visitorContentConsent: VisitorContentConsentDecisionInput? = null,
        val initialIdempotencyKey: String? = null,
        val contractProtocol: OneSayContractProtocol? = null,
        override val httpTimeoutMs: Long = OneSayHttpTransport.DEFAULT_HTTP_TIMEOUT_MS,
    ) : OneSayTokenSourceConfig {
        init {
            validateDisplayName(displayName)
            if (joinSecret.isBlank()) {
                throw OneSayException.invalidArgument("Guest joinSecret must not be blank.")
            }
            if (initialRejoinSecret != null && initialRejoinSecret.isBlank()) {
                throw OneSayException.invalidArgument("Guest initialRejoinSecret must not be blank when supplied.")
            }
            if (initialIdempotencyKey != null) {
                OneSayIdempotency.requireValid(initialIdempotencyKey)
            }
        }
    }

    /**
     * Mode B — Authenticated room connection admission (`POST /v1/rtc/connections`).
     * Handles HTTP 202 room-preparation polling using derived `<idempotencyKey>:ready-<n>` keys.
     */
    data class Authenticated(
        override val environment: OneSayEnvironment = OneSayEnvironment.Production,
        val tokenProvider: OneSayTokenProvider,
        val roomId: String,
        val appSessionId: String,
        val mediaEncryption: String? = null,
        val microphoneSourceId: String? = null,
        val agent: RTCConnectionAgentOptions? = null,
        val delegationId: String? = null,
        val initialIdempotencyKey: String? = null,
        val contractProtocol: OneSayContractProtocol? = null,
        val maxPreparationAttempts: Int = DEFAULT_MAX_PREPARATION_ATTEMPTS,
        override val httpTimeoutMs: Long = OneSayHttpTransport.DEFAULT_HTTP_TIMEOUT_MS,
    ) : OneSayTokenSourceConfig {
        init {
            if (roomId.isBlank()) throw OneSayException.invalidArgument("roomId must not be blank.")
            if (appSessionId.isBlank()) throw OneSayException.invalidArgument("appSessionId must not be blank.")
            if (mediaEncryption != null && mediaEncryption != "e2ee") {
                throw OneSayException.invalidArgument("mediaEncryption must be 'e2ee' when specified.")
            }
            if (maxPreparationAttempts < 0 || maxPreparationAttempts > 100) {
                throw OneSayException.invalidArgument("maxPreparationAttempts must be within 0..100.")
            }
            if (initialIdempotencyKey != null) {
                OneSayIdempotency.requireValid(initialIdempotencyKey)
            }
        }
    }

    /**
     * Mode C — Device-initiated Agent call (`POST /v1/devices/{device_id}/agent-calls`).
     * Never emits `OneSay-Registry-Digest`.
     */
    data class Device(
        override val environment: OneSayEnvironment = OneSayEnvironment.Production,
        val tokenProvider: OneSayTokenProvider,
        val deviceId: String,
        val agentProfile: String = DEFAULT_DEVICE_AGENT_PROFILE,
        val sourceId: String? = null,
        val initialIdempotencyKey: String? = null,
        val maxPreparationAttempts: Int = DEFAULT_MAX_PREPARATION_ATTEMPTS,
        override val httpTimeoutMs: Long = OneSayHttpTransport.DEFAULT_HTTP_TIMEOUT_MS,
    ) : OneSayTokenSourceConfig {
        init {
            if (deviceId.isBlank()) throw OneSayException.invalidArgument("deviceId must not be blank.")
            if (agentProfile.isBlank()) throw OneSayException.invalidArgument("agentProfile must not be blank.")
            if (maxPreparationAttempts < 0 || maxPreparationAttempts > 100) {
                throw OneSayException.invalidArgument("maxPreparationAttempts must be within 0..100.")
            }
            if (initialIdempotencyKey != null) {
                OneSayIdempotency.requireValid(initialIdempotencyKey)
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_PREPARATION_ATTEMPTS: Int = 20

        /**
         * The default agent profile for Mode C device-initiated calls: `call`, the Environment's realtime Agent, the one
         * profile OneSay offers. The service refuses any other profile with `resource_not_found`.
         */
        const val DEFAULT_DEVICE_AGENT_PROFILE: String = "call"

        private fun validateDisplayName(name: String) {
            if (name.isBlank() || name.length > 64 || name.any { it.code < 0x20 || it.code == 0x7F }) {
                throw OneSayException.invalidArgument("displayName must be 1..64 printable characters.")
            }
        }
    }
}

/**
 * Coroutine-safe pre-join token source core supporting Guest, Authenticated, and Device admission
 * modes for LiveKit Android `TokenSource` composition.
 *
 * Enforces:
 * - Zero client-side wall-clock JWT validation (LiveKit validates JWT lifetimes authoritatively).
 * - Zero post-join Control API calls and zero local call-expiry timers.
 * - Strict 64 KiB response wire bound on all RTC/Guest admission calls.
 * - In-memory `rejoinSecret` storage with immediate zeroization and in-flight cancellation on
 *   [clearSecrets], re-checking cleared state after every suspension point before persisting
 *   `rejoinSecret` or returning `participantToken`.
 */
class OneSayTokenSourceCore(
    val config: OneSayTokenSourceConfig,
    transport: OneSayHttpTransport = JvmHttpUrlConnectionTransport(),
    val consentStateMachine: OneSayConsentStateMachine? = null,
    private val delayProvider: suspend (Long) -> Unit = { ms -> delay(ms) },
) {
    private val controlClient: OneSayControlClient = createControlClient(config, transport)
    private val stateLock = Any()
    private val inFlightSupervisor = SupervisorJob()

    @Volatile
    private var cleared: Boolean = false

    private var usedInitialKey: Boolean = false
    private var hasJoined: Boolean = false
    private var joinSecretChars: CharArray? = (config as? OneSayTokenSourceConfig.Guest)?.joinSecret?.toCharArray()
    private var rejoinSecretChars: CharArray? = (config as? OneSayTokenSourceConfig.Guest)?.initialRejoinSecret?.toCharArray()
    private var lastConnectionId: String? = null
    private var lastConnectionGeneration: Long? = null
    private var lastRoomId: String? = null

    val isCleared: Boolean
        get() = cleared

    val hasCachedRejoinSecret: Boolean
        get() = synchronized(stateLock) { !cleared && rejoinSecretChars != null }

    val latestConnectionId: String?
        get() = synchronized(stateLock) { lastConnectionId }

    val latestConnectionGeneration: Long?
        get() = synchronized(stateLock) { lastConnectionGeneration }

    val latestRoomId: String?
        get() = synchronized(stateLock) { lastRoomId }

    /**
     * Fetches fresh LiveKit connection material from OneSay Control API.
     *
     * On reconnect (`isRejoin = true` or subsequent calls after the initial fetch):
     * - Guest mode sends the cached in-memory `rejoin_secret` and omits `visitor_content_consent`.
     * - Non-delegated Authenticated & Device modes generate a fresh UUID `Idempotency-Key`.
     */
    suspend fun fetch(isRejoin: Boolean = false): OneSayTokenResponse =
        runCancellableByClear {
            when (config) {
                is OneSayTokenSourceConfig.Guest -> fetchGuest(config, isRejoin)
                is OneSayTokenSourceConfig.Authenticated -> fetchAuthenticated(config)
                is OneSayTokenSourceConfig.Device -> fetchDevice(config)
            }
        }

    /**
     * Grants visitor conversation content delivery consent for an active Guest seat using the
     * in-memory `join_secret` and `rejoin_secret`.
     */
    suspend fun grantVisitorContentConsent(
        noticeVersion: String? = null,
        idempotencyKey: String? = null,
    ): VisitorConsentResponse = runCancellableByClear {
        val guestConfig = config as? OneSayTokenSourceConfig.Guest
            ?: throw OneSayException.invalidArgument("grantVisitorContentConsent is only available in Guest mode.")
        val (joinSecret, rejoinSecret) = snapshotGuestSecretsForConsent()
        val response = controlClient.grantVisitorContentConsent(
            request = VisitorConsentRequest(
                joinSecret = joinSecret,
                rejoinSecret = rejoinSecret,
                noticeVersion = noticeVersion,
            ),
            idempotencyKey = idempotencyKey,
            contractProtocol = guestConfig.contractProtocol,
        )
        ensureNotCleared()
        consentStateMachine?.observeHttpResponse(response.data)
        response
    }

    /**
     * Withdraws visitor conversation content delivery consent for an active Guest seat using
     * [VisitorConsentWithdrawRequest] (strictly `{ join_secret, rejoin_secret }`, zero `notice_version`).
     */
    suspend fun withdrawVisitorContentConsent(
        idempotencyKey: String? = null,
    ): VisitorConsentResponse = runCancellableByClear {
        val guestConfig = config as? OneSayTokenSourceConfig.Guest
            ?: throw OneSayException.invalidArgument("withdrawVisitorContentConsent is only available in Guest mode.")
        val (joinSecret, rejoinSecret) = snapshotGuestSecretsForConsent()
        val response = controlClient.withdrawVisitorContentConsent(
            request = VisitorConsentWithdrawRequest(
                joinSecret = joinSecret,
                rejoinSecret = rejoinSecret,
            ),
            idempotencyKey = idempotencyKey,
            contractProtocol = guestConfig.contractProtocol,
        )
        ensureNotCleared()
        consentStateMachine?.observeHttpResponse(response.data)
        response
    }

    /**
     * Post-disconnect diagnostic helper for Device mode: reads `GET /v1/devices/{device_id}/agent-calls`
     * after LiveKit disconnects to surface OneSay business `end_reason` values (for example
     * `budget_exceeded` or `delegation_revoked`). Never invoke while a call is active.
     */
    suspend fun fetchDeviceCallEndReason(): DeviceAgentCallListResponse {
        val deviceConfig = config as? OneSayTokenSourceConfig.Device
            ?: throw OneSayException.invalidArgument("fetchDeviceCallEndReason is only available in Device mode.")
        return controlClient.getDeviceAgentCall(deviceConfig.deviceId)
    }

    /**
     * Immediately marks this token source cleared, zeroes all in-memory secrets (`joinSecret`,
     * `rejoinSecret`), and cancels any in-flight HTTP requests or room-preparation waits.
     *
     * Once cleared, create a new [OneSayTokenSourceCore] instance for subsequent calls.
     */
    fun clearSecrets() {
        cleared = true
        synchronized(stateLock) {
            hasJoined = false
            joinSecretChars?.fill('\u0000')
            joinSecretChars = null
            rejoinSecretChars?.fill('\u0000')
            rejoinSecretChars = null
            lastConnectionId = null
            lastConnectionGeneration = null
            lastRoomId = null
        }
        inFlightSupervisor.cancel(CancellationException("OneSayTokenSourceCore secrets cleared"))
    }

    // -------------------------------------------------------------------------
    // Mode implementations
    // -------------------------------------------------------------------------

    private suspend fun fetchGuest(
        guestConfig: OneSayTokenSourceConfig.Guest,
        isRejoin: Boolean,
    ): OneSayTokenResponse {
        val (joinSecret, currentRejoinSecret, idempotencyKey, includeInitialConsent) = synchronized(stateLock) {
            ensureNotCleared()
            val joinChars = joinSecretChars
                ?: throw OneSayException.cancelled("Guest join credentials have been cleared.")
            val cachedRejoin = rejoinSecretChars?.concatToString()
            val initialKeyEligible = !usedInitialKey && !isRejoin
            val sendConsent = !isRejoin && !hasJoined && cachedRejoin.isNullOrEmpty()
            if (isRejoin && cachedRejoin.isNullOrEmpty()) {
                throw OneSayException(
                    errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                    message = "Cannot rejoin guest Agent call without a cached in-memory rejoin_secret.",
                    errorType = "sdk.guest_rejoin_unavailable",
                    isRetryable = false,
                )
            }
            val key = if (initialKeyEligible && guestConfig.initialIdempotencyKey != null) {
                usedInitialKey = true
                guestConfig.initialIdempotencyKey
            } else {
                usedInitialKey = true
                OneSayIdempotency.generate()
            }
            GuestFetchInputs(joinChars.concatToString(), cachedRejoin, key, sendConsent)
        }

        val request = AgentCallJoinRequest(
            joinSecret = joinSecret,
            displayName = guestConfig.displayName,
            rejoinSecret = currentRejoinSecret,
            visitorContentConsent = if (includeInitialConsent) guestConfig.visitorContentConsent else null,
        )

        val response = controlClient.joinAgentCall(
            request = request,
            idempotencyKey = idempotencyKey,
            contractProtocol = guestConfig.contractProtocol,
        )

        // Re-check cleared state immediately after network suspension BEFORE writing secrets or returning token.
        ensureNotCleared()
        val data = response.data
        if (data.revokedAt != null || (data.state != "prepared" && data.state != "active")) {
            throw OneSayException.responseInvalid(
                message = "Guest Agent call join response is not in an active/prepared state ('${data.state}').",
            )
        }
        if (data.serviceKind != "livekit") {
            throw OneSayException.responseInvalid(
                message = "Guest Agent call join response returned unsupported service_kind '${data.serviceKind}'.",
            )
        }
        if (data.roomId.isBlank() || data.connectionId.isBlank() || data.participantId.isBlank()) {
            throw OneSayException.responseInvalid(
                message = "Guest Agent call join response is missing required room/connection/participant identifiers.",
            )
        }
        validateConnectionMaterial(data.connectionMaterial)

        val returnedRejoinSecret = data.rejoinSecret
        if (returnedRejoinSecret != null && !REJOIN_SECRET_PATTERN.matches(returnedRejoinSecret)) {
            throw OneSayException.responseInvalid(
                message = "Guest Agent call join response returned a malformed rejoin_secret.",
            )
        }

        val explicitConsentState = data.contentConsentState
        val explicitConsentEpoch = data.contentConsentEpoch
        val observedConsent: Pair<VisitorContentConsentState, Long>? =
            if (explicitConsentState != null && explicitConsentEpoch != null) {
                explicitConsentState to explicitConsentEpoch
            } else {
                OneSayConsentStateMachine.parseConsentFromJwt(data.connectionMaterial.accessToken)
            }

        synchronized(stateLock) {
            ensureNotCleared()
            hasJoined = true
            if (returnedRejoinSecret != null) {
                rejoinSecretChars?.fill('\u0000')
                rejoinSecretChars = returnedRejoinSecret.toCharArray()
            }
            lastConnectionId = data.connectionId
            lastConnectionGeneration = data.connectionGeneration
            lastRoomId = data.roomId
        }

        ensureNotCleared()
        if (observedConsent != null) {
            consentStateMachine?.observe(observedConsent.first, observedConsent.second)
        }

        ensureNotCleared()
        return OneSayTokenResponse(
            serverUrl = data.connectionMaterial.serverUrl.trim(),
            participantToken = data.connectionMaterial.accessToken,
            participantName = guestConfig.displayName,
            roomName = data.roomId,
            connectionId = data.connectionId,
            roomId = data.roomId,
            participantId = data.participantId,
            connectionGeneration = data.connectionGeneration,
            agentCallLinkId = data.agentCallLinkId,
            contentConsentState = observedConsent?.first,
            contentConsentEpoch = observedConsent?.second,
        )
    }

    private suspend fun fetchAuthenticated(
        authConfig: OneSayTokenSourceConfig.Authenticated,
    ): OneSayTokenResponse {
        // An E2EE call is refused here, before a token is asked for and before any request is sent.
        if (authConfig.mediaEncryption == "e2ee") {
            OneSayE2ee.ensureSupported()
        }
        val baseKey = nextBaseIdempotencyKey(
            initialKey = authConfig.initialIdempotencyKey,
            preserveForDelegation = authConfig.delegationId != null,
        )
        val requestBody = RTCConnectionCreateRequest(
            roomId = authConfig.roomId,
            appSessionId = authConfig.appSessionId,
            mediaEncryption = authConfig.mediaEncryption,
            microphoneSourceId = authConfig.microphoneSourceId,
            agent = authConfig.agent,
        )

        var attempt = 0
        while (true) {
            ensureNotCleared()
            val attemptKey = if (attempt == 0) {
                baseKey
            } else {
                OneSayIdempotency.deriveRoomReadyKey(baseKey, attempt)
                    ?: throw roomStillPreparingException()
            }

            when (
                val outcome = controlClient.createRTCConnection(
                    request = requestBody,
                    idempotencyKey = attemptKey,
                    delegationId = authConfig.delegationId,
                    contractProtocol = authConfig.contractProtocol,
                )
            ) {
                is RTCConnectionCreateOutcome.Preparing -> {
                    ensureNotCleared()
                    val accepted = outcome.accepted.data
                    if (accepted.state != "preparing" || accepted.retryAfterMs < 1) {
                        throw OneSayException.responseInvalid(
                            message = "RTC room preparation response must have state='preparing' and retry_after_ms >= 1.",
                            httpStatus = 202,
                            requestId = outcome.requestId,
                        )
                    }
                    if (accepted.roomId != authConfig.roomId) {
                        throw OneSayException.responseInvalid(
                            message = "RTC room preparation response targeted room '${accepted.roomId}' instead of '${authConfig.roomId}'.",
                            httpStatus = 202,
                            requestId = outcome.requestId,
                        )
                    }
                    if (authConfig.delegationId != null ||
                        attempt >= authConfig.maxPreparationAttempts ||
                        OneSayIdempotency.deriveRoomReadyKey(baseKey, attempt + 1) == null
                    ) {
                        throw roomStillPreparingException(outcome.requestId)
                    }
                    val waitMs = accepted.retryAfterMs.toLong().coerceIn(0L, MAX_ROOM_PREPARATION_DELAY_MS)
                    delayProvider(waitMs)
                    ensureNotCleared()
                    attempt += 1
                }
                is RTCConnectionCreateOutcome.Ready -> {
                    ensureNotCleared()
                    val data = outcome.response.data
                    if (data.roomId != authConfig.roomId || data.appSessionId != authConfig.appSessionId) {
                        throw OneSayException.responseInvalid(
                            message = "RTC connection admission does not match requested roomId/appSessionId.",
                            requestId = outcome.requestId,
                        )
                    }
                    if (data.revokedAt != null || (data.state != "prepared" && data.state != "active")) {
                        throw OneSayException.responseInvalid(
                            message = "RTC connection admission is not in an active/prepared state ('${data.state}').",
                            requestId = outcome.requestId,
                        )
                    }
                    validateConnectionMaterial(data.connectionMaterial)
                    synchronized(stateLock) {
                        ensureNotCleared()
                        lastConnectionId = data.connectionId
                        lastConnectionGeneration = data.connectionGeneration
                        lastRoomId = data.roomId
                    }
                    ensureNotCleared()
                    return OneSayTokenResponse(
                        serverUrl = data.connectionMaterial.serverUrl.trim(),
                        participantToken = data.connectionMaterial.accessToken,
                        roomName = data.roomId,
                        connectionId = data.connectionId,
                        roomId = data.roomId,
                        participantId = data.participantId,
                        connectionGeneration = data.connectionGeneration,
                    )
                }
            }
        }
    }

    private suspend fun fetchDevice(
        deviceConfig: OneSayTokenSourceConfig.Device,
    ): OneSayTokenResponse {
        val baseKey = nextBaseIdempotencyKey(
            initialKey = deviceConfig.initialIdempotencyKey,
            preserveForDelegation = false,
        )
        val requestBody = DeviceAgentCallStartRequest(
            agentProfile = deviceConfig.agentProfile,
            sourceId = deviceConfig.sourceId,
        )

        var expectedRoomId: String? = null
        var attempt = 0
        while (true) {
            ensureNotCleared()
            val attemptKey = if (attempt == 0) {
                baseKey
            } else {
                OneSayIdempotency.deriveRoomReadyKey(baseKey, attempt)
                    ?: throw roomStillPreparingException()
            }

            when (
                val outcome = controlClient.startDeviceAgentCall(
                    deviceId = deviceConfig.deviceId,
                    request = requestBody,
                    idempotencyKey = attemptKey,
                )
            ) {
                is DeviceAgentCallStartOutcome.Preparing -> {
                    ensureNotCleared()
                    val accepted = outcome.accepted.data
                    if (accepted.state != "preparing" || accepted.retryAfterMs < 1) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call preparation response must have state='preparing' and retry_after_ms >= 1.",
                            httpStatus = 202,
                            requestId = outcome.requestId,
                        )
                    }
                    if (accepted.roomId.isBlank()) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call preparation response is missing room_id.",
                            httpStatus = 202,
                            requestId = outcome.requestId,
                        )
                    }
                    if (expectedRoomId != null && accepted.roomId != expectedRoomId) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call preparation targeted unexpected room '${accepted.roomId}'.",
                            httpStatus = 202,
                            requestId = outcome.requestId,
                        )
                    }
                    expectedRoomId = accepted.roomId
                    if (attempt >= deviceConfig.maxPreparationAttempts ||
                        OneSayIdempotency.deriveRoomReadyKey(baseKey, attempt + 1) == null
                    ) {
                        throw roomStillPreparingException(outcome.requestId)
                    }
                    val waitMs = accepted.retryAfterMs.toLong().coerceIn(0L, MAX_ROOM_PREPARATION_DELAY_MS)
                    delayProvider(waitMs)
                    ensureNotCleared()
                    attempt += 1
                }
                is DeviceAgentCallStartOutcome.Ready -> {
                    ensureNotCleared()
                    val data = outcome.response.data
                    if (data.roomId.isBlank()) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call response is missing room_id.",
                            requestId = outcome.requestId,
                        )
                    }
                    if (expectedRoomId != null && data.roomId != expectedRoomId) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call response targeted room '${data.roomId}' instead of '$expectedRoomId'.",
                            requestId = outcome.requestId,
                        )
                    }
                    val connection = data.connection
                    if (connection.roomId != data.roomId || connection.appSessionId != data.appSessionId) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call connection does not match response room_id/app_session_id.",
                            requestId = outcome.requestId,
                        )
                    }
                    if (connection.revokedAt != null || (connection.state != "prepared" && connection.state != "active")) {
                        throw OneSayException.responseInvalid(
                            message = "Device Agent call connection is not in an active/prepared state ('${connection.state}').",
                            requestId = outcome.requestId,
                        )
                    }
                    validateConnectionMaterial(connection.connectionMaterial)
                    synchronized(stateLock) {
                        ensureNotCleared()
                        lastConnectionId = connection.connectionId
                        lastConnectionGeneration = connection.connectionGeneration
                        lastRoomId = data.roomId
                    }
                    ensureNotCleared()
                    return OneSayTokenResponse(
                        serverUrl = connection.connectionMaterial.serverUrl.trim(),
                        participantToken = connection.connectionMaterial.accessToken,
                        roomName = data.roomId,
                        connectionId = connection.connectionId,
                        roomId = data.roomId,
                        participantId = connection.participantId,
                        connectionGeneration = connection.connectionGeneration,
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun nextBaseIdempotencyKey(initialKey: String?, preserveForDelegation: Boolean): String =
        synchronized(stateLock) {
            ensureNotCleared()
            if (initialKey != null && (!usedInitialKey || preserveForDelegation)) {
                usedInitialKey = true
                initialKey
            } else {
                usedInitialKey = true
                OneSayIdempotency.generate()
            }
        }

    private fun snapshotGuestSecretsForConsent(): Pair<String, String> = synchronized(stateLock) {
        ensureNotCleared()
        val join = joinSecretChars?.concatToString()
            ?: throw OneSayException.cancelled("Guest join credentials have been cleared.")
        val rejoin = rejoinSecretChars?.concatToString()
            ?: throw OneSayException(
                errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                message = "Guest rejoin_secret is not available yet; join the call before mutating visitor consent.",
                errorType = "sdk.guest_rejoin_unavailable",
                isRetryable = false,
            )
        join to rejoin
    }

    private fun ensureNotCleared() {
        if (cleared) {
            throw OneSayException.cancelled("Token source secrets have been cleared.")
        }
    }

    private suspend fun <T> runCancellableByClear(block: suspend () -> T): T {
        ensureNotCleared()
        return coroutineScope {
            val childSupervisor = SupervisorJob(inFlightSupervisor)
            val deferred = async(childSupervisor) {
                ensureNotCleared()
                val result = block()
                ensureNotCleared()
                result
            }
            val parentHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    deferred.cancel(CancellationException("Caller cancelled token fetch", cause))
                }
            }
            try {
                val value = deferred.await()
                ensureNotCleared()
                value
            } catch (e: CancellationException) {
                if (cleared) {
                    throw OneSayException.cancelled("Token source secrets were cleared while request was in flight.")
                }
                throw e
            } finally {
                parentHandle?.dispose()
                childSupervisor.cancel()
            }
        }
    }

    private data class GuestFetchInputs(
        val joinSecret: String,
        val rejoinSecret: String?,
        val idempotencyKey: String,
        val isInitialAttempt: Boolean,
    )

    companion object {
        const val MAX_ROOM_PREPARATION_DELAY_MS: Long = 5_000L

        private val JWT_SHAPE = Regex("^[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$")
        private val REJOIN_SECRET_PATTERN = Regex("^[A-Za-z0-9_-]{43}$")

        private fun createControlClient(
            config: OneSayTokenSourceConfig,
            transport: OneSayHttpTransport,
        ): OneSayControlClient {
            val auth: OneSayAuthConfig = when (config) {
                is OneSayTokenSourceConfig.Guest -> OneSayAuthConfig.Anonymous
                is OneSayTokenSourceConfig.Authenticated -> OneSayAuthConfig.Bearer(config.tokenProvider)
                is OneSayTokenSourceConfig.Device -> OneSayAuthConfig.DeviceBearer(config.tokenProvider)
            }
            val protocol: OneSayContractProtocol? = when (config) {
                is OneSayTokenSourceConfig.Guest -> config.contractProtocol
                is OneSayTokenSourceConfig.Authenticated -> config.contractProtocol
                is OneSayTokenSourceConfig.Device -> null
            }
            return OneSayControlClient(
                config = OneSayControlConfig(
                    environment = config.environment,
                    auth = auth,
                    contractProtocol = protocol,
                    maxResponseBytes = OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES,
                    httpTimeoutMs = config.httpTimeoutMs,
                ),
                transport = transport,
            )
        }

        private fun validateConnectionMaterial(material: RTCConnectionMaterial) {
            if (material.type != "livekit.v1") {
                throw OneSayException.responseInvalid("Unsupported RTC connection material type '${material.type}'.")
            }
            validateRtcServerUrl(material.serverUrl)
            val token = material.accessToken
            if (token.isEmpty() || token.length > 8192 || !JWT_SHAPE.matches(token)) {
                throw OneSayException.responseInvalid("RTC connection material contains a malformed participant token.")
            }
            // Intentionally performs ZERO client-side wall-clock comparison against `expires_at` or JWT `exp`:
            // LiveKit validates token lifetimes authoritatively, avoiding false rejections under device clock skew.
        }

        private fun validateRtcServerUrl(rawUrl: String) {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty() || trimmed.length > 2048) {
                throw OneSayException.responseInvalid("RTC server_url is empty or exceeds maximum length.")
            }
            val uri = runCatching { URI(trimmed) }.getOrElse {
                throw OneSayException.responseInvalid("RTC server_url is malformed.")
            }
            val scheme = uri.scheme?.lowercase()
            val schemeOk = scheme == "wss" || (scheme == "ws" && isLoopbackHost(uri.host))
            if (!schemeOk || uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
                throw OneSayException.responseInvalid(
                    "RTC server_url must use wss (or loopback ws) without credentials, query, or fragment.",
                )
            }
        }

        private fun isLoopbackHost(host: String?): Boolean {
            val normalized = host?.trim()?.lowercase() ?: return false
            return normalized == "127.0.0.1" || normalized == "localhost" || normalized == "::1" || normalized == "[::1]"
        }

        private fun roomStillPreparingException(requestId: String? = null): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
                message = "The RTC room is still being prepared; retry with a new idempotency key.",
                errorType = "sdk.rtc_connect",
                httpStatus = 202,
                requestId = requestId,
                isRetryable = true,
            )
    }
}
