// Generated from OneSay canonical specs (SHA-256: 420a29b11204e51c46186cd6f814146ba35c8abce5808ab228c44376cb5c8ca9). DO NOT EDIT.
package com.onesay.sdk.control.generated

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Source schema: VisitorContentConsentResource.properties.state */
@Serializable
enum class VisitorContentConsentState(val wireValue: String) {
    @SerialName("granted")
    GRANTED("granted"),
    @SerialName("denied")
    DENIED("denied"),
    @SerialName("withdrawn")
    WITHDRAWN("withdrawn");
}

/** Source schema: ErrorEnvelope.properties.error */
@Serializable
data class OneSayErrorDetail(
    @SerialName("code")
    val code: String,
    @SerialName("message")
    val message: String,
    @SerialName("type")
    val type: String,
    @SerialName("request_id")
    val requestId: String,
    @SerialName("retryable")
    val retryable: Boolean,
    @SerialName("details")
    val details: JsonObject? = null,
)

/** Source schema: ErrorEnvelope */
@Serializable
data class OneSayErrorEnvelope(
    @SerialName("error")
    val error: OneSayErrorDetail,
)

/** Source schema: VisitorContentConsentDecisionInput */
@Serializable
data class VisitorContentConsentDecisionInput(
    @SerialName("decision")
    val decision: String,
    @SerialName("notice_version")
    val noticeVersion: String? = null,
)

/** Source schema: JoinAgentCallRequest */
@Serializable
data class AgentCallJoinRequest(
    @SerialName("join_secret")
    val joinSecret: String,
    @SerialName("display_name")
    val displayName: String,
    @SerialName("rejoin_secret")
    val rejoinSecret: String? = null,
    @SerialName("visitor_content_consent")
    val visitorContentConsent: VisitorContentConsentDecisionInput? = null,
)

/** Source schema: RTCConnectionMaterial */
@Serializable
data class RTCConnectionMaterial(
    @SerialName("type")
    val type: String,
    @SerialName("server_url")
    val serverUrl: String,
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("expires_at")
    val expiresAt: String,
)

/** Source schema: RTCConnectionCapabilities */
@Serializable
data class RTCConnectionCapabilities(
    @SerialName("audio")
    val audio: Boolean,
    @SerialName("data_packets")
    val dataPackets: Boolean,
    @SerialName("data_tracks")
    val dataTracks: Boolean,
    @SerialName("e2ee")
    val e2ee: Boolean,
)

/** Source schema: RTCPublicationBindingMaterial */
@Serializable
data class RTCPublicationBindingMaterial(
    @SerialName("type")
    val type: String,
    @SerialName("bind_handle")
    val bindHandle: String,
    @SerialName("expires_at")
    val expiresAt: String,
)

/** Source schema: AgentCallJoinResource.properties.microphone_publication */
@Serializable
data class RTCMicrophonePublication(
    @SerialName("publication_id")
    val publicationId: String,
    @SerialName("binding_material")
    val bindingMaterial: RTCPublicationBindingMaterial,
)

/** Source schema: AgentCallJoinResource */
@Serializable
data class AgentCallJoinResource(
    @SerialName("agent_call_link_id")
    val agentCallLinkId: String,
    @SerialName("connection_id")
    val connectionId: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("participant_id")
    val participantId: String,
    @SerialName("service_kind")
    val serviceKind: String,
    @SerialName("connection_generation")
    val connectionGeneration: Long,
    @SerialName("state")
    val state: String,
    @SerialName("expires_at")
    val expiresAt: String,
    @SerialName("revoked_at")
    val revokedAt: String? = null,
    @SerialName("connection_material")
    val connectionMaterial: RTCConnectionMaterial,
    @SerialName("capabilities")
    val capabilities: RTCConnectionCapabilities,
    @SerialName("microphone_publication")
    val microphonePublication: RTCMicrophonePublication,
    @SerialName("rejoin_secret")
    val rejoinSecret: String? = null,
    @SerialName("content_consent_state")
    val contentConsentState: VisitorContentConsentState? = null,
    @SerialName("content_consent_epoch")
    val contentConsentEpoch: Long? = null,
)

