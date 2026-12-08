package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSayErrorCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URI
import java.net.URLDecoder

data class ParsedPairingQr(
    val userCode: String,
    val formattedCode: String,
    val host: String,
    val path: String,
)

/**
 * RFC 8628 hardware companion pairing helpers for mobile apps:
 * - Strict 6-character Crockford Base32 user-code normalization and validation (`O->0`, `I/L->1`, rejects `U`).
 * - Strict QR URL parsing supporting `/pair?code=...` and `/cloud/pair/?code=...` across any regional HTTPS host
 *   (or loopback HTTP for local development), rejecting duplicate `?code=` parameters and non-HTTPS hosts.
 * - Zero-secret response validation ensuring mobile companion payloads never carry device secrets.
 */
object OneSayHardwarePairing {
    const val CODE_LENGTH: Int = 6

    val FORBIDDEN_SECRET_FIELDS: Set<String> = setOf(
        "device_secret",
        "device_code",
        "provisioning_code",
        "secret_hash",
    )

    private val SEPARATOR_CHARS: Set<Char> = setOf(
        ' ', '\t', '\r', '\n', '-', '_', '\u00B7', '\u2022', '\u2027', '\u2219', '\u2013', '\u2014', '\uFF0D',
    )

    private val ALLOWED_QR_PATHS: Set<String> = setOf(
        "/pair",
        "/pair/",
        "/cloud/pair",
        "/cloud/pair/",
    )

    /**
     * Normalizes a 6-character Crockford Base32 pairing code entered by the user or read from a QR link:
     * - Strips whitespace, hyphens, dashes, middle dots, and underscores.
     * - Uppercases ASCII letters.
     * - Maps Crockford visual lookalikes (`O -> 0`, `I -> 1`, `L -> 1`). Never maps `U`.
     */
    fun normalizeUserCode(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch in SEPARATOR_CHARS || ch.isWhitespace()) continue
            val upper = if (ch in 'a'..'z') (ch.code - 32).toChar() else ch
            val mapped = when (upper) {
                'O' -> '0'
                'I', 'L' -> '1'
                else -> upper
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    /**
     * Returns true iff [raw] normalizes to exactly 6 valid Crockford Base32 characters
     * (`[0-9A-HJKMNP-TV-Z]{6}`, explicitly excluding `I`, `L`, `O`, `U`).
     */
    fun isValidUserCode(raw: String): Boolean {
        val normalized = normalizeUserCode(raw)
        if (normalized.length != CODE_LENGTH) return false
        for (ch in normalized) {
            if (!isCrockfordChar(ch)) return false
        }
        return true
    }

    fun requireValidUserCode(raw: String): String {
        val normalized = normalizeUserCode(raw)
        if (normalized.length != CODE_LENGTH || normalized.any { !isCrockfordChar(it) }) {
            throw OneSayException(
                errorCode = OneSayErrorCode.PAIRING_CODE_INVALID,
                message = "Hardware pairing code must be a valid 6-character Crockford Base32 code.",
                errorType = "sdk.pairing_code_invalid",
                httpStatus = null,
                isRetryable = false,
            )
        }
        return normalized
    }

    /** Formats a valid 6-character pairing code as `XXX-XXX` for visual confirmation. */
    fun formatUserCode(raw: String): String {
        val normalized = requireValidUserCode(raw)
        return "${normalized.substring(0, 3)}-${normalized.substring(3, 6)}"
    }

    /**
     * Parses a hardware pairing QR URL such as `https://<host>/pair?code=ABC234` or
     * `https://<host>/cloud/pair/?code=ABC-234`.
     *
     * Enforces:
     * - HTTPS scheme (or plain HTTP strictly for loopback hosts `127.0.0.1`, `localhost`, `[::1]`).
     * - No embedded userinfo (including empty `@`) and no URL fragment (`#...`).
     * - Canonical path (`/pair`, `/pair/`, `/cloud/pair`, or `/cloud/pair/`).
     * - Exactly ONE `code` or `user_code` query parameter in total (duplicates or both are strictly rejected).
     * - Valid 6-character Crockford Base32 code (rejecting `U` and non-Crockford characters).
     */
    fun parsePairingQrUrl(
        rawUrl: String,
        allowedHosts: Set<String>? = null,
    ): ParsedPairingQr {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.length > 2048 || trimmed.any { it.code < 0x20 || it.code == 0x7F }) {
            throw invalidQr("Pairing QR URL is empty or contains control characters.")
        }
        val uri = runCatching { URI(trimmed) }.getOrElse {
            throw invalidQr("Pairing QR URL is malformed.")
        }
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()?.takeIf { it.isNotEmpty() }
            ?: throw invalidQr("Pairing QR URL is missing a host.")
        val schemeOk = scheme == "https" || (scheme == "http" && JvmHttpUrlConnectionTransport.isLoopbackHost(host))
        if (!schemeOk) {
            throw invalidQr("Pairing QR URL must use HTTPS (or loopback HTTP).")
        }
        if (uri.rawUserInfo != null || uri.rawFragment != null) {
            throw invalidQr("Pairing QR URL must not contain userinfo or a fragment.")
        }
        if (allowedHosts != null) {
            val normalizedAllowed = allowedHosts.map { it.trim().lowercase() }.toSet()
            if (host !in normalizedAllowed) {
                throw invalidQr("Pairing QR URL host '$host' is not in the allowed host list.")
            }
        }
        val path = uri.rawPath ?: ""
        if (path !in ALLOWED_QR_PATHS) {
            throw invalidQr("Pairing QR URL path '$path' is not a valid pairing endpoint.")
        }
        val rawQuery = uri.rawQuery?.takeIf { it.isNotEmpty() }
            ?: throw invalidQr("Pairing QR URL is missing the required 'code' query parameter.")

        val codeValues = mutableListOf<String>()
        for (segment in rawQuery.split('&')) {
            if (segment.isEmpty()) continue
            val eqIdx = segment.indexOf('=')
            val rawKey = if (eqIdx >= 0) segment.substring(0, eqIdx) else segment
            val rawVal = if (eqIdx >= 0) segment.substring(eqIdx + 1) else ""
            val decodedKey = decodeQueryComponent(rawKey)
            if (decodedKey == "code" || decodedKey == "user_code") {
                codeValues.add(decodeQueryComponent(rawVal))
            }
        }

        if (codeValues.isEmpty()) {
            throw invalidQr("Pairing QR URL is missing the 'code' or 'user_code' query parameter.")
        }
        if (codeValues.size > 1) {
            throw invalidQr("Pairing QR URL contains duplicate 'code'/'user_code' query parameters.")
        }

        val normalized = requireValidUserCode(codeValues.single())
        return ParsedPairingQr(
            userCode = normalized,
            formattedCode = "${normalized.substring(0, 3)}-${normalized.substring(3, 6)}",
            host = host,
            path = path,
        )
    }

