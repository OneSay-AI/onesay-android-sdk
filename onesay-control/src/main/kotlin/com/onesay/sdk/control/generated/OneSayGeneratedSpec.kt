// Generated from OneSay canonical specs (SHA-256: 678c54d4c06dfe7db4c5d11409c624c0a33413ab2b4f1641c927b83c2187f71a). DO NOT EDIT.
package com.onesay.sdk.control.generated

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

object OneSaySpecMetadata {
    const val SPEC_SHA256: String = "678c54d4c06dfe7db4c5d11409c624c0a33413ab2b4f1641c927b83c2187f71a"
    const val CURRENT_CONTRACT_PROTOCOL: Int = 10
    const val SDK_CONTRACT_PROTOCOL: Int = 5
    val SERVED_CONTRACT_PROTOCOLS: List<Int> = listOf(5, 6, 7, 8, 9, 10)
    const val OPERATION_COUNT: Int = 197
    const val ERROR_CODE_COUNT: Int = 112
    const val REGISTRY_DIGEST_HEADER: String = "OneSay-Registry-Digest"
    const val IDEMPOTENCY_KEY_HEADER: String = "Idempotency-Key"
    const val DELEGATION_ID_HEADER: String = "OneSay-Delegation-Id"
    const val REQUEST_ID_HEADER: String = "X-OneSay-Request-ID"
    val FORBIDDEN_CLIENT_CREDENTIAL_PREFIXES: List<String> = listOf("osp_")
}

sealed class OneSayEnvironment {
    abstract val baseUrl: String

    val apiBaseUrl: String
        get() = "${baseUrl.trimEnd('/')}/v1"

    fun resolveUrl(path: String): String {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        return baseUrl.trimEnd('/') + normalizedPath
    }

    data object Production : OneSayEnvironment() {
        override val baseUrl: String = "https://api.onesay.com"
    }


    data class Custom(val customBaseUrl: String) : OneSayEnvironment() {
        override val baseUrl: String
            get() {
                val trimmed = customBaseUrl.trim().trimEnd('/')
                return if (trimmed.endsWith("/v1")) trimmed.dropLast(3) else trimmed
            }
    }

    companion object {
        val DEFAULT: OneSayEnvironment get() = Production
    }
}

enum class OneSayContractProtocol(
    val protocol: Int,
    val registryDigest: String,
    val served: Boolean,
) {
    V1(1, "9b51fe333df7b3136d2eb20bc0725b810663a40bf66dc62ae234d1f593d850bf", false),
    V2(2, "c372c6fc5dab8ed24436d6fcb6585f4d12ff4dd9ba5a94e9e7f466847194c959", false),
    V3(3, "c9b916e050fc3a91e086ee2b8ea6dc49d5ca6fe5dc70eb66422df07750f17cbe", false),
    V4(4, "7b6208391d017afd946df1f141590365c6c8f66d178eefdda04bf5f0ea257f72", false),
    V5(5, "b442540b23c2af9877d21bd0a993e9be041fc7970c6f92ea9703a0402a15fbd7", true),
    V6(6, "a4c96fea09f5a2f0b9dd7587208f2d85a7c51db65a6b53a283a3960d8460c24b", true),
    V7(7, "24a36dbdc049996010ac0bfe5a209967d9f23dc7f7915a7f979363eb9f1fedd5", true),
    V8(8, "4f49b0e27f0fd7c3e158ea8b64a6b3225de862aed4745483342ffbc789b60227", true),
    V9(9, "7aafc612011dbf95ff651fcc81d7dd503045184d02ed2342c75f7d4fc177285b", true),
    V10(10, "b3f1e7772a569b71650ce0c1c1486f4eb34395c8e16430a05ead76a56cd62432", true),
    V11(11, "fc4b74b9e81c491308aed3c25abab7abc3a025b086b4020b590796005fc9290e", false);

    companion object {
        val CURRENT: OneSayContractProtocol = V10
        val SDK_DEFAULT: OneSayContractProtocol = V5

        fun fromProtocol(protocol: Int): OneSayContractProtocol? =
            entries.firstOrNull { it.protocol == protocol }
    }
}

@Serializable
enum class OneSayErrorCode(
    val wireCode: String,
    val httpStatus: Int,
    val retryable: Boolean,
    val category: String,
) {
    @SerialName("acl_list_full")
    ACL_LIST_FULL("acl_list_full", 409, false, "resource"),
    @SerialName("agent_busy")
    AGENT_BUSY("agent_busy", 409, true, "resource"),
    @SerialName("agent_control_timeout")
    AGENT_CONTROL_TIMEOUT("agent_control_timeout", 504, true, "task_provider"),
    @SerialName("agent_control_unsupported")
    AGENT_CONTROL_UNSUPPORTED("agent_control_unsupported", 409, false, "resource"),
    @SerialName("agent_execution_not_active")
    AGENT_EXECUTION_NOT_ACTIVE("agent_execution_not_active", 409, false, "resource"),
    @SerialName("agent_output_disabled")
    AGENT_OUTPUT_DISABLED("agent_output_disabled", 409, false, "resource"),
    @SerialName("agent_profile_binding_requires_republish")
    AGENT_PROFILE_BINDING_REQUIRES_REPUBLISH("agent_profile_binding_requires_republish", 409, false, "resource"),
    @SerialName("agent_profile_invalid")
    AGENT_PROFILE_INVALID("agent_profile_invalid", 422, false, "validation"),
    @SerialName("agent_profile_version_stale")
    AGENT_PROFILE_VERSION_STALE("agent_profile_version_stale", 409, false, "resource"),
    @SerialName("agent_verbatim_speech_unsupported")
    AGENT_VERBATIM_SPEECH_UNSUPPORTED("agent_verbatim_speech_unsupported", 409, false, "resource"),
    @SerialName("app_session_closed")
    APP_SESSION_CLOSED("app_session_closed", 409, false, "resource"),
    @SerialName("app_session_expired")
    APP_SESSION_EXPIRED("app_session_expired", 410, false, "resource"),
    @SerialName("app_session_revoked")
    APP_SESSION_REVOKED("app_session_revoked", 403, false, "authorization"),
    @SerialName("application_incompatible")
    APPLICATION_INCOMPATIBLE("application_incompatible", 409, false, "resource"),
    @SerialName("application_requirements_missing")
    APPLICATION_REQUIREMENTS_MISSING("application_requirements_missing", 409, false, "resource"),
    @SerialName("artifact_not_found")
    ARTIFACT_NOT_FOUND("artifact_not_found", 404, false, "resource"),
    @SerialName("artifact_unavailable")
    ARTIFACT_UNAVAILABLE("artifact_unavailable", 409, false, "resource"),
    @SerialName("audio_format_unsupported")
    AUDIO_FORMAT_UNSUPPORTED("audio_format_unsupported", 415, false, "protocol"),
    @SerialName("authentication_required")
    AUTHENTICATION_REQUIRED("authentication_required", 401, false, "authentication"),
    @SerialName("authority_revision_exhausted")
    AUTHORITY_REVISION_EXHAUSTED("authority_revision_exhausted", 409, false, "resource"),
    @SerialName("billing_product_unavailable")
    BILLING_PRODUCT_UNAVAILABLE("billing_product_unavailable", 404, false, "resource"),
    @SerialName("billing_provider_unavailable")
    BILLING_PROVIDER_UNAVAILABLE("billing_provider_unavailable", 503, true, "task_provider"),
    @SerialName("billing_refund_exceeds_remaining")
    BILLING_REFUND_EXCEEDS_REMAINING("billing_refund_exceeds_remaining", 409, false, "resource"),
    @SerialName("board_not_enabled")
    BOARD_NOT_ENABLED("board_not_enabled", 403, false, "authorization"),
    @SerialName("budget_exceeded")
    BUDGET_EXCEEDED("budget_exceeded", 429, false, "quota_rate"),
    @SerialName("capability_authority_unavailable")
    CAPABILITY_AUTHORITY_UNAVAILABLE("capability_authority_unavailable", 503, true, "resource"),
    @SerialName("capability_evidence_invalid")
    CAPABILITY_EVIDENCE_INVALID("capability_evidence_invalid", 409, false, "resource"),
    @SerialName("capability_not_enabled")
    CAPABILITY_NOT_ENABLED("capability_not_enabled", 403, false, "resource"),
    @SerialName("capability_registry_mismatch")
    CAPABILITY_REGISTRY_MISMATCH("capability_registry_mismatch", 409, false, "protocol"),
    @SerialName("capability_revision_conflict")
    CAPABILITY_REVISION_CONFLICT("capability_revision_conflict", 409, false, "resource"),
    @SerialName("capacity_busy")
    CAPACITY_BUSY("capacity_busy", 429, true, "quota_rate"),
    @SerialName("capacity_exceeded")
    CAPACITY_EXCEEDED("capacity_exceeded", 409, false, "resource"),
    @SerialName("catalog_draft_stale")
    CATALOG_DRAFT_STALE("catalog_draft_stale", 409, false, "resource"),
    @SerialName("client_audio_capture_failed")
    CLIENT_AUDIO_CAPTURE_FAILED("client_audio_capture_failed", 0, true, "client_esp32"),
    @SerialName("client_buffer_overflow")
    CLIENT_BUFFER_OVERFLOW("client_buffer_overflow", 0, false, "client_esp32"),
    @SerialName("client_device_not_found")
    CLIENT_DEVICE_NOT_FOUND("client_device_not_found", 0, false, "client_esp32"),
    @SerialName("client_network_unavailable")
    CLIENT_NETWORK_UNAVAILABLE("client_network_unavailable", 0, true, "client_esp32"),
    @SerialName("client_no_memory")
    CLIENT_NO_MEMORY("client_no_memory", 0, false, "client_esp32"),
    @SerialName("client_permission_denied")
    CLIENT_PERMISSION_DENIED("client_permission_denied", 0, false, "client_esp32"),
    @SerialName("consent_denied")
    CONSENT_DENIED("consent_denied", 403, false, "agent"),
    @SerialName("consent_request_mismatch")
    CONSENT_REQUEST_MISMATCH("consent_request_mismatch", 409, false, "agent"),
    @SerialName("consent_required")
    CONSENT_REQUIRED("consent_required", 409, false, "agent"),
    @SerialName("content_blocked")
    CONTENT_BLOCKED("content_blocked", 422, false, "task_provider"),
    @SerialName("credential_expired")
    CREDENTIAL_EXPIRED("credential_expired", 401, false, "authentication"),
    @SerialName("credential_revoked")
    CREDENTIAL_REVOKED("credential_revoked", 401, false, "authentication"),
    @SerialName("delegation_expired")
    DELEGATION_EXPIRED("delegation_expired", 410, false, "agent"),
    @SerialName("delegation_required")
    DELEGATION_REQUIRED("delegation_required", 403, false, "agent"),
    @SerialName("delegation_revoked")
    DELEGATION_REVOKED("delegation_revoked", 403, false, "agent"),
    @SerialName("delegation_scope_exceeded")
    DELEGATION_SCOPE_EXCEEDED("delegation_scope_exceeded", 403, false, "agent"),
    @SerialName("device_already_claimed")
    DEVICE_ALREADY_CLAIMED("device_already_claimed", 409, false, "resource"),
    @SerialName("device_capability_report_missing")
    DEVICE_CAPABILITY_REPORT_MISSING("device_capability_report_missing", 409, false, "resource"),
    @SerialName("device_capability_report_stale")
    DEVICE_CAPABILITY_REPORT_STALE("device_capability_report_stale", 409, false, "resource"),
    @SerialName("device_capability_unavailable")
    DEVICE_CAPABILITY_UNAVAILABLE("device_capability_unavailable", 409, false, "resource"),
    @SerialName("device_configuration_invalid")
    DEVICE_CONFIGURATION_INVALID("device_configuration_invalid", 422, false, "validation"),
    @SerialName("device_configuration_version_stale")
    DEVICE_CONFIGURATION_VERSION_STALE("device_configuration_version_stale", 409, false, "resource"),
    @SerialName("device_revoked")
    DEVICE_REVOKED("device_revoked", 403, false, "authorization"),
    @SerialName("frame_invalid")
    FRAME_INVALID("frame_invalid", 400, false, "protocol"),
    @SerialName("frame_too_large")
    FRAME_TOO_LARGE("frame_too_large", 413, false, "protocol"),
    @SerialName("grant_missing")
    GRANT_MISSING("grant_missing", 403, false, "authorization"),
    @SerialName("heartbeat_timeout")
    HEARTBEAT_TIMEOUT("heartbeat_timeout", 408, true, "protocol"),
    @SerialName("idempotency_conflict")
    IDEMPOTENCY_CONFLICT("idempotency_conflict", 409, false, "request"),
    @SerialName("memory_backend_unavailable")
    MEMORY_BACKEND_UNAVAILABLE("memory_backend_unavailable", 422, false, "validation"),
    @SerialName("memory_config_invalid")
    MEMORY_CONFIG_INVALID("memory_config_invalid", 422, false, "validation"),
    @SerialName("memory_config_unsupported")
    MEMORY_CONFIG_UNSUPPORTED("memory_config_unsupported", 422, false, "validation"),
    @SerialName("message_id_conflict")
    MESSAGE_ID_CONFLICT("message_id_conflict", 409, false, "protocol"),
    @SerialName("message_invalid")
    MESSAGE_INVALID("message_invalid", 400, false, "protocol"),
    @SerialName("no_active_turn")
    NO_ACTIVE_TURN("no_active_turn", 409, false, "resource"),
    @SerialName("no_speech")
    NO_SPEECH("no_speech", 422, false, "task_provider"),
    @SerialName("oauth_client_not_allowed")
    OAUTH_CLIENT_NOT_ALLOWED("oauth_client_not_allowed", 403, false, "agent"),
    @SerialName("oauth_resource_invalid")
    OAUTH_RESOURCE_INVALID("oauth_resource_invalid", 401, false, "agent"),
    @SerialName("order_quote_stale")
    ORDER_QUOTE_STALE("order_quote_stale", 409, false, "resource"),
    @SerialName("order_revision_stale")
    ORDER_REVISION_STALE("order_revision_stale", 409, false, "resource"),
    @SerialName("pairing_code_invalid")
    PAIRING_CODE_INVALID("pairing_code_invalid", 400, false, "validation"),
    @SerialName("pairing_session_expired")
    PAIRING_SESSION_EXPIRED("pairing_session_expired", 410, false, "resource"),
    @SerialName("participant_limit_reached")
    PARTICIPANT_LIMIT_REACHED("participant_limit_reached", 409, false, "resource"),
    @SerialName("principal_suspended")
    PRINCIPAL_SUSPENDED("principal_suspended", 403, false, "authorization"),
    @SerialName("project_environment_mismatch")
    PROJECT_ENVIRONMENT_MISMATCH("project_environment_mismatch", 403, false, "authorization"),
    @SerialName("protocol_sequence_conflict")
    PROTOCOL_SEQUENCE_CONFLICT("protocol_sequence_conflict", 409, false, "protocol"),
    @SerialName("protocol_version_unsupported")
    PROTOCOL_VERSION_UNSUPPORTED("protocol_version_unsupported", 400, false, "protocol"),
    @SerialName("provider_authentication_failed")
    PROVIDER_AUTHENTICATION_FAILED("provider_authentication_failed", 502, false, "task_provider"),
    @SerialName("provider_invalid_response")
    PROVIDER_INVALID_RESPONSE("provider_invalid_response", 502, true, "task_provider"),
    @SerialName("provider_rate_limited")
    PROVIDER_RATE_LIMITED("provider_rate_limited", 503, true, "task_provider"),
    @SerialName("provider_timeout")
    PROVIDER_TIMEOUT("provider_timeout", 504, true, "task_provider"),
    @SerialName("provider_unavailable")
    PROVIDER_UNAVAILABLE("provider_unavailable", 503, true, "task_provider"),
    @SerialName("quota_exceeded")
    QUOTA_EXCEEDED("quota_exceeded", 429, false, "quota_rate"),
    @SerialName("rate_limited")
    RATE_LIMITED("rate_limited", 429, true, "quota_rate"),
    @SerialName("reservation_failed")
    RESERVATION_FAILED("reservation_failed", 409, true, "quota_rate"),
    @SerialName("resource_busy")
    RESOURCE_BUSY("resource_busy", 0, true, "client_esp32"),
    @SerialName("resource_not_found")
    RESOURCE_NOT_FOUND("resource_not_found", 404, false, "resource"),
    @SerialName("resource_owner_mismatch")
    RESOURCE_OWNER_MISMATCH("resource_owner_mismatch", 403, false, "authorization"),
    @SerialName("resource_state_invalid")
    RESOURCE_STATE_INVALID("resource_state_invalid", 409, false, "resource"),
    @SerialName("resume_state_expired")
    RESUME_STATE_EXPIRED("resume_state_expired", 410, false, "protocol"),
    @SerialName("room_closed")
    ROOM_CLOSED("room_closed", 409, false, "resource"),
    @SerialName("sandbox_not_configured")
    SANDBOX_NOT_CONFIGURED("sandbox_not_configured", 503, false, "resource"),
    @SerialName("sequence_gap")
    SEQUENCE_GAP("sequence_gap", 409, true, "protocol"),
    @SerialName("service_unavailable")
    SERVICE_UNAVAILABLE("service_unavailable", 503, true, "resource"),
    @SerialName("signal_not_found")
    SIGNAL_NOT_FOUND("signal_not_found", 404, false, "resource"),
    @SerialName("source_not_found")
    SOURCE_NOT_FOUND("source_not_found", 404, false, "resource"),
    @SerialName("task_cancelled")
    TASK_CANCELLED("task_cancelled", 409, false, "task_provider"),
    @SerialName("task_input_invalid")
    TASK_INPUT_INVALID("task_input_invalid", 422, false, "validation"),
    @SerialName("task_not_found")
    TASK_NOT_FOUND("task_not_found", 404, false, "resource"),
    @SerialName("task_profile_input_unsupported")
    TASK_PROFILE_INPUT_UNSUPPORTED("task_profile_input_unsupported", 422, false, "validation"),
    @SerialName("task_timeout")
    TASK_TIMEOUT("task_timeout", 504, true, "task_provider"),
    @SerialName("ticket_consumed")
    TICKET_CONSUMED("ticket_consumed", 409, false, "authentication"),
    @SerialName("ticket_expired")
    TICKET_EXPIRED("ticket_expired", 401, false, "authentication"),
    @SerialName("ticket_invalid")
    TICKET_INVALID("ticket_invalid", 401, false, "authentication"),
    @SerialName("token_audience_invalid")
    TOKEN_AUDIENCE_INVALID("token_audience_invalid", 401, false, "authentication"),
    @SerialName("token_expired")
    TOKEN_EXPIRED("token_expired", 401, false, "authentication"),
    @SerialName("token_invalid")
    TOKEN_INVALID("token_invalid", 401, false, "authentication"),
    @SerialName("unsupported_content")
    UNSUPPORTED_CONTENT("unsupported_content", 409, false, "request"),
    @SerialName("usage_pipeline_unavailable")
    USAGE_PIPELINE_UNAVAILABLE("usage_pipeline_unavailable", 503, true, "quota_rate"),
    @SerialName("visitor_busy")
    VISITOR_BUSY("visitor_busy", 429, false, "quota_rate");
    companion object {
        private val byWireCode: Map<String, OneSayErrorCode> = entries.associateBy { it.wireCode }

        fun fromWireCode(code: String): OneSayErrorCode? = byWireCode[code]
    }
}