/** Source schema: AgentCallJoinResponse */
@Serializable
data class AgentCallJoinResponse(
    @SerialName("data")
    val data: AgentCallJoinResource,
)

/** Source schema: SeatSecretGrantVisitorContentConsentRequest */
@Serializable
data class VisitorConsentRequest(
    @SerialName("join_secret")
    val joinSecret: String,
    @SerialName("rejoin_secret")
    val rejoinSecret: String,
    @SerialName("notice_version")
    val noticeVersion: String? = null,
)

/** Source schema: SeatSecretWithdrawVisitorContentConsentRequest */
@Serializable
data class VisitorConsentWithdrawRequest(
    @SerialName("join_secret")
    val joinSecret: String,
    @SerialName("rejoin_secret")
    val rejoinSecret: String,
)

/** Source schema: VisitorContentConsentResource */
@Serializable
data class VisitorContentConsentResource(
    @SerialName("visitor_content_consent_id")
    val visitorContentConsentId: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("agent_call_link_id")
    val agentCallLinkId: String? = null,
    @SerialName("purpose")
    val purpose: String,
    @SerialName("state")
    val state: VisitorContentConsentState,
    @SerialName("consent_epoch")
    val consentEpoch: Long,
    @SerialName("notice_version")
    val noticeVersion: String? = null,
    @SerialName("granted_at")
    val grantedAt: String? = null,
    @SerialName("withdrawn_at")
    val withdrawnAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String,
)

/** Source schema: VisitorContentConsentResponse */
@Serializable
data class VisitorConsentResponse(
    @SerialName("data")
    val data: VisitorContentConsentResource,
)

/** Source schema: RtcConnectionCreateInput.properties.agent */
@Serializable
data class RTCConnectionAgentOptions(
    @SerialName("mode")
    val mode: String,
)

/** Source schema: RtcConnectionCreateInput */
@Serializable
data class RTCConnectionCreateRequest(
    @SerialName("room_id")
    val roomId: String,
    @SerialName("app_session_id")
    val appSessionId: String,
    @SerialName("media_encryption")
    val mediaEncryption: String? = null,
    @SerialName("microphone_source_id")
    val microphoneSourceId: String? = null,
    @SerialName("agent")
    val agent: RTCConnectionAgentOptions? = null,
)

/** Source schema: RTCConnectionResource */
@Serializable
data class RTCConnectionResource(
    @SerialName("connection_id")
    val connectionId: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("participant_id")
    val participantId: String,
    @SerialName("app_session_id")
    val appSessionId: String,
    @SerialName("service_kind")
    val serviceKind: String,
    @SerialName("connection_generation")
    val connectionGeneration: Long,
    @SerialName("state")
    val state: String,
    @SerialName("expires_at")
    val expiresAt: String,
    @SerialName("revoked_at")
    val revokedAt: String? = null,
)

/** Source schema: RTCConnectionResponse */
@Serializable
data class RTCConnectionResponse(
    @SerialName("data")
    val data: RTCConnectionResource,
)

/** Source schema: RTCConnectionAdmissionResource */
@Serializable
data class RTCConnectionAdmissionResource(
    @SerialName("connection_id")
    val connectionId: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("participant_id")
    val participantId: String,
    @SerialName("app_session_id")
    val appSessionId: String,
    @SerialName("service_kind")
    val serviceKind: String,
    @SerialName("connection_generation")
    val connectionGeneration: Long,
    @SerialName("state")
    val state: String,
    @SerialName("expires_at")
    val expiresAt: String,
    @SerialName("revoked_at")
    val revokedAt: String? = null,
    @SerialName("connection_material")
    val connectionMaterial: RTCConnectionMaterial,
    @SerialName("capabilities")
    val capabilities: RTCConnectionCapabilities,
    @SerialName("microphone_publication")
    val microphonePublication: RTCMicrophonePublication? = null,
    @SerialName("agent_execution_id")
    val agentExecutionId: String? = null,
)

