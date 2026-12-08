package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSayEnvironment
import com.onesay.sdk.control.generated.OneSayOperationId
import com.onesay.sdk.control.generated.OneSayOperationRegistry
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files

class OneSayControlConformanceTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `canonical JSON matches 100 percent of consent-confirmation-digests golden vectors`() {
        val conformanceDir = resolveOrGenerateConformanceDir()
        if (conformanceDir != null) {
            val file = File(conformanceDir, "consent-digests.json")
            assertTrue(file.isFile, "Missing consent-digests.json in ${conformanceDir.absolutePath}")
            val root = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            val domainPrefix = root.getValue("domain_prefix").jsonPrimitive.content
            val digests = root.getValue("digests").jsonArray
            assertEquals(79, digests.size, "Expected all 79 consent-confirmation-digests golden vectors")

            for (entryEl in digests) {
                val entry = entryEl.jsonObject
                val id = entry.getValue("id").jsonPrimitive.content
                val expectedCanonical = entry.getValue("canonical_json").jsonPrimitive.content
                val expectedSha256 = entry.getValue("sha256").jsonPrimitive.content
                val normalized = entry.getValue("normalized")

                // Round-trip re-encode and SHA-256 digest of every vector's full JSON tree (all 79/79).
                val roundTripCanonical = OneSayCanonicalJson.encodeJsonString(expectedCanonical)
                assertEquals(expectedCanonical, roundTripCanonical, "Canonical JSON round-trip mismatch for vector '$id'")
                assertEquals(
                    expectedSha256,
                    OneSayCanonicalJson.consentActionDigestFromCanonicalJson(roundTripCanonical, domainPrefix),
                    "SHA-256 digest mismatch for vector '$id'",
                )

                // Direct check against `normalized` object across all 79/79 vectors (including `__proto__`).
                val actualCanonical = OneSayCanonicalJson.encode(normalized)
                assertEquals(expectedCanonical, actualCanonical, "Canonical JSON mismatch for vector '$id'")
                val actualSha256 = OneSayCanonicalJson.consentActionDigest(normalized, domainPrefix)
                assertEquals(expectedSha256, actualSha256, "SHA-256 digest mismatch for vector '$id'")
            }

            // Also verify all 79/79 raw `normalized` objects directly from the canonical repository fixture if present.
            val rawFixture = resolveRepoConsentFixture()
            if (rawFixture != null) {
                val rawRoot = json.parseToJsonElement(rawFixture.readText(Charsets.UTF_8)).jsonObject
                val fixtures = rawRoot.getValue("fixtures").jsonObject
                val rawPrefix = fixtures.getValue("domain_prefix").jsonPrimitive.content
                val rawDigests = fixtures.getValue("digests").jsonArray
                assertEquals(79, rawDigests.size, "Expected all 79 raw consent-confirmation-digests vectors")
                for (entryEl in rawDigests) {
                    val entry = entryEl.jsonObject
                    val id = entry.getValue("id").jsonPrimitive.content
                    val expectedCanonical = entry.getValue("canonical_json").jsonPrimitive.content
                    val expectedSha256 = entry.getValue("sha256").jsonPrimitive.content
                    val normalized = entry.getValue("normalized")
                    assertEquals(
                        expectedCanonical,
                        OneSayCanonicalJson.encode(normalized),
                        "Raw normalized canonical JSON mismatch for vector '$id'",
                    )
                    assertEquals(
                        expectedSha256,
                        OneSayCanonicalJson.consentActionDigest(normalized, rawPrefix),
                        "Raw normalized SHA-256 mismatch for vector '$id'",
                    )
                }
            }
        }

