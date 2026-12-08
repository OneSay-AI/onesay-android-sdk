package com.onesay.sdk.rtc.core

/**
 * Pure Kotlin RFC 4648 Base64 and Base64Url decoder compatible with both Android API 24+
 * and standard JVM runtimes without requiring `java.util.Base64` (Android API 26+) or
 * `android.util.Base64` (unavailable on plain JVM).
 */
internal object OneSayBase64 {
    private val STANDARD_TABLE = IntArray(128) { -1 }.apply {
        for (i in 0..25) this['A'.code + i] = i
        for (i in 0..25) this['a'.code + i] = 26 + i
        for (i in 0..9) this['0'.code + i] = 52 + i
        this['+'.code] = 62
        this['/'.code] = 63
    }

    private val URL_TABLE = IntArray(128) { -1 }.apply {
        for (i in 0..25) this['A'.code + i] = i
        for (i in 0..25) this['a'.code + i] = 26 + i
        for (i in 0..9) this['0'.code + i] = 52 + i
        this['-'.code] = 62
        this['_'.code] = 63
    }

    fun decodeStandard(input: String): ByteArray? = decode(input, STANDARD_TABLE, requirePadding = true)

    fun decodeUrl(input: String): ByteArray? = decode(input, URL_TABLE, requirePadding = false)

    private fun decode(input: String, table: IntArray, requirePadding: Boolean): ByteArray? {
        if (input.isEmpty()) return ByteArray(0)
        var effectiveLength = input.length
        var padCount = 0
        while (effectiveLength > 0 && input[effectiveLength - 1] == '=') {
            effectiveLength -= 1
            padCount += 1
        }
        if (padCount > 2) return null
        if (requirePadding && input.length % 4 != 0) return null
        val rem = effectiveLength % 4
        if (rem == 1) return null
        if (padCount > 0 && (effectiveLength + padCount) % 4 != 0) return null

        val outLen = (effectiveLength / 4) * 3 + when (rem) {
            2 -> 1
            3 -> 2
            else -> 0
        }
        val out = ByteArray(outLen)
        var inIdx = 0
        var outIdx = 0

        while (inIdx + 4 <= effectiveLength) {
            val c0 = lookup(input[inIdx], table)
            val c1 = lookup(input[inIdx + 1], table)
            val c2 = lookup(input[inIdx + 2], table)
            val c3 = lookup(input[inIdx + 3], table)
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = (triple ushr 16).toByte()
            out[outIdx++] = (triple ushr 8).toByte()
            out[outIdx++] = triple.toByte()
            inIdx += 4
        }

        if (rem == 2) {
            val c0 = lookup(input[inIdx], table)
            val c1 = lookup(input[inIdx + 1], table)
            if (c0 < 0 || c1 < 0) return null
            val triple = (c0 shl 18) or (c1 shl 12)
            out[outIdx] = (triple ushr 16).toByte()
        } else if (rem == 3) {
            val c0 = lookup(input[inIdx], table)
            val c1 = lookup(input[inIdx + 1], table)
            val c2 = lookup(input[inIdx + 2], table)
            if (c0 < 0 || c1 < 0 || c2 < 0) return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6)
            out[outIdx++] = (triple ushr 16).toByte()
            out[outIdx] = (triple ushr 8).toByte()
        }

        return out
    }

    private fun lookup(ch: Char, table: IntArray): Int =
        if (ch.code in 0..127) table[ch.code] else -1
}
