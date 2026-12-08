package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.generated.VisitorContentConsentResource
import com.onesay.sdk.control.generated.VisitorContentConsentState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Base64

class OneSayConsentStateMachineTest {

    private fun buildJwtWithAttributes(attrsJson: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString("""{"sub":"guest","exp":1,"attributes":$attrsJson}""".toByteArray(Charsets.UTF_8))
        val sig = enc.encodeToString("sig".toByteArray(Charsets.UTF_8))
        return "$header.$payload.$sig"
    }

    @Test
    fun `enforces strict monotonic state and epoch ordering across HTTP, JWT, and participant attributes`() = runTest {
        val machine = OneSayConsentStateMachine()

        val initial = machine.state.first()
        assertEquals(VisitorContentConsentState.DENIED, initial.state)
        assertEquals(0L, initial.epoch)
        assertFalse(initial.hasAuthoritativeObservation)

        // 1. Seed from JWT claims (epoch 1 denied)
        val jwt = buildJwtWithAttributes("""{"onesay.consent.content_delivery":"denied","onesay.consent.epoch":"1"}""")
        assertTrue(machine.observeJwt(jwt))
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.DENIED, 1L, true), machine.state.value)

        // 2. Advance via HTTP response to epoch 2 granted
        val httpGrant = VisitorContentConsentResource(
            visitorContentConsentId = "vcc_00000000000000000000000000",
            roomId = "room_00000000000000000000000000",
            purpose = "conversation.content_delivery",
            state = VisitorContentConsentState.GRANTED,
            consentEpoch = 2L,
            updatedAt = "2026-12-08T12:00:00Z",
        )
        assertTrue(machine.observeHttpResponse(httpGrant))
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.GRANTED, 2L, true), machine.state.value)

        // 3. Out-of-order stale attribute packet (epoch 1 denied) MUST be ignored!
        assertFalse(
            machine.observeParticipantAttributes(
                mapOf(
                    OneSayConsentStateMachine.ATTRIBUTE_CONTENT_DELIVERY to "denied",
                    OneSayConsentStateMachine.ATTRIBUTE_EPOCH to "1",
                ),
            ),
        )
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.GRANTED, 2L, true), machine.state.value)

        // 4. Same-epoch WITHDRAWN wins over GRANTED
        assertTrue(
            machine.observeParticipantAttributes(
                mapOf(
                    OneSayConsentStateMachine.ATTRIBUTE_CONTENT_DELIVERY to "withdrawn",
                    OneSayConsentStateMachine.ATTRIBUTE_EPOCH to "2",
                ),
            ),
        )
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.WITHDRAWN, 2L, true), machine.state.value)

        // 5. Same-epoch GRANTED after WITHDRAWN MUST NOT regress!
        assertFalse(machine.observe(VisitorContentConsentState.GRANTED, 2L))
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.WITHDRAWN, 2L, true), machine.state.value)

        // 6. Newer epoch 3 GRANTED advances cleanly
        assertTrue(machine.observe(VisitorContentConsentState.GRANTED, 3L))
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.GRANTED, 3L, true), machine.state.value)

        // 7. Invalid inputs (epoch <= 0, non-numeric, unknown state) are safely ignored
        assertFalse(machine.observe(VisitorContentConsentState.DENIED, 0L))
        assertFalse(
            machine.observeParticipantAttributes(
                mapOf(
                    OneSayConsentStateMachine.ATTRIBUTE_CONTENT_DELIVERY to "granted",
                    OneSayConsentStateMachine.ATTRIBUTE_EPOCH to "0",
                ),
            ),
        )
        assertFalse(
            machine.observeParticipantAttributes(
                mapOf(
                    OneSayConsentStateMachine.ATTRIBUTE_CONTENT_DELIVERY to "unknown_state",
                    OneSayConsentStateMachine.ATTRIBUTE_EPOCH to "9",
                ),
            ),
        )
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.GRANTED, 3L, true), machine.state.value)

        // 8. Reset clears state for a new call
        machine.reset()
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.DENIED, 0L, false), machine.state.value)
    }
}
