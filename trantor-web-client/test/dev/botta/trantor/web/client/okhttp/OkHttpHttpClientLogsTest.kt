@file:Suppress("ClassName")

package dev.botta.trantor.web.client.okhttp

import dev.botta.trantor.web.client.HttpClientError
import dev.botta.trantor.web.client.HttpMethods
import dev.botta.trantor.web.client.HttpRequest
import dev.botta.trantor.web.client.LoggedBodies
import dev.botta.trantor.web.client.RequestOptions
import dev.botta.trantor.web.client.MultipartBody
import dev.botta.trantor.web.client.testing.CapturedLogs
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.apache.logging.log4j.Level
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class OkHttpHttpClientLogsTest {
    @Nested
    inner class `a call answered with an error` {
        @Test
        fun `logs both bodies by default`() {
            server.enqueue(MockResponse(code = 400, body = "bad request"))

            OkHttpHttpClient().post(url("/orders"), body = """{"sku":"A-1"}""")

            assertThat(logs.at(Level.ERROR).single())
                .contains("""Request Body: {"sku":"A-1"}""", "Response Body: bad request")
        }

        @Test
        fun `logs only the response body when its client says Response`() {
            server.enqueue(MockResponse(code = 500, body = "taxpayer not found"))

            clientLogging(LoggedBodies.Response).post(url("/soap"), body = "<token>secret</token>")

            val line = logs.at(Level.ERROR).single()
            assertThat(line).contains("Response Body: taxpayer not found")
            assertThat(line).doesNotContain("Request Body", "secret")
        }

        @Test
        fun `logs no body when its client says None`() {
            server.enqueue(MockResponse(code = 500, body = "taxpayer not found"))

            clientLogging(LoggedBodies.None).post(url("/soap"), body = "<token>secret</token>")

            assertThat(logs.at(Level.ERROR).single()).doesNotContain("Body", "secret", "taxpayer not found")
        }

        @Test
        fun `logs only the request body when its client says Request`() {
            server.enqueue(MockResponse(code = 400, body = "bad request"))

            clientLogging(LoggedBodies.Request).post(url("/orders"), body = """{"sku":"A-1"}""")

            val line = logs.at(Level.ERROR).single()
            assertThat(line).contains("""Request Body: {"sku":"A-1"}""")
            assertThat(line).doesNotContain("Response Body", "bad request")
        }

        @Test
        fun `logs the bodies the options of its request say, over what its client says`() {
            server.enqueue(MockResponse(code = 401, body = "invalid_client"))
            val options = RequestOptions(loggedBodiesOnError = LoggedBodies.None)
            val request = HttpRequest(url("/oauth/token"), "client_secret=abc", options = options)

            clientLogging(LoggedBodies.Both).post(request)

            assertThat(logs.at(Level.ERROR).single()).doesNotContain("client_secret", "invalid_client")
        }

        @Test
        fun `cuts a long body, saying how long it was`() {
            server.enqueue(MockResponse(code = 502, body = "x".repeat(10_000)))

            OkHttpHttpClient().get(url("/greeting"))

            val responseBody = logs.at(Level.ERROR).single().substringAfter("Response Body: ")
            assertThat(responseBody)
                .isEqualTo("x".repeat(OkHttpHttpClient.MAX_LOGGED_BODY) + "... (truncated, 10000 bytes)")
        }

        @Test
        fun `reads the response body in the charset its content type says`() {
            val body = Buffer().writeString("año inválido", Charsets.ISO_8859_1)
            server.enqueue(
                MockResponse.Builder().code(400).setHeader("Content-Type", "text/plain; charset=ISO-8859-1")
                    .body(body).build()
            )

            OkHttpHttpClient().get(url("/greeting"))

            assertThat(logs.at(Level.ERROR).single()).contains("Response Body: año inválido")
        }

        @Test
        fun `names a body that is not text instead of writing it`() {
            server.enqueue(MockResponse(code = 413, body = "too large"))
            val body = MultipartBody().addFilePart("file", "notes.txt", "text/plain", "secret".byteInputStream())

            clientLogging(LoggedBodies.Both).post(HttpRequest(url("/uploads"), body))

            assertThat(logs.at(Level.ERROR).single()).contains("Request Body: MultipartBody")
        }
    }

    @Nested
    inner class `a stream answered with an error` {
        @Test
        fun `logs its line as an error, with the request body its client says`() {
            server.enqueue(MockResponse(code = 500, body = "overloaded"))

            clientLogging(LoggedBodies.Request).stream(HttpMethods.Post, HttpRequest(url("/events"), "hello")).close()

            assertThat(logs.at(Level.ERROR).single())
                .startsWith("POST ${url("/events")} Response: 500 (stream)")
                .contains("Request Body: hello")
        }

        @Test
        fun `does not log its response body, which its caller reads`() {
            server.enqueue(MockResponse(code = 500, body = "overloaded"))

            clientLogging(LoggedBodies.Both).stream(HttpMethods.Get, HttpRequest(url("/events"))).use {
                assertThat(it.body()).isEqualTo("overloaded")
            }

            assertThat(logs.at(Level.ERROR).single()).doesNotContain("Response Body", "overloaded")
        }

        @Test
        fun `logs no body when the options of its request say None`() {
            server.enqueue(MockResponse(code = 401, body = "invalid_client"))
            val options = RequestOptions(loggedBodiesOnError = LoggedBodies.None)

            clientLogging(LoggedBodies.Both)
                .stream(HttpMethods.Post, HttpRequest(url("/events"), "client_secret=abc", options = options))
                .close()

            assertThat(logs.at(Level.ERROR).single()).doesNotContain("client_secret")
        }
    }

    @Nested
    inner class `a call that succeeds` {
        @Test
        fun `logs its line without bodies, whatever its client says`() {
            server.enqueue(MockResponse(code = 200, body = "hello"))

            clientLogging(LoggedBodies.Both).post(url("/greeting"), body = "secret")

            val line = logs.at(Level.INFO).single()
            assertThat(line).startsWith("POST ${url("/greeting")} Response: 200")
            assertThat(line).doesNotContain("secret", "hello")
            assertThat(logs.at(Level.ERROR)).isEmpty()
        }
    }

    @Nested
    inner class `the url of the line` {
        @Test
        fun `does not show the credentials nor the signatures it carries`() {
            server.enqueue(MockResponse(code = 500, body = ""))
            val url = server.url("/files").toString().replace("://", "://user:pass@") + "?sig=abc&id=7"

            OkHttpHttpClient().get(url)

            assertThat(logs.at(Level.ERROR).single())
                .contains("://REDACTED:REDACTED@", "sig=REDACTED&id=7")
                .doesNotContain("pass", "abc")
        }

        @Test
        fun `does not show them for a call that gets no answer either`() {
            val port = server.port
            server.close()

            assertThatThrownBy { OkHttpHttpClient().get("http://localhost:$port/files?sig=abc") }
                .isInstanceOf(HttpClientError::class.java)

            assertThat(logs.at(Level.ERROR).single()).contains("sig=REDACTED").doesNotContain("abc")
        }

        @Test
        fun `does not show them for a request that cannot be built either`() {
            assertThatThrownBy { OkHttpHttpClient().get("ftp://user:pass@example.com/files?sig=abc") }
                .isInstanceOf(HttpClientError::class.java)

            assertThat(logs.at(Level.ERROR).single())
                .contains("GET ftp://REDACTED:REDACTED@example.com/files?sig=REDACTED")
                .doesNotContain("pass", "abc")
        }
    }

    @AfterEach
    fun tearDown() {
        logs.close()
        server.close()
    }

    private fun clientLogging(bodies: LoggedBodies) =
        OkHttpHttpClient(OkHttpHttpClientConfig(loggedBodiesOnError = bodies))

    private fun url(path: String) = server.url(path).toString()

    private val server = MockWebServer().apply { start() }
    private val logs = CapturedLogs(OkHttpHttpClient::class.java)
}
