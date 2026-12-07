package dev.botta.trantor.web.client

import dev.botta.trantor.primitives.lang.describe
import dev.botta.trantor.primitives.telemetry.UrlRedaction

/**
 * A call to send with an [HttpClient]. The body is a `String` or a [MultipartBody].
 *
 * [options] say how the client treats this call, over what the client says. They are not part of the call, so two
 * requests that differ only in them are equal.
 */
class HttpRequest(
    val url: String,
    var body: Any? = null,
    headers: Map<String, String> = mutableMapOf(),
    val options: RequestOptions = RequestOptions(),
) {
    val headers = headers.toMutableMap()

    fun setHeader(header: String, value: String) {
        headers[header] = value
    }

    // A request ends in logs and exception messages: its body and the values of its headers carry credentials
    override fun toString() =
        describe("url=${UrlRedaction.url(url)}", "body=${describeBody()}", "headers=${headers.keys}")

    private fun describeBody() = when (val body = body) {
        null -> null
        is String -> "String(${body.length} characters)"
        else -> body::class.simpleName
    }

    override fun equals(other: Any?) =
        other is HttpRequest &&
        other.url == url &&
        other.body == body &&
        other.headers == headers

    override fun hashCode(): Int {
        var result = url.hashCode()
        result = 31 * result + (body?.hashCode() ?: 0)
        result = 31 * result + headers.hashCode()
        return result
    }
}
