package com.onesay.sdk.rtc.core

import com.onesay.sdk.control.JvmHttpUrlConnectionTransport
import com.onesay.sdk.control.OneSayE2ee
import com.onesay.sdk.control.OneSayException
import com.onesay.sdk.control.OneSayHttpRequest
import com.onesay.sdk.control.OneSayHttpResponse
import com.onesay.sdk.control.OneSayHttpTransport
import com.onesay.sdk.control.generated.OneSayContractProtocol
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import com.onesay.sdk.control.generated.VisitorContentConsentDecisionInput
import com.onesay.sdk.control.generated.VisitorContentConsentState
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.util.Base64

class OneSayTokenSourceCoreTest {

    private fun buildTestJwt(payloadJson: String): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString(payloadJson.toByteArray(Charsets.UTF_8))
        val sig = enc.encodeToString("test-signature-bytes".toByteArray(Charsets.UTF_8))
        return "$header.$payload.$sig"
    }

    private fun guestJoinResponseJson(
        token: String,
        rejoinSecret: String = "rejoin_secret_11111111111111111111111111111",
        expiresAt: String = "2026-12-08T13:00:00Z",
        consentState: String? = "granted",
        consentEpoch: Long? = 1L,
    ): String {
        val consentFields = if (consentState != null && consentEpoch != null) {
            """
                "content_consent_state": "$consentState",
                "content_consent_epoch": $consentEpoch,
            """.trimIndent()
        } else {
            ""
        }
        return """
            {
              "data": {
                "agent_call_link_id": "acl_00000000000000000000000000",
                "connection_id": "conn_00000000000000000000000000",
                "room_id": "room_00000000000000000000000000",
                "participant_id": "part_00000000000000000000000000",
                "service_kind": "livekit",
                "connection_generation": 1,
                "state": "prepared",
                "expires_at": "$expiresAt",
                "connection_material": {
                  "type": "livekit.v1",
                  "server_url": "wss://realtime.onesay.com",
                  "access_token": "$token",
                  "expires_at": "$expiresAt"
                },
                "capabilities": {
                  "audio": true,
                  "data_packets": true,
                  "data_tracks": true,
                  "e2ee": false
                },
                "microphone_publication": {
                  "publication_id": "pub_00000000000000000000000000",
                  "binding_material": {
                    "type": "rtc.publication.v1",
                    "bind_handle": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                    "expires_at": "$expiresAt"
                  }
                },
                $consentFields
                "rejoin_secret": "$rejoinSecret"
              }
            }
        """.trimIndent()
    }

    @Test
    fun `Guest mode caches rejoinSecret in memory, sends fresh key on reconnect, and updates consent`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val consentMachine = OneSayConsentStateMachine()
        val jwt1 = buildTestJwt("""{"sub":"guest-1","exp":1,"attributes":{"onesay.consent.content_delivery":"granted","onesay.consent.epoch":"1"}}""")
        val jwt2 = buildTestJwt("""{"sub":"guest-1","exp":1,"attributes":{"onesay.consent.content_delivery":"granted","onesay.consent.epoch":"1"}}""")

        var callCount = 0
        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Guest(
                joinSecret = "join_secret_0000000000000000000000000000000",
                displayName = "Mobile Guest",
                visitorContentConsent = VisitorContentConsentDecisionInput(decision = "granted", noticeVersion = "v1"),
                initialIdempotencyKey = "test-guest-00000001",
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                callCount += 1
                val body = if (callCount == 1) {
                    guestJoinResponseJson(token = jwt1, rejoinSecret = "rejoin_secret_cached_0000000000000000000000")
                } else {
                    guestJoinResponseJson(token = jwt2, rejoinSecret = "rejoin_secret_cached_0000000000000000000000")
                }
                OneSayHttpResponse(200, emptyMap(), body.toByteArray(Charsets.UTF_8))
            },
            consentStateMachine = consentMachine,
        )

        val first = source.fetch(isRejoin = false)
        assertEquals("wss://realtime.onesay.com", first.serverUrl)
        assertEquals(jwt1, first.participantToken)
        assertEquals("Mobile Guest", first.participantName)
        assertTrue(source.hasCachedRejoinSecret)
        assertEquals(VisitorContentConsentState.GRANTED, consentMachine.current.state)
        assertEquals(1L, consentMachine.current.epoch)

        val req1Body = Json.parseToJsonElement(requests[0].body!!.toString(Charsets.UTF_8)).jsonObject
        assertEquals("test-guest-00000001", requests[0].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        assertNull(requests[0].headers["Authorization"])
        assertTrue(req1Body.containsKey("visitor_content_consent"))
        assertEquals(OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES, requests[0].maxResponseBytes)

        val second = source.fetch(isRejoin = true)
        assertEquals(jwt2, second.participantToken)
        val req2Key = requests[1].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER]
        assertNotEquals("test-guest-00000001", req2Key)
        val req2Body = Json.parseToJsonElement(requests[1].body!!.toString(Charsets.UTF_8)).jsonObject
        assertEquals(
            "rejoin_secret_cached_0000000000000000000000",
            req2Body["rejoin_secret"]?.jsonPrimitive?.content,
        )
        assertFalse(req2Body.containsKey("visitor_content_consent"), "Reconnect must omit initial visitor_content_consent")
    }

    @Test
    fun `Authenticated mode retries 202 with ready-N keys, caps retry_after_ms at 5000ms, verifies room_id, and rotates key on reconnect`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val delays = mutableListOf<Long>()
        val jwt = buildTestJwt("""{"sub":"usr-1","exp":1}""")
        var call = 0

        val readyBody = """
            {
              "data": {
                "connection_id": "conn_00000000000000000000000000",
                "room_id": "room_00000000000000000000000000",
                "participant_id": "part_00000000000000000000000000",
                "app_session_id": "appsess_00000000000000000000000000",
                "service_kind": "livekit",
                "connection_generation": 2,
                "state": "prepared",
                "expires_at": "1970-01-01T00:00:01Z",
                "connection_material": {
                  "type": "livekit.v1",
                  "server_url": "wss://realtime.onesay.com",
                  "access_token": "$jwt",
                  "expires_at": "1970-01-01T00:00:01Z"
                },
                "capabilities": {
                  "audio": true,
                  "data_packets": true,
                  "data_tracks": true,
                  "e2ee": false
                }
              }
            }
        """.trimIndent()

        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Authenticated(
                tokenProvider = { "user-access-token" },
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
                initialIdempotencyKey = "auth-base-key-01",
                contractProtocol = OneSayContractProtocol.V6,
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                call += 1
                when (call) {
                    1 -> OneSayHttpResponse(
                        202,
                        emptyMap(),
                        """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":99000}}""".toByteArray(),
                    )
                    2 -> OneSayHttpResponse(
                        202,
                        emptyMap(),
                        """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":400}}""".toByteArray(),
                    )
                    else -> OneSayHttpResponse(201, emptyMap(), readyBody.toByteArray(Charsets.UTF_8))
                }
            },
            delayProvider = { ms -> delays.add(ms) },
        )

        // First fetch: 202 -> 202 -> 201, AND succeeds despite 1970 JWT exp / expires_at (zero wall-clock check)!
        val token1 = source.fetch()
        assertEquals(jwt, token1.participantToken)
        assertEquals(listOf(5_000L, 400L), delays)
        assertEquals("auth-base-key-01", requests[0].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        assertEquals("auth-base-key-01:ready-1", requests[1].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        assertEquals("auth-base-key-01:ready-2", requests[2].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])

        // Subsequent reconnect fetch: usedInitialKey ensures a fresh UUID key is generated!
        val token2 = source.fetch(isRejoin = true)
        assertEquals(jwt, token2.participantToken)
        val reconnectKey = requests[3].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER]
        assertNotEquals("auth-base-key-01", reconnectKey)
        assertTrue(reconnectKey != null && !reconnectKey.startsWith("auth-base-key-01"))

        // Mismatched room_id on 202 MUST fail closed!
        val mismatchSource = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Authenticated(
                tokenProvider = { "user-access-token" },
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
            ),
            transport = OneSayHttpTransport {
                OneSayHttpResponse(
                    202,
                    emptyMap(),
                    """{"data":{"room_id":"room_different_room_id","state":"preparing","retry_after_ms":100}}""".toByteArray(),
                )
            },
        )
        val mismatchErr = runCatching { mismatchSource.fetch() }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.response_invalid", mismatchErr?.errorType)
    }

    @Test
    fun `Authenticated mode refuses an e2ee join with a non-retryable rtc_encryption error before a token is asked for or a request is sent`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        var tokenProviderCalls = 0
        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Authenticated(
                tokenProvider = {
                    tokenProviderCalls += 1
                    "user-access-token"
                },
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
                mediaEncryption = "e2ee",
                initialIdempotencyKey = "e2ee-base-key-01",
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                OneSayHttpResponse(500, emptyMap(), ByteArray(0))
            },
        )

        assertFalse(OneSayE2ee.isSupported, "this release does not support E2EE media calls")
        // The refusal does not wear off: the second try and a rejoin are refused the same way.
        for (isRejoin in listOf(false, false, true)) {
            val error = runCatching { source.fetch(isRejoin = isRejoin) }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.rtc_encryption", error?.errorType, "isRejoin=$isRejoin")
            assertEquals(false, error?.isRetryable)
            assertTrue(error?.message?.contains("not supported in this release") == true, "the refusal says why: ${error?.message}")
        }
        assertEquals(0, requests.size, "an E2EE join must not send any request")
        assertEquals(0, tokenProviderCalls, "an E2EE join must not ask for a token")

        // No other spelling slips past the gate: the configuration takes "e2ee" or nothing.
        for (other in listOf("E2EE", " e2ee ", "none", "")) {
            val refused = runCatching {
                OneSayTokenSourceConfig.Authenticated(
                    tokenProvider = { "user-access-token" },
                    roomId = "room_00000000000000000000000000",
                    appSessionId = "appsess_00000000000000000000000000",
                    mediaEncryption = other,
                )
            }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.invalid_argument", refused?.errorType, "mediaEncryption=\"$other\"")
        }
    }

    @Test
    fun `Authenticated mode without mediaEncryption joins as before and sends no media_encryption`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val jwt = buildTestJwt("""{"sub":"usr-1","exp":1}""")
        val readyBody = """
            {
              "data": {
                "connection_id": "conn_00000000000000000000000000",
                "room_id": "room_00000000000000000000000000",
                "participant_id": "part_00000000000000000000000000",
                "app_session_id": "appsess_00000000000000000000000000",
                "service_kind": "livekit",
                "connection_generation": 2,
                "state": "prepared",
                "expires_at": "1970-01-01T00:00:01Z",
                "connection_material": {
                  "type": "livekit.v1",
                  "server_url": "wss://realtime.onesay.com",
                  "access_token": "$jwt",
                  "expires_at": "1970-01-01T00:00:01Z"
                },
                "capabilities": {
                  "audio": true,
                  "data_packets": true,
                  "data_tracks": true,
                  "e2ee": false
                }
              }
            }
        """.trimIndent()
        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Authenticated(
                tokenProvider = { "user-access-token" },
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
                initialIdempotencyKey = "plain-base-key-01",
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                OneSayHttpResponse(201, emptyMap(), readyBody.toByteArray(Charsets.UTF_8))
            },
        )

        val token = source.fetch()
        assertEquals(jwt, token.participantToken)
        assertEquals(1, requests.size, "a call without E2EE is admitted with one request, as before")
        val body = Json.parseToJsonElement(requests[0].body!!.toString(Charsets.UTF_8)).jsonObject
        assertTrue(body["media_encryption"] == null || body["media_encryption"].toString() == "null", "no media_encryption is sent: $body")
    }

    @Test
    fun `Device mode never sends OneSay-Registry-Digest, handles 202 retry, and rotates key on reconnect`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val jwt = buildTestJwt("""{"sub":"dev-1","exp":1}""")
        var call = 0

        val deviceReadyJson = """
            {
              "data": {
                "room_id": "room_00000000000000000000000000",
                "app_session_id": "appsess_00000000000000000000000000",
                "connection": {
                  "connection_id": "conn_00000000000000000000000000",
                  "room_id": "room_00000000000000000000000000",
                  "participant_id": "part_00000000000000000000000000",
                  "app_session_id": "appsess_00000000000000000000000000",
                  "service_kind": "livekit",
                  "connection_generation": 1,
                  "state": "prepared",
                  "expires_at": "1970-01-01T00:00:01Z",
                  "connection_material": {
                    "type": "livekit.v1",
                    "server_url": "wss://realtime.onesay.com",
                    "access_token": "$jwt",
                    "expires_at": "1970-01-01T00:00:01Z"
                  },
                  "capabilities": {
                    "audio": true,
                    "data_packets": true,
                    "data_tracks": true,
                    "e2ee": false
                  }
                },
                "publication": {
                  "publication_id": "pub_00000000000000000000000000",
                  "signal_id": "sig_00000000000000000000000000",
                  "room_id": "room_00000000000000000000000000",
                  "participant_id": "part_00000000000000000000000000",
                  "source_id": "src_00000000000000000000000000",
                  "connection_id": "conn_00000000000000000000000000",
                  "connection_generation": 1,
                  "publication_generation": 1,
                  "profile": "audio.pcm_s16le.v1",
                  "media_direction": "publish",
                  "desired_state": "active",
                  "state": "prepared",
                  "authority_expires_at": "2026-12-08T13:00:00Z",
                  "binding_material": {
                    "type": "rtc.publication.v1",
                    "bind_handle": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                    "expires_at": "2026-12-08T13:00:00Z"
                  }
                }
              }
            }
        """.trimIndent()

        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Device(
                tokenProvider = { "device-bearer-token" },
                deviceId = "dev_00000000000000000000000000",
                initialIdempotencyKey = "dev-base-key-01",
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                call += 1
                when {
                    req.method.name == "GET" -> OneSayHttpResponse(
                        200,
                        emptyMap(),
                        """{"data":[{"id":"call_1","state":"ended","room_id":"room_00000000000000000000000000","end_reason":"delegation_revoked"}]}""".toByteArray(),
                    )
                    call == 1 -> OneSayHttpResponse(
                        202,
                        emptyMap(),
                        """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":200}}""".toByteArray(),
                    )
                    else -> OneSayHttpResponse(201, emptyMap(), deviceReadyJson.toByteArray(Charsets.UTF_8))
                }
            },
            delayProvider = {},
        )

        val first = source.fetch()
        assertEquals(jwt, first.participantToken)
        assertEquals("dev-base-key-01", requests[0].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        assertEquals("dev-base-key-01:ready-1", requests[1].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        // The Device mode's default agent profile is call, the Environment's realtime Agent (the one profile OneSay offers).
        val startBody = Json.parseToJsonElement(requests[0].body!!.toString(Charsets.UTF_8)).jsonObject
        assertEquals("call", startBody["agent_profile"]?.jsonPrimitive?.content)
        assertEquals(OneSayTokenSourceConfig.DEFAULT_DEVICE_AGENT_PROFILE, startBody["agent_profile"]?.jsonPrimitive?.content)

        val second = source.fetch(isRejoin = true)
        assertEquals(jwt, second.participantToken)
        assertNotEquals("dev-base-key-01", requests[2].headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])

        val endInfo = source.fetchDeviceCallEndReason()
        assertEquals("delegation_revoked", endInfo.data.single().endReason)

        for (req in requests) {
            assertNull(
                req.headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
                "Device mode must NEVER send OneSay-Registry-Digest",
            )
        }
    }

    @Test
    fun `clearSecrets cancels in-flight fetch immediately and never writes rejoinSecret or returns token`() = runTest {
        val started = CompletableDeferred<Unit>()
        val releaseTransport = CompletableDeferred<Unit>()
        val jwt = buildTestJwt("""{"sub":"guest-race"}""")

        val source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Guest(
                joinSecret = "join_secret_0000000000000000000000000000000",
                displayName = "Race Guest",
            ),
            transport = OneSayHttpTransport {
                started.complete(Unit)
                releaseTransport.await()
                OneSayHttpResponse(
                    200,
                    emptyMap(),
                    guestJoinResponseJson(token = jwt, rejoinSecret = "must_never_be_stored_0000000000000000000000").toByteArray(),
                )
            },
        )

        val inFlight = async { runCatching { source.fetch() } }
        started.await()

        // Clear secrets while HTTP request is suspended in flight!
        source.clearSecrets()
        releaseTransport.complete(Unit)

        val result = inFlight.await()
        assertTrue(result.isFailure, "In-flight fetch must fail after clearSecrets()")
        val ex = result.exceptionOrNull() as? OneSayException
        assertEquals("sdk.cancelled", ex?.errorType)
        assertTrue(source.isCleared)
        assertFalse(source.hasCachedRejoinSecret, "rejoinSecret must NEVER be written after clearSecrets()")

        // Subsequent fetch fails immediately without calling transport
        val afterClear = runCatching { source.fetch() }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.cancelled", afterClear?.errorType)
    }

    @Test
    fun `clearSecrets blocks writing rejoinSecret even when transport returns non-cancellably after clear`() = runTest {
        val jwt = buildTestJwt("""{"sub":"guest-noncancel"}""")
        lateinit var source: OneSayTokenSourceCore
        source = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Guest(
                joinSecret = "join_secret_0000000000000000000000000000000",
                displayName = "NonCancel Guest",
            ),
            transport = OneSayHttpTransport {
                // Simulate a synchronous race where clearSecrets() fires right before transport returns.
                source.clearSecrets()
                OneSayHttpResponse(
                    200,
                    emptyMap(),
                    guestJoinResponseJson(token = jwt, rejoinSecret = "must_never_leak_000000000000000000000000000").toByteArray(),
                )
            },
        )

        val err = runCatching { source.fetch() }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.cancelled", err?.errorType)
        assertTrue(source.isCleared)
        assertFalse(source.hasCachedRejoinSecret)
    }

    @Test
    fun `delegated Authenticated mode does not auto-retry 202 and Guest consent helpers advance state machine`() = runTest {
        var delegatedCalls = 0
        val delegatedSource = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Authenticated(
                tokenProvider = { "user-access-token" },
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
                delegationId = "dlg_00000000000000000000000000",
                initialIdempotencyKey = "test-deleg-00000001",
            ),
            transport = OneSayHttpTransport {
                delegatedCalls += 1
                OneSayHttpResponse(
                    202,
                    emptyMap(),
                    """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":100}}""".toByteArray(),
                )
            },
        )
        val delegErr = runCatching { delegatedSource.fetch() }.exceptionOrNull() as? OneSayException
        assertEquals(202, delegErr?.httpStatus)
        assertEquals(true, delegErr?.isRetryable)
        assertEquals(1, delegatedCalls, "Delegated 202 must never auto-retry with derived keys")

        // Guest consent grant & withdraw via OneSayTokenSourceCore
        val consentMachine = OneSayConsentStateMachine()
        val jwt = buildTestJwt("""{"sub":"guest-consent","attributes":{"onesay.consent.content_delivery":"denied","onesay.consent.epoch":"1"}}""")
        val guestSource = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Guest(
                joinSecret = "join_secret_0000000000000000000000000000000",
                displayName = "Consent Guest",
            ),
            transport = OneSayHttpTransport { req ->
                val payload = when {
                    req.url.endsWith("/agent-calls/join") -> guestJoinResponseJson(
                        token = jwt,
                        consentState = "denied",
                        consentEpoch = 1L,
                    )
                    req.url.endsWith("/visitor-consent/grant") -> """
                        {"data":{"visitor_content_consent_id":"vcc_00000000000000000000000000","room_id":"room_00000000000000000000000000","purpose":"conversation.content_delivery","state":"granted","consent_epoch":2,"updated_at":"2026-12-08T12:00:00Z"}}
                    """.trimIndent()
                    else -> {
                        val bodyObj = Json.parseToJsonElement(req.body!!.toString(Charsets.UTF_8)).jsonObject
                        assertFalse(bodyObj.containsKey("notice_version"))
                        """
                            {"data":{"visitor_content_consent_id":"vcc_00000000000000000000000000","room_id":"room_00000000000000000000000000","purpose":"conversation.content_delivery","state":"withdrawn","consent_epoch":2,"updated_at":"2026-12-08T12:00:05Z"}}
                        """.trimIndent()
                    }
                }
                OneSayHttpResponse(200, emptyMap(), payload.toByteArray(Charsets.UTF_8))
            },
            consentStateMachine = consentMachine,
        )

        guestSource.fetch()
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.DENIED, 1L, true), consentMachine.current)
        guestSource.grantVisitorContentConsent(noticeVersion = "v1")
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.GRANTED, 2L, true), consentMachine.current)
        guestSource.withdrawVisitorContentConsent()
        assertEquals(OneSayConsentSnapshot(VisitorContentConsentState.WITHDRAWN, 2L, true), consentMachine.current)
    }

    @Test
    fun `enforces strict 64 KiB cap on RTC admission responses`() = kotlinx.coroutines.runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/agent-calls/join") { exchange ->
            val oversized = ByteArray(65_537) { 'x'.code.toByte() }
            exchange.sendResponseHeaders(200, oversized.size.toLong())
            exchange.responseBody.use { it.write(oversized) }
        }
        server.start()
        try {
            val source = OneSayTokenSourceCore(
                config = OneSayTokenSourceConfig.Guest(
                    environment = OneSayEnvironment.Custom("http://127.0.0.1:${server.address.port}"),
                    joinSecret = "join_secret_0000000000000000000000000000000",
                    displayName = "Cap Guest",
                ),
                transport = JvmHttpUrlConnectionTransport(),
            )
            val err = runCatching { source.fetch() }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.response_too_large", err?.errorType)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `Guest transient first-join failure preserves initial visitor_content_consent on retry and rejects malformed server payloads`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        val jwt = buildTestJwt("""{"sub":"guest-retry","attributes":{"onesay.consent.content_delivery":"granted","onesay.consent.epoch":"1"}}""")
        var attempt = 0

        val retryingSource = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Guest(
                joinSecret = "join_secret_0000000000000000000000000000000",
                displayName = "Retry Guest",
                visitorContentConsent = VisitorContentConsentDecisionInput(decision = "granted", noticeVersion = "v1"),
                initialIdempotencyKey = "test-guest-retry-001",
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                attempt += 1
                if (attempt == 1) {
                    throw OneSayException.networkUnavailable("transient socket drop")
                }
                OneSayHttpResponse(200, emptyMap(), guestJoinResponseJson(token = jwt).toByteArray(Charsets.UTF_8))
            },
        )

        val firstErr = runCatching { retryingSource.fetch(isRejoin = false) }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.network", firstErr?.errorType)

        // Second attempt after transient failure MUST still include visitor_content_consent!
        val joined = retryingSource.fetch(isRejoin = false)
        assertEquals(jwt, joined.participantToken)
        assertEquals(2, requests.size)
        val retryBody = Json.parseToJsonElement(requests[1].body!!.toString(Charsets.UTF_8)).jsonObject
        assertTrue(retryBody.containsKey("visitor_content_consent"), "Retry after failed first join must still carry visitor_content_consent")

        // Reject empty or malformed rejoin_secret, invalid state, wrong service_kind, and empty-userinfo wss://@host
        val badPayloads = listOf(
            guestJoinResponseJson(token = jwt, rejoinSecret = ""),
            guestJoinResponseJson(token = jwt, rejoinSecret = "short-bad-rejoin"),
            guestJoinResponseJson(token = jwt).replace("\"state\": \"prepared\"", "\"state\": \"revoked\""),
            guestJoinResponseJson(token = jwt).replace("\"service_kind\": \"livekit\"", "\"service_kind\": \"other\""),
            guestJoinResponseJson(token = jwt).replace("wss://realtime.onesay.com", "wss://@realtime.onesay.com"),
        )
        for (payload in badPayloads) {
            val badSource = OneSayTokenSourceCore(
                config = OneSayTokenSourceConfig.Guest(
                    joinSecret = "join_secret_0000000000000000000000000000000",
                    displayName = "Invalid Payload Guest",
                ),
                transport = OneSayHttpTransport { OneSayHttpResponse(200, emptyMap(), payload.toByteArray(Charsets.UTF_8)) },
            )
            val err = runCatching { badSource.fetch() }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.response_invalid", err?.errorType, "Malformed guest payload must fail closed")
        }
    }

    @Test
    fun `Authenticated and Device modes reject invalid 202 preparing payloads and mismatched Device connection metadata`() = runTest {
        val jwt = buildTestJwt("""{"sub":"usr-2"}""")

        // Authenticated 202 with non-preparing state or retry_after_ms == 0 rejected fail-closed
        for (body202 in listOf(
            """{"data":{"room_id":"room_00000000000000000000000000","state":"failed","retry_after_ms":100}}""",
            """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":0}}""",
        )) {
            val authSrc = OneSayTokenSourceCore(
                config = OneSayTokenSourceConfig.Authenticated(
                    tokenProvider = { "user-access-token" },
                    roomId = "room_00000000000000000000000000",
                    appSessionId = "appsess_00000000000000000000000000",
                ),
                transport = OneSayHttpTransport { OneSayHttpResponse(202, emptyMap(), body202.toByteArray()) },
                delayProvider = {},
            )
            val err = runCatching { authSrc.fetch() }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.response_invalid", err?.errorType)
        }

        // Device 202 with invalid state/retry_after_ms rejected fail-closed
        val devBad202 = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Device(
                tokenProvider = { "device-bearer-token" },
                deviceId = "dev_00000000000000000000000000",
                agentProfile = "call",
            ),
            transport = OneSayHttpTransport {
                OneSayHttpResponse(
                    202,
                    emptyMap(),
                    """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":0}}""".toByteArray(),
                )
            },
            delayProvider = {},
        )
        assertEquals("sdk.response_invalid", (runCatching { devBad202.fetch() }.exceptionOrNull() as? OneSayException)?.errorType)

        // Device 201 with mismatched connection.room_id rejected fail-closed
        val devMismatchedConn = OneSayTokenSourceCore(
            config = OneSayTokenSourceConfig.Device(
                tokenProvider = { "device-bearer-token" },
                deviceId = "dev_00000000000000000000000000",
                agentProfile = "call",
            ),
            transport = OneSayHttpTransport {
                val payload = """
                    {
                      "data": {
                        "room_id": "room_00000000000000000000000000",
                        "app_session_id": "appsess_00000000000000000000000000",
                        "connection": {
                          "connection_id": "conn_00000000000000000000000000",
                          "room_id": "room_other_mismatch",
                          "participant_id": "part_00000000000000000000000000",
                          "app_session_id": "appsess_00000000000000000000000000",
                          "service_kind": "livekit",
                          "connection_generation": 1,
                          "state": "prepared",
                          "expires_at": "2026-12-08T13:00:00Z",
                          "connection_material": {
                            "type": "livekit.v1",
                            "server_url": "wss://realtime.onesay.com",
                            "access_token": "$jwt",
                            "expires_at": "2026-12-08T13:00:00Z"
                          },
                          "capabilities": {"audio": true, "data_packets": true, "data_tracks": true, "e2ee": false}
                        }
                      }
                    }
                """.trimIndent()
                OneSayHttpResponse(201, emptyMap(), payload.toByteArray(Charsets.UTF_8))
            },
        )
        assertEquals("sdk.response_invalid", (runCatching { devMismatchedConn.fetch() }.exceptionOrNull() as? OneSayException)?.errorType)
    }
}