/** Source schema: RTCConnectionAdmissionResponse */
@Serializable
data class RTCConnectionCreateResponse(
    @SerialName("data")
    val data: RTCConnectionAdmissionResource,
)

/** Source schema: RTCRoomPreparationAcceptedResource */
@Serializable
data class RTCRoomPreparationAcceptedResource(
    @SerialName("room_id")
    val roomId: String,
    @SerialName("state")
    val state: String,
    @SerialName("retry_after_ms")
    val retryAfterMs: Int,
)

/** Source schema: RTCRoomPreparationAcceptedResponse */
@Serializable
data class RTCRoomPreparationAcceptedResponse(
    @SerialName("data")
    val data: RTCRoomPreparationAcceptedResource,
)

/** Source schema: RTCPublicationAdmissionResource */
@Serializable
data class RTCPublicationAdmissionResource(
    @SerialName("publication_id")
    val publicationId: String,
    @SerialName("signal_id")
    val signalId: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("participant_id")
    val participantId: String,
    @SerialName("source_id")
    val sourceId: String,
    @SerialName("connection_id")
    val connectionId: String,
    @SerialName("connection_generation")
    val connectionGeneration: Long,
    @SerialName("publication_generation")
    val publicationGeneration: Long,
    @SerialName("profile")
    val profile: String,
    @SerialName("media_direction")
    val mediaDirection: String,
    @SerialName("desired_state")
    val desiredState: String,
    @SerialName("state")
    val state: String,
    @SerialName("authority_expires_at")
    val authorityExpiresAt: String,
    @SerialName("requested_end_at")
    val requestedEndAt: String? = null,
    @SerialName("started_at")
    val startedAt: String? = null,
    @SerialName("ended_at")
    val endedAt: String? = null,
    @SerialName("binding_material")
    val bindingMaterial: RTCPublicationBindingMaterial,
)

/** Source schema: RTCMediaKeyEpoch */
@Serializable
data class RTCMediaKeyEntry(
    @SerialName("epoch")
    val epoch: Long,
    @SerialName("key_index")
    val keyIndex: Int,
    @SerialName("starts_at")
    val startsAt: String,
    @SerialName("ends_at")
    val endsAt: String,
    @SerialName("key")
    val key: String,
)

/** Source schema: RTCMediaKeyGeneration */
@Serializable
data class RTCMediaKeyGeneration(
    @SerialName("key_generation")
    val keyGeneration: Long,
    @SerialName("key_index")
    val keyIndex: Int,
    @SerialName("key")
    val key: String,
)

/** Source schema: RTCMediaKeySender */
@Serializable
data class RTCMediaKeySender(
    @SerialName("publisher_identity")
    val publisherIdentity: String,
    @SerialName("keys")
    val keys: List<RTCMediaKeyEntry>? = null,
    @SerialName("current_key")
    val currentKey: RTCMediaKeyGeneration? = null,
)

/** Source schema: RTCMediaKeyReceiver */
@Serializable
data class RTCMediaKeyReceiver(
    @SerialName("publication_id")
    val publicationId: String? = null,
    @SerialName("publisher_identity")
    val publisherIdentity: String,
    @SerialName("keys")
    val keys: List<RTCMediaKeyEntry>? = null,
    @SerialName("current_key")
    val currentKey: RTCMediaKeyGeneration? = null,
)

