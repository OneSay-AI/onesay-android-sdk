package com.onesay.sdk.control

import com.onesay.sdk.control.generated.AgentCallJoinRequest
import com.onesay.sdk.control.generated.AgentCallJoinResponse
import com.onesay.sdk.control.generated.DeviceAgentCallListResponse
import com.onesay.sdk.control.generated.DeviceAgentCallResponse
import com.onesay.sdk.control.generated.DeviceAgentCallStartRequest
import com.onesay.sdk.control.generated.DevicePairingConfirmRequest
import com.onesay.sdk.control.generated.DevicePairingConfirmResponse
import com.onesay.sdk.control.generated.DevicePairingLookupResponse
import com.onesay.sdk.control.generated.MyDeviceListResponse
import com.onesay.sdk.control.generated.OneSayAuthMode
import com.onesay.sdk.control.generated.OneSayContractProtocol
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.OneSayIdempotencyMode
import com.onesay.sdk.control.generated.OneSayOperationId
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import com.onesay.sdk.control.generated.RTCConnectionCreateRequest
import com.onesay.sdk.control.generated.RTCConnectionCreateResponse
import com.onesay.sdk.control.generated.RTCConnectionResponse
import com.onesay.sdk.control.generated.RTCMediaKeysResponse
import com.onesay.sdk.control.generated.RTCRoomPreparationAcceptedResponse
import com.onesay.sdk.control.generated.VisitorConsentRequest
import com.onesay.sdk.control.generated.VisitorConsentResponse
import com.onesay.sdk.control.generated.VisitorConsentWithdrawRequest
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

object OneSayJson {
    val default: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }
}

/** Provides a short-lived user, app, or device Bearer token for Control API requests. */
fun interface OneSayTokenProvider {
    suspend fun getToken(): String
}

/**
 * Credential validation guard preventing server-only `osp_*` API secrets from ever being
 * accepted by mobile or public client code — checked both at construction time and on every
 * [OneSayTokenProvider] return.
 */
object OneSayCredentialGuard {
    private val LEADING_BEARER = Regex("^bearer\\s+", RegexOption.IGNORE_CASE)

    fun isForbiddenServerApiKey(token: String): Boolean {
        val stripped = LEADING_BEARER.replace(token.trim(), "").trim()
        val normalized = stripped.lowercase()
        if (normalized.startsWith("osp_")) return true
        return OneSaySpecMetadata.FORBIDDEN_CLIENT_CREDENTIAL_PREFIXES.any { prefix ->
            normalized.startsWith(prefix.lowercase())
        }
    }

    fun requirePublicClientToken(rawToken: String, label: String = "token"): String {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) {
            throw OneSayException.authenticationRequired("Client $label must not be blank.")
        }
        if (trimmed.any { it == '\r' || it == '\n' || it.code < 0x20 || it.code == 0x7F }) {
            throw OneSayException.forbiddenCredential("Client $label contains forbidden control characters.")
        }
        if (isForbiddenServerApiKey(trimmed)) {
            throw OneSayException.forbiddenCredential(
                "Server API keys (osp_*) are forbidden in mobile/public clients; supply a short-lived Bearer token instead.",
            )
        }
        return trimmed
    }
}

sealed interface OneSayAuthConfig {
    /** Short-lived user or application Bearer token supplied lazily per request. */
    data class Bearer(val tokenProvider: OneSayTokenProvider) : OneSayAuthConfig

    /** Short-lived static Bearer token (validates against `osp_*` immediately on construction). */
    data class StaticBearer(val accessToken: String) : OneSayAuthConfig {
        init {
            OneSayCredentialGuard.requirePublicClientToken(accessToken, "accessToken")
        }
    }

    /** Anonymous client mode for guest call join, visitor consent, and anonymous device flows. */
    data object Anonymous : OneSayAuthConfig

    /**
     * Device-principal Bearer token mode. Operations executed in this mode never emit
     * `OneSay-Registry-Digest`.
     */
    data class DeviceBearer(val tokenProvider: OneSayTokenProvider) : OneSayAuthConfig

    /**
     * Static Device-principal Bearer token mode (validates against `osp_*` on construction).
     * Never emits `OneSay-Registry-Digest`.
     */
    data class DeviceStaticBearer(val accessToken: String) : OneSayAuthConfig {
        init {
            OneSayCredentialGuard.requirePublicClientToken(accessToken, "deviceAccessToken")
        }
    }
}