    /**
     * Verifies recursively that a parsed JSON companion response contains zero device-secret fields
     * (`device_secret`, `device_code`, `provisioning_code`, `secret_hash`).
     */
    fun assertNoForbiddenSecretFields(element: JsonElement) {
        when (element) {
            is JsonObject -> {
                for ((key, value) in element) {
                    if (key in FORBIDDEN_SECRET_FIELDS) {
                        throw OneSayException.responseInvalid(
                            "Companion pairing response unexpectedly contained forbidden secret field '$key'.",
                        )
                    }
                    assertNoForbiddenSecretFields(value)
                }
            }
            is JsonArray -> {
                for (item in element) {
                    assertNoForbiddenSecretFields(item)
                }
            }
            else -> Unit
        }
    }

    private fun isCrockfordChar(ch: Char): Boolean =
        (ch in '0'..'9') ||
            (ch in 'A'..'H') ||
            ch == 'J' ||
            ch == 'K' ||
            ch == 'M' ||
            ch == 'N' ||
            (ch in 'P'..'T') ||
            (ch in 'V'..'Z')

    private fun decodeQueryComponent(raw: String): String {
        if (raw.contains('%')) {
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '%') {
                    if (i + 2 >= raw.length || !isHex(raw[i + 1]) || !isHex(raw[i + 2])) {
                        throw invalidQr("Pairing QR URL contains malformed percent encoding.")
                    }
                    i += 3
                } else {
                    i += 1
                }
            }
        }
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrElse {
            throw invalidQr("Pairing QR URL query component could not be decoded.")
        }
    }

    private fun isHex(ch: Char): Boolean =
        (ch in '0'..'9') || (ch in 'a'..'f') || (ch in 'A'..'F')

    private fun invalidQr(message: String): OneSayException =
        OneSayException(
            errorCode = OneSayErrorCode.PAIRING_CODE_INVALID,
            message = message,
            errorType = "sdk.pairing_qr_invalid",
            httpStatus = null,
            isRetryable = false,
        )
}
