package dev.botta.trantor.web.client.okhttp

import dev.botta.trantor.primitives.logging.getLogger
import dev.botta.trantor.primitives.telemetry.UrlRedaction
import dev.botta.trantor.web.client.*
import dev.botta.trantor.web.client.MultipartBody
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okio.source
import org.slf4j.MDC
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import okhttp3.MultipartBody as OkMultipartBody

/**
 * The [HttpClient] on OkHttp. Every call writes a line to the log with its method, its URL, its status and how long it
 * took, with the URL redacted as [UrlRedaction] does for traces. A call answered with 400 or more writes it as an
 * error, with the bodies the options of the request or [OkHttpHttpClientConfig.loggedBodiesOnError] say, each cut to
 * its first [MAX_LOGGED_BODY] characters. A stream logs no response body, which its caller reads.
 */
class OkHttpHttpClient(
    val config: OkHttpHttpClientConfig = OkHttpHttpClientConfig()
): HttpClient() {
    private val logger = getLogger()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .followRedirects(config.followRedirects)
        .connectTimeout(config.connectTimeout.toLong(), TimeUnit.MILLISECONDS)
        .readTimeout(config.idleTimeout.toLong(), TimeUnit.MILLISECONDS)
        .writeTimeout(config.idleTimeout.toLong(), TimeUnit.MILLISECONDS)
        .callTimeout(config.requestTimeout.toLong(), TimeUnit.MILLISECONDS)
        .connectionPool(
            ConnectionPool(
                config.maxConnectionsPerDestination,
                config.keepAliveTimeout.toLong(),
                TimeUnit.MILLISECONDS
            )
        )
        .build()

    override fun get(request: HttpRequest) = sendRequest("GET", request)

    override fun post(request: HttpRequest) = sendRequest("POST", request)

    override fun put(request: HttpRequest) = sendRequest("PUT", request)

    override fun patch(request: HttpRequest) = sendRequest("PATCH", request)

    override fun delete(request: HttpRequest) = sendRequest("DELETE", request)

    override fun stream(method: HttpMethods, request: HttpRequest, options: StreamOptions): HttpStreamResponse {
        val okRequest = try {
            buildRequest(method.value, request)
        } catch (e: Exception) {
            throw failed(method.value, request, e)
        }
        val call = StreamCall(streamClient(options).newCall(okRequest))
        // Before execute, which blocks until the headers arrive: OkHttp cuts a call from another thread even then
        val cancellation = options.cancellation?.onCancel { call.cancel() }

        try {
            val response = call.execute()

            logCall(method.value, request, response.code, "stream", responseBody = null)

            return OkHttpHttpStreamResponse(call, response, cancellation)
        } catch (e: Throwable) {
            cancellation?.close()
            val cancelled = call.cancelled
            call.cancel()
            if (!cancelled) throw failed(method.value, request, e)

            logger.info("${method.value} ${redacted(request.url)} cancelled")
            throw HttpClientError(e.message, e)
        }
    }

    // A stream is not bounded by the request timeout: it ends when the server goes silent for longer than the read timeout
    private fun streamClient(options: StreamOptions) = client.newBuilder()
        .readTimeout((options.readTimeout ?: config.idleTimeout).toLong(), TimeUnit.MILLISECONDS)
        .callTimeout((options.totalTimeout ?: 0).toLong(), TimeUnit.MILLISECONDS)
        .build()

    private fun sendRequest(method: String, request: HttpRequest): HttpResponse {
        val startTime = System.nanoTime()

        try {
            val okRequest = buildRequest(method, request)
            client.newCall(okRequest).execute().use { response ->
                val elapsedMs = (System.nanoTime() - startTime) / 1_000_000f

                val bodyBytes = response.body.bytes()
                val contentType = response.body.contentType()?.toString()
                val charset = response.body.contentType()?.charset(Charsets.UTF_8)
                val headers = response.headers.toMap()

                logCall(method, request, response.code, "${elapsedMs}ms", bodyBytes, charset ?: Charsets.UTF_8)

                return HttpResponse(
                    status = response.code,
                    bodyBytes = bodyBytes,
                    contentType = contentType,
                    encoding = charset?.name(),
                    headers = headers
                )
            }
        } catch (e: Throwable) {
            throw failed(method, request, e)
        }
    }

    private fun failed(method: String, request: HttpRequest, e: Throwable): HttpClientError {
        logger.error("$method ${redacted(request.url)}", e)
        return HttpClientError(e.message, e)
    }

    private fun buildRequest(method: String, request: HttpRequest): Request {
        val builder = Request.Builder()
            .url(request.url)

        request.headers.forEach { (k, v) ->
            builder.addHeader(k, v)
        }
        // The correlation id of the logs goes on in the next service, which reads it as the Trantor server does
        val correlationId = MDC.get("cid")
        if (correlationId != null && request.headers.keys.none { it.equals(REQUEST_ID, ignoreCase = true) }) {
            builder.addHeader(REQUEST_ID, correlationId)
        }

        val body = when (request.body) {
            null -> null
            is String -> {
                val ct = request.headers["Content-Type"] ?: "application/json"
                request.body
                    .toString()
                    .toRequestBody(ct.toMediaTypeOrNull())
            }
            is MultipartBody -> (request.body as MultipartBody).toOkHttpMultipart()
            else -> throw UnsupportedOperationException("Invalid body type: ${request.body!!::class}")
        }

        builder.method(method, body)
        return builder.build()
    }

    private fun MultipartBody.toOkHttpMultipart(): RequestBody {
        val builder = OkMultipartBody.Builder()
            .setType(OkMultipartBody.FORM)

        parts.forEach { part ->
            when (part) {
                is MultipartBody.FieldPart -> {
                    builder.addFormDataPart(
                        part.name,
                        part.value ?: ""
                    )
                }
                is MultipartBody.FilePart -> {
                    val fileBody = object : RequestBody() {
                        override fun contentType(): MediaType? =
                            part.mimeType.toMediaTypeOrNull()

                        override fun writeTo(sink: okio.BufferedSink) {
                            part.data.use { input ->
                                sink.writeAll(input.source())
                            }
                        }
                    }

                    builder.addFormDataPart(part.name, part.fileName, fileBody)
                }
            }
        }

        return builder.build()
    }

    // A stream passes no response body: it belongs to its caller, who has not read it yet
    private fun logCall(
        method: String,
        request: HttpRequest,
        status: Int,
        detail: String,
        responseBody: ByteArray?,
        charset: Charset = Charsets.UTF_8,
    ) {
        val line = "$method ${redacted(request.url)} Response: $status ($detail)"
        if (status < 400) {
            logger.info(line)
            return
        }

        val bodies = request.options.loggedBodiesOnError ?: config.loggedBodiesOnError
        val message = StringBuilder(line)
        if (bodies.request) message.appendLine().append("Request Body: ").append(loggable(request.body))
        if (bodies.response && responseBody != null) {
            message.appendLine().append("Response Body: ").append(loggable(responseBody, charset))
        }
        logger.error(message.toString())
    }

    private fun loggable(body: Any?): String? {
        if (body !is String) return body?.let { it::class.simpleName }
        if (body.length <= MAX_LOGGED_BODY) return body
        return body.take(MAX_LOGGED_BODY) + "... (truncated, ${body.length} characters)"
    }

    // Decodes only the bytes the first MAX_LOGGED_BODY characters can take in any charset, not a large body whole
    private fun loggable(body: ByteArray, charset: Charset): String {
        val decoded = minOf(body.size, MAX_LOGGED_BODY * 4)
        val head = String(body, 0, decoded, charset)
        if (decoded == body.size && head.length <= MAX_LOGGED_BODY) return head
        return head.take(MAX_LOGGED_BODY) + "... (truncated, ${body.size} bytes)"
    }

    private fun redacted(url: String) = UrlRedaction.url(url)

    companion object {
        /** The most characters of each body a failed call logs. */
        const val MAX_LOGGED_BODY = 4096

        private const val REQUEST_ID = "X-Request-Id"
    }
}