/** Source schema: RTCMediaKeysResource */
@Serializable
data class RTCMediaKeysResource(
    @SerialName("connection_id")
    val connectionId: String,
    @SerialName("connection_generation")
    val connectionGeneration: Long,
    @SerialName("media_encryption")
    val mediaEncryption: String,
    @SerialName("key_model")
    val keyModel: String? = null,
    @SerialName("root_version")
    val rootVersion: String,
    @SerialName("issued_at")
    val issuedAt: String,
    @SerialName("expires_at")
    val expiresAt: String? = null,
    @SerialName("sender")
    val sender: RTCMediaKeySender? = null,
    @SerialName("receivers")
    val receivers: List<RTCMediaKeyReceiver>,
)

/** Source schema: RTCMediaKeysResponse */
@Serializable
data class RTCMediaKeysResponse(
    @SerialName("data")
    val data: RTCMediaKeysResource,
)

/** Source schema: StartDeviceAgentCallRequest */
@Serializable
data class DeviceAgentCallStartRequest(
    @SerialName("agent_profile")
    val agentProfile: String,
    @SerialName("source_id")
    val sourceId: String? = null,
)

/** Source schema: DeviceAgentCallResponse.properties.data */
@Serializable
data class DeviceAgentCallResource(
    @SerialName("room_id")
    val roomId: String,
    @SerialName("app_session_id")
    val appSessionId: String,
    @SerialName("connection")
    val connection: RTCConnectionAdmissionResource,
    @SerialName("publication")
    val publication: RTCPublicationAdmissionResource,
)

/** Source schema: DeviceAgentCallResponse */
@Serializable
data class DeviceAgentCallResponse(
    @SerialName("data")
    val data: DeviceAgentCallResource,
)

/** Source schema: DeviceAgentCallState */
@Serializable
data class DeviceAgentCallState(
    @SerialName("id")
    val id: String,
    @SerialName("state")
    val state: String,
    @SerialName("room_id")
    val roomId: String,
    @SerialName("end_reason")
    val endReason: String? = null,
)

/** Source schema: DeviceAgentCallListResponse */
@Serializable
data class DeviceAgentCallListResponse(
    @SerialName("data")
    val data: List<DeviceAgentCallState>,
)

/** Source schema: DeviceResource */
@Serializable
data class DeviceSummary(
    @SerialName("id")
    val id: String,
    @SerialName("project_id")
    val projectId: String,
    @SerialName("environment_id")
    val environmentId: String,
    @SerialName("application_id")
    val applicationId: String,
    @SerialName("name")
    val name: String,
    @SerialName("model")
    val model: String,
    @SerialName("status")
    val status: String,
    @SerialName("firmware_version")
    val firmwareVersion: String,
    @SerialName("sdk_version")
    val sdkVersion: String,
    @SerialName("metadata")
    val metadata: Map<String, String>,
    @SerialName("created_at")
    val createdAt: String,
    @SerialName("updated_at")
    val updatedAt: String,
    @SerialName("last_seen_at")
    val lastSeenAt: String? = null,
    @SerialName("revoked_at")
    val revokedAt: String? = null,
    @SerialName("call_setup")
    val callSetup: JsonObject? = null,
    @SerialName("last_firmware_update")
    val lastFirmwareUpdate: JsonObject? = null,
)

/** Source schema: DevicePageEnvelope */
@Serializable
data class DeviceListResponse(
    @SerialName("data")
    val data: List<DeviceSummary>,
    @SerialName("next_cursor")
    val nextCursor: String? = null,
    @SerialName("has_more")
    val hasMore: Boolean,
)

/** Source schema: MyDeviceSummary */
@Serializable
data class MyDeviceSummary(
    @SerialName("device")
    val device: DeviceSummary,
    @SerialName("organization_id")
    val organizationId: String,
    @SerialName("organization_name")
    val organizationName: String,
    @SerialName("project_name")
    val projectName: String,
    @SerialName("environment_kind")
    val environmentKind: String,
    @SerialName("is_personal_workspace")
    val isPersonalWorkspace: Boolean,
    @SerialName("hardware_board_family")
    val hardwareBoardFamily: String? = null,
    @SerialName("hardware_short_id")
    val hardwareShortId: String? = null,
    @SerialName("paired_by_user_id")
    val pairedByUserId: String? = null,
    @SerialName("standing_delegation_active")
    val standingDelegationActive: Boolean? = null,
)

