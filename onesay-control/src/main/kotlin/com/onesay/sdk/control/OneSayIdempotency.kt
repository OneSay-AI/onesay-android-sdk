package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSaySpecMetadata
import java.util.UUID

/**
 * Validates and generates HTTP `Idempotency-Key` values conforming strictly to the
 * OneSay OpenAPI `IdempotencyKey` schema (`minLength: 8`, `maxLength: 255`, ASCII `[A-Za-z0-9._:-]+`).
 *
 * Uses explicit per-character ASCII inspection rather than `java.util.regex` `$` anchoring
 * so trailing newlines (`\n`), NUL bytes, and non-ASCII characters are unconditionally rejected.
 */
object OneSayIdempotency {
    const val HEADER_NAME: String = OneSaySpecMetadata.IDEMPOTENCY_KEY_HEADER
    const val MIN_LENGTH: Int = 8
    const val MAX_LENGTH: Int = 255

    fun isValid(value: String?): Boolean {
        if (value == null || value.length < MIN_LENGTH || value.length > MAX_LENGTH) {
            return false
        }
        for (index in value.indices) {
            val ch = value[index]
            val allowed = (ch in 'A'..'Z') ||
                (ch in 'a'..'z') ||
                (ch in '0'..'9') ||
                ch == '.' ||
                ch == '_' ||
                ch == ':' ||
                ch == '-'
            if (!allowed) return false
        }
        return true
    }

    fun requireValid(value: String?): String {
        if (!isValid(value)) {
            throw OneSayException.invalidArgument(
                "Idempotency-Key must be $MIN_LENGTH..$MAX_LENGTH ASCII characters matching [A-Za-z0-9._:-]+.",
                errorType = "sdk.idempotency_invalid",
            )
        }
        return value!!
    }

    fun generate(): String = UUID.randomUUID().toString()

    /**
     * Derives the canonical room-preparation retry key `<baseKey>:ready-<attempt>` for HTTP 202 polling.
     * Returns `null` if `attempt < 1` or the derived key exceeds [MAX_LENGTH].
     */
    fun deriveRoomReadyKey(baseKey: String, attempt: Int): String? {
        if (attempt < 1 || !isValid(baseKey)) return null
        val derived = "$baseKey:ready-$attempt"
        return if (isValid(derived)) derived else null
    }
}