@Serializable
enum class OneSayHttpMethod {
    GET,
    POST,
    PUT,
    PATCH,
    DELETE,
    HEAD,
    OPTIONS,
    TRACE,
}

@Serializable
enum class OneSayAuthMode {
    @SerialName("bearer")
    BEARER,
    @SerialName("anonymous")
    ANONYMOUS,
    @SerialName("device_secret")
    DEVICE_SECRET,
    @SerialName("provisioning_code")
    PROVISIONING_CODE,
}

@Serializable
enum class OneSayIdempotencyMode {
    @SerialName("required")
    REQUIRED,
    @SerialName("optional")
    OPTIONAL,
    @SerialName("none")
    NONE,
}

data class OneSayOperationDescriptor(
    val operationId: OneSayOperationId,
    val method: OneSayHttpMethod,
    val path: String,
    val contractProtocol: Int,
    val auth: OneSayAuthMode,
    val idempotency: OneSayIdempotencyMode,
    val hasRequestBody: Boolean,
    val pathParams: List<String>,
    val queryParams: List<String>,
    val summary: String,
)

@Serializable
enum class OneSayOperationId(val wireId: String) {
    @SerialName("acceptMerchantOrder")
    ACCEPT_MERCHANT_ORDER("acceptMerchantOrder"),
    @SerialName("acceptOrganizationInvitation")
    ACCEPT_ORGANIZATION_INVITATION("acceptOrganizationInvitation"),
    @SerialName("approveAgentSandboxAction")
    APPROVE_AGENT_SANDBOX_ACTION("approveAgentSandboxAction"),
    @SerialName("archiveAgentDefinition")
    ARCHIVE_AGENT_DEFINITION("archiveAgentDefinition"),
    @SerialName("archiveProject")
    ARCHIVE_PROJECT("archiveProject"),
    @SerialName("authorizeIntegrationConnection")
    AUTHORIZE_INTEGRATION_CONNECTION("authorizeIntegrationConnection"),
    @SerialName("cancelMerchantOrder")
    CANCEL_MERCHANT_ORDER("cancelMerchantOrder"),
    @SerialName("cancelTask")
    CANCEL_TASK("cancelTask"),
    @SerialName("claimDevicePairingSession")
    CLAIM_DEVICE_PAIRING_SESSION("claimDevicePairingSession"),
    @SerialName("clearAgentDefinitionBrainSecret")
    CLEAR_AGENT_DEFINITION_BRAIN_SECRET("clearAgentDefinitionBrainSecret"),
    @SerialName("closeAppSession")
    CLOSE_APP_SESSION("closeAppSession"),
    @SerialName("closeRoom")
    CLOSE_ROOM("closeRoom"),
    @SerialName("completeMerchantOrder")
    COMPLETE_MERCHANT_ORDER("completeMerchantOrder"),
    @SerialName("createAgentDefinition")
    CREATE_AGENT_DEFINITION("createAgentDefinition"),
    @SerialName("createAgentExecution")
    CREATE_AGENT_EXECUTION("createAgentExecution"),
    @SerialName("createAgentSandboxSession")
    CREATE_AGENT_SANDBOX_SESSION("createAgentSandboxSession"),
    @SerialName("createAppSession")
    CREATE_APP_SESSION("createAppSession"),
    @SerialName("createApplication")
    CREATE_APPLICATION("createApplication"),
    @SerialName("createCallSummary")
    CREATE_CALL_SUMMARY("createCallSummary"),
    @SerialName("createCatalog")
    CREATE_CATALOG("createCatalog"),
    @SerialName("createConsentRequest")
    CREATE_CONSENT_REQUEST("createConsentRequest"),
    @SerialName("createContextSnapshot")
    CREATE_CONTEXT_SNAPSHOT("createContextSnapshot"),
    @SerialName("createCredential")
    CREATE_CREDENTIAL("createCredential"),
    @SerialName("createDelegation")
    CREATE_DELEGATION("createDelegation"),
    @SerialName("createDevice")
    CREATE_DEVICE("createDevice"),
    @SerialName("createDevicePairingSession")
    CREATE_DEVICE_PAIRING_SESSION("createDevicePairingSession"),
    @SerialName("createDeviceProvisioningSession")
    CREATE_DEVICE_PROVISIONING_SESSION("createDeviceProvisioningSession"),
    @SerialName("createIntegrationConnection")
    CREATE_INTEGRATION_CONNECTION("createIntegrationConnection"),
    @SerialName("createMerchantOrder")
    CREATE_MERCHANT_ORDER("createMerchantOrder"),
    @SerialName("createOrganization")
    CREATE_ORGANIZATION("createOrganization"),
    @SerialName("createOrganizationInvitation")
    CREATE_ORGANIZATION_INVITATION("createOrganizationInvitation"),
    @SerialName("createOrganizationMembership")
    CREATE_ORGANIZATION_MEMBERSHIP("createOrganizationMembership"),
    @SerialName("createProject")
    CREATE_PROJECT("createProject"),
    @SerialName("createRTCConnection")
    CREATE_RTC_CONNECTION("createRTCConnection"),
    @SerialName("createRealtimeConnection")
    CREATE_REALTIME_CONNECTION("createRealtimeConnection"),
    @SerialName("createRoom")
    CREATE_ROOM("createRoom"),
    @SerialName("createRoomInvitation")
    CREATE_ROOM_INVITATION("createRoomInvitation"),
    @SerialName("createRoomInvitationConnection")
    CREATE_ROOM_INVITATION_CONNECTION("createRoomInvitationConnection"),
    @SerialName("createSource")
    CREATE_SOURCE("createSource"),
    @SerialName("createStandingDelegation")
    CREATE_STANDING_DELEGATION("createStandingDelegation"),
    @SerialName("createTask")
    CREATE_TASK("createTask"),
    @SerialName("createVoiceWidget")
    CREATE_VOICE_WIDGET("createVoiceWidget"),
    @SerialName("createVoiceWidgetCall")
    CREATE_VOICE_WIDGET_CALL("createVoiceWidgetCall"),
    @SerialName("createWebhookEndpoint")
    CREATE_WEBHOOK_ENDPOINT("createWebhookEndpoint"),
    @SerialName("decideConsentRequest")
    DECIDE_CONSENT_REQUEST("decideConsentRequest"),
    @SerialName("deleteWebhookEndpoint")
    DELETE_WEBHOOK_ENDPOINT("deleteWebhookEndpoint"),
    @SerialName("disableInbox")
    DISABLE_INBOX("disableInbox"),
    @SerialName("disableWebhookEndpoint")
    DISABLE_WEBHOOK_ENDPOINT("disableWebhookEndpoint"),
    @SerialName("enableInbox")
    ENABLE_INBOX("enableInbox"),
    @SerialName("enableWebhookEndpoint")
    ENABLE_WEBHOOK_ENDPOINT("enableWebhookEndpoint"),
    @SerialName("endRTCPublication")
    END_RTC_PUBLICATION("endRTCPublication"),
    @SerialName("evaluateApplicationCompatibility")
    EVALUATE_APPLICATION_COMPATIBILITY("evaluateApplicationCompatibility"),
    @SerialName("exchangeDeviceAccessToken")
    EXCHANGE_DEVICE_ACCESS_TOKEN("exchangeDeviceAccessToken"),
    @SerialName("exchangeDeviceProvisioningCode")
    EXCHANGE_DEVICE_PROVISIONING_CODE("exchangeDeviceProvisioningCode"),
    @SerialName("getAction")
    GET_ACTION("getAction"),
    @SerialName("getAgentDefinition")
    GET_AGENT_DEFINITION("getAgentDefinition"),
    @SerialName("getAgentExecution")
    GET_AGENT_EXECUTION("getAgentExecution"),
    @SerialName("getAgentSandboxSession")
    GET_AGENT_SANDBOX_SESSION("getAgentSandboxSession"),
    @SerialName("getAppSession")
    GET_APP_SESSION("getAppSession"),
    @SerialName("getAppSessionCapabilities")
    GET_APP_SESSION_CAPABILITIES("getAppSessionCapabilities"),
    @SerialName("getApplication")
    GET_APPLICATION("getApplication"),
    @SerialName("getApplicationRequirements")
    GET_APPLICATION_REQUIREMENTS("getApplicationRequirements"),
    @SerialName("getArtifact")
    GET_ARTIFACT("getArtifact"),
    @SerialName("getBillingBalance")
    GET_BILLING_BALANCE("getBillingBalance"),
    @SerialName("getBillingOrder")
    GET_BILLING_ORDER("getBillingOrder"),
    @SerialName("getCapability")
    GET_CAPABILITY("getCapability"),
    @SerialName("getCatalog")
    GET_CATALOG("getCatalog"),
    @SerialName("getConsentRequest")
    GET_CONSENT_REQUEST("getConsentRequest"),
    @SerialName("getContextSnapshot")
    GET_CONTEXT_SNAPSHOT("getContextSnapshot"),
    @SerialName("getCredential")
    GET_CREDENTIAL("getCredential"),
    @SerialName("getCurrentCredential")
    GET_CURRENT_CREDENTIAL("getCurrentCredential"),
    @SerialName("getCurrentUser")
    GET_CURRENT_USER("getCurrentUser"),
    @SerialName("getDelegation")
    GET_DELEGATION("getDelegation"),
    @SerialName("getDeveloperLogTimeline")
    GET_DEVELOPER_LOG_TIMELINE("getDeveloperLogTimeline"),
    @SerialName("getDevice")
    GET_DEVICE("getDevice"),
    @SerialName("getDeviceAgentAvatar")
    GET_DEVICE_AGENT_AVATAR("getDeviceAgentAvatar"),
    @SerialName("getDeviceAgentCall")
    GET_DEVICE_AGENT_CALL("getDeviceAgentCall"),
    @SerialName("getDeviceConfigurationOptions")
    GET_DEVICE_CONFIGURATION_OPTIONS("getDeviceConfigurationOptions"),
    @SerialName("getDeviceConfigurationOverrides")
    GET_DEVICE_CONFIGURATION_OVERRIDES("getDeviceConfigurationOverrides"),
    @SerialName("getDeviceFlashConfiguration")
    GET_DEVICE_FLASH_CONFIGURATION("getDeviceFlashConfiguration"),
    @SerialName("getEffectiveDeviceConfiguration")
    GET_EFFECTIVE_DEVICE_CONFIGURATION("getEffectiveDeviceConfiguration"),
    @SerialName("getEnvironmentDeviceConfiguration")
    GET_ENVIRONMENT_DEVICE_CONFIGURATION("getEnvironmentDeviceConfiguration"),
    @SerialName("getIntegrationConnection")
    GET_INTEGRATION_CONNECTION("getIntegrationConnection"),
    @SerialName("getMerchantOrder")
    GET_MERCHANT_ORDER("getMerchantOrder"),
    @SerialName("getMyAgentAvatar")
    GET_MY_AGENT_AVATAR("getMyAgentAvatar"),
    @SerialName("getOrganization")
    GET_ORGANIZATION("getOrganization"),
    @SerialName("getOrganizationDeviceConfiguration")
    GET_ORGANIZATION_DEVICE_CONFIGURATION("getOrganizationDeviceConfiguration"),
    @SerialName("getOwnDeviceConfiguration")
    GET_OWN_DEVICE_CONFIGURATION("getOwnDeviceConfiguration"),
    @SerialName("getPayOrder")
    GET_PAY_ORDER("getPayOrder"),
    @SerialName("getProject")
    GET_PROJECT("getProject"),
    @SerialName("getProjectDeviceConfiguration")
    GET_PROJECT_DEVICE_CONFIGURATION("getProjectDeviceConfiguration"),
    @SerialName("getPublishedCatalog")
    GET_PUBLISHED_CATALOG("getPublishedCatalog"),
    @SerialName("getRTCConnection")
    GET_RTC_CONNECTION("getRTCConnection"),
    @SerialName("getRTCConnectionPresence")
    GET_RTC_CONNECTION_PRESENCE("getRTCConnectionPresence"),
    @SerialName("getRTCMediaKeys")
    GET_RTC_MEDIA_KEYS("getRTCMediaKeys"),
    @SerialName("getRealtimeCapabilities")
    GET_REALTIME_CAPABILITIES("getRealtimeCapabilities"),
    @SerialName("getRoom")
    GET_ROOM("getRoom"),
    @SerialName("getSource")
    GET_SOURCE("getSource"),
    @SerialName("getTask")
    GET_TASK("getTask"),
    @SerialName("getUsageSummary")
    GET_USAGE_SUMMARY("getUsageSummary"),
    @SerialName("getVoiceWidget")
    GET_VOICE_WIDGET("getVoiceWidget"),
    @SerialName("getVoiceWidgetPublicConfig")
    GET_VOICE_WIDGET_PUBLIC_CONFIG("getVoiceWidgetPublicConfig"),
    @SerialName("getWebhookEndpoint")
    GET_WEBHOOK_ENDPOINT("getWebhookEndpoint"),
    @SerialName("grantAgentCallVisitorContentConsent")
    GRANT_AGENT_CALL_VISITOR_CONTENT_CONSENT("grantAgentCallVisitorContentConsent"),
    @SerialName("grantVisitorContentConsent")
    GRANT_VISITOR_CONTENT_CONSENT("grantVisitorContentConsent"),
    @SerialName("joinAgentCall")
    JOIN_AGENT_CALL("joinAgentCall"),
    @SerialName("listActions")
    LIST_ACTIONS("listActions"),
    @SerialName("listAgentDefinitionVersions")
    LIST_AGENT_DEFINITION_VERSIONS("listAgentDefinitionVersions"),
    @SerialName("listAgentDefinitions")
    LIST_AGENT_DEFINITIONS("listAgentDefinitions"),
    @SerialName("listApplications")
    LIST_APPLICATIONS("listApplications"),
    @SerialName("listArtifacts")
    LIST_ARTIFACTS("listArtifacts"),
    @SerialName("listBillingDocuments")
    LIST_BILLING_DOCUMENTS("listBillingDocuments"),
    @SerialName("listBillingOrders")
    LIST_BILLING_ORDERS("listBillingOrders"),
    @SerialName("listBillingProducts")
    LIST_BILLING_PRODUCTS("listBillingProducts"),
    @SerialName("listCapabilities")
    LIST_CAPABILITIES("listCapabilities"),
    @SerialName("listCatalogs")
    LIST_CATALOGS("listCatalogs"),
    @SerialName("listCredentials")
    LIST_CREDENTIALS("listCredentials"),
    @SerialName("listDelegations")
    LIST_DELEGATIONS("listDelegations"),
    @SerialName("listDeveloperLogs")
    LIST_DEVELOPER_LOGS("listDeveloperLogs"),
    @SerialName("listDevices")
    LIST_DEVICES("listDevices"),
    @SerialName("listInboxBindings")
    LIST_INBOX_BINDINGS("listInboxBindings"),
    @SerialName("listIntegrationConnections")
    LIST_INTEGRATION_CONNECTIONS("listIntegrationConnections"),
    @SerialName("listMerchantOrders")
    LIST_MERCHANT_ORDERS("listMerchantOrders"),
    @SerialName("listMyDevices")
    LIST_MY_DEVICES("listMyDevices"),
    @SerialName("listOrganizationInvitations")
    LIST_ORGANIZATION_INVITATIONS("listOrganizationInvitations"),
    @SerialName("listOrganizationMemberships")
    LIST_ORGANIZATION_MEMBERSHIPS("listOrganizationMemberships"),
    @SerialName("listOrganizations")
    LIST_ORGANIZATIONS("listOrganizations"),
    @SerialName("listProjectEnvironments")
    LIST_PROJECT_ENVIRONMENTS("listProjectEnvironments"),
    @SerialName("listProjects")
    LIST_PROJECTS("listProjects"),
    @SerialName("listRoomParticipants")
    LIST_ROOM_PARTICIPANTS("listRoomParticipants"),
    @SerialName("listRoomSignals")
    LIST_ROOM_SIGNALS("listRoomSignals"),
    @SerialName("listRooms")
    LIST_ROOMS("listRooms"),
    @SerialName("listSources")
    LIST_SOURCES("listSources"),
    @SerialName("listStandingDelegations")
    LIST_STANDING_DELEGATIONS("listStandingDelegations"),
    @SerialName("listTasks")
    LIST_TASKS("listTasks"),
    @SerialName("listUsageEvents")
    LIST_USAGE_EVENTS("listUsageEvents"),
    @SerialName("listVoiceWidgetUsageEvents")
    LIST_VOICE_WIDGET_USAGE_EVENTS("listVoiceWidgetUsageEvents"),
    @SerialName("listVoiceWidgets")
    LIST_VOICE_WIDGETS("listVoiceWidgets"),
    @SerialName("listWebhookEndpoints")
    LIST_WEBHOOK_ENDPOINTS("listWebhookEndpoints"),
    @SerialName("lookupDevicePairingSession")
    LOOKUP_DEVICE_PAIRING_SESSION("lookupDevicePairingSession"),
    @SerialName("markMerchantOrderReady")
    MARK_MERCHANT_ORDER_READY("markMerchantOrderReady"),
    @SerialName("openPayOrder")
    OPEN_PAY_ORDER("openPayOrder"),
    @SerialName("pollDevicePairingSession")
    POLL_DEVICE_PAIRING_SESSION("pollDevicePairingSession"),
    @SerialName("publishCatalog")
    PUBLISH_CATALOG("publishCatalog"),
    @SerialName("publishDeviceCapabilities")
    PUBLISH_DEVICE_CAPABILITIES("publishDeviceCapabilities"),
    @SerialName("publishDeviceRPCMethods")
    PUBLISH_DEVICE_RPC_METHODS("publishDeviceRPCMethods"),
    @SerialName("publishVoiceWidget")
    PUBLISH_VOICE_WIDGET("publishVoiceWidget"),
    @SerialName("quoteMerchantOrder")
    QUOTE_MERCHANT_ORDER("quoteMerchantOrder"),
    @SerialName("randomizeCurrentUserAvatar")
    RANDOMIZE_CURRENT_USER_AVATAR("randomizeCurrentUserAvatar"),
    @SerialName("registerAgentCallApplication")
    REGISTER_AGENT_CALL_APPLICATION("registerAgentCallApplication"),
    @SerialName("replaceApplicationRequirements")
    REPLACE_APPLICATION_REQUIREMENTS("replaceApplicationRequirements"),
    @SerialName("replaceCatalogDraft")
    REPLACE_CATALOG_DRAFT("replaceCatalogDraft"),
    @SerialName("replaceDeviceConfigurationOverrides")
    REPLACE_DEVICE_CONFIGURATION_OVERRIDES("replaceDeviceConfigurationOverrides"),
    @SerialName("replaceEnvironmentDeviceConfiguration")
    REPLACE_ENVIRONMENT_DEVICE_CONFIGURATION("replaceEnvironmentDeviceConfiguration"),
    @SerialName("replaceMerchantOrderLines")
    REPLACE_MERCHANT_ORDER_LINES("replaceMerchantOrderLines"),
    @SerialName("replaceOrganizationDeviceConfiguration")
    REPLACE_ORGANIZATION_DEVICE_CONFIGURATION("replaceOrganizationDeviceConfiguration"),
    @SerialName("replaceProjectDeviceConfiguration")
    REPLACE_PROJECT_DEVICE_CONFIGURATION("replaceProjectDeviceConfiguration"),
    @SerialName("requestMerchantOrderPayment")
    REQUEST_MERCHANT_ORDER_PAYMENT("requestMerchantOrderPayment"),
    @SerialName("resumeRealtimeConnection")
    RESUME_REALTIME_CONNECTION("resumeRealtimeConnection"),
    @SerialName("retainCallContent")
    RETAIN_CALL_CONTENT("retainCallContent"),
    @SerialName("revokeAgentCallApplication")
    REVOKE_AGENT_CALL_APPLICATION("revokeAgentCallApplication"),
    @SerialName("revokeAppSession")
    REVOKE_APP_SESSION("revokeAppSession"),
    @SerialName("revokeApplication")
    REVOKE_APPLICATION("revokeApplication"),
    @SerialName("revokeCredential")
    REVOKE_CREDENTIAL("revokeCredential"),
    @SerialName("revokeDelegation")
    REVOKE_DELEGATION("revokeDelegation"),
    @SerialName("revokeDevice")
    REVOKE_DEVICE("revokeDevice"),
    @SerialName("revokeIntegrationConnection")
    REVOKE_INTEGRATION_CONNECTION("revokeIntegrationConnection"),
    @SerialName("revokeOrganizationInvitation")
    REVOKE_ORGANIZATION_INVITATION("revokeOrganizationInvitation"),
    @SerialName("revokeRTCConnection")
    REVOKE_RTC_CONNECTION("revokeRTCConnection"),
    @SerialName("revokeRoomInvitation")
    REVOKE_ROOM_INVITATION("revokeRoomInvitation"),
    @SerialName("revokeStandingDelegation")
    REVOKE_STANDING_DELEGATION("revokeStandingDelegation"),
    @SerialName("revokeVoiceWidget")
    REVOKE_VOICE_WIDGET("revokeVoiceWidget"),
    @SerialName("rotateCredential")
    ROTATE_CREDENTIAL("rotateCredential"),
    @SerialName("rotateDeviceCredential")
    ROTATE_DEVICE_CREDENTIAL("rotateDeviceCredential"),
    @SerialName("rotateInboxCredentials")
    ROTATE_INBOX_CREDENTIALS("rotateInboxCredentials"),
    @SerialName("rotateWebhookEndpointSecret")
    ROTATE_WEBHOOK_ENDPOINT_SECRET("rotateWebhookEndpointSecret"),
    @SerialName("saveMyAgentAvatar")
    SAVE_MY_AGENT_AVATAR("saveMyAgentAvatar"),
    @SerialName("sayAgentExecution")
    SAY_AGENT_EXECUTION("sayAgentExecution"),
    @SerialName("setAgentDefinitionBrainSecret")
    SET_AGENT_DEFINITION_BRAIN_SECRET("setAgentDefinitionBrainSecret"),
    @SerialName("setCatalogAvailability")
    SET_CATALOG_AVAILABILITY("setCatalogAvailability"),
    @SerialName("startAgentCall")
    START_AGENT_CALL("startAgentCall"),
    @SerialName("startDeviceAgentCall")
    START_DEVICE_AGENT_CALL("startDeviceAgentCall"),
    @SerialName("stopAgentExecution")
    STOP_AGENT_EXECUTION("stopAgentExecution"),
    @SerialName("stopAgentSandboxSession")
    STOP_AGENT_SANDBOX_SESSION("stopAgentSandboxSession"),
    @SerialName("submitMerchantOrder")
    SUBMIT_MERCHANT_ORDER("submitMerchantOrder"),
    @SerialName("updateAgentDefinition")
    UPDATE_AGENT_DEFINITION("updateAgentDefinition"),
    @SerialName("updateApplication")
    UPDATE_APPLICATION("updateApplication"),
    @SerialName("updateCurrentUser")
    UPDATE_CURRENT_USER("updateCurrentUser"),
    @SerialName("updateDevice")
    UPDATE_DEVICE("updateDevice"),
    @SerialName("updateOrganization")
    UPDATE_ORGANIZATION("updateOrganization"),
    @SerialName("updateProject")
    UPDATE_PROJECT("updateProject"),
    @SerialName("updateVoiceWidget")
    UPDATE_VOICE_WIDGET("updateVoiceWidget"),
    @SerialName("updateWebhookEndpoint")
    UPDATE_WEBHOOK_ENDPOINT("updateWebhookEndpoint"),
    @SerialName("upgradeOrganizationToEnterprise")
    UPGRADE_ORGANIZATION_TO_ENTERPRISE("upgradeOrganizationToEnterprise"),
    @SerialName("withdrawAgentCallVisitorContentConsent")
    WITHDRAW_AGENT_CALL_VISITOR_CONTENT_CONSENT("withdrawAgentCallVisitorContentConsent"),
    @SerialName("withdrawCallContent")
    WITHDRAW_CALL_CONTENT("withdrawCallContent"),
    @SerialName("withdrawVisitorContentConsent")
    WITHDRAW_VISITOR_CONTENT_CONSENT("withdrawVisitorContentConsent");
    val descriptor: OneSayOperationDescriptor
        get() = OneSayOperationRegistry.descriptor(this)

