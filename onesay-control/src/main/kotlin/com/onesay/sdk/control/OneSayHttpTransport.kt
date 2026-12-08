package com.onesay.sdk.control

import com.onesay.sdk.control.generated.OneSayHttpMethod
import com.onesay.sdk.control.generated.OneSaySpecMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OneSayHttpRequest(
    val method: OneSayHttpMethod,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val maxResponseBytes: Int = OneSayHttpTransport.DEFAULT_CONTROL_MAX_RESPONSE_BYTES,
    val timeoutMs: Long = OneSayHttpTransport.DEFAULT_HTTP_TIMEOUT_MS,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OneSayHttpRequest) return false
        return method == other.method &&
            url == other.url &&
            headers == other.headers &&
            body.contentEquals(other.body) &&
            maxResponseBytes == other.maxResponseBytes &&
            timeoutMs == other.timeoutMs
    }

    override fun hashCode(): Int {
        var result = method.hashCode()
        result = 31 * result + url.hashCode()
        result = 31 * result + headers.hashCode()
        result = 31 * result + (body?.contentHashCode() ?: 0)
        result = 31 * result + maxResponseBytes
        result = 31 * result + timeoutMs.hashCode()
        return result
    }
}

data class OneSayHttpResponse(
    val statusCode: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun header(name: String): String? = headers.headerIgnoreCase(name)

    val requestId: String?
        get() = header(OneSaySpecMetadata.REQUEST_ID_HEADER)

    val retryAfterMs: Long?
        get() = OneSayException.parseRetryAfterMs(header("Retry-After"))

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OneSayHttpResponse) return false
        return statusCode == other.statusCode &&
            headers == other.headers &&
            body.contentEquals(other.body)
    }

    override fun hashCode(): Int {
        var result = statusCode
        result = 31 * result + headers.hashCode()
        result = 31 * result + body.contentHashCode()
        return result
    }
}

/**
 * Suspend HTTP transport abstraction for OneSay Control and RTC pre-join requests.
 *
 * Applications may use the default [JvmHttpUrlConnectionTransport] (compatible with Android API 24+
 * and JVM 11+) or supply a custom transport (such as OkHttp or an in-memory test double).
 */
fun interface OneSayHttpTransport {
    suspend fun execute(request: OneSayHttpRequest): OneSayHttpResponse

    companion object {
        const val DEFAULT_CONTROL_MAX_RESPONSE_BYTES: Int = 1024 * 1024 // 1 MiB
        const val DEFAULT_RTC_MAX_RESPONSE_BYTES: Int = 64 * 1024 // 64 KiB
        const val DEFAULT_HTTP_TIMEOUT_MS: Long = 15_000L
        const val MAX_HTTP_TIMEOUT_MS: Long = 60_000L
    }
}

/**
 * Zero-extra-dependency HTTP transport backed by [HttpURLConnection], working identically across
 * Android API 24+ and standard JVM runtimes.
 *
 * Enforces:
 * - HTTPS-only URLs (allowing plain HTTP strictly on loopback hosts `127.0.0.1`, `localhost`, `[::1]`).
 * - Redirects disabled (`instanceFollowRedirects = false`) so credentials never leak cross-origin.
 * - Strict response byte bounding via both `Content-Length` pre-check and streaming chunk limit.
 * - Prompt coroutine cancellation by disconnecting the underlying [HttpURLConnection].
 */
class JvmHttpUrlConnectionTransport : OneSayHttpTransport {

    override suspend fun execute(request: OneSayHttpRequest): OneSayHttpResponse {
        validateRequest(request)
        currentCoroutineContext().ensureActive()

        return withContext(Dispatchers.IO) {
            executeBlockingCancellable(request)
        }
    }

    private suspend fun executeBlockingCancellable(request: OneSayHttpRequest): OneSayHttpResponse {
        val url = URI.create(request.url).toURL()
        val connection = (url.openConnection() as? HttpURLConnection)
            ?: throw OneSayException.networkUnavailable("Unsupported URL connection type for ${request.url}.")
        val cancelled = AtomicBoolean(false)

        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                cancelled.set(true)
                val ioDispatcher = Dispatchers.IO
                ioDispatcher.dispatch(EmptyCoroutineContext) {
                    runCatching { connection.disconnect() }
                }
            }

            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                val timeout = request.timeoutMs.coerceIn(1L, OneSayHttpTransport.MAX_HTTP_TIMEOUT_MS).toInt()
                connection.connectTimeout = timeout
                connection.readTimeout = timeout
                connection.requestMethod = request.method.name

                for ((name, value) in request.headers) {
                    connection.setRequestProperty(name, value)
                }

                val payload = request.body
                if (payload != null) {
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(payload.size)
                    connection.outputStream.use { out ->
                        out.write(payload)
                        out.flush()
                    }
                }

                if (cancelled.get() || !cont.isActive) {
                    cont.resumeWithException(CancellationException("HTTP request cancelled"))
                    return@suspendCancellableCoroutine
                }

                val statusCode = connection.responseCode
                val responseHeaders = collectResponseHeaders(connection)
                val requestId = responseHeaders.headerIgnoreCase(OneSaySpecMetadata.REQUEST_ID_HEADER)