/** Source schema: MyDeviceListEnvelope */
@Serializable
data class MyDeviceListResponse(
    @SerialName("data")
    val data: List<MyDeviceSummary>,
)

/** Source schema: ExchangeDeviceProvisioningRequest */
@Serializable
data class DeviceProvisioningExchangeRequest(
    @SerialName("provisioning_code")
    val provisioningCode: String,
)

/** Source schema: DeviceCredentialMetadata */
@Serializable
data class DeviceCredentialMetadata(
    @SerialName("id")
    val id: String,
    @SerialName("prefix")
    val prefix: String,
    @SerialName("status")
    val status: String,
    @SerialName("scopes")
    val scopes: List<String>,
    @SerialName("created_at")
    val createdAt: String,
)

/** Source schema: DeviceCredentialResource */
@Serializable
data class DeviceCredentialResource(
    @SerialName("device")
    val device: DeviceSummary,
    @SerialName("credential")
    val credential: DeviceCredentialMetadata,
    @SerialName("device_secret")
    val deviceSecret: String,
)

/** Source schema: DeviceCredentialEnvelope */
@Serializable
data class DeviceProvisioningExchangeResponse(
    @SerialName("data")
    val data: DeviceCredentialResource,
)

/** Source schema: DeviceAccessTokenEnvelope.properties.data */
@Serializable
data class DeviceAccessTokenResource(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("token_type")
    val tokenType: String,
    @SerialName("expires_at")
    val expiresAt: String,
)

/** Source schema: DeviceAccessTokenEnvelope */
@Serializable
data class DeviceAccessTokenResponse(
    @SerialName("data")
    val data: DeviceAccessTokenResource,
)

/** Source schema: CreateDevicePairingSessionRequest */
@Serializable
data class DevicePairingStartRequest(
    @SerialName("hardware_id")
    val hardwareId: String,
    @SerialName("board_family")
    val boardFamily: String,
    @SerialName("model")
    val model: String,
    @SerialName("gateway_host")
    val gatewayHost: String? = null,
    @SerialName("firmware_version")
    val firmwareVersion: String? = null,
    @SerialName("hardware_variant")
    val hardwareVariant: String? = null,
    @SerialName("application_type")
    val applicationType: String? = null,
)

/** Source schema: DevicePairingSessionResource */
@Serializable
data class DevicePairingSessionResource(
    @SerialName("id")
    val id: String,
    @SerialName("device_code")
    val deviceCode: String,
    @SerialName("user_code")
    val userCode: String,
    @SerialName("verification_uri")
    val verificationUri: String,
    @SerialName("verification_uri_complete")
    val verificationUriComplete: String,
    @SerialName("hardware_short_id")
    val hardwareShortId: String,
    @SerialName("expires_in")
    val expiresIn: Int,
    @SerialName("interval")
    val interval: Int,
    @SerialName("expires_at")
    val expiresAt: String,
)

/** Source schema: DevicePairingSessionEnvelope */
@Serializable
data class DevicePairingStartResponse(
    @SerialName("data")
    val data: DevicePairingSessionResource,
)

/** Source schema: PollDevicePairingSessionRequest */
@Serializable
data class DevicePairingPollRequest(
    @SerialName("device_code")
    val deviceCode: String,
)