data class OneSayControlConfig(
    val environment: OneSayEnvironment = OneSayEnvironment.Production,
    val auth: OneSayAuthConfig = OneSayAuthConfig.Anonymous,
    val contractProtocol: OneSayContractProtocol? = null,
    val maxResponseBytes: Int = OneSayHttpTransport.DEFAULT_CONTROL_MAX_RESPONSE_BYTES,
    val httpTimeoutMs: Long = OneSayHttpTransport.DEFAULT_HTTP_TIMEOUT_MS,
) {
    init {
        val baseUri = JvmHttpUrlConnectionTransport.validateHttpUrl(environment.baseUrl)
        if (baseUri.rawQuery != null) {
            throw OneSayException.invalidArgument("OneSay environment baseUrl must not contain a query string.")
        }
        if (maxResponseBytes < 1) {
            throw OneSayException.invalidArgument("maxResponseBytes must be positive.")
        }
        if (httpTimeoutMs !in 1L..OneSayHttpTransport.MAX_HTTP_TIMEOUT_MS) {
            throw OneSayException.invalidArgument(
                "httpTimeoutMs must be within 1..${OneSayHttpTransport.MAX_HTTP_TIMEOUT_MS}.",
            )
        }
        when (auth) {
            is OneSayAuthConfig.StaticBearer -> OneSayCredentialGuard.requirePublicClientToken(auth.accessToken, "accessToken")
            is OneSayAuthConfig.DeviceStaticBearer -> OneSayCredentialGuard.requirePublicClientToken(auth.accessToken, "deviceAccessToken")
            else -> Unit
        }
    }
}

data class OneSayRawResponse(
    val statusCode: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
    val requestId: String?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OneSayRawResponse) return false
        return statusCode == other.statusCode &&
            headers == other.headers &&
            body.contentEquals(other.body) &&
            requestId == other.requestId
    }

    override fun hashCode(): Int {
        var result = statusCode
        result = 31 * result + headers.hashCode()
        result = 31 * result + body.contentHashCode()
        result = 31 * result + (requestId?.hashCode() ?: 0)
        return result
    }
}

sealed interface RTCConnectionCreateOutcome {
    data class Ready(val response: RTCConnectionCreateResponse, val requestId: String?) : RTCConnectionCreateOutcome
    data class Preparing(val accepted: RTCRoomPreparationAcceptedResponse, val requestId: String?) : RTCConnectionCreateOutcome
}

sealed interface DeviceAgentCallStartOutcome {
    data class Ready(val response: DeviceAgentCallResponse, val requestId: String?) : DeviceAgentCallStartOutcome
    data class Preparing(val accepted: RTCRoomPreparationAcceptedResponse, val requestId: String?) : DeviceAgentCallStartOutcome
}

/**
 * Generated-contract OneSay Control API client covering all [OneSayOperationId]s plus
 * strongly-typed suspend methods for RTC admission, Guest Agent calls, Visitor Content Consent,
 * Device Agent calls, and RFC 8628 Hardware Companion Pairing.
 */