                val declaredLength = responseHeaders.headerIgnoreCase("Content-Length")?.trim()
                if (declaredLength != null) {
                    val parsedLength = declaredLength.toLongOrNull()
                    if (parsedLength == null || parsedLength < 0L || parsedLength > request.maxResponseBytes.toLong()) {
                        cont.resumeWithException(
                            OneSayException.responseTooLarge(
                                maxBytes = request.maxResponseBytes,
                                httpStatus = statusCode,
                                requestId = requestId,
                            ),
                        )
                        return@suspendCancellableCoroutine
                    }
                }

                val stream: InputStream? = if (statusCode in 200..299) {
                    runCatching { connection.inputStream }.getOrNull()
                } else {
                    connection.errorStream ?: runCatching { connection.inputStream }.getOrNull()
                }

                val responseBody = if (stream == null) {
                    ByteArray(0)
                } else {
                    readBoundedStream(
                        stream = stream,
                        maxBytes = request.maxResponseBytes,
                        httpStatus = statusCode,
                        requestId = requestId,
                        isCancelled = { cancelled.get() || !cont.isActive },
                    )
                }

                if (cancelled.get() || !cont.isActive) {
                    cont.resumeWithException(CancellationException("HTTP request cancelled"))
                    return@suspendCancellableCoroutine
                }

                cont.resume(
                    OneSayHttpResponse(
                        statusCode = statusCode,
                        headers = responseHeaders,
                        body = responseBody,
                    ),
                )
            } catch (e: CancellationException) {
                if (cont.isActive) cont.resumeWithException(e)
            } catch (e: OneSayException) {
                if (cont.isActive) cont.resumeWithException(e)
            } catch (e: SocketTimeoutException) {
                if (cont.isActive) {
                    cont.resumeWithException(
                        OneSayException.networkUnavailable(
                            message = "OneSay HTTP request timed out after ${request.timeoutMs} ms.",
                            errorType = "sdk.request_timeout",
                            isRetryable = true,
                            cause = e,
                        ),
                    )
                }
            } catch (e: IOException) {
                if (cancelled.get() || !cont.isActive) {
                    if (cont.isActive) cont.resumeWithException(CancellationException("HTTP request cancelled", e))
                } else {
                    cont.resumeWithException(
                        OneSayException.networkUnavailable(
                            message = "OneSay HTTP request failed: ${e.message ?: "I/O error"}",
                            errorType = "sdk.network",
                            isRetryable = true,
                            cause = e,
                        ),
                    )
                }
            } finally {
                runCatching { connection.disconnect() }
            }
        }
    }

    companion object {
        internal fun isLoopbackHost(host: String?): Boolean {
            val normalized = host?.trim()?.lowercase() ?: return false
            return normalized == "127.0.0.1" || normalized == "localhost" || normalized == "::1" || normalized == "[::1]"
        }

        internal fun validateHttpUrl(rawUrl: String): URI {
            if (rawUrl.isBlank() || rawUrl.length > 4096) {
                throw OneSayException.invalidArgument("Invalid OneSay HTTP URL.")
            }
            val uri = runCatching { URI(rawUrl) }.getOrElse { cause ->
                throw OneSayException.invalidArgument("Malformed OneSay HTTP URL: ${cause.message}")
            }
            val scheme = uri.scheme?.lowercase()
            val schemeOk = scheme == "https" || (scheme == "http" && isLoopbackHost(uri.host))
            if (!schemeOk || uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawFragment != null) {
                throw OneSayException.invalidArgument(
                    "OneSay HTTP URL must use https (or loopback http) with a host and no userinfo or fragment.",
                )
            }
            return uri
        }

        private fun validateRequest(request: OneSayHttpRequest) {
            validateHttpUrl(request.url)
            if (request.maxResponseBytes < 1) {
                throw OneSayException.invalidArgument("maxResponseBytes must be positive.")
            }
            if (request.timeoutMs !in 1L..OneSayHttpTransport.MAX_HTTP_TIMEOUT_MS) {
                throw OneSayException.invalidArgument(
                    "HTTP timeoutMs must be within 1..${OneSayHttpTransport.MAX_HTTP_TIMEOUT_MS}.",
                )
            }
            for ((k, v) in request.headers) {
                if (k.contains('\r') || k.contains('\n') || v.contains('\r') || v.contains('\n')) {
                    throw OneSayException.invalidArgument("HTTP header '$k' contains forbidden CR/LF characters.")
                }
            }
        }

        private fun collectResponseHeaders(connection: HttpURLConnection): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            for ((key, values) in connection.headerFields) {
                if (key == null || values.isNullOrEmpty()) continue
                out[key] = values.joinToString(", ")
            }
            return out
        }

        private fun readBoundedStream(
            stream: InputStream,
            maxBytes: Int,
            httpStatus: Int,
            requestId: String?,
            isCancelled: () -> Boolean,
        ): ByteArray {
            stream.use { input ->
                val buffer = ByteArray(4096)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    if (isCancelled()) {
                        throw CancellationException("HTTP response reading cancelled")
                    }
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) {
                        throw OneSayException.responseTooLarge(
                            maxBytes = maxBytes,
                            httpStatus = httpStatus,
                            requestId = requestId,
                        )
                    }
                    out.write(buffer, 0, read)
                }
                return out.toByteArray()
            }
        }
    }
}
