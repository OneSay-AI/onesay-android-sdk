package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.OneSayJson
import com.onesay.sdk.control.generated.AgentCallJoinResource
import com.onesay.sdk.control.generated.VisitorContentConsentResource
import com.onesay.sdk.control.generated.VisitorContentConsentState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class OneSayConsentSnapshot(
    val state: VisitorContentConsentState = VisitorContentConsentState.DENIED,
    val epoch: Long = 0L,
    val hasAuthoritativeObservation: Boolean = false,
)

/**
 * Monotonic `(state, epoch)` visitor conversation content delivery consent state machine.
 *
 * Reconciles observations from three sources without ever regressing on out-of-order deliveries:
 * 1. HTTP responses (`joinAgentCall`, `grantVisitorContentConsent`, `withdrawVisitorContentConsent`).
 * 2. LiveKit participant token `attributes` claims (reads ONLY consent attributes, never wall-clock claims).
 * 3. LiveKit participant attributes (`onesay.consent.content_delivery`, `onesay.consent.epoch`).
 */
class OneSayConsentStateMachine(
    initial: OneSayConsentSnapshot = OneSayConsentSnapshot(),
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<OneSayConsentSnapshot> = _state.asStateFlow()

    val current: OneSayConsentSnapshot
        get() = _state.value

    /**
     * Attempts to advance the state machine with an authoritative `(state, epoch)` pair.
     * Returns `true` if the snapshot changed, `false` if ignored as invalid, stale, or unchanged.
     */
    fun observe(nextState: VisitorContentConsentState, nextEpoch: Long): Boolean {
        if (nextEpoch < 1L) return false
        var changed = false
        _state.update { current ->
            val shouldAdvance = !current.hasAuthoritativeObservation ||
                nextEpoch > current.epoch ||
                (nextEpoch == current.epoch &&
                    nextState == VisitorContentConsentState.WITHDRAWN &&
                    current.state != VisitorContentConsentState.WITHDRAWN)
            if (!shouldAdvance) {
                changed = false
                current
            } else {
                val updated = OneSayConsentSnapshot(
                    state = nextState,
                    epoch = nextEpoch,
                    hasAuthoritativeObservation = true,
                )
                changed = updated != current
                updated
            }
        }
        return changed
    }

    fun observeHttpResponse(resource: VisitorContentConsentResource): Boolean =
        observe(resource.state, resource.consentEpoch)

    fun observeJoinResource(resource: AgentCallJoinResource): Boolean {
        val explicitState = resource.contentConsentState
        val explicitEpoch = resource.contentConsentEpoch
        if (explicitState != null && explicitEpoch != null) {
            return observe(explicitState, explicitEpoch)
        }
        return observeJwt(resource.connectionMaterial.accessToken)
    }

    /**
     * Reads `onesay.consent.content_delivery` and `onesay.consent.epoch` from a LiveKit JWT's
     * `attributes` object without performing any client-side expiry check.
     */
    fun observeJwt(participantToken: String): Boolean {
        val pair = parseConsentFromJwt(participantToken) ?: return false
        return observe(pair.first, pair.second)
    }

    fun observeParticipantAttributes(attributes: Map<String, String>): Boolean {
        val pair = parseConsentFromAttributes(attributes) ?: return false
        return observe(pair.first, pair.second)
    }

    fun reset() {
        _state.value = OneSayConsentSnapshot()
    }

    companion object {
        const val ATTRIBUTE_CONTENT_DELIVERY: String = "onesay.consent.content_delivery"
        const val ATTRIBUTE_EPOCH: String = "onesay.consent.epoch"

        private val POSITIVE_DECIMAL_EPOCH = Regex("^[1-9][0-9]{0,18}$")

        fun parseConsentState(raw: String?): VisitorContentConsentState? = when (raw) {
            VisitorContentConsentState.GRANTED.wireValue -> VisitorContentConsentState.GRANTED
            VisitorContentConsentState.DENIED.wireValue -> VisitorContentConsentState.DENIED
            VisitorContentConsentState.WITHDRAWN.wireValue -> VisitorContentConsentState.WITHDRAWN
            else -> null
        }

        fun parseEpoch(raw: String?): Long? {
            if (raw == null || !POSITIVE_DECIMAL_EPOCH.matches(raw)) return null
            return raw.toLongOrNull()?.takeIf { it >= 1L }
        }

        fun parseConsentFromAttributes(
            attributes: Map<String, String>?,
        ): Pair<VisitorContentConsentState, Long>? {
            if (attributes == null) return null
            val parsedState = parseConsentState(attributes[ATTRIBUTE_CONTENT_DELIVERY]) ?: return null
            val parsedEpoch = parseEpoch(attributes[ATTRIBUTE_EPOCH]) ?: return null
            return parsedState to parsedEpoch
        }

        fun parseConsentFromJwt(participantToken: String): Pair<VisitorContentConsentState, Long>? {
            val parts = participantToken.split('.')
            if (parts.size != 3) return null
            val payloadBytes = OneSayBase64.decodeUrl(parts[1]) ?: return null
            val payloadObj = runCatching {
                OneSayJson.default.parseToJsonElement(payloadBytes.toString(Charsets.UTF_8)) as? JsonObject
            }.getOrNull() ?: return null
            val attrsObj = payloadObj["attributes"] as? JsonObject ?: return null
            val stringAttrs = buildMap {
                for ((key, value) in attrsObj) {
                    val prim = value as? JsonPrimitive
                    if (prim != null && prim.isString) {
                        put(key, prim.content)
                    }
                }
            }
            return parseConsentFromAttributes(stringAttrs)
        }
    }
}
