package com.onesay.sdk.control

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.security.MessageDigest

/**
 * Deterministic canonical JSON encoder and SHA-256 digest helper matching OneSay's
 * Consent confirmation canonicalization rules:
 * - Object keys sorted lexicographically by unsigned UTF-8 bytes (not UTF-16 code units).
 * - Compact output with zero extraneous whitespace.
 * - Canonical string escaping including `<`, `>`, `&`, `\u2028`, and `\u2029`.
 * - Non-negative exact integer validation (rejects `-0`, floating-point decimals, and unpaired surrogates).
 */
object OneSayCanonicalJson {
    const val CONSENT_ACTION_DOMAIN_PREFIX: String = "onesay.consent.action.v1\n"

    private val strictParser = Json {
        isLenient = false
        allowSpecialFloatingPointValues = false
    }

    private val hexDigits = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
    )

    fun encode(element: JsonElement): String {
        val sb = StringBuilder()
        writeElement(element, sb)
        return sb.toString()
    }

    fun encodeJsonString(rawJson: String): String {
        // The parser's message quotes the input ("JSON input: ..."), so only its class name is kept.
        val parsed = runCatching { strictParser.parseToJsonElement(rawJson) }.getOrElse { cause ->
            throw OneSayException.invalidArgument(
                "Invalid JSON input for canonicalization (${cause.javaClass.simpleName}).",
            )
        }
        return encode(parsed)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexDigits[v ushr 4]
            out[i * 2 + 1] = hexDigits[v and 0x0F]
        }
        return String(out)
    }

    fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

    fun consentActionDigest(
        element: JsonElement,
        domainPrefix: String = CONSENT_ACTION_DOMAIN_PREFIX,
    ): String = consentActionDigestFromCanonicalJson(encode(element), domainPrefix)

    fun consentActionDigestFromCanonicalJson(
        canonicalJson: String,
        domainPrefix: String = CONSENT_ACTION_DOMAIN_PREFIX,
    ): String = sha256Hex(domainPrefix + canonicalJson)

    internal fun compareUtf8Bytes(left: String, right: String): Int {
        val a = left.toByteArray(Charsets.UTF_8)
        val b = right.toByteArray(Charsets.UTF_8)
        val len = minOf(a.size, b.size)
        for (i in 0 until len) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }

    private fun writeElement(element: JsonElement, out: StringBuilder) {
        when (element) {
            is JsonNull -> out.append("null")
            is JsonPrimitive -> writePrimitive(element, out)
            is JsonArray -> {
                out.append('[')
                for (i in element.indices) {
                    if (i > 0) out.append(',')
                    writeElement(element[i], out)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                val sortedKeys = element.keys.sortedWith(::compareUtf8Bytes)
                for (i in sortedKeys.indices) {
                    if (i > 0) out.append(',')
                    val key = sortedKeys[i]
                    writeString(key, out)
                    out.append(':')
                    writeElement(element.getValue(key), out)
                }
                out.append('}')
            }
        }
    }

    private fun writePrimitive(primitive: JsonPrimitive, out: StringBuilder) {
        if (primitive.isString) {
            writeString(primitive.content, out)
            return
        }
        val raw = primitive.content
        if (raw == "true" || raw == "false" || raw == "null") {
            out.append(raw)
            return
        }
        // Consent canonical JSON permits only exact non-negative integers in canonical form
        // (no `-0`, no leading `+` or `01`, no fractional/scientific floats).
        val parsed = raw.toLongOrNull()
        if (parsed == null || parsed < 0L || raw.startsWith("-") || raw != parsed.toString()) {
            throw OneSayException.invalidArgument(
                "Canonical JSON requires non-negative exact integers (got '$raw').",
            )
        }
        out.append(parsed.toString())
    }

    private fun writeString(value: String, out: StringBuilder) {
        out.append('"')
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= value.length || !Character.isLowSurrogate(value[i + 1])) {
                    throw OneSayException.invalidArgument("Canonical JSON string contains an unpaired high surrogate.")
                }
                out.append(ch)
                out.append(value[i + 1])
                i += 2
                continue
            }
            if (Character.isLowSurrogate(ch)) {
                throw OneSayException.invalidArgument("Canonical JSON string contains an unpaired low surrogate.")
            }
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '<' -> out.append("\\u003c")
                '>' -> out.append("\\u003e")
                '&' -> out.append("\\u0026")
                '\u2028' -> out.append("\\u2028")
                '\u2029' -> out.append("\\u2029")
                else -> {
                    if (ch.code < 0x20) {
                        out.append("\\u00")
                        out.append(hexDigits[(ch.code ushr 4) and 0x0F])
                        out.append(hexDigits[ch.code and 0x0F])
                    } else {
                        out.append(ch)
                    }
                }
            }
            i += 1
        }
        out.append('"')
    }
}
