package com.onesay.sdk.control

import com.onesay.sdk.control.generated.AgentCallJoinRequest
import com.onesay.sdk.control.generated.DeviceAgentCallStartRequest
import com.onesay.sdk.control.generated.OneSayContractProtocol
import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.OneSayOperationId
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import com.onesay.sdk.control.generated.RTCConnectionCreateRequest
import com.onesay.sdk.control.generated.VisitorConsentWithdrawRequest
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress

class OneSayControlClientTest {

    private fun fakeServerKey(env: String): String = listOf("osp", env, "0123456789abcdef").joinToString("_")

    @Test
    fun `rejects osp server API keys at construction time and on token provider return`() = runTest {
        for (envTag in listOf("live", "dev", "test", "custom")) {
            val badKey = fakeServerKey(envTag)
            val exStatic = assertThrows(OneSayException::class.java) {
                OneSayAuthConfig.StaticBearer(badKey)
            }
            assertEquals(OneSayErrorCode.TOKEN_INVALID, exStatic.errorCode)
            assertEquals("sdk.credential_rejected", exStatic.errorType)

            val exDevice = assertThrows(OneSayException::class.java) {
                OneSayAuthConfig.DeviceStaticBearer(badKey)
            }
            assertEquals(OneSayErrorCode.TOKEN_INVALID, exDevice.errorCode)
        }

        var transportCalled = false
        val client = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.Bearer { fakeServerKey("live") },
            ),
            transport = OneSayHttpTransport {
                transportCalled = true
                OneSayHttpResponse(200, emptyMap(), "{}".toByteArray())
            },
        )

        val err = runCatching {
            client.execute(OneSayOperationId.GET_CURRENT_USER)
        }.exceptionOrNull() as? OneSayException

        assertEquals(OneSayErrorCode.TOKEN_INVALID, err?.errorCode)
        assertFalse(transportCalled, "Transport must never be called when tokenProvider returns an osp_* key")
    }

    @Test
    fun `decodes structured OneSayErrorEnvelope preserving requestId, retryAfterMs, and retryability`() = runTest {
        val errorBody = """
            {
              "error": {
                "code": "rate_limited",
                "message": "Too many requests",
                "type": "quota_rate",
                "request_id": "req_00000000000000000000000000",
                "retryable": true,
                "details": { "scope": "rtc" }
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val client = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.StaticBearer("user-short-lived-token")),
            transport = OneSayHttpTransport {
                OneSayHttpResponse(
                    statusCode = 429,
                    headers = mapOf(
                        OneSaySpecMetadata.REQUEST_ID_HEADER to "req_header_fallback",
                        "Retry-After" to "5",
                    ),
                    body = errorBody,
                )
            },
        )

        val thrown = runCatching {
            client.getRTCConnection("conn_00000000000000000000000000")
        }.exceptionOrNull() as? OneSayException

        assertEquals(OneSayErrorCode.RATE_LIMITED, thrown?.errorCode)
        assertEquals(429, thrown?.httpStatus)
        assertEquals("req_00000000000000000000000000", thrown?.requestId)
        assertEquals(5_000L, thrown?.retryAfterMs)
        assertEquals(true, thrown?.isRetryable)
        assertEquals("rtc", thrown?.details?.get("scope")?.toString()?.trim('"'))

        // Fallback to X-OneSay-Request-ID header on non-JSON 503.
        val fallbackClient = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.StaticBearer("user-short-lived-token")),
            transport = OneSayHttpTransport {
                OneSayHttpResponse(
                    statusCode = 503,
                    headers = mapOf(
                        OneSaySpecMetadata.REQUEST_ID_HEADER to "req_header_only_503",
                        "Retry-After" to "12",
                    ),
                    body = "upstream unavailable".toByteArray(Charsets.UTF_8),
                )
            },
        )
        val fallbackErr = runCatching {
            fallbackClient.getRTCConnection("conn_00000000000000000000000000")
        }.exceptionOrNull() as? OneSayException

        assertEquals(OneSayErrorCode.SERVICE_UNAVAILABLE, fallbackErr?.errorCode)
        assertEquals("req_header_only_503", fallbackErr?.requestId)
        assertEquals(12_000L, fallbackErr?.retryAfterMs)
        assertEquals(true, fallbackErr?.isRetryable)

        // Far-future RFC 1123 HTTP-date Retry-After is capped at 3,600,000 ms (1 hour).
        val cappedMs = OneSayException.parseRetryAfterMs(
            rawHeader = "Wed, 08 Dec 2027 12:00:00 GMT",
            nowMillis = 1_796_731_200_000L,
        )
        assertEquals(3_600_000L, cappedMs)
    }

    @Test
    fun `never sends OneSay-Registry-Digest on Device principal operations`() = runTest {
        val captured = mutableListOf<OneSayHttpRequest>()
        val client = OneSayControlClient(
            config = OneSayControlConfig(
                environment = OneSayEnvironment.Production,
                auth = OneSayAuthConfig.DeviceStaticBearer("device-short-lived-token"),
                contractProtocol = OneSayContractProtocol.V6,
            ),
            transport = OneSayHttpTransport { req ->
                captured.add(req)
                val body = if (req.method.name == "GET") {
                    """{"data":[{"id":"call_1","state":"ended","room_id":"room_00000000000000000000000000","end_reason":"budget_exceeded"}]}"""
                } else {
                    """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":250}}"""
                }
                OneSayHttpResponse(if (req.method.name == "GET") 200 else 202, emptyMap(), body.toByteArray())
            },
        )

        val outcome = client.startDeviceAgentCall(
            deviceId = "dev_00000000000000000000000000",
            request = DeviceAgentCallStartRequest(agentProfile = "call"),
            idempotencyKey = "dev-start-key-0001",
        )
        assertTrue(outcome is DeviceAgentCallStartOutcome.Preparing)

        val calls = client.getDeviceAgentCall("dev_00000000000000000000000000")
        assertEquals("budget_exceeded", calls.data.single().endReason)

        assertEquals(2, captured.size)
        for (req in captured) {
            assertNull(
                req.headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
                "Device principal operation ${req.url} must NEVER send OneSay-Registry-Digest",
            )
            assertEquals("Bearer device-short-lived-token", req.headers["Authorization"])
        }
    }

    @Test
    fun `withdrawVisitorContentConsent sends zero notice_version and zero Authorization header`() = runTest {
        var lastRequest: OneSayHttpRequest? = null
        val client = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.Anonymous),
            transport = OneSayHttpTransport { req ->
                lastRequest = req
                val body = """
                    {
                      "data": {
                        "visitor_content_consent_id": "vcc_00000000000000000000000000",
                        "room_id": "room_00000000000000000000000000",
                        "agent_call_link_id": "acl_00000000000000000000000000",
                        "purpose": "conversation.content_delivery",
                        "state": "withdrawn",
                        "consent_epoch": 2,
                        "notice_version": null,
                        "granted_at": null,
                        "withdrawn_at": "2026-12-08T12:00:00Z",
                        "updated_at": "2026-12-08T12:00:00Z"
                      }
                    }
                """.trimIndent()
                OneSayHttpResponse(200, emptyMap(), body.toByteArray(Charsets.UTF_8))
            },
        )

        val response = client.withdrawVisitorContentConsent(
            request = VisitorConsentWithdrawRequest(
                joinSecret = "join_secret_value_0000000000000000000000000",
                rejoinSecret = "rejoin_secret_val_0000000000000000000000000",
            ),
            idempotencyKey = "test-withdraw-000001",
        )
        assertEquals(2L, response.data.consentEpoch)
        val req = lastRequest!!
        assertNull(req.headers["Authorization"], "Anonymous visitor consent must not send Authorization")
        assertEquals(OneSayContractProtocol.V6.registryDigest, req.headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER])
        val parsedBody: JsonObject = Json.parseToJsonElement(req.body!!.toString(Charsets.UTF_8)).jsonObject
        assertEquals(setOf("join_secret", "rejoin_secret"), parsedBody.keys)
        assertFalse(parsedBody.containsKey("notice_version"))
    }

    @Test
    fun `createRTCConnection sends canonical headers including delegation and handles 202 preparing`() = runTest {
        var captured: OneSayHttpRequest? = null
        val client = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.StaticBearer("user-token-short"),
                contractProtocol = OneSayContractProtocol.V6,
            ),
            transport = OneSayHttpTransport { req ->
                captured = req
                OneSayHttpResponse(
                    statusCode = 202,
                    headers = mapOf(OneSaySpecMetadata.REQUEST_ID_HEADER to "req_202_check"),
                    body = """{"data":{"room_id":"room_00000000000000000000000000","state":"preparing","retry_after_ms":300}}""".toByteArray(),
                )
            },
        )

        val outcome = client.createRTCConnection(
            request = RTCConnectionCreateRequest(
                roomId = "room_00000000000000000000000000",
                appSessionId = "appsess_00000000000000000000000000",
            ),
            idempotencyKey = "rtc-create-key-0001",
            delegationId = "dlg_00000000000000000000000000",
        )

        assertTrue(outcome is RTCConnectionCreateOutcome.Preparing)
        val req = captured!!
        assertEquals("https://api.onesay.com/v1/rtc/connections", req.url)
        assertEquals("Bearer user-token-short", req.headers["Authorization"])
        assertEquals("rtc-create-key-0001", req.headers[OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER])
        assertEquals("dlg_00000000000000000000000000", req.headers[OneSaySpecMetadata.DELEGATION_ID_HEADER])
        assertEquals(OneSayContractProtocol.V6.registryDigest, req.headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER])
        assertEquals(OneSayHttpTransport.DEFAULT_RTC_MAX_RESPONSE_BYTES, req.maxResponseBytes)
    }

    @Test
    fun `no request for an encrypted Room connection leaves the client, typed or generic, and no token is asked for`() = runTest {
        val requests = mutableListOf<OneSayHttpRequest>()
        var tokenProviderCalls = 0
        val client = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.Bearer {
                    tokenProviderCalls += 1
                    "user-token-short"
                },
            ),
            transport = OneSayHttpTransport { req ->
                requests.add(req)
                OneSayHttpResponse(statusCode = 500, headers = emptyMap(), body = ByteArray(0))
            },
        )
        assertFalse(OneSayE2ee.isSupported, "this release does not support E2EE media calls")

        val typed = runCatching {
            client.createRTCConnection(
                request = RTCConnectionCreateRequest(
                    roomId = "room_00000000000000000000000000",
                    appSessionId = "appsess_00000000000000000000000000",
                    mediaEncryption = "e2ee",
                ),
                idempotencyKey = "rtc-e2ee-request-key-0001",
            )
        }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.rtc_encryption", typed?.errorType)
        assertEquals(false, typed?.isRetryable)

        // The generic operation methods take any body; any value but "none" asks for encryption.
        for (value in listOf("\"e2ee\"", "\"E2EE\"", "true")) {
            val body = Json.parseToJsonElement(
                """{"room_id":"room_00000000000000000000000000","app_session_id":"appsess_00000000000000000000000000","media_encryption":$value}""",
            )
            val generic = runCatching {
                client.execute(operation = OneSayOperationId.CREATE_RTC_CONNECTION, body = body, idempotencyKey = "rtc-e2ee-request-key-0002")
            }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.rtc_encryption", generic?.errorType, "execute with media_encryption=$value")
            val genericJson = runCatching {
                client.executeJson(operation = OneSayOperationId.CREATE_RTC_CONNECTION, body = body, idempotencyKey = "rtc-e2ee-request-key-0003")
            }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.rtc_encryption", genericJson?.errorType, "executeJson with media_encryption=$value")
        }

        assertEquals(0, requests.size, "a request for an encrypted connection must not be sent")
        assertEquals(0, tokenProviderCalls, "a request for an encrypted connection must not ask for a token")

        // Without encryption the request goes out as before: absent, null and "none" all pass the gate.
        for (value in listOf(null, "null", "\"none\"")) {
            val field = if (value == null) "" else ""","media_encryption":$value"""
            val body = Json.parseToJsonElement(
                """{"room_id":"room_00000000000000000000000000","app_session_id":"appsess_00000000000000000000000000"$field}""",
            )
            val sent = runCatching {
                client.execute(operation = OneSayOperationId.CREATE_RTC_CONNECTION, body = body, idempotencyKey = "rtc-plain-request-key-0001")
            }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.http_transient", sent?.errorType, "media_encryption=$value reaches the transport (which answers 500 here)")
        }
        assertEquals(3, requests.size)
    }

    @Test
    fun `attaches OneSay-Registry-Digest ONLY on ContractProtocolDeclarationOperations with served protocols`() = runTest {
        val captured = mutableListOf<Pair<String, Map<String, String>>>()
        val client = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.StaticBearer("user-token-short"),
                contractProtocol = OneSayContractProtocol.V6,
            ),
            transport = OneSayHttpTransport { req ->
                captured.add(req.url to req.headers)
                val body = when {
                    req.url.contains("/media-keys") -> """{"data":{"connection_id":"conn_00000000000000000000000000","connection_generation":1,"media_encryption":"e2ee","root_version":"v1","issued_at":"2026-12-08T12:00:00Z","expires_at":"2026-12-08T12:00:30Z","receivers":[]}}"""
                    req.url.contains("/rtc/connections/") -> """{"data":{"connection_id":"conn_00000000000000000000000000","room_id":"room_00000000000000000000000000","participant_id":"part_00000000000000000000000000","app_session_id":"appsess_00000000000000000000000000","service_kind":"livekit","connection_generation":1,"state":"active","expires_at":"2026-12-08T13:00:00Z","capabilities":{"audio":true,"data_packets":true,"data_tracks":true,"e2ee":false}}}"""
                    else -> """{"data":{}}"""
                }
                OneSayHttpResponse(200, emptyMap(), body.toByteArray(Charsets.UTF_8))
            },
        )

        // Operations NOT in ContractProtocolDeclarationOperations MUST omit OneSay-Registry-Digest even under V6!
        client.getRTCConnection("conn_00000000000000000000000000")
        client.revokeRTCConnection("conn_00000000000000000000000000", idempotencyKey = "revoke-key-00001")
        client.execute(OneSayOperationId.GET_CURRENT_USER)
        client.execute(
            OneSayOperationId.CREATE_ROOM,
            body = Json.parseToJsonElement("""{"environment_id":"penv_00000000000000000000000000"}"""),
            idempotencyKey = "create-room-0001",
        )
        client.execute(
            OneSayOperationId.GET_OWN_DEVICE_CONFIGURATION,
            pathParams = mapOf("device_id" to "dev_00000000000000000000000000"),
        )
        client.execute(
            OneSayOperationId.PUBLISH_DEVICE_RPC_METHODS,
            pathParams = mapOf("device_id" to "dev_00000000000000000000000000"),
            body = Json.parseToJsonElement("""{"methods":[]}"""),
            idempotencyKey = "rpc-methods-0001",
        )

        assertEquals(6, captured.size)
        for ((url, headers) in captured) {
            assertNull(
                headers[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
                "Operation $url must NOT carry OneSay-Registry-Digest",
            )
        }

        // getRTCMediaKeys admits OneSay-Registry-Digest (Protocol 7 generation view declaration).
        client.getRTCMediaKeys("conn_00000000000000000000000000")
        assertEquals(
            OneSayContractProtocol.V6.registryDigest,
            captured.last().second[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
        )

        // listDevices admits OneSay-Registry-Digest too (call_setup, Contract Protocol 11).
        client.execute(OneSayOperationId.LIST_DEVICES, query = mapOf("environment_id" to "penv_00000000000000000000000000"))
        assertEquals(
            OneSayContractProtocol.V6.registryDigest,
            captured.last().second[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
        )

        // An unserved protocol (the newest one, provisional: V8 while V5, V6 and V7 are served) MUST also omit
        // OneSay-Registry-Digest even on declaring operations.
        val unservedProtocol = OneSayContractProtocol.entries.last { !it.served }
        val v7Client = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.StaticBearer("user-token-short"),
                contractProtocol = unservedProtocol,
            ),
            transport = OneSayHttpTransport { req ->
                captured.add(req.url to req.headers)
                OneSayHttpResponse(200, emptyMap(), """{"data":{}}""".toByteArray(Charsets.UTF_8))
            },
        )
        v7Client.execute(
            OneSayOperationId.CREATE_RTC_CONNECTION,
            body = Json.parseToJsonElement("""{"room_id":"room_00000000000000000000000000","app_session_id":"appsess_00000000000000000000000000"}"""),
            idempotencyKey = "v7-rtc-key-00001",
        )
        assertNull(captured.last().second[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER])

        // Operations requiring served minimum protocol >= 6 fall back to served V6 when configured with an unserved protocol.
        val v7ConsentClient = OneSayControlClient(
            config = OneSayControlConfig(
                auth = OneSayAuthConfig.Anonymous,
                contractProtocol = unservedProtocol,
            ),
            transport = OneSayHttpTransport { req ->
                captured.add(req.url to req.headers)
                val body = """{"data":{"visitor_content_consent_id":"vcc_00000000000000000000000000","room_id":"room_00000000000000000000000000","purpose":"conversation.content_delivery","state":"withdrawn","consent_epoch":2,"updated_at":"2026-12-08T12:00:00Z"}}"""
                OneSayHttpResponse(200, emptyMap(), body.toByteArray(Charsets.UTF_8))
            },
        )
        v7ConsentClient.withdrawVisitorContentConsent(
            request = VisitorConsentWithdrawRequest(
                joinSecret = "join_secret_value_0000000000000000000000000",
                rejoinSecret = "rejoin_secret_val_0000000000000000000000000",
            ),
            idempotencyKey = "v7-withdraw-0001",
        )
        assertEquals(
            OneSayContractProtocol.V6.registryDigest,
            captured.last().second[OneSaySpecMetadata.REGISTRY_DIGEST_HEADER],
        )
    }

    @Test
    fun `response decoding errors carry no response text and no chained cause`() = runTest {
        // Media key material (a public test vector) in a malformed getRTCMediaKeys response. kotlinx.serialization's
        // decoding exception message ends with "JSON input: ..." (the whole input below 200 characters), so it must
        // not surface.
        val material = "SSVWP9wWLhNpDCF/+UuH3fomGgcWybftN6bqajUClKg="
        val malformedBodies = listOf(
            """{"data":{"receivers":[{"publisher_identity":"aaaa","current_key":{"key":"$material","key_generation":"x"}}]}}""",
            """{"data":{"receivers":[{"current_key":{"key":"$material"""",
        )
        for (body in malformedBodies) {
            val client = OneSayControlClient(
                config = OneSayControlConfig(auth = OneSayAuthConfig.StaticBearer("user-short-lived-token")),
                transport = OneSayHttpTransport {
                    OneSayHttpResponse(200, mapOf(OneSaySpecMetadata.REQUEST_ID_HEADER to "req_decode"), body.toByteArray(Charsets.UTF_8))
                },
            )
            val thrown = runCatching {
                client.getRTCMediaKeys("conn_00000000000000000000000000")
            }.exceptionOrNull() as? OneSayException

            assertEquals("sdk.response_invalid", thrown?.errorType, body)
            assertEquals(OneSayErrorCode.MESSAGE_INVALID, thrown?.errorCode)
            assertEquals("req_decode", thrown?.requestId)
            assertFalse(thrown?.isRetryable ?: true)
            assertNull(thrown?.cause, "no chained cause carrying the response text")
            val message = thrown?.message.orEmpty()
            assertTrue(message.startsWith("Failed to decode Control API response ("), message)
            assertFalse(message.contains("JSON input"), message)
            for (start in 0..material.length - 8) {
                assertFalse(message.contains(material.substring(start, start + 8)), message)
            }
        }

        // Canonicalization refuses malformed caller JSON without quoting it.
        val canonical = assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encodeJsonString("""{"value":"$material",""")
        }
        assertFalse(canonical.message.contains(material.substring(0, 8)), canonical.message)
        assertNull(canonical.cause)
    }

    @Test
    fun `rejects extraHeaders overriding reserved headers, Bearer osp keys, and query or empty-userinfo base URLs`() = runTest {
        // Case-insensitive Bearer osp_* prefix rejected on construction
        val bearerOsp = "bEaReR ${fakeServerKey("live")}"
        val bearerErr = assertThrows(OneSayException::class.java) {
            OneSayAuthConfig.StaticBearer(bearerOsp)
        }
        assertEquals(OneSayErrorCode.TOKEN_INVALID, bearerErr.errorCode)

        // Base URL with query or empty userinfo rejected on construction
        assertThrows(OneSayException::class.java) {
            OneSayControlConfig(environment = OneSayEnvironment.Custom("https://api.onesay.com?debug=1"))
        }
        assertThrows(OneSayException::class.java) {
            OneSayControlConfig(environment = OneSayEnvironment.Custom("https://@api.onesay.com"))
        }

        var transportCalled = false
        val anonClient = OneSayControlClient(
            config = OneSayControlConfig(auth = OneSayAuthConfig.Anonymous),
            transport = OneSayHttpTransport {
                transportCalled = true
                OneSayHttpResponse(200, emptyMap(), """{"data":{}}""".toByteArray())
            },
        )

        // extraHeaders with Authorization: Bearer osp_* rejected fail-closed as forbiddenCredential
        val authOspErr = runCatching {
            anonClient.execute(
                OneSayOperationId.JOIN_AGENT_CALL,
                body = Json.parseToJsonElement("""{"join_secret":"s","display_name":"d"}"""),
                idempotencyKey = "extra-auth-00001",
                extraHeaders = mapOf("authorization" to "Bearer ${fakeServerKey("live")}"),
            )
        }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.credential_rejected", authOspErr?.errorType)

        // extraHeaders injecting Authorization on ANONYMOUS operation rejected
        val authAnonErr = runCatching {
            anonClient.execute(
                OneSayOperationId.JOIN_AGENT_CALL,
                body = Json.parseToJsonElement("""{"join_secret":"s","display_name":"d"}"""),
                idempotencyKey = "extra-auth-00002",
                extraHeaders = mapOf("Authorization" to "Bearer normal-token"),
            )
        }.exceptionOrNull() as? OneSayException
        assertEquals("sdk.invalid_argument", authAnonErr?.errorType)

        // extraHeaders overriding Idempotency-Key, OneSay-Registry-Digest, OneSay-Delegation-Id rejected
        for (reserved in listOf("idempotency-key", "OneSay-Registry-Digest", "onesay-delegation-id")) {
            val err = runCatching {
                anonClient.execute(
                    OneSayOperationId.JOIN_AGENT_CALL,
                    body = Json.parseToJsonElement("""{"join_secret":"s","display_name":"d"}"""),
                    idempotencyKey = "extra-res-000001",
                    extraHeaders = mapOf(reserved to "tampered"),
                )
            }.exceptionOrNull() as? OneSayException
            assertEquals("sdk.invalid_argument", err?.errorType, "Reserved header '$reserved' must be rejected")
        }
        assertFalse(transportCalled, "Transport must never run when extraHeaders fails validation")
    }

    @Test
    fun `JvmHttpUrlConnectionTransport enforces bounded byte cap and coroutine cancellation on loopback HTTP`() = kotlinx.coroutines.runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/agent-calls/join") { exchange ->
            val oversized = ByteArray(65_537) { 'a'.code.toByte() }
            exchange.responseHeaders.add(OneSaySpecMetadata.REQUEST_ID_HEADER, "req_oversized_64k")
            exchange.sendResponseHeaders(200, oversized.size.toLong())
            exchange.responseBody.use { it.write(oversized) }
        }
        server.createContext("/v1/slow") { exchange ->
            try {
                Thread.sleep(5_000)
                val ok = "{}".toByteArray()
                exchange.sendResponseHeaders(200, ok.size.toLong())
                exchange.responseBody.use { it.write(ok) }
            } catch (_: Throwable) {
                // Expected when client disconnects on cancellation
            }
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = OneSayControlClient(
                config = OneSayControlConfig(
                    environment = OneSayEnvironment.Custom(baseUrl),
                    auth = OneSayAuthConfig.Anonymous,
                ),
                transport = JvmHttpUrlConnectionTransport(),
            )

            // 64 KiB cap enforced on joinAgentCall
            val tooLargeErr = runCatching {
                client.joinAgentCall(
                    AgentCallJoinRequest(
                        joinSecret = "join_secret_value_0000000000000000000000000",
                        displayName = "Test Guest",
                    ),
                    idempotencyKey = "guest-cap-check-01",
                )
            }.exceptionOrNull() as? OneSayException

            assertEquals("sdk.response_too_large", tooLargeErr?.errorType)
            assertEquals("req_oversized_64k", tooLargeErr?.requestId)

            // Coroutine cancellation interrupts in-flight slow HTTP call promptly
            val transport = JvmHttpUrlConnectionTransport()
            val startMs = System.nanoTime() / 1_000_000L
            val job = launch {
                transport.execute(
                    OneSayHttpRequest(
                        method = com.onesay.sdk.control.generated.OneSayHttpMethod.GET,
                        url = "$baseUrl/v1/slow",
                        timeoutMs = 10_000L,
                    ),
                )
            }
            delay(100)
            job.cancel(CancellationException("user cancelled"))
            job.join()
            val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
            assertTrue(elapsedMs < 2_500L, "Cancelled HTTP call took too long: ${elapsedMs}ms")
        } finally {
            server.stop(0)
        }
    }
}