class OneSayControlClient(
    val config: OneSayControlConfig = OneSayControlConfig(),
    private val transport: OneSayHttpTransport = JvmHttpUrlConnectionTransport(),
    private val json: Json = OneSayJson.default,
) {
    /**
     * Generic execution across all OpenAPI-generated operations in [OneSayOperationId].
     */
    suspend fun execute(
        operation: OneSayOperationId,
        pathParams: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        idempotencyKey: String? = null,
        delegationId: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
        maxResponseBytes: Int? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): OneSayRawResponse {
        val bodyBytes = body?.let { json.encodeToString(JsonElement.serializer(), it).toByteArray(Charsets.UTF_8) }
        return executeBytes(
            operation = operation,
            pathParams = pathParams,
            query = query,
            bodyBytes = bodyBytes,
            idempotencyKey = idempotencyKey,
            delegationId = delegationId,
            contractProtocol = contractProtocol,
            maxResponseBytes = maxResponseBytes,
            extraHeaders = extraHeaders,
        )
    }

    suspend fun executeJson(
        operation: OneSayOperationId,
        pathParams: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
        body: JsonElement? = null,
        idempotencyKey: String? = null,
        delegationId: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
        maxResponseBytes: Int? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): JsonElement? {
        val raw = execute(
            operation = operation,
            pathParams = pathParams,
            query = query,
            body = body,
            idempotencyKey = idempotencyKey,
            delegationId = delegationId,
            contractProtocol = contractProtocol,
            maxResponseBytes = maxResponseBytes,
            extraHeaders = extraHeaders,
        )
        if (raw.statusCode == 204 || raw.body.isEmpty()) return null
        return parseJsonElement(raw)
    }

    // -------------------------------------------------------------------------
    // Strongly-typed RTC operations (64 KiB wire bound)
    // -------------------------------------------------------------------------

    suspend fun createRTCConnection(
        request: RTCConnectionCreateRequest,
        idempotencyKey: String? = null,
        delegationId: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
    ): RTCConnectionCreateOutcome {
        val raw = executeEncoded(
            operation = OneSayOperationId.CREATE_RTC_CONNECTION,
            body = request,
            serializer = RTCConnectionCreateRequest.serializer(),
            idempotencyKey = idempotencyKey,
            delegationId = delegationId,
            contractProtocol = contractProtocol,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return when (raw.statusCode) {
            200, 201 -> RTCConnectionCreateOutcome.Ready(
                response = decodeResponse(raw, RTCConnectionCreateResponse.serializer()),
                requestId = raw.requestId,
            )
            202 -> RTCConnectionCreateOutcome.Preparing(
                accepted = decodeResponse(raw, RTCRoomPreparationAcceptedResponse.serializer()),
                requestId = raw.requestId,
            )
            else -> throw OneSayException.responseInvalid(
                message = "Unexpected HTTP ${raw.statusCode} for createRTCConnection.",
                httpStatus = raw.statusCode,
                requestId = raw.requestId,
            )
        }
    }

    suspend fun getRTCConnection(connectionId: String): RTCConnectionResponse {
        requireNonBlankParam("connection_id", connectionId)
        val raw = executeBytes(
            operation = OneSayOperationId.GET_RTC_CONNECTION,
            pathParams = mapOf("connection_id" to connectionId),
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, RTCConnectionResponse.serializer())
    }

    suspend fun revokeRTCConnection(
        connectionId: String,
        idempotencyKey: String? = null,
        delegationId: String? = null,
    ): RTCConnectionResponse {
        requireNonBlankParam("connection_id", connectionId)
        val raw = executeBytes(
            operation = OneSayOperationId.REVOKE_RTC_CONNECTION,
            pathParams = mapOf("connection_id" to connectionId),
            bodyBytes = EMPTY_JSON_OBJECT_BYTES,
            idempotencyKey = idempotencyKey,
            delegationId = delegationId,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, RTCConnectionResponse.serializer())
    }

    suspend fun getRTCMediaKeys(connectionId: String): RTCMediaKeysResponse {
        requireNonBlankParam("connection_id", connectionId)
        val raw = executeBytes(
            operation = OneSayOperationId.GET_RTC_MEDIA_KEYS,
            pathParams = mapOf("connection_id" to connectionId),
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, RTCMediaKeysResponse.serializer())
    }

    /**
     * Starts an Agent call from a Device principal (`POST /v1/devices/{device_id}/agent-calls`).
     * Never sends `OneSay-Registry-Digest`.
     */
    suspend fun startDeviceAgentCall(
        deviceId: String,
        request: DeviceAgentCallStartRequest,
        idempotencyKey: String? = null,
    ): DeviceAgentCallStartOutcome {
        requireNonBlankParam("device_id", deviceId)
        val raw = executeEncoded(
            operation = OneSayOperationId.START_DEVICE_AGENT_CALL,
            pathParams = mapOf("device_id" to deviceId),
            body = request,
            serializer = DeviceAgentCallStartRequest.serializer(),
            idempotencyKey = idempotencyKey,
            contractProtocol = null,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return when (raw.statusCode) {
            200, 201 -> DeviceAgentCallStartOutcome.Ready(
                response = decodeResponse(raw, DeviceAgentCallResponse.serializer()),
                requestId = raw.requestId,
            )
            202 -> DeviceAgentCallStartOutcome.Preparing(
                accepted = decodeResponse(raw, RTCRoomPreparationAcceptedResponse.serializer()),
                requestId = raw.requestId,
            )
            else -> throw OneSayException.responseInvalid(
                message = "Unexpected HTTP ${raw.statusCode} for startDeviceAgentCall.",
                httpStatus = raw.statusCode,
                requestId = raw.requestId,
            )
        }
    }

    /**
     * Reads a Device's newest Agent call (`GET /v1/devices/{device_id}/agent-calls`), including
     * post-disconnect `end_reason` diagnostics. Never sends `OneSay-Registry-Digest`.
     */
    suspend fun getDeviceAgentCall(deviceId: String): DeviceAgentCallListResponse {
        requireNonBlankParam("device_id", deviceId)
        val raw = executeBytes(
            operation = OneSayOperationId.GET_DEVICE_AGENT_CALL,
            pathParams = mapOf("device_id" to deviceId),
            contractProtocol = null,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, DeviceAgentCallListResponse.serializer())
    }

    // -------------------------------------------------------------------------
    // Strongly-typed Guest Agent Call & Visitor Consent operations (anonymous)
    // -------------------------------------------------------------------------

    suspend fun joinAgentCall(
        request: AgentCallJoinRequest,
        idempotencyKey: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
    ): AgentCallJoinResponse {
        val effectiveProtocol = if (request.visitorContentConsent != null) {
            resolveMinimumServedProtocol(contractProtocol, minProtocol = 6, defaultProtocol = OneSayContractProtocol.V6)
        } else {
            contractProtocol ?: config.contractProtocol
        }
        val raw = executeEncoded(
            operation = OneSayOperationId.JOIN_AGENT_CALL,
            body = request,
            serializer = AgentCallJoinRequest.serializer(),
            idempotencyKey = idempotencyKey,
            contractProtocol = effectiveProtocol,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, AgentCallJoinResponse.serializer())
    }

    suspend fun grantVisitorContentConsent(
        request: VisitorConsentRequest,
        idempotencyKey: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
    ): VisitorConsentResponse {
        val effectiveProtocol = resolveMinimumServedProtocol(
            overrideProtocol = contractProtocol,
            minProtocol = 6,
            defaultProtocol = OneSayContractProtocol.V6,
        )
        val raw = executeEncoded(
            operation = OneSayOperationId.GRANT_VISITOR_CONTENT_CONSENT,
            body = request,
            serializer = VisitorConsentRequest.serializer(),
            idempotencyKey = idempotencyKey,
            contractProtocol = effectiveProtocol,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, VisitorConsentResponse.serializer())
    }

    /**
     * Withdraws visitor conversation content delivery consent using [VisitorConsentWithdrawRequest]
     * (strictly `{ join_secret, rejoin_secret }` with zero `notice_version` field).
     */
    suspend fun withdrawVisitorContentConsent(
        request: VisitorConsentWithdrawRequest,
        idempotencyKey: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
    ): VisitorConsentResponse {
        val effectiveProtocol = resolveMinimumServedProtocol(
            overrideProtocol = contractProtocol,
            minProtocol = 6,
            defaultProtocol = OneSayContractProtocol.V6,
        )
        val raw = executeEncoded(
            operation = OneSayOperationId.WITHDRAW_VISITOR_CONTENT_CONSENT,
            body = request,
            serializer = VisitorConsentWithdrawRequest.serializer(),
            idempotencyKey = idempotencyKey,
            contractProtocol = effectiveProtocol,
            maxResponseBytes = minOf(config.maxResponseBytes, OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES),
        )
        return decodeResponse(raw, VisitorConsentResponse.serializer())
    }

    // -------------------------------------------------------------------------
    // Strongly-typed Hardware Companion Pairing operations (RFC 8628)
    // -------------------------------------------------------------------------

    suspend fun lookupDevicePairing(
        userCode: String,
        contractProtocol: OneSayContractProtocol? = null,
    ): DevicePairingLookupResponse {
        val normalized = OneSayHardwarePairing.requireValidUserCode(userCode)
        val effectiveProtocol = resolvePairingProtocol(
            overrideProtocol = contractProtocol,
            operation = OneSayOperationId.LOOKUP_DEVICE_PAIRING_SESSION,
        )
        val raw = executeBytes(
            operation = OneSayOperationId.LOOKUP_DEVICE_PAIRING_SESSION,
            query = mapOf("user_code" to normalized),
            contractProtocol = effectiveProtocol,
            suppressDefaultProtocol = effectiveProtocol == null,
        )
        val element = parseJsonElement(raw)
        OneSayHardwarePairing.assertNoForbiddenSecretFields(element)
        return decodeElement(element, raw, DevicePairingLookupResponse.serializer())
    }

    suspend fun claimDevicePairing(
        request: DevicePairingConfirmRequest,
        idempotencyKey: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
    ): DevicePairingConfirmResponse {
        val normalizedCode = OneSayHardwarePairing.requireValidUserCode(request.userCode)
        if (request.workspaceMode == "custom" && (request.projectId.isNullOrBlank() || request.environmentId.isNullOrBlank())) {
            throw OneSayException.invalidArgument("Custom workspace mode requires both projectId and environmentId.")
        }
        val normalizedRequest = request.copy(userCode = normalizedCode)
        val effectiveProtocol = resolvePairingProtocol(
            overrideProtocol = contractProtocol,
            operation = OneSayOperationId.CLAIM_DEVICE_PAIRING_SESSION,
        )
        val raw = executeEncoded(
            operation = OneSayOperationId.CLAIM_DEVICE_PAIRING_SESSION,
            body = normalizedRequest,
            serializer = DevicePairingConfirmRequest.serializer(),
            idempotencyKey = idempotencyKey,
            contractProtocol = effectiveProtocol,
            suppressDefaultProtocol = effectiveProtocol == null,
        )
        val element = parseJsonElement(raw)
        OneSayHardwarePairing.assertNoForbiddenSecretFields(element)
        return decodeElement(element, raw, DevicePairingConfirmResponse.serializer())
    }

    suspend fun listMyDevices(
        includeRevoked: Boolean = false,
        contractProtocol: OneSayContractProtocol? = null,
    ): MyDeviceListResponse {
        val effectiveProtocol = resolvePairingProtocol(
            overrideProtocol = contractProtocol,
            operation = OneSayOperationId.LIST_MY_DEVICES,
        )
        val query = if (includeRevoked) mapOf("include_revoked" to "true") else emptyMap()
        val raw = executeBytes(
            operation = OneSayOperationId.LIST_MY_DEVICES,
            query = query,
            contractProtocol = effectiveProtocol,
            suppressDefaultProtocol = effectiveProtocol == null,
        )
        val element = parseJsonElement(raw)
        OneSayHardwarePairing.assertNoForbiddenSecretFields(element)
        return decodeElement(element, raw, MyDeviceListResponse.serializer())
    }

    // -------------------------------------------------------------------------
    // Internal request pipeline
    // -------------------------------------------------------------------------

    private suspend fun <T> executeEncoded(
        operation: OneSayOperationId,
        body: T,
        serializer: SerializationStrategy<T>,
        pathParams: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
        idempotencyKey: String? = null,
        delegationId: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
        suppressDefaultProtocol: Boolean = false,
        maxResponseBytes: Int? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): OneSayRawResponse {
        val bodyBytes = json.encodeToString(serializer, body).toByteArray(Charsets.UTF_8)
        return executeBytes(
            operation = operation,
            pathParams = pathParams,
            query = query,
            bodyBytes = bodyBytes,
            idempotencyKey = idempotencyKey,
            delegationId = delegationId,
            contractProtocol = contractProtocol,
            suppressDefaultProtocol = suppressDefaultProtocol,
            maxResponseBytes = maxResponseBytes,
            extraHeaders = extraHeaders,
        )
    }

    private suspend fun executeBytes(
        operation: OneSayOperationId,
        pathParams: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap(),
        bodyBytes: ByteArray? = null,
        idempotencyKey: String? = null,
        delegationId: String? = null,
        contractProtocol: OneSayContractProtocol? = null,
        suppressDefaultProtocol: Boolean = false,
        maxResponseBytes: Int? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): OneSayRawResponse {
        // E2EE media calls are refused in this release (OneSayE2ee): no request for an encrypted Room connection
        // leaves the client, whichever method built it, and no token is asked for.
        if (operation == OneSayOperationId.CREATE_RTC_CONNECTION && bodyBytes != null && OneSayE2ee.asksForEncryption(bodyBytes, json)) {
            OneSayE2ee.ensureSupported()
        }
        val descriptor = operation.descriptor
        val resolvedPath = resolvePath(descriptor.path, descriptor.pathParams, pathParams)
        val fullUrl = buildFullUrl(resolvedPath, query)
        val headers = LinkedHashMap<String, String>()
        headers["Accept"] = "application/json"

        if (bodyBytes != null) {
            headers["Content-Type"] = "application/json"
        }

        // Authorization header strictly obeys the generated operation's auth mode and rejects osp_* keys.
        when (descriptor.auth) {
            OneSayAuthMode.ANONYMOUS, OneSayAuthMode.PROVISIONING_CODE -> Unit
            OneSayAuthMode.BEARER, OneSayAuthMode.DEVICE_SECRET -> {
                val token = resolveBearerToken(operation)
                headers["Authorization"] = "Bearer $token"
            }
        }

        // Idempotency-Key header strictly validated against OpenAPI conformance rules.
        when (descriptor.idempotency) {
            OneSayIdempotencyMode.REQUIRED -> {
                val key = idempotencyKey?.let { OneSayIdempotency.requireValid(it) } ?: OneSayIdempotency.generate()
                headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER] = key
            }
            OneSayIdempotencyMode.OPTIONAL -> {
                if (idempotencyKey != null) {
                    headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER] = OneSayIdempotency.requireValid(idempotencyKey)
                }
            }
            OneSayIdempotencyMode.NONE -> Unit
        }

        // Optional OneSay-Delegation-Id header.
        if (delegationId != null) {
            val trimmedDelegation = delegationId.trim()
            if (trimmedDelegation.isEmpty() || trimmedDelegation.any { it == '\r' || it == '\n' }) {
                throw OneSayException.invalidArgument("Invalid OneSay-Delegation-Id header value.")
            }
            headers[OneSaySpecMetadata.DELEGATION_ID_HEADER] = trimmedDelegation
        }

        // Canonical OneSay-Registry-Digest header:
        // 1. NEVER sent on Device principals or Device-principal operations.
        // 2. ONLY sent on operations that admit protocol declarations (ContractProtocolDeclarationOperations).
        // 3. ONLY sent when the selected protocol is actually served (served == true) to avoid HTTP 409.
        val isDevicePrincipal = config.auth is OneSayAuthConfig.DeviceBearer ||
            config.auth is OneSayAuthConfig.DeviceStaticBearer ||
            operation.wireId in DEVICE_PRINCIPAL_OPERATION_IDS
        if (!isDevicePrincipal &&
            !suppressDefaultProtocol &&
            operation.wireId in CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS
        ) {
            val effectiveProtocol = contractProtocol ?: config.contractProtocol
            if (effectiveProtocol != null && effectiveProtocol.served) {
                headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER] = effectiveProtocol.registryDigest
            }
        }

        // Reject extraHeaders attempting to override or inject reserved canonical/security headers.
        for ((k, v) in extraHeaders) {
            val lowerKey = k.trim().lowercase()
            if (lowerKey == "authorization") {
                if (OneSayCredentialGuard.isForbiddenServerApiKey(v)) {
                    throw OneSayException.forbiddenCredential(
                        "Server API keys (osp_*) are forbidden in Authorization headers on mobile/public clients.",
                    )
                }
                throw OneSayException.invalidArgument(
                    "Reserved header '$k' cannot be overridden or injected via extraHeaders; configure OneSayAuthConfig instead.",
                )
            }
            if (lowerKey in RESERVED_EXTRA_HEADERS) {
                throw OneSayException.invalidArgument(
                    "Reserved canonical header '$k' cannot be overridden via extraHeaders.",
                )
            }
            headers[k] = v
        }

        val effectiveMaxBytes = maxResponseBytes ?: config.maxResponseBytes
        val httpResponse = transport.execute(
            OneSayHttpRequest(
                method = descriptor.method,
                url = fullUrl,
                headers = headers,
                body = bodyBytes,
                maxResponseBytes = effectiveMaxBytes,
                timeoutMs = config.httpTimeoutMs,
            ),
        )

        if (httpResponse.statusCode !in 200..299) {
            throw OneSayException.fromHttpFailure(
                httpStatus = httpResponse.statusCode,
                body = httpResponse.body,
                headers = httpResponse.headers,
                json = json,
            )
        }

        return OneSayRawResponse(
            statusCode = httpResponse.statusCode,
            headers = httpResponse.headers,
            body = httpResponse.body,
            requestId = httpResponse.requestId,
        )
    }

    private suspend fun resolveBearerToken(operation: OneSayOperationId): String {
        val raw = when (val auth = config.auth) {
            is OneSayAuthConfig.Bearer -> auth.tokenProvider.getToken()
            is OneSayAuthConfig.StaticBearer -> auth.accessToken
            is OneSayAuthConfig.DeviceBearer -> auth.tokenProvider.getToken()
            is OneSayAuthConfig.DeviceStaticBearer -> auth.accessToken
            OneSayAuthConfig.Anonymous -> throw OneSayException.authenticationRequired(
                "Operation '${operation.wireId}' requires a Bearer token, but client is configured as Anonymous.",
            )
        }
        return OneSayCredentialGuard.requirePublicClientToken(raw, "Bearer token")
    }

    private fun resolveMinimumServedProtocol(
        overrideProtocol: OneSayContractProtocol?,
        minProtocol: Int,
        defaultProtocol: OneSayContractProtocol,
    ): OneSayContractProtocol {
        val chosen = overrideProtocol ?: config.contractProtocol ?: defaultProtocol
        if (chosen.protocol < minProtocol) {
            throw OneSayException.invalidArgument(
                "Contract protocol ${chosen.protocol} is too old for this operation (requires >= $minProtocol).",
            )
        }
        return if (chosen.served) chosen else defaultProtocol
    }

    /**
     * Resolves an optional protocol declaration for RFC 8628 pairing operations without sending
     * unserved protocol digests (which would trigger HTTP 409 `capability_registry_mismatch`) and
     * without rejecting clients configured at a lower served protocol (such as V6).
     */
    private fun resolvePairingProtocol(
        overrideProtocol: OneSayContractProtocol?,
        operation: OneSayOperationId,
    ): OneSayContractProtocol? {
        val targetProtocol = operation.descriptor.contractProtocol
        val requested = overrideProtocol
            ?: config.contractProtocol
            ?: OneSayContractProtocol.fromProtocol(targetProtocol)
        return requested?.takeIf { it.served && it.protocol >= targetProtocol }
    }

    private fun resolvePath(
        template: String,
        requiredParams: List<String>,
        supplied: Map<String, String>,
    ): String {
        var resolved = template
        for (param in requiredParams) {
            val value = supplied[param]?.takeIf { it.isNotBlank() }
                ?: throw OneSayException.invalidArgument("Missing required path parameter '$param'.")
            resolved = resolved.replace("{$param}", encodePathSegment(value))
        }
        return resolved
    }

    private fun buildFullUrl(path: String, query: Map<String, String>): String {
        val base = config.environment.resolveUrl(path)
        if (query.isEmpty()) return base
        val encoded = query.entries
            .sortedBy { it.key }
            .joinToString("&") { (k, v) -> "${encodeQueryComponent(k)}=${encodeQueryComponent(v)}" }
        return "$base?$encoded"
    }

    private fun parseJsonElement(raw: OneSayRawResponse): JsonElement {
        if (raw.body.isEmpty()) {
            throw OneSayException.responseInvalid(
                message = "Expected JSON response body but received empty payload.",
                httpStatus = raw.statusCode,
                requestId = raw.requestId,
            )
        }
        val parsed = runCatching {
            json.parseToJsonElement(raw.body.toString(Charsets.UTF_8))
        }.getOrElse { cause ->
            throw decodeFailure("Control API response is not valid JSON", raw, cause)
        }
        if (parsed !is JsonObject) {
            throw OneSayException.responseInvalid(
                message = "Control API success response must be a JSON object.",
                httpStatus = raw.statusCode,
                requestId = raw.requestId,
            )
        }
        return parsed
    }

    private fun <T> decodeResponse(raw: OneSayRawResponse, deserializer: DeserializationStrategy<T>): T {
        if (raw.body.isEmpty()) {
            throw OneSayException.responseInvalid(
                message = "Control API returned an empty response body.",
                httpStatus = raw.statusCode,
                requestId = raw.requestId,
            )
        }
        return runCatching {
            json.decodeFromString(deserializer, raw.body.toString(Charsets.UTF_8))
        }.getOrElse { cause ->
            throw decodeFailure("Failed to decode Control API response", raw, cause)
        }
    }

    private fun <T> decodeElement(
        element: JsonElement,
        raw: OneSayRawResponse,
        deserializer: DeserializationStrategy<T>,
    ): T = runCatching {
        json.decodeFromJsonElement(deserializer, element)
    }.getOrElse { cause ->
        throw decodeFailure("Failed to decode Control API response payload", raw, cause)
    }

    /**
     * A response decoding failure with a fixed message and no chained cause. kotlinx.serialization
     * appends the response text to its exception messages (`JSON input: ...`, the whole input below
     * 200 characters, else about 60 characters around the error), and a response such as
     * `getRTCMediaKeys` carries key material, so only the failure's class name is kept.
     */
    private fun decodeFailure(message: String, raw: OneSayRawResponse, cause: Throwable): OneSayException =
        OneSayException.responseInvalid(
            message = "$message (${cause.javaClass.simpleName}).",
            httpStatus = raw.statusCode,
            requestId = raw.requestId,
        )

    private fun requireNonBlankParam(name: String, value: String) {
        if (value.isBlank()) {
            throw OneSayException.invalidArgument("Parameter '$name' must not be blank.")
        }
    }

    companion object {
        private val EMPTY_JSON_OBJECT_BYTES = "{}".toByteArray(Charsets.UTF_8)

        private val RESERVED_EXTRA_HEADERS: Set<String> = setOf(
            "authorization",
            OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER.lowercase(),
            OneSaySpecMetadata.REGISTRY_DIGEST_HEADER.lowercase(),
            OneSaySpecMetadata.DELEGATION_ID_HEADER.lowercase(),
        )

        /**
         * Device-principal operations that MUST never carry `OneSay-Registry-Digest`.
         */
        val DEVICE_PRINCIPAL_OPERATION_IDS: Set<String> = setOf(
            "startDeviceAgentCall",
            "getDeviceAgentCall",
            "exchangeDeviceAccessToken",
            "exchangeDeviceProvisioningCode",
            "publishDeviceCapabilities",
            "getOwnDeviceConfiguration",
            "publishDeviceRPCMethods",
            "createDevicePairingSession",
            "pollDevicePairingSession",
        )

        /**
         * Public operations that admit `OneSay-Registry-Digest` protocol view declarations.
         * Operations outside this set (such as `getRTCConnection`,
         * `revokeRTCConnection`, `getCurrentUser`, `createRoom`) reject the header with HTTP 400.
         */
        val CONTRACT_PROTOCOL_DECLARATION_OPERATION_IDS: Set<String> = setOf(
            "acceptMerchantOrder",
            "archiveAgentDefinition",
            "cancelMerchantOrder",
            "claimDevicePairingSession",
            "clearAgentDefinitionBrainSecret",
            "completeMerchantOrder",
            "createAgentDefinition",
            "createCallSummary",
            "createCatalog",
            "createConsentRequest",
            "createDelegation",
            "createDevice",
            "createMerchantOrder",
            "createRTCConnection",
            "createVoiceWidget",
            "createVoiceWidgetCall",
            "createWebhookEndpoint",
            "decideConsentRequest",
            "deleteWebhookEndpoint",
            "disableWebhookEndpoint",
            "enableWebhookEndpoint",
            "getAgentDefinition",
            "getArtifact",
            "getCatalog",
            "getConsentRequest",
            "getDeviceConfigurationOptions",
            "getDeviceConfigurationOverrides",
            "getDeviceFlashConfiguration",
            "getEffectiveDeviceConfiguration",
            "getEnvironmentDeviceConfiguration",
            "getMerchantOrder",
            "getOrganizationDeviceConfiguration",
            "getPayOrder",
            "getProjectDeviceConfiguration",
            "getPublishedCatalog",
            "getRTCMediaKeys",
            "getVoiceWidget",
            "getVoiceWidgetPublicConfig",
            "getWebhookEndpoint",
            "grantAgentCallVisitorContentConsent",
            "grantVisitorContentConsent",
            "joinAgentCall",
            "listAgentDefinitionVersions",
            "listAgentDefinitions",
            "listArtifacts",
            "listCatalogs",
            "listInboxBindings",
            "listMerchantOrders",
            "listMyDevices",
            "listVoiceWidgetUsageEvents",
            "listVoiceWidgets",
            "listWebhookEndpoints",
            "lookupDevicePairingSession",
            "markMerchantOrderReady",
            "openPayOrder",
            "publishCatalog",
            "publishVoiceWidget",
            "quoteMerchantOrder",
            "registerAgentCallApplication",
            "replaceCatalogDraft",
            "replaceDeviceConfigurationOverrides",
            "replaceEnvironmentDeviceConfiguration",
            "replaceMerchantOrderLines",
            "replaceOrganizationDeviceConfiguration",
            "replaceProjectDeviceConfiguration",
            "requestMerchantOrderPayment",
            "retainCallContent",
            "revokeAgentCallApplication",
            "revokeVoiceWidget",
            "rotateInboxCredentials",
            "rotateWebhookEndpointSecret",
            "sayAgentExecution",
            "setAgentDefinitionBrainSecret",
            "setCatalogAvailability",
            "startAgentCall",
            "submitMerchantOrder",
            "updateAgentDefinition",
            "updateDevice",
            "updateVoiceWidget",
            "updateWebhookEndpoint",
            "withdrawAgentCallVisitorContentConsent",
            "withdrawCallContent",
            "withdrawVisitorContentConsent",
        )

        private fun encodePathSegment(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        private fun encodeQueryComponent(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
