package com.onesay.sdk.control

import com.onesay.sdk.control.generated.DevicePairingConfirmRequest
import com.onesay.sdk.control.generated.OneSayContractProtocol
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OneSayHardwarePairingTest {

    @Test
    fun `normalizes Crockford Base32 lookalikes and rejects U and invalid lengths`() {
        assertEquals("011234", OneSayHardwarePairing.normalizeUserCode("o-i-l 234"))
        assertEquals("011234", OneSayHardwarePairing.normalizeUserCode("O\u00B7I\u2022L\u2014234"))
        assertEquals("011-234", OneSayHardwarePairing.formatUserCode("oil234"))
        assertTrue(OneSayHardwarePairing.isValidUserCode("abc-234"))
        assertTrue(OneSayHardwarePairing.isValidUserCode("OIL_987"))

        // U is strictly excluded from Crockford Base32.
        assertFalse(OneSayHardwarePairing.isValidUserCode("ABU234"))
        assertFalse(OneSayHardwarePairing.isValidUserCode("abu-234"))
        assertFalse(OneSayHardwarePairing.isValidUserCode("ABC23"))
        assertFalse(OneSayHardwarePairing.isValidUserCode("ABC2345"))
        assertFalse(OneSayHardwarePairing.isValidUserCode("ABC23!"))
        assertFalse(OneSayHardwarePairing.isValidUserCode(""))

        val err = assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.requireValidUserCode("ABU234")
        }
        assertEquals(OneSayErrorCode.PAIRING_CODE_INVALID, err.errorCode)
    }

    @Test
    fun `parses valid pairing QR URLs and rejects duplicate code, non-HTTPS, and invalid paths`() {
        val parsedDirect = OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?code=ab-c234")
        assertEquals("ABC234", parsedDirect.userCode)
        assertEquals("ABC-234", parsedDirect.formattedCode)
        assertEquals("api.onesay.com", parsedDirect.host)
        assertEquals("/pair", parsedDirect.path)

        val parsedNested = OneSayHardwarePairing.parsePairingQrUrl("https://regional.invalid/cloud/pair/?code=oIl-234&utm=qr")
        assertEquals("011234", parsedNested.userCode)
        assertEquals("011-234", parsedNested.formattedCode)
        assertEquals("/cloud/pair/", parsedNested.path)

        val parsedLoopback = OneSayHardwarePairing.parsePairingQrUrl("http://127.0.0.1:3000/pair?code=XYZ987")
        assertEquals("XYZ987", parsedLoopback.userCode)

        val parsedUserCodeParam = OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?user_code=ab-c234")
        assertEquals("ABC234", parsedUserCodeParam.userCode)

        // Reject duplicate ?code= or ?user_code= or mixed ?code=&user_code= query parameters!
        val dupErr = assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?code=ABC234&code=DEF567")
        }
        assertEquals(OneSayErrorCode.PAIRING_CODE_INVALID, dupErr.errorCode)
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?code=ABC234&user_code=DEF567")
        }
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?user_code=ABC234&user_code=DEF567")
        }

        // Reject non-HTTPS on non-loopback host!
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("http://regional.invalid/pair?code=ABC234")
        }

        // Reject invalid Crockford char U inside QR URL!
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?code=ABU234")
        }

        // Reject unauthorized path, fragment, userinfo (including empty @), and disallowed host!
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/other?code=ABC234")
        }
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://api.onesay.com/pair?code=ABC234#frag")
        }
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://user:pass@regional.invalid/pair?code=ABC234")
        }
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl("https://@api.onesay.com/pair?code=ABC234")
        }
        assertThrows(OneSayException::class.java) {
            OneSayHardwarePairing.parsePairingQrUrl(
                "https://regional.invalid/pair?code=ABC234",
                allowedHosts = setOf("api.onesay.com"),
            )
        }
    }

    @Test
    fun `lookup, claim, and listMyDevices enforce zero secret fields in parsed companion responses`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val cleanLookupJson = """
            {
              "data": {
                "session_id": "dpair_00000000000000000000000000",
                "status": "pending",
                "board_family": "esp-mosaico",
                "hardware_short_id": "A1B2C3",
                "model": "ESP-Mosaico",
                "firmware_version": "0.1.13",
                "hardware_variant": "standard",
                "ownership_state": "unclaimed",
                "expires_at": "2026-12-08T13:00:00Z",
                "workspaces": []
              }
            }
        """.trimIndent()

        val cleanClaimJson = """
            {
              "data": {
                "session_id": "dpair_00000000000000000000000000",
                "status": "claimed",
                "device": {
                  "id": "dev_00000000000000000000000000",
                  "project_id": "prj_00000000000000000000000000",
                  "environment_id": "penv_00000000000000000000000000",
                  "application_id": "app_00000000000000000000000000",
                  "name": "Desk Companion",
                  "model": "ESP-Mosaico",
                  "status": "active",
                  "firmware_version": "0.1.13",
                  "sdk_version": "0.1.11",
                  "metadata": { "board": "mosaico" },
                  "created_at": "2026-12-08T12:00:00Z",
                  "updated_at": "2026-12-08T12:00:00Z"
                },
                "organization_id": "org_00000000000000000000000000",
                "project_id": "prj_00000000000000000000000000",
                "environment_id": "penv_00000000000000000000000000",
                "application_id": "app_00000000000000000000000000",
                "source_id": "src_00000000000000000000000000",
                "reused_existing_device": false,
                "standing_consent_required": true
              }
            }
        """.trimIndent()

        // Also verify a client configured with served V6 succeeds without throwing AND omits the digest on the protocol 7 pairing
        // operations (V6 is below their protocol, so it never declares V6 on them; avoiding HTTP 409 when the operation gate is on).
        val cleanClient = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.StaticBearer("user-bearer-short"),
                contractProtocol = OneSayContractProtocol.V6,
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                val payload = when {
                    req.url.contains("/device-pairings/lookup") -> cleanLookupJson
                    req.url.contains("/device-pairings/claim") -> cleanClaimJson
                    else -> """{"data":[]}"""
                }
                OneSayHttpResponse(200, emptyMap(), payload.toByteArray(Charsets.UTF_8))
            },
        )

        val lookup = cleanClient.lookupDevicePairing("ab-c234")
        assertEquals("esp-mosaico", lookup.data.boardFamily)
        assertTrue(requests.last().url.endsWith("?user_code=ABC234"))
        assertNull(
            requests.last().headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
            "A V6 client's protocol 7 pairing lookup must omit OneSay-Registry-Digest to avoid HTTP 409",
        )

        val claim = cleanClient.claimDevicePairing(
            DevicePairingConfirmRequest(userCode = "ab-c234", workspaceMode = "personal_default"),
            idempotencyKey = "pair-claim-key-01",
        )
        assertEquals("dev_00000000000000000000000000", claim.data.device.id)
        assertNull(requests.last().headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER])

        val devices = cleanClient.listMyDevices(includeRevoked = true)
        assertTrue(devices.data.isEmpty())
        assertTrue(requests.last().url.endsWith("?include_revoked=true"))
        assertNull(requests.last().headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER])

        // Plant forbidden secret field in companion response -> MUST fail closed!
        val leakingClaimJson = cleanClaimJson.replace(
            "\"board\": \"mosaico\"",
            "\"board\": \"mosaico\", \"device_secret\": \"leaked-secret-value\"",
        )
        val leakingClient = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.StaticBearer("user-bearer-short")),
            transport = OneSayHttpTransport {
                OneSayHttpResponse(200, emptyMap(), leakingClaimJson.toByteArray(Charsets.UTF_8))
            },
        )
        val secretErr = runCatching {
            leakingClient.claimDevicePairing(
                DevicePairingConfirmRequest(userCode = "ABC234", workspaceMode = "personal_default"),
                idempotencyKey = "pair-claim-key-02",
            )
        }.exceptionOrNull() as? OneSayException

        assertEquals("sdk.response_invalid", secretErr?.errorType)
    }
}