    companion object {
        private val byWireId: Map<String, OneSayOperationId> = entries.associateBy { it.wireId }

        fun fromWireId(wireId: String): OneSayOperationId? = byWireId[wireId]
    }
}

object OneSayOperationRegistry {
    val byId: Map<OneSayOperationId, OneSayOperationDescriptor> = mapOf(
        OneSayOperationId.ACCEPT_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.ACCEPT_MERCHANT_ORDER, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/accept", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("merchant_order_id"), emptyList(), "Accept a Merchant Order"),
        OneSayOperationId.ACCEPT_ORGANIZATION_INVITATION to OneSayOperationDescriptor(OneSayOperationId.ACCEPT_ORGANIZATION_INVITATION, OneSayHttpMethod.POST, "/v1/organization-invitations/accept", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Accept a member invitation as the signed-in user"),
        OneSayOperationId.APPROVE_AGENT_SANDBOX_ACTION to OneSayOperationDescriptor(OneSayOperationId.APPROVE_AGENT_SANDBOX_ACTION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-sandbox-sessions/{agent_sandbox_session_id}/actions", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "agent_sandbox_session_id"), emptyList(), "Approve Agent sandbox action"),
        OneSayOperationId.ARCHIVE_AGENT_DEFINITION to OneSayOperationDescriptor(OneSayOperationId.ARCHIVE_AGENT_DEFINITION, OneSayHttpMethod.POST, "/v1/agent-definitions/{agent_definition_id}/archive", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("agent_definition_id"), emptyList(), "Archive an Agent Definition"),
        OneSayOperationId.ARCHIVE_PROJECT to OneSayOperationDescriptor(OneSayOperationId.ARCHIVE_PROJECT, OneSayHttpMethod.POST, "/v1/projects/{project_id}/archive", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("project_id"), emptyList(), "Draft archiveProject"),
        OneSayOperationId.AUTHORIZE_INTEGRATION_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.AUTHORIZE_INTEGRATION_CONNECTION, OneSayHttpMethod.POST, "/v1/integration-connections/{integration_connection_id}/authorize", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("integration_connection_id"), emptyList(), "Complete a pending integration connection with the provider's authorization code"),
        OneSayOperationId.CANCEL_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.CANCEL_MERCHANT_ORDER, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/cancel", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("merchant_order_id"), emptyList(), "Cancel a Merchant Order"),
        OneSayOperationId.CANCEL_TASK to OneSayOperationDescriptor(OneSayOperationId.CANCEL_TASK, OneSayHttpMethod.POST, "/v1/tasks/{task_id}/cancel", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("task_id"), emptyList(), "Cancel one non-terminal Task"),
        OneSayOperationId.CLAIM_DEVICE_PAIRING_SESSION to OneSayOperationDescriptor(OneSayOperationId.CLAIM_DEVICE_PAIRING_SESSION, OneSayHttpMethod.POST, "/v1/device-pairings/claim", 7, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Claim a pending device pairing session"),
        OneSayOperationId.CLEAR_AGENT_DEFINITION_BRAIN_SECRET to OneSayOperationDescriptor(OneSayOperationId.CLEAR_AGENT_DEFINITION_BRAIN_SECRET, OneSayHttpMethod.DELETE, "/v1/agent-definitions/{agent_definition_id}/brain-secret", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("agent_definition_id"), emptyList(), "Clear Agent Definition brain secret"),
        OneSayOperationId.CLOSE_APP_SESSION to OneSayOperationDescriptor(OneSayOperationId.CLOSE_APP_SESSION, OneSayHttpMethod.POST, "/v1/app-sessions/{app_session_id}/close", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("app_session_id"), emptyList(), "closeAppSession"),
        OneSayOperationId.CLOSE_ROOM to OneSayOperationDescriptor(OneSayOperationId.CLOSE_ROOM, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/close", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id"), emptyList(), "Close a Room and terminalize its realtime children"),
        OneSayOperationId.COMPLETE_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.COMPLETE_MERCHANT_ORDER, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/complete", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("merchant_order_id"), emptyList(), "Complete a Merchant Order"),
        OneSayOperationId.CREATE_AGENT_DEFINITION to OneSayOperationDescriptor(OneSayOperationId.CREATE_AGENT_DEFINITION, OneSayHttpMethod.POST, "/v1/agent-definitions", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create an Agent Definition"),
        OneSayOperationId.CREATE_AGENT_EXECUTION to OneSayOperationDescriptor(OneSayOperationId.CREATE_AGENT_EXECUTION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-executions", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id"), emptyList(), "Create explicit Agent execution"),
        OneSayOperationId.CREATE_AGENT_SANDBOX_SESSION to OneSayOperationDescriptor(OneSayOperationId.CREATE_AGENT_SANDBOX_SESSION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-sandbox-sessions", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id"), emptyList(), "Start Agent sandbox session"),
        OneSayOperationId.CREATE_APP_SESSION to OneSayOperationDescriptor(OneSayOperationId.CREATE_APP_SESSION, OneSayHttpMethod.POST, "/v1/app-sessions", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "createAppSession"),
        OneSayOperationId.CREATE_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_APPLICATION, OneSayHttpMethod.POST, "/v1/applications", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Project-owned Application"),
        OneSayOperationId.CREATE_CALL_SUMMARY to OneSayOperationDescriptor(OneSayOperationId.CREATE_CALL_SUMMARY, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-executions/{agent_execution_id}/summary", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "agent_execution_id"), emptyList(), "Create call summary"),
        OneSayOperationId.CREATE_CATALOG to OneSayOperationDescriptor(OneSayOperationId.CREATE_CATALOG, OneSayHttpMethod.POST, "/v1/catalogs", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Catalog"),
        OneSayOperationId.CREATE_CONSENT_REQUEST to OneSayOperationDescriptor(OneSayOperationId.CREATE_CONSENT_REQUEST, OneSayHttpMethod.POST, "/v1/consent-requests", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "createConsentRequest"),
        OneSayOperationId.CREATE_CONTEXT_SNAPSHOT to OneSayOperationDescriptor(OneSayOperationId.CREATE_CONTEXT_SNAPSHOT, OneSayHttpMethod.POST, "/v1/context-snapshots", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create bounded immutable private context in one Project Environment"),
        OneSayOperationId.CREATE_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.CREATE_CREDENTIAL, OneSayHttpMethod.POST, "/v1/credentials", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Service Principal credential"),
        OneSayOperationId.CREATE_DELEGATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_DELEGATION, OneSayHttpMethod.POST, "/v1/delegations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "createDelegation"),
        OneSayOperationId.CREATE_DEVICE to OneSayOperationDescriptor(OneSayOperationId.CREATE_DEVICE, OneSayHttpMethod.POST, "/v1/devices", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Draft createDevice"),
        OneSayOperationId.CREATE_DEVICE_PAIRING_SESSION to OneSayOperationDescriptor(OneSayOperationId.CREATE_DEVICE_PAIRING_SESSION, OneSayHttpMethod.POST, "/v1/device-pairings", 7, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Start a device pairing session"),
        OneSayOperationId.CREATE_DEVICE_PROVISIONING_SESSION to OneSayOperationDescriptor(OneSayOperationId.CREATE_DEVICE_PROVISIONING_SESSION, OneSayHttpMethod.POST, "/v1/devices/{device_id}/provisioning-sessions", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Draft createDeviceProvisioningSession"),
        OneSayOperationId.CREATE_INTEGRATION_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.CREATE_INTEGRATION_CONNECTION, OneSayHttpMethod.POST, "/v1/integration-connections", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Start an integration connection to a provider"),
        OneSayOperationId.CREATE_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.CREATE_MERCHANT_ORDER, OneSayHttpMethod.POST, "/v1/merchant-orders", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Merchant Order"),
        OneSayOperationId.CREATE_ORGANIZATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_ORGANIZATION, OneSayHttpMethod.POST, "/v1/organizations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Draft createOrganization"),
        OneSayOperationId.CREATE_ORGANIZATION_INVITATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_ORGANIZATION_INVITATION, OneSayHttpMethod.POST, "/v1/organizations/{organization_id}/invitations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id"), emptyList(), "Invite a member to an enterprise Organization"),
        OneSayOperationId.CREATE_ORGANIZATION_MEMBERSHIP to OneSayOperationDescriptor(OneSayOperationId.CREATE_ORGANIZATION_MEMBERSHIP, OneSayHttpMethod.POST, "/v1/organizations/{organization_id}/memberships", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id"), emptyList(), "Draft createOrganizationMembership"),
        OneSayOperationId.CREATE_PROJECT to OneSayOperationDescriptor(OneSayOperationId.CREATE_PROJECT, OneSayHttpMethod.POST, "/v1/projects", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Draft createProject"),
        OneSayOperationId.CREATE_RTC_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.CREATE_RTC_CONNECTION, OneSayHttpMethod.POST, "/v1/rtc/connections", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "create RTC connection"),
        OneSayOperationId.CREATE_REALTIME_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.CREATE_REALTIME_CONNECTION, OneSayHttpMethod.POST, "/v1/realtime/connections", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a short-lived single-use Realtime connection ticket"),
        OneSayOperationId.CREATE_ROOM to OneSayOperationDescriptor(OneSayOperationId.CREATE_ROOM, OneSayHttpMethod.POST, "/v1/rooms", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Room"),
        OneSayOperationId.CREATE_ROOM_INVITATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_ROOM_INVITATION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/invitations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id"), emptyList(), "Invite guests to a Room by a revocable join link"),
        OneSayOperationId.CREATE_ROOM_INVITATION_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.CREATE_ROOM_INVITATION_CONNECTION, OneSayHttpMethod.POST, "/v1/room-invitations/connections", 1, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Join a Room as a guest by an invitation"),
        OneSayOperationId.CREATE_SOURCE to OneSayOperationDescriptor(OneSayOperationId.CREATE_SOURCE, OneSayHttpMethod.POST, "/v1/sources", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Register a semantic signal origin in one Project Environment"),
        OneSayOperationId.CREATE_STANDING_DELEGATION to OneSayOperationDescriptor(OneSayOperationId.CREATE_STANDING_DELEGATION, OneSayHttpMethod.POST, "/v1/devices/{device_id}/standing-delegations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "createStandingDelegation"),
        OneSayOperationId.CREATE_TASK to OneSayOperationDescriptor(OneSayOperationId.CREATE_TASK, OneSayHttpMethod.POST, "/v1/tasks", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a bounded dictation Task from typed inputs"),
        OneSayOperationId.CREATE_VOICE_WIDGET to OneSayOperationDescriptor(OneSayOperationId.CREATE_VOICE_WIDGET, OneSayHttpMethod.POST, "/v1/voice-widgets", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a Voice Widget"),
        OneSayOperationId.CREATE_VOICE_WIDGET_CALL to OneSayOperationDescriptor(OneSayOperationId.CREATE_VOICE_WIDGET_CALL, OneSayHttpMethod.POST, "/v1/voice-widgets/{voice_widget_id}/calls", 3, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, listOf("voice_widget_id"), emptyList(), "Start a call from a Voice Widget"),
        OneSayOperationId.CREATE_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.CREATE_WEBHOOK_ENDPOINT, OneSayHttpMethod.POST, "/v1/webhook-endpoints", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Create a webhook endpoint"),
        OneSayOperationId.DECIDE_CONSENT_REQUEST to OneSayOperationDescriptor(OneSayOperationId.DECIDE_CONSENT_REQUEST, OneSayHttpMethod.POST, "/v1/consent-requests/{consent_request_id}/decision", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("consent_request_id"), emptyList(), "decideConsentRequest"),
        OneSayOperationId.DELETE_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.DELETE_WEBHOOK_ENDPOINT, OneSayHttpMethod.DELETE, "/v1/webhook-endpoints/{webhook_endpoint_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("webhook_endpoint_id"), emptyList(), "Delete a webhook endpoint"),
        OneSayOperationId.DISABLE_INBOX to OneSayOperationDescriptor(OneSayOperationId.DISABLE_INBOX, OneSayHttpMethod.POST, "/v1/inbox/disable", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Disable Inbox"),
        OneSayOperationId.DISABLE_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.DISABLE_WEBHOOK_ENDPOINT, OneSayHttpMethod.POST, "/v1/webhook-endpoints/{webhook_endpoint_id}/disable", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("webhook_endpoint_id"), emptyList(), "Disable a webhook endpoint"),
        OneSayOperationId.ENABLE_INBOX to OneSayOperationDescriptor(OneSayOperationId.ENABLE_INBOX, OneSayHttpMethod.POST, "/v1/inbox/enable", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Enable Inbox"),
        OneSayOperationId.ENABLE_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.ENABLE_WEBHOOK_ENDPOINT, OneSayHttpMethod.POST, "/v1/webhook-endpoints/{webhook_endpoint_id}/enable", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("webhook_endpoint_id"), emptyList(), "Enable a webhook endpoint"),
        OneSayOperationId.END_RTC_PUBLICATION to OneSayOperationDescriptor(OneSayOperationId.END_RTC_PUBLICATION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/rtc/publications/{publication_id}/end", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "publication_id"), emptyList(), "request RTC publication end"),
        OneSayOperationId.EVALUATE_APPLICATION_COMPATIBILITY to OneSayOperationDescriptor(OneSayOperationId.EVALUATE_APPLICATION_COMPATIBILITY, OneSayHttpMethod.GET, "/v1/applications/{application_id}/compatibility", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("application_id"), listOf("device_id", "environment_id", "expected_requirement_revision"), "evaluateApplicationCompatibility"),
        OneSayOperationId.EXCHANGE_DEVICE_ACCESS_TOKEN to OneSayOperationDescriptor(OneSayOperationId.EXCHANGE_DEVICE_ACCESS_TOKEN, OneSayHttpMethod.POST, "/v1/device-access-tokens", 1, OneSayAuthMode.DEVICE_SECRET, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Exchange a Device secret for a short-lived Control API access token"),
        OneSayOperationId.EXCHANGE_DEVICE_PROVISIONING_CODE to OneSayOperationDescriptor(OneSayOperationId.EXCHANGE_DEVICE_PROVISIONING_CODE, OneSayHttpMethod.POST, "/v1/device-provisioning/exchange", 1, OneSayAuthMode.PROVISIONING_CODE, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Draft exchangeDeviceProvisioningCode"),
        OneSayOperationId.GET_ACTION to OneSayOperationDescriptor(OneSayOperationId.GET_ACTION, OneSayHttpMethod.GET, "/v1/actions/{action_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("action_id"), emptyList(), "Get a canonical action available to the principal"),
        OneSayOperationId.GET_AGENT_DEFINITION to OneSayOperationDescriptor(OneSayOperationId.GET_AGENT_DEFINITION, OneSayHttpMethod.GET, "/v1/agent-definitions/{agent_definition_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("agent_definition_id"), emptyList(), "Get an Agent Definition"),
        OneSayOperationId.GET_AGENT_EXECUTION to OneSayOperationDescriptor(OneSayOperationId.GET_AGENT_EXECUTION, OneSayHttpMethod.GET, "/v1/rooms/{room_id}/agent-executions/{agent_execution_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("room_id", "agent_execution_id"), emptyList(), "Read Agent execution"),
        OneSayOperationId.GET_AGENT_SANDBOX_SESSION to OneSayOperationDescriptor(OneSayOperationId.GET_AGENT_SANDBOX_SESSION, OneSayHttpMethod.GET, "/v1/rooms/{room_id}/agent-sandbox-sessions/{agent_sandbox_session_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("room_id", "agent_sandbox_session_id"), emptyList(), "Read Agent sandbox session"),
        OneSayOperationId.GET_APP_SESSION to OneSayOperationDescriptor(OneSayOperationId.GET_APP_SESSION, OneSayHttpMethod.GET, "/v1/app-sessions/{app_session_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("app_session_id"), emptyList(), "getAppSession"),
        OneSayOperationId.GET_APP_SESSION_CAPABILITIES to OneSayOperationDescriptor(OneSayOperationId.GET_APP_SESSION_CAPABILITIES, OneSayHttpMethod.GET, "/v1/app-sessions/{app_session_id}/capabilities", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("app_session_id"), emptyList(), "getAppSessionCapabilities"),
        OneSayOperationId.GET_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.GET_APPLICATION, OneSayHttpMethod.GET, "/v1/applications/{application_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("application_id"), emptyList(), "Get an Application"),
        OneSayOperationId.GET_APPLICATION_REQUIREMENTS to OneSayOperationDescriptor(OneSayOperationId.GET_APPLICATION_REQUIREMENTS, OneSayHttpMethod.GET, "/v1/applications/{application_id}/requirements", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("application_id"), emptyList(), "getApplicationRequirements"),
        OneSayOperationId.GET_ARTIFACT to OneSayOperationDescriptor(OneSayOperationId.GET_ARTIFACT, OneSayHttpMethod.GET, "/v1/artifacts/{artifact_id}", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("artifact_id"), emptyList(), "Read call artifact"),
        OneSayOperationId.GET_BILLING_BALANCE to OneSayOperationDescriptor(OneSayOperationId.GET_BILLING_BALANCE, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/billing/balance", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), emptyList(), "Get the Organization's billing balance"),
        OneSayOperationId.GET_BILLING_ORDER to OneSayOperationDescriptor(OneSayOperationId.GET_BILLING_ORDER, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/billing/orders/{order_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id", "order_id"), emptyList(), "Get one of the Organization's billing orders"),
        OneSayOperationId.GET_CAPABILITY to OneSayOperationDescriptor(OneSayOperationId.GET_CAPABILITY, OneSayHttpMethod.GET, "/v1/capabilities/{capability_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("capability_id"), emptyList(), "Get a canonical capability"),
        OneSayOperationId.GET_CATALOG to OneSayOperationDescriptor(OneSayOperationId.GET_CATALOG, OneSayHttpMethod.GET, "/v1/catalogs/{catalog_id}", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("catalog_id"), emptyList(), "Get a Catalog"),
        OneSayOperationId.GET_CONSENT_REQUEST to OneSayOperationDescriptor(OneSayOperationId.GET_CONSENT_REQUEST, OneSayHttpMethod.GET, "/v1/consent-requests/{consent_request_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("consent_request_id"), emptyList(), "getConsentRequest"),
        OneSayOperationId.GET_CONTEXT_SNAPSHOT to OneSayOperationDescriptor(OneSayOperationId.GET_CONTEXT_SNAPSHOT, OneSayHttpMethod.GET, "/v1/context-snapshots/{context_snapshot_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("context_snapshot_id"), emptyList(), "Read independently authorized immutable context"),
        OneSayOperationId.GET_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.GET_CREDENTIAL, OneSayHttpMethod.GET, "/v1/credentials/{credential_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("credential_id"), emptyList(), "Get Service Principal credential metadata"),
        OneSayOperationId.GET_CURRENT_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.GET_CURRENT_CREDENTIAL, OneSayHttpMethod.GET, "/v1/me/credential", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), emptyList(), "Get the presenting API key's own credential"),
        OneSayOperationId.GET_CURRENT_USER to OneSayOperationDescriptor(OneSayOperationId.GET_CURRENT_USER, OneSayHttpMethod.GET, "/v1/me", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), emptyList(), "Get the signed-in user"),
        OneSayOperationId.GET_DELEGATION to OneSayOperationDescriptor(OneSayOperationId.GET_DELEGATION, OneSayHttpMethod.GET, "/v1/delegations/{delegation_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("delegation_id"), emptyList(), "getDelegation"),
        OneSayOperationId.GET_DEVELOPER_LOG_TIMELINE to OneSayOperationDescriptor(OneSayOperationId.GET_DEVELOPER_LOG_TIMELINE, OneSayHttpMethod.GET, "/v1/logs/{request_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("request_id"), emptyList(), "Get the safe Developer Log timeline for one request"),
        OneSayOperationId.GET_DEVICE to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE, OneSayHttpMethod.GET, "/v1/devices/{device_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "Draft getDevice"),
        OneSayOperationId.GET_DEVICE_AGENT_AVATAR to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE_AGENT_AVATAR, OneSayHttpMethod.GET, "/v1/devices/{device_id}/personal-agent/avatar", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), listOf("profile"), "Read the Personal Agent avatar outputs a Device shows"),
        OneSayOperationId.GET_DEVICE_AGENT_CALL to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE_AGENT_CALL, OneSayHttpMethod.GET, "/v1/devices/{device_id}/agent-calls", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "Read a Device's Agent call"),
        OneSayOperationId.GET_DEVICE_CONFIGURATION_OPTIONS to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE_CONFIGURATION_OPTIONS, OneSayHttpMethod.GET, "/v1/device-configuration/options", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("environment_id", "project_id"), "Get the Device Configuration Options"),
        OneSayOperationId.GET_DEVICE_CONFIGURATION_OVERRIDES to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE_CONFIGURATION_OVERRIDES, OneSayHttpMethod.GET, "/v1/devices/{device_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "Get a Device's Configuration Overrides"),
        OneSayOperationId.GET_DEVICE_FLASH_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_DEVICE_FLASH_CONFIGURATION, OneSayHttpMethod.GET, "/v1/devices/{device_id}/flash-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), listOf("board", "nvs_layout"), "Get a Device's Flash Configuration"),
        OneSayOperationId.GET_EFFECTIVE_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_EFFECTIVE_DEVICE_CONFIGURATION, OneSayHttpMethod.GET, "/v1/devices/{device_id}/device-configuration/effective", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "Get the Effective Device Configuration"),
        OneSayOperationId.GET_ENVIRONMENT_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_ENVIRONMENT_DEVICE_CONFIGURATION, OneSayHttpMethod.GET, "/v1/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("environment_id", "project_id"), "Get an Environment's Device Configuration"),
        OneSayOperationId.GET_INTEGRATION_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.GET_INTEGRATION_CONNECTION, OneSayHttpMethod.GET, "/v1/integration-connections/{integration_connection_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("integration_connection_id"), emptyList(), "Get an integration connection"),
        OneSayOperationId.GET_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.GET_MERCHANT_ORDER, OneSayHttpMethod.GET, "/v1/merchant-orders/{merchant_order_id}", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("merchant_order_id"), emptyList(), "Get a Merchant Order"),
        OneSayOperationId.GET_MY_AGENT_AVATAR to OneSayOperationDescriptor(OneSayOperationId.GET_MY_AGENT_AVATAR, OneSayHttpMethod.GET, "/v1/me/personal-agent/avatar", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), emptyList(), "Read the signed-in user's Personal Agent avatar"),
        OneSayOperationId.GET_ORGANIZATION to OneSayOperationDescriptor(OneSayOperationId.GET_ORGANIZATION, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), emptyList(), "Draft getOrganization"),
        OneSayOperationId.GET_ORGANIZATION_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_ORGANIZATION_DEVICE_CONFIGURATION, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), emptyList(), "Get an Organization's Device Configuration"),
        OneSayOperationId.GET_OWN_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_OWN_DEVICE_CONFIGURATION, OneSayHttpMethod.GET, "/v1/devices/{device_id}/device-configuration/self", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "Get a Device's Own Effective Configuration"),
        OneSayOperationId.GET_PAY_ORDER to OneSayOperationDescriptor(OneSayOperationId.GET_PAY_ORDER, OneSayHttpMethod.GET, "/v1/pay-orders/{pay_order_id}", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("pay_order_id"), emptyList(), "Get a Pay Order"),
        OneSayOperationId.GET_PROJECT to OneSayOperationDescriptor(OneSayOperationId.GET_PROJECT, OneSayHttpMethod.GET, "/v1/projects/{project_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("project_id"), emptyList(), "Draft getProject"),
        OneSayOperationId.GET_PROJECT_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.GET_PROJECT_DEVICE_CONFIGURATION, OneSayHttpMethod.GET, "/v1/projects/{project_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("project_id"), emptyList(), "Get a Project's Device Configuration"),
        OneSayOperationId.GET_PUBLISHED_CATALOG to OneSayOperationDescriptor(OneSayOperationId.GET_PUBLISHED_CATALOG, OneSayHttpMethod.GET, "/v1/catalogs/{catalog_id}/published", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("catalog_id"), listOf("version"), "Get a Published Catalog"),
        OneSayOperationId.GET_RTC_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.GET_RTC_CONNECTION, OneSayHttpMethod.GET, "/v1/rtc/connections/{connection_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("connection_id"), emptyList(), "read RTC connection"),
        OneSayOperationId.GET_RTC_CONNECTION_PRESENCE to OneSayOperationDescriptor(OneSayOperationId.GET_RTC_CONNECTION_PRESENCE, OneSayHttpMethod.GET, "/v1/rtc/connections/{connection_id}/presence", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("connection_id"), emptyList(), "read RTC connection presence"),
        OneSayOperationId.GET_RTC_MEDIA_KEYS to OneSayOperationDescriptor(OneSayOperationId.GET_RTC_MEDIA_KEYS, OneSayHttpMethod.GET, "/v1/rtc/connections/{connection_id}/media-keys", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("connection_id"), emptyList(), "read RTC media keys"),
        OneSayOperationId.GET_REALTIME_CAPABILITIES to OneSayOperationDescriptor(OneSayOperationId.GET_REALTIME_CAPABILITIES, OneSayHttpMethod.GET, "/v1/realtime/capabilities", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), emptyList(), "Read the canonical Realtime transport capabilities"),
        OneSayOperationId.GET_ROOM to OneSayOperationDescriptor(OneSayOperationId.GET_ROOM, OneSayHttpMethod.GET, "/v1/rooms/{room_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("room_id"), emptyList(), "Get a Room"),
        OneSayOperationId.GET_SOURCE to OneSayOperationDescriptor(OneSayOperationId.GET_SOURCE, OneSayHttpMethod.GET, "/v1/sources/{source_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("source_id"), emptyList(), "Get an authorized Source"),
        OneSayOperationId.GET_TASK to OneSayOperationDescriptor(OneSayOperationId.GET_TASK, OneSayHttpMethod.GET, "/v1/tasks/{task_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("task_id"), emptyList(), "Get one Task"),
        OneSayOperationId.GET_USAGE_SUMMARY to OneSayOperationDescriptor(OneSayOperationId.GET_USAGE_SUMMARY, OneSayHttpMethod.GET, "/v1/usage/summary", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("environment_id", "project_id"), "Get the canonical Usage summary for one Project Environment"),
        OneSayOperationId.GET_VOICE_WIDGET to OneSayOperationDescriptor(OneSayOperationId.GET_VOICE_WIDGET, OneSayHttpMethod.GET, "/v1/voice-widgets/{voice_widget_id}", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("voice_widget_id"), emptyList(), "Get a Voice Widget"),
        OneSayOperationId.GET_VOICE_WIDGET_PUBLIC_CONFIG to OneSayOperationDescriptor(OneSayOperationId.GET_VOICE_WIDGET_PUBLIC_CONFIG, OneSayHttpMethod.GET, "/v1/voice-widgets/{voice_widget_id}/public-config", 3, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.NONE, false, listOf("voice_widget_id"), emptyList(), "Get a Voice Widget's public settings"),
        OneSayOperationId.GET_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.GET_WEBHOOK_ENDPOINT, OneSayHttpMethod.GET, "/v1/webhook-endpoints/{webhook_endpoint_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("webhook_endpoint_id"), emptyList(), "Get a webhook endpoint"),
        OneSayOperationId.GRANT_AGENT_CALL_VISITOR_CONTENT_CONSENT to OneSayOperationDescriptor(OneSayOperationId.GRANT_AGENT_CALL_VISITOR_CONTENT_CONSENT, OneSayHttpMethod.POST, "/v1/agent-calls/{agent_call_link_id}/visitor-consent/grant", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("agent_call_link_id"), emptyList(), "Relay visitor content delivery consent grant for an Agent call"),
        OneSayOperationId.GRANT_VISITOR_CONTENT_CONSENT to OneSayOperationDescriptor(OneSayOperationId.GRANT_VISITOR_CONTENT_CONSENT, OneSayHttpMethod.POST, "/v1/agent-calls/visitor-consent/grant", 6, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Record visitor content delivery consent with seat secrets"),
        OneSayOperationId.JOIN_AGENT_CALL to OneSayOperationDescriptor(OneSayOperationId.JOIN_AGENT_CALL, OneSayHttpMethod.POST, "/v1/agent-calls/join", 3, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Join an Agent call by its link"),
        OneSayOperationId.LIST_ACTIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_ACTIONS, OneSayHttpMethod.GET, "/v1/actions", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "limit"), "List canonical actions available to the principal"),
        OneSayOperationId.LIST_AGENT_DEFINITION_VERSIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_AGENT_DEFINITION_VERSIONS, OneSayHttpMethod.GET, "/v1/agent-definitions/{agent_definition_id}/versions", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("agent_definition_id"), listOf("cursor", "limit"), "List Agent Definition versions"),
        OneSayOperationId.LIST_AGENT_DEFINITIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_AGENT_DEFINITIONS, OneSayHttpMethod.GET, "/v1/agent-definitions", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Agent Definitions"),
        OneSayOperationId.LIST_APPLICATIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_APPLICATIONS, OneSayHttpMethod.GET, "/v1/applications", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "limit", "project_id"), "List Applications in one Project"),
        OneSayOperationId.LIST_ARTIFACTS to OneSayOperationDescriptor(OneSayOperationId.LIST_ARTIFACTS, OneSayHttpMethod.GET, "/v1/artifacts", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("agent_execution_id", "cursor", "environment_id", "kind", "limit", "room_id"), "List call artifacts"),
        OneSayOperationId.LIST_BILLING_DOCUMENTS to OneSayOperationDescriptor(OneSayOperationId.LIST_BILLING_DOCUMENTS, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/billing/documents", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), listOf("cursor", "limit"), "List the Organization's billing documents, newest first"),
        OneSayOperationId.LIST_BILLING_ORDERS to OneSayOperationDescriptor(OneSayOperationId.LIST_BILLING_ORDERS, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/billing/orders", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), listOf("cursor", "limit"), "List the Organization's billing orders, newest first"),
        OneSayOperationId.LIST_BILLING_PRODUCTS to OneSayOperationDescriptor(OneSayOperationId.LIST_BILLING_PRODUCTS, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/billing/products", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), emptyList(), "List the top-up products of the serving region"),
        OneSayOperationId.LIST_CAPABILITIES to OneSayOperationDescriptor(OneSayOperationId.LIST_CAPABILITIES, OneSayHttpMethod.GET, "/v1/capabilities", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "limit"), "List canonical capabilities"),
        OneSayOperationId.LIST_CATALOGS to OneSayOperationDescriptor(OneSayOperationId.LIST_CATALOGS, OneSayHttpMethod.GET, "/v1/catalogs", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Catalogs"),
        OneSayOperationId.LIST_CREDENTIALS to OneSayOperationDescriptor(OneSayOperationId.LIST_CREDENTIALS, OneSayHttpMethod.GET, "/v1/credentials", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Service Principal credentials"),
        OneSayOperationId.LIST_DELEGATIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_DELEGATIONS, OneSayHttpMethod.GET, "/v1/delegations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "listDelegations"),
        OneSayOperationId.LIST_DEVELOPER_LOGS to OneSayOperationDescriptor(OneSayOperationId.LIST_DEVELOPER_LOGS, OneSayHttpMethod.GET, "/v1/logs", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List safe Developer Logs in one Project Environment"),
        OneSayOperationId.LIST_DEVICES to OneSayOperationDescriptor(OneSayOperationId.LIST_DEVICES, OneSayHttpMethod.GET, "/v1/devices", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "Draft listDevices"),
        OneSayOperationId.LIST_INBOX_BINDINGS to OneSayOperationDescriptor(OneSayOperationId.LIST_INBOX_BINDINGS, OneSayHttpMethod.GET, "/v1/inbox", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("environment_id", "project_id"), "List Inbox Bindings"),
        OneSayOperationId.LIST_INTEGRATION_CONNECTIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_INTEGRATION_CONNECTIONS, OneSayHttpMethod.GET, "/v1/integration-connections", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("agent_definition_id", "application_id", "cursor", "environment_id", "limit", "project_id", "scope_kind"), "List the caller's integration connections"),
        OneSayOperationId.LIST_MERCHANT_ORDERS to OneSayOperationDescriptor(OneSayOperationId.LIST_MERCHANT_ORDERS, OneSayHttpMethod.GET, "/v1/merchant-orders", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id", "state"), "List Merchant Orders"),
        OneSayOperationId.LIST_MY_DEVICES to OneSayOperationDescriptor(OneSayOperationId.LIST_MY_DEVICES, OneSayHttpMethod.GET, "/v1/me/devices", 7, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("include_revoked"), "List canonical devices across the signed-in user's workspaces"),
        OneSayOperationId.LIST_ORGANIZATION_INVITATIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_ORGANIZATION_INVITATIONS, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/invitations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), listOf("cursor", "limit"), "List an Organization's member invitations"),
        OneSayOperationId.LIST_ORGANIZATION_MEMBERSHIPS to OneSayOperationDescriptor(OneSayOperationId.LIST_ORGANIZATION_MEMBERSHIPS, OneSayHttpMethod.GET, "/v1/organizations/{organization_id}/memberships", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("organization_id"), listOf("cursor", "limit"), "Draft listOrganizationMemberships"),
        OneSayOperationId.LIST_ORGANIZATIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_ORGANIZATIONS, OneSayHttpMethod.GET, "/v1/organizations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "limit"), "Draft listOrganizations"),
        OneSayOperationId.LIST_PROJECT_ENVIRONMENTS to OneSayOperationDescriptor(OneSayOperationId.LIST_PROJECT_ENVIRONMENTS, OneSayHttpMethod.GET, "/v1/projects/{project_id}/environments", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("project_id"), listOf("cursor", "limit"), "List the Environments of one Project"),
        OneSayOperationId.LIST_PROJECTS to OneSayOperationDescriptor(OneSayOperationId.LIST_PROJECTS, OneSayHttpMethod.GET, "/v1/projects", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "limit"), "List the Projects the caller can access"),
        OneSayOperationId.LIST_ROOM_PARTICIPANTS to OneSayOperationDescriptor(OneSayOperationId.LIST_ROOM_PARTICIPANTS, OneSayHttpMethod.GET, "/v1/rooms/{room_id}/participants", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("room_id"), listOf("cursor", "limit"), "List canonical Participants in a Room"),
        OneSayOperationId.LIST_ROOM_SIGNALS to OneSayOperationDescriptor(OneSayOperationId.LIST_ROOM_SIGNALS, OneSayHttpMethod.GET, "/v1/rooms/{room_id}/signals", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("room_id"), listOf("cursor", "limit"), "List canonical SignalStreams in a Room"),
        OneSayOperationId.LIST_ROOMS to OneSayOperationDescriptor(OneSayOperationId.LIST_ROOMS, OneSayHttpMethod.GET, "/v1/rooms", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Rooms in one Project Environment"),
        OneSayOperationId.LIST_SOURCES to OneSayOperationDescriptor(OneSayOperationId.LIST_SOURCES, OneSayHttpMethod.GET, "/v1/sources", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List authorized Sources in one Project Environment"),
        OneSayOperationId.LIST_STANDING_DELEGATIONS to OneSayOperationDescriptor(OneSayOperationId.LIST_STANDING_DELEGATIONS, OneSayHttpMethod.GET, "/v1/devices/{device_id}/standing-delegations", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("device_id"), emptyList(), "listStandingDelegations"),
        OneSayOperationId.LIST_TASKS to OneSayOperationDescriptor(OneSayOperationId.LIST_TASKS, OneSayHttpMethod.GET, "/v1/tasks", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Tasks in one Project Environment"),
        OneSayOperationId.LIST_USAGE_EVENTS to OneSayOperationDescriptor(OneSayOperationId.LIST_USAGE_EVENTS, OneSayHttpMethod.GET, "/v1/usage/events", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List immutable UsageEvents in one Project Environment"),
        OneSayOperationId.LIST_VOICE_WIDGET_USAGE_EVENTS to OneSayOperationDescriptor(OneSayOperationId.LIST_VOICE_WIDGET_USAGE_EVENTS, OneSayHttpMethod.GET, "/v1/voice-widgets/{voice_widget_id}/usage-events", 4, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("voice_widget_id"), listOf("cursor", "limit"), "List one Voice Widget's UsageEvents"),
        OneSayOperationId.LIST_VOICE_WIDGETS to OneSayOperationDescriptor(OneSayOperationId.LIST_VOICE_WIDGETS, OneSayHttpMethod.GET, "/v1/voice-widgets", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List Voice Widgets"),
        OneSayOperationId.LIST_WEBHOOK_ENDPOINTS to OneSayOperationDescriptor(OneSayOperationId.LIST_WEBHOOK_ENDPOINTS, OneSayHttpMethod.GET, "/v1/webhook-endpoints", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("cursor", "environment_id", "limit", "project_id"), "List webhook endpoints"),
        OneSayOperationId.LOOKUP_DEVICE_PAIRING_SESSION to OneSayOperationDescriptor(OneSayOperationId.LOOKUP_DEVICE_PAIRING_SESSION, OneSayHttpMethod.GET, "/v1/device-pairings/lookup", 7, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, emptyList(), listOf("user_code"), "Look up a pending device pairing session by short user code"),
        OneSayOperationId.MARK_MERCHANT_ORDER_READY to OneSayOperationDescriptor(OneSayOperationId.MARK_MERCHANT_ORDER_READY, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/ready", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("merchant_order_id"), emptyList(), "Mark a Merchant Order Ready"),
        OneSayOperationId.OPEN_PAY_ORDER to OneSayOperationDescriptor(OneSayOperationId.OPEN_PAY_ORDER, OneSayHttpMethod.POST, "/v1/pay-orders", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Open a Pay Order"),
        OneSayOperationId.POLL_DEVICE_PAIRING_SESSION to OneSayOperationDescriptor(OneSayOperationId.POLL_DEVICE_PAIRING_SESSION, OneSayHttpMethod.POST, "/v1/device-pairings/poll", 7, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Poll a device pairing session for one-shot credentials"),
        OneSayOperationId.PUBLISH_CATALOG to OneSayOperationDescriptor(OneSayOperationId.PUBLISH_CATALOG, OneSayHttpMethod.POST, "/v1/catalogs/{catalog_id}/publish", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("catalog_id"), emptyList(), "Publish a Catalog"),
        OneSayOperationId.PUBLISH_DEVICE_CAPABILITIES to OneSayOperationDescriptor(OneSayOperationId.PUBLISH_DEVICE_CAPABILITIES, OneSayHttpMethod.PUT, "/v1/devices/{device_id}/capabilities", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Replace the authenticated Device's semantic capability report"),
        OneSayOperationId.PUBLISH_DEVICE_RPC_METHODS to OneSayOperationDescriptor(OneSayOperationId.PUBLISH_DEVICE_RPC_METHODS, OneSayHttpMethod.PUT, "/v1/devices/{device_id}/rpc-methods", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Replace the authenticated Device's declared RPC methods"),
        OneSayOperationId.PUBLISH_VOICE_WIDGET to OneSayOperationDescriptor(OneSayOperationId.PUBLISH_VOICE_WIDGET, OneSayHttpMethod.POST, "/v1/voice-widget-publications", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Publish a Voice Widget"),
        OneSayOperationId.QUOTE_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.QUOTE_MERCHANT_ORDER, OneSayHttpMethod.GET, "/v1/merchant-orders/{merchant_order_id}/quote", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.NONE, false, listOf("merchant_order_id"), emptyList(), "Quote a Merchant Order"),
        OneSayOperationId.RANDOMIZE_CURRENT_USER_AVATAR to OneSayOperationDescriptor(OneSayOperationId.RANDOMIZE_CURRENT_USER_AVATAR, OneSayHttpMethod.POST, "/v1/me/avatar/randomize", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Give the signed-in user a new random avatar"),
        OneSayOperationId.REGISTER_AGENT_CALL_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.REGISTER_AGENT_CALL_APPLICATION, OneSayHttpMethod.POST, "/v1/environments/{environment_id}/agent-call-applications", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("environment_id"), emptyList(), "Register an Application for Agent calls"),
        OneSayOperationId.REPLACE_APPLICATION_REQUIREMENTS to OneSayOperationDescriptor(OneSayOperationId.REPLACE_APPLICATION_REQUIREMENTS, OneSayHttpMethod.PUT, "/v1/applications/{application_id}/requirements", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("application_id"), emptyList(), "replaceApplicationRequirements"),
        OneSayOperationId.REPLACE_CATALOG_DRAFT to OneSayOperationDescriptor(OneSayOperationId.REPLACE_CATALOG_DRAFT, OneSayHttpMethod.PUT, "/v1/catalogs/{catalog_id}/draft", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("catalog_id"), emptyList(), "Replace a Catalog Draft"),
        OneSayOperationId.REPLACE_DEVICE_CONFIGURATION_OVERRIDES to OneSayOperationDescriptor(OneSayOperationId.REPLACE_DEVICE_CONFIGURATION_OVERRIDES, OneSayHttpMethod.PUT, "/v1/devices/{device_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Replace a Device's Configuration Overrides"),
        OneSayOperationId.REPLACE_ENVIRONMENT_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.REPLACE_ENVIRONMENT_DEVICE_CONFIGURATION, OneSayHttpMethod.PUT, "/v1/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), listOf("environment_id", "project_id"), "Replace an Environment's Device Configuration"),
        OneSayOperationId.REPLACE_MERCHANT_ORDER_LINES to OneSayOperationDescriptor(OneSayOperationId.REPLACE_MERCHANT_ORDER_LINES, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/lines", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("merchant_order_id"), emptyList(), "Replace Merchant Order Lines"),
        OneSayOperationId.REPLACE_ORGANIZATION_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.REPLACE_ORGANIZATION_DEVICE_CONFIGURATION, OneSayHttpMethod.PUT, "/v1/organizations/{organization_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id"), emptyList(), "Replace an Organization's Device Configuration"),
        OneSayOperationId.REPLACE_PROJECT_DEVICE_CONFIGURATION to OneSayOperationDescriptor(OneSayOperationId.REPLACE_PROJECT_DEVICE_CONFIGURATION, OneSayHttpMethod.PUT, "/v1/projects/{project_id}/device-configuration", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("project_id"), emptyList(), "Replace a Project's Device Configuration"),
        OneSayOperationId.REQUEST_MERCHANT_ORDER_PAYMENT to OneSayOperationDescriptor(OneSayOperationId.REQUEST_MERCHANT_ORDER_PAYMENT, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/payment", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("merchant_order_id"), emptyList(), "Request Merchant Order Payment"),
        OneSayOperationId.RESUME_REALTIME_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.RESUME_REALTIME_CONNECTION, OneSayHttpMethod.POST, "/v1/realtime/connections/resume", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Exchange one resume token for a new single-use Realtime ticket"),
        OneSayOperationId.RETAIN_CALL_CONTENT to OneSayOperationDescriptor(OneSayOperationId.RETAIN_CALL_CONTENT, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/call-content-retention", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("room_id"), emptyList(), "Keep call content"),
        OneSayOperationId.REVOKE_AGENT_CALL_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_AGENT_CALL_APPLICATION, OneSayHttpMethod.DELETE, "/v1/environments/{environment_id}/agent-call-applications/{application_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("environment_id", "application_id"), emptyList(), "Revoke an Agent call Application registration"),
        OneSayOperationId.REVOKE_APP_SESSION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_APP_SESSION, OneSayHttpMethod.POST, "/v1/app-sessions/{app_session_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("app_session_id"), emptyList(), "revokeAppSession"),
        OneSayOperationId.REVOKE_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_APPLICATION, OneSayHttpMethod.POST, "/v1/applications/{application_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("application_id"), emptyList(), "Revoke an active Application"),
        OneSayOperationId.REVOKE_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.REVOKE_CREDENTIAL, OneSayHttpMethod.POST, "/v1/credentials/{credential_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("credential_id"), emptyList(), "Revoke a Service Principal credential"),
        OneSayOperationId.REVOKE_DELEGATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_DELEGATION, OneSayHttpMethod.POST, "/v1/delegations/{delegation_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("delegation_id"), emptyList(), "revokeDelegation"),
        OneSayOperationId.REVOKE_DEVICE to OneSayOperationDescriptor(OneSayOperationId.REVOKE_DEVICE, OneSayHttpMethod.POST, "/v1/devices/{device_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Draft revokeDevice"),
        OneSayOperationId.REVOKE_INTEGRATION_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_INTEGRATION_CONNECTION, OneSayHttpMethod.POST, "/v1/integration-connections/{integration_connection_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("integration_connection_id"), emptyList(), "Revoke an integration connection"),
        OneSayOperationId.REVOKE_ORGANIZATION_INVITATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_ORGANIZATION_INVITATION, OneSayHttpMethod.POST, "/v1/organizations/{organization_id}/invitations/{invitation_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id", "invitation_id"), emptyList(), "Revoke a pending member invitation"),
        OneSayOperationId.REVOKE_RTC_CONNECTION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_RTC_CONNECTION, OneSayHttpMethod.POST, "/v1/rtc/connections/{connection_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("connection_id"), emptyList(), "revoke RTC connection"),
        OneSayOperationId.REVOKE_ROOM_INVITATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_ROOM_INVITATION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/invitations/{invitation_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "invitation_id"), emptyList(), "Revoke a Room invitation and remove its guests"),
        OneSayOperationId.REVOKE_STANDING_DELEGATION to OneSayOperationDescriptor(OneSayOperationId.REVOKE_STANDING_DELEGATION, OneSayHttpMethod.POST, "/v1/devices/{device_id}/standing-delegations/{delegation_id}/revoke", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id", "delegation_id"), emptyList(), "revokeStandingDelegation"),
        OneSayOperationId.REVOKE_VOICE_WIDGET to OneSayOperationDescriptor(OneSayOperationId.REVOKE_VOICE_WIDGET, OneSayHttpMethod.POST, "/v1/voice-widgets/{voice_widget_id}/revoke", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("voice_widget_id"), emptyList(), "Revoke a Voice Widget"),
        OneSayOperationId.ROTATE_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.ROTATE_CREDENTIAL, OneSayHttpMethod.POST, "/v1/credentials/{credential_id}/rotate", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("credential_id"), emptyList(), "Rotate a Service Principal credential"),
        OneSayOperationId.ROTATE_DEVICE_CREDENTIAL to OneSayOperationDescriptor(OneSayOperationId.ROTATE_DEVICE_CREDENTIAL, OneSayHttpMethod.POST, "/v1/devices/{device_id}/credentials/rotate", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Draft rotateDeviceCredential"),
        OneSayOperationId.ROTATE_INBOX_CREDENTIALS to OneSayOperationDescriptor(OneSayOperationId.ROTATE_INBOX_CREDENTIALS, OneSayHttpMethod.POST, "/v1/inbox/credentials/rotate", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Rotate Inbox Credentials"),
        OneSayOperationId.ROTATE_WEBHOOK_ENDPOINT_SECRET to OneSayOperationDescriptor(OneSayOperationId.ROTATE_WEBHOOK_ENDPOINT_SECRET, OneSayHttpMethod.POST, "/v1/webhook-endpoints/{webhook_endpoint_id}/rotate-secret", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("webhook_endpoint_id"), emptyList(), "Rotate a webhook endpoint signing secret"),
        OneSayOperationId.SAVE_MY_AGENT_AVATAR to OneSayOperationDescriptor(OneSayOperationId.SAVE_MY_AGENT_AVATAR, OneSayHttpMethod.PUT, "/v1/me/personal-agent/avatar", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Save the signed-in user's Personal Agent avatar"),
        OneSayOperationId.SAY_AGENT_EXECUTION to OneSayOperationDescriptor(OneSayOperationId.SAY_AGENT_EXECUTION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-executions/{agent_execution_id}/say", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "agent_execution_id"), emptyList(), "Speak verbatim text in an active Agent Execution"),
        OneSayOperationId.SET_AGENT_DEFINITION_BRAIN_SECRET to OneSayOperationDescriptor(OneSayOperationId.SET_AGENT_DEFINITION_BRAIN_SECRET, OneSayHttpMethod.PUT, "/v1/agent-definitions/{agent_definition_id}/brain-secret", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("agent_definition_id"), emptyList(), "Set Agent Definition brain secret"),
        OneSayOperationId.SET_CATALOG_AVAILABILITY to OneSayOperationDescriptor(OneSayOperationId.SET_CATALOG_AVAILABILITY, OneSayHttpMethod.POST, "/v1/catalogs/{catalog_id}/availability", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("catalog_id"), emptyList(), "Set Catalog Availability"),
        OneSayOperationId.START_AGENT_CALL to OneSayOperationDescriptor(OneSayOperationId.START_AGENT_CALL, OneSayHttpMethod.POST, "/v1/agent-calls", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Start an Agent call with a join link"),
        OneSayOperationId.START_DEVICE_AGENT_CALL to OneSayOperationDescriptor(OneSayOperationId.START_DEVICE_AGENT_CALL, OneSayHttpMethod.POST, "/v1/devices/{device_id}/agent-calls", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Start an Agent call from a Device"),
        OneSayOperationId.STOP_AGENT_EXECUTION to OneSayOperationDescriptor(OneSayOperationId.STOP_AGENT_EXECUTION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-executions/{agent_execution_id}/stop", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "agent_execution_id"), emptyList(), "Request Agent execution stop"),
        OneSayOperationId.STOP_AGENT_SANDBOX_SESSION to OneSayOperationDescriptor(OneSayOperationId.STOP_AGENT_SANDBOX_SESSION, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/agent-sandbox-sessions/{agent_sandbox_session_id}/stop", 2, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("room_id", "agent_sandbox_session_id"), emptyList(), "Stop Agent sandbox session"),
        OneSayOperationId.SUBMIT_MERCHANT_ORDER to OneSayOperationDescriptor(OneSayOperationId.SUBMIT_MERCHANT_ORDER, OneSayHttpMethod.POST, "/v1/merchant-orders/{merchant_order_id}/submit", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("merchant_order_id"), emptyList(), "Submit a Merchant Order"),
        OneSayOperationId.UPDATE_AGENT_DEFINITION to OneSayOperationDescriptor(OneSayOperationId.UPDATE_AGENT_DEFINITION, OneSayHttpMethod.PUT, "/v1/agent-definitions/{agent_definition_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("agent_definition_id"), emptyList(), "Update an Agent Definition"),
        OneSayOperationId.UPDATE_APPLICATION to OneSayOperationDescriptor(OneSayOperationId.UPDATE_APPLICATION, OneSayHttpMethod.PATCH, "/v1/applications/{application_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("application_id"), emptyList(), "Update an active Application"),
        OneSayOperationId.UPDATE_CURRENT_USER to OneSayOperationDescriptor(OneSayOperationId.UPDATE_CURRENT_USER, OneSayHttpMethod.PATCH, "/v1/me", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Set or clear the signed-in user's own display name"),
        OneSayOperationId.UPDATE_DEVICE to OneSayOperationDescriptor(OneSayOperationId.UPDATE_DEVICE, OneSayHttpMethod.PATCH, "/v1/devices/{device_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("device_id"), emptyList(), "Draft updateDevice"),
        OneSayOperationId.UPDATE_ORGANIZATION to OneSayOperationDescriptor(OneSayOperationId.UPDATE_ORGANIZATION, OneSayHttpMethod.PATCH, "/v1/organizations/{organization_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id"), emptyList(), "Draft updateOrganization"),
        OneSayOperationId.UPDATE_PROJECT to OneSayOperationDescriptor(OneSayOperationId.UPDATE_PROJECT, OneSayHttpMethod.PATCH, "/v1/projects/{project_id}", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("project_id"), emptyList(), "Draft updateProject"),
        OneSayOperationId.UPDATE_VOICE_WIDGET to OneSayOperationDescriptor(OneSayOperationId.UPDATE_VOICE_WIDGET, OneSayHttpMethod.PATCH, "/v1/voice-widgets/{voice_widget_id}", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("voice_widget_id"), emptyList(), "Update a Voice Widget"),
        OneSayOperationId.UPDATE_WEBHOOK_ENDPOINT to OneSayOperationDescriptor(OneSayOperationId.UPDATE_WEBHOOK_ENDPOINT, OneSayHttpMethod.PATCH, "/v1/webhook-endpoints/{webhook_endpoint_id}", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("webhook_endpoint_id"), emptyList(), "Update a webhook endpoint"),
        OneSayOperationId.UPGRADE_ORGANIZATION_TO_ENTERPRISE to OneSayOperationDescriptor(OneSayOperationId.UPGRADE_ORGANIZATION_TO_ENTERPRISE, OneSayHttpMethod.POST, "/v1/organizations/{organization_id}/upgrade", 1, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, true, listOf("organization_id"), emptyList(), "Upgrade an individual Organization to an enterprise Organization"),
        OneSayOperationId.WITHDRAW_AGENT_CALL_VISITOR_CONTENT_CONSENT to OneSayOperationDescriptor(OneSayOperationId.WITHDRAW_AGENT_CALL_VISITOR_CONTENT_CONSENT, OneSayHttpMethod.POST, "/v1/agent-calls/{agent_call_link_id}/visitor-consent/withdraw", 6, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("agent_call_link_id"), emptyList(), "Relay visitor content delivery consent withdrawal for an Agent call"),
        OneSayOperationId.WITHDRAW_CALL_CONTENT to OneSayOperationDescriptor(OneSayOperationId.WITHDRAW_CALL_CONTENT, OneSayHttpMethod.POST, "/v1/rooms/{room_id}/call-content-retention/withdraw", 3, OneSayAuthMode.BEARER, OneSayIdempotencyMode.REQUIRED, false, listOf("room_id"), emptyList(), "Stop keeping call content"),
        OneSayOperationId.WITHDRAW_VISITOR_CONTENT_CONSENT to OneSayOperationDescriptor(OneSayOperationId.WITHDRAW_VISITOR_CONTENT_CONSENT, OneSayHttpMethod.POST, "/v1/agent-calls/visitor-consent/withdraw", 6, OneSayAuthMode.ANONYMOUS, OneSayIdempotencyMode.REQUIRED, true, emptyList(), emptyList(), "Withdraw visitor content delivery consent with seat secrets")
    )

    val all: List<OneSayOperationDescriptor> = OneSayOperationId.entries.map { byId.getValue(it) }
    val byWireId: Map<String, OneSayOperationDescriptor> = all.associateBy { it.operationId.wireId }

    fun descriptor(operationId: OneSayOperationId): OneSayOperationDescriptor = byId.getValue(operationId)

    fun descriptor(rawOperationId: String): OneSayOperationDescriptor? = byWireId[rawOperationId]
}