        // Always verify UTF-8 byte order (supplementary U+10000 after U+E000), __proto__ key, and HTML/control escapes.
        val obj = JsonObject(
            mapOf(
                "\uD800\uDC00" to JsonPrimitive("\b\t\n\u000C\r\\\""),
                "\uE000" to JsonPrimitive("<&>\u2028\u2029"),
                "__proto__" to JsonPrimitive("ordinary key"),
                "10" to JsonPrimitive("ten"),
                "2" to JsonPrimitive("two"),
            ),
        )
        val encoded = OneSayCanonicalJson.encode(obj)
        assertEquals(
            "{\"10\":\"ten\",\"2\":\"two\",\"__proto__\":\"ordinary key\",\"\uE000\":\"\\u003c\\u0026\\u003e\\u2028\\u2029\",\"\uD800\uDC00\":\"\\b\\t\\n\\f\\r\\\\\\\"\"}",
            encoded,
        )
        assertEquals(64, OneSayCanonicalJson.consentActionDigest(obj).length)
    }

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @Test
    fun `canonical JSON rejects negative numbers, negative zero, floats, and unpaired surrogates`() {
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encodeJsonString("-1")
        }
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encodeJsonString("-0")
        }
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encodeJsonString("1.5")
        }
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encode(kotlinx.serialization.json.JsonUnquotedLiteral("01"))
        }
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encode(kotlinx.serialization.json.JsonUnquotedLiteral("+1"))
        }
        assertThrows(OneSayException::class.java) {
            OneSayCanonicalJson.encode(JsonPrimitive("\uD800"))
        }
    }

    @Test
    fun `http-idempotency matches 100 percent of conformance vectors including trailing newline rejection`() {
        val conformanceDir = resolveOrGenerateConformanceDir()
        if (conformanceDir != null) {
            val file = File(conformanceDir, "http-idempotency.json")
            assertTrue(file.isFile, "Missing http-idempotency.json in ${conformanceDir.absolutePath}")
            val root = json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            val cases: JsonArray = root.getValue("cases").jsonArray
            assertTrue(cases.size >= 18, "Expected at least 18 http-idempotency conformance vectors")

            for (caseEl in cases) {
                val obj = caseEl.jsonObject
                val id = obj.getValue("id").jsonPrimitive.content
                val expectedValid = obj.getValue("valid").jsonPrimitive.boolean
                val valueEl = obj.getValue("value")
                val rawValue: String? = if (valueEl is JsonNull) null else valueEl.jsonPrimitive.content

                assertEquals(
                    expectedValid,
                    OneSayIdempotency.isValid(rawValue),
                    "http-idempotency vector '$id' failed",
                )
            }
        }

        // Explicit standalone checks for Java regex `$` newline pitfall and length boundaries.
        assertTrue(OneSayIdempotency.isValid("AAAAAAAA"))
        assertTrue(OneSayIdempotency.isValid("Z".repeat(255)))
        assertFalse(OneSayIdempotency.isValid("aaaaaaa"))
        assertFalse(OneSayIdempotency.isValid("a".repeat(256)))
        assertFalse(OneSayIdempotency.isValid("original-key\n"))
        assertFalse(OneSayIdempotency.isValid("original-key\r\n"))
        assertFalse(OneSayIdempotency.isValid("original-\u0000-key"))
        assertFalse(OneSayIdempotency.isValid("unicode-\uD83D\uDE00-key"))
        assertTrue(OneSayIdempotency.isValid(OneSayIdempotency.generate()))
        assertEquals("base-key:ready-1", OneSayIdempotency.deriveRoomReadyKey("base-key", 1))
        assertEquals(null, OneSayIdempotency.deriveRoomReadyKey("a".repeat(252), 1))
    }

    @Test
    fun `generated spec exposes canonical operations and configurable default production environment`() {
        assertTrue(OneSaySpecMetadata.OPERATION_COUNT >= 150)
        assertEquals(OneSaySpecMetadata.OPERATION_COUNT, OneSayOperationId.entries.size)
        assertEquals(OneSaySpecMetadata.OPERATION_COUNT, OneSayOperationRegistry.all.size)
        assertEquals("X-OneSay-Request-ID", OneSaySpecMetadata.REQUEST_ID_HEADER)
        assertEquals("Idempotency-Key", OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER)
        assertEquals("OneSay-Delegation-Id", OneSaySpecMetadata.DELEGATION_ID_HEADER)
        assertEquals("OneSay-Registry-Digest", OneSaySpecMetadata.REGISTRY_DIGEST_HEADER)

        for (opId in OneSayOperationId.entries) {
            val descriptor = opId.descriptor
            assertEquals(opId, descriptor.operationId)
            assertEquals(opId, OneSayOperationId.fromWireId(opId.wireId))
            assertNotNull(OneSayOperationRegistry.descriptor(opId.wireId))
            assertTrue(descriptor.path.startsWith("/v1/"), "Path must start with /v1/: ${descriptor.path}")
        }

        assertEquals("https://api.onesay.com", OneSayEnvironment.Production.baseUrl)
        assertEquals("https://api.onesay.com/v1", OneSayEnvironment.Production.apiBaseUrl)
        assertEquals(OneSayEnvironment.Production, OneSayEnvironment.DEFAULT)
        assertEquals("https://regional.invalid", OneSayEnvironment.Custom("https://regional.invalid/v1/").baseUrl)
        assertEquals(OneSayEnvironment.Production, OneSayControlConfig().environment)
    }

    private fun resolveOrGenerateConformanceDir(): File? {
        val explicit = System.getProperty("onesay.conformanceDir") ?: System.getenv("ONESAY_CONFORMANCE_DIR")
        if (!explicit.isNullOrBlank()) {
            val dir = File(explicit)
            assertTrue(dir.isDirectory, "Configured onesay.conformanceDir does not exist: ${dir.absolutePath}")
            return dir
        }

        val projectRoot = File(System.getProperty("onesay.projectRoot") ?: ".").canonicalFile
        val repoRoot = projectRoot.parentFile?.parentFile ?: return null
        val generator = File(repoRoot, "tools").resolve("sdk").resolve("codegen").resolve("generate.mjs")
        if (!generator.isFile) {
            return null
        }

        val outDir = Files.createTempDirectory("onesay-android-conformance-").toFile()
        outDir.deleteOnExit()
        val proc = ProcessBuilder(
            "node",
            generator.absolutePath,
            "--lang",
            "conformance",
            "--out",
            outDir.absolutePath,
            "--root",
            repoRoot.absolutePath,
        )
            .redirectErrorStream(true)
            .start()
        val output = proc.inputStream.bufferedReader(Charsets.UTF_8).readText()
        val exitCode = proc.waitFor()
        assertEquals(0, exitCode, "Conformance bundle generation failed (exit $exitCode): $output")
        return outDir
    }

    private fun resolveRepoConsentFixture(): File? {
        val projectRoot = File(System.getProperty("onesay.projectRoot") ?: ".").canonicalFile
        val repoRoot = projectRoot.parentFile?.parentFile ?: return null
        val fixture = File(repoRoot, "generated").resolve("conformance").resolve("consent").resolve("confirmation.json")
        return fixture.takeIf { it.isFile }
    }
}