/** Source schema: DevicePairingPollResource */
@Serializable
data class DevicePairingPollResource(
    @SerialName("status")
    val status: String,
    @SerialName("interval")
    val interval: Int,
    @SerialName("expires_at")
    val expiresAt: String,
    @SerialName("device_id")
    val deviceId: String? = null,
    @SerialName("device_secret")
    val deviceSecret: String? = null,
    @SerialName("control_api_url")
    val controlApiUrl: String? = null,
    @SerialName("gateway_host")
    val gatewayHost: String? = null,
    @SerialName("environment_id")
    val environmentId: String? = null,
    @SerialName("project_id")
    val projectId: String? = null,
)

/** Source schema: DevicePairingPollEnvelope */
@Serializable
data class DevicePairingPollResponse(
    @SerialName("data")
    val data: DevicePairingPollResource,
)

/** Source schema: DevicePairingWorkspaceSummary */
@Serializable
data class DevicePairingWorkspaceSummary(
    @SerialName("organization_id")
    val organizationId: String,
    @SerialName("organization_name")
    val organizationName: String,
    @SerialName("is_personal")
    val isPersonal: Boolean,
    @SerialName("project_id")
    val projectId: String,
    @SerialName("project_name")
    val projectName: String,
    @SerialName("environment_id")
    val environmentId: String,
    @SerialName("environment_kind")
    val environmentKind: String,
)

/** Source schema: DevicePairingLookupResource */
@Serializable
data class DevicePairingLookupResource(
    @SerialName("session_id")
    val sessionId: String,
    @SerialName("status")
    val status: String,
    @SerialName("application_type")
    val applicationType: String? = null,
    @SerialName("board_family")
    val boardFamily: String,
    @SerialName("hardware_short_id")
    val hardwareShortId: String,
    @SerialName("model")
    val model: String,
    @SerialName("firmware_version")
    val firmwareVersion: String? = null,
    @SerialName("hardware_variant")
    val hardwareVariant: String? = null,
    @SerialName("ownership_state")
    val ownershipState: String,
    @SerialName("existing_device_id")
    val existingDeviceId: String? = null,
    @SerialName("existing_project_id")
    val existingProjectId: String? = null,
    @SerialName("existing_environment_id")
    val existingEnvironmentId: String? = null,
    @SerialName("expires_at")
    val expiresAt: String,
    @SerialName("workspaces")
    val workspaces: List<DevicePairingWorkspaceSummary>,
)

/** Source schema: DevicePairingLookupEnvelope */
@Serializable
data class DevicePairingLookupResponse(
    @SerialName("data")
    val data: DevicePairingLookupResource,
)

/** Source schema: ClaimDevicePairingSessionRequest */
@Serializable
data class DevicePairingConfirmRequest(
    @SerialName("user_code")
    val userCode: String,
    @SerialName("workspace_mode")
    val workspaceMode: String,
    @SerialName("project_id")
    val projectId: String? = null,
    @SerialName("environment_id")
    val environmentId: String? = null,
    @SerialName("device_name")
    val deviceName: String? = null,
    @SerialName("transfer_confirmed")
    val transferConfirmed: Boolean? = null,
    @SerialName("copy_configuration")
    val copyConfiguration: Boolean? = null,
)

/** Source schema: DevicePairingClaimResource */
@Serializable
data class DevicePairingClaimResource(
    @SerialName("session_id")
    val sessionId: String,
    @SerialName("status")
    val status: String,
    @SerialName("device")
    val device: DeviceSummary,
    @SerialName("organization_id")
    val organizationId: String,
    @SerialName("project_id")
    val projectId: String,
    @SerialName("environment_id")
    val environmentId: String,
    @SerialName("application_id")
    val applicationId: String,
    @SerialName("source_id")
    val sourceId: String? = null,
    @SerialName("reused_existing_device")
    val reusedExistingDevice: Boolean,
    @SerialName("standing_consent_required")
    val standingConsentRequired: Boolean,
)

/** Source schema: DevicePairingClaimEnvelope */
@Serializable
data class DevicePairingConfirmResponse(
    @SerialName("data")
    val data: DevicePairingClaimResource,
)
