package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSayErrorCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The gate for end-to-end encrypted (E2EE) media calls.
 *
 * This release does not support E2EE media calls: sender key rotation is not complete in it. The SDK
 * refuses them before anything is admitted, fetched or connected: the Control client sends no request
 * for an encrypted Room connection, the token source refuses `mediaEncryption = "e2ee"`, and the
 * Android key provider cannot be built. The key code stays in the SDK and opens with a later release.
 *
 * Calls without E2EE are supported and are not affected.
 */
object OneSayE2ee {
    /** False in this release: [ensureSupported] throws. */
    val isSupported: Boolean
        get() = false

    /**
     * Throws a non-retryable `sdk.rtc_encryption` [OneSayException] unless [isSupported]. Called
     * before an E2EE Room connection is admitted and before a key provider is built.
     */
    fun ensureSupported() {
        if (!isSupported) {
            throw refusal()
        }
    }

    /**
     * True when a `createRTCConnection` request body asks for an encrypted connection: `media_encryption`
     * is present and is neither `null` nor `"none"`.
     */
    internal fun asksForEncryption(requestBody: ByteArray, json: Json): Boolean {
        val body = runCatching { json.parseToJsonElement(requestBody.toString(Charsets.UTF_8)) }.getOrNull()
        val value = (body as? JsonObject)?.get("media_encryption") ?: return false
        if (value is JsonNull) return false
        return !(value is JsonPrimitive && value.isString && value.content == "none")
    }

    internal fun refusal(): OneSayException = OneSayException(
        errorCode = OneSayErrorCode.RESOURCE_STATE_INVALID,
        message = "End-to-end encrypted media calls are not supported in this release of the OneSay Android SDK. " +
            "Join without mediaEncryption.",
        errorType = "sdk.rtc_encryption",
        httpStatus = null,
        isRetryable = false,
    )
}
