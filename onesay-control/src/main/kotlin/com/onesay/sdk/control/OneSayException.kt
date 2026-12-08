package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSayErrorCode
import com.onesay.sdk.control.generated.OneSayErrorEnvelope
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Structured error thrown by OneSay Control and RTC SDK operations.
 *
 * Preserves the server error envelope code, retryability, `X-OneSay-Request-ID`, HTTP status,
 * optional `Retry-After` interval, and structured error details.
 */
class OneSayException(
    val wireCode: String,
    override val message: String,
    val errorCode: OneSayErrorCode? = OneSayErrorCode.fromWireCode(wireCode),
    val errorType: String = "sdk",
    val httpStatus: Int? = null,
    val requestId: String? = null,
    val retryAfterMs: Long? = null,
    val isRetryable: Boolean = errorCode?.retryable ?: false,
    val details: JsonObject? = null,
    override val cause: Throwable? = null,
) : Exception(message, cause) {

    constructor(
        errorCode: OneSayErrorCode,
        message: String,
        errorType: String = "sdk",
        httpStatus: Int? = if (errorCode.httpStatus > 0) errorCode.httpStatus else null,
        requestId: String? = null,
        retryAfterMs: Long? = null,
        isRetryable: Boolean = errorCode.retryable,
        details: JsonObject? = null,
        cause: Throwable? = null,
    ) : this(
        wireCode = errorCode.wireCode,
        message = message,
        errorCode = errorCode,
        errorType = errorType,
        httpStatus = httpStatus,
        requestId = requestId,
        retryAfterMs = retryAfterMs,
        isRetryable = isRetryable,
        details = details,
        cause = cause,
    )

    companion object {
        private val RFC1123_FORMAT = "EEE, dd MMM yyyy HH:mm:ss zzz"

        fun fromErrorEnvelope(
            envelope: OneSayErrorEnvelope,
            httpStatus: Int,
            headerRequestId: String? = null,
            retryAfterMs: Long? = null,
        ): OneSayException {
            val detail = envelope.error
            val resolvedRequestId = detail.requestId.takeIf { it.isNotBlank() } ?: headerRequestId?.takeIf { it.isNotBlank() }
            val knownCode = OneSayErrorCode.fromWireCode(detail.code)
            return OneSayException(
                wireCode = detail.code,
                message = detail.message.ifBlank { "OneSay API request failed (${detail.code})." },
                errorCode = knownCode,
                errorType = detail.type.ifBlank { "api" },
                httpStatus = httpStatus,
                requestId = resolvedRequestId,
                retryAfterMs = retryAfterMs,
                isRetryable = detail.retryable,
                details = detail.details,
            )
        }

        fun fromHttpFailure(
            httpStatus: Int,
            body: ByteArray,
            headers: Map<String, String>,
            json: Json = OneSayJson.default,
        ): OneSayException {
            val headerRequestId = headers.headerIgnoreCase(OneSaySpecMetadata.REQUEST_ID_HEADER)
            val retryAfterMs = parseRetryAfterMs(headers.headerIgnoreCase("Retry-After"))
            if (body.isNotEmpty()) {
                val decoded = runCatching {
                    json.decodeFromString(OneSayErrorEnvelope.serializer(), body.toString(Charsets.UTF_8))
                }.getOrNull()
                if (decoded != null && decoded.error.code.isNotBlank()) {
                    return fromErrorEnvelope(
                        envelope = decoded,
                        httpStatus = httpStatus,
                        headerRequestId = headerRequestId,
                        retryAfterMs = retryAfterMs,
                    )
                }
            }
            if (httpStatus == 429) {
                return OneSayException(
                    errorCode = OneSayErrorCode.RATE_LIMITED,
                    message = "OneSay API rate limit exceeded (HTTP 429).",
                    errorType = "sdk.http_transient",
                    httpStatus = httpStatus,
                    requestId = headerRequestId,
                    retryAfterMs = retryAfterMs,
                    isRetryable = true,
                )
            }
            if (httpStatus >= 500) {
                return OneSayException(
                    errorCode = OneSayErrorCode.SERVICE_UNAVAILABLE,
                    message = "OneSay API returned a transient non-JSON error (HTTP $httpStatus).",
                    errorType = "sdk.http_transient",
                    httpStatus = httpStatus,
                    requestId = headerRequestId,
                    retryAfterMs = retryAfterMs,
                    isRetryable = true,
                )
            }
            return OneSayException(
                errorCode = OneSayErrorCode.MESSAGE_INVALID,
                message = "OneSay API error response is not a canonical error envelope (HTTP $httpStatus).",
                errorType = "sdk.response_invalid",
                httpStatus = httpStatus,
                requestId = headerRequestId,
                retryAfterMs = retryAfterMs,
                isRetryable = false,
            )
        }

        fun parseRetryAfterMs(
            rawHeader: String?,
            nowMillis: Long = System.currentTimeMillis(),
        ): Long? {
            val trimmed = rawHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val seconds = trimmed.toLongOrNull()
            if (seconds != null) {
                return if (seconds < 0L) 0L else seconds.coerceAtMost(3_600L) * 1_000L
            }
            return runCatching {
                val formatter = SimpleDateFormat(RFC1123_FORMAT, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                    isLenient = false
                }
                val targetMs = formatter.parse(trimmed)?.time ?: return null
                (targetMs - nowMillis).coerceIn(0L, 3_600_000L)
            }.getOrNull()
        }

        fun invalidArgument(message: String, errorType: String = "sdk.invalid_argument"): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.MESSAGE_INVALID,
                message = message,
                errorType = errorType,
                httpStatus = null,
                isRetryable = false,
            )

        fun forbiddenCredential(message: String): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.TOKEN_INVALID,
                message = message,
                errorType = "sdk.credential_rejected",
                httpStatus = null,
                isRetryable = false,
            )

        fun authenticationRequired(message: String): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.AUTHENTICATION_REQUIRED,
                message = message,
                errorType = "sdk.authentication_required",
                httpStatus = null,
                isRetryable = false,
            )

        fun responseTooLarge(
            maxBytes: Int,
            httpStatus: Int? = null,
            requestId: String? = null,
        ): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.MESSAGE_INVALID,
                message = "Response body exceeds maximum allowed size of $maxBytes bytes.",
                errorType = "sdk.response_too_large",
                httpStatus = httpStatus,
                requestId = requestId,
                isRetryable = false,
            )

        fun responseInvalid(
            message: String,
            httpStatus: Int? = null,
            requestId: String? = null,
            cause: Throwable? = null,
        ): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.MESSAGE_INVALID,
                message = message,
                errorType = "sdk.response_invalid",
                httpStatus = httpStatus,
                requestId = requestId,
                isRetryable = false,
                cause = cause,
            )

        fun networkUnavailable(
            message: String,
            errorType: String = "sdk.network",
            isRetryable: Boolean = true,
            cause: Throwable? = null,
        ): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.CLIENT_NETWORK_UNAVAILABLE,
                message = message,
                errorType = errorType,
                httpStatus = null,
                isRetryable = isRetryable,
                cause = cause,
            )

        fun cancelled(message: String = "Request was cancelled."): OneSayException =
            OneSayException(
                errorCode = OneSayErrorCode.CLIENT_NETWORK_UNAVAILABLE,
                message = message,
                errorType = "sdk.cancelled",
                httpStatus = null,
                isRetryable = false,
            )
    }
}

internal fun Map<String, String>.headerIgnoreCase(name: String): String? =
    entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
