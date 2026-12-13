@file:Suppress("ClassName")

package dev.botta.trantor.test.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture

@Tag("slow")
class RequestBuilderTest {
    @Test
    fun `reads the whole body of a response sent in chunks while it is written`() {
        val response = RequestBuilder("http://localhost:${server.port}").get("/export").exec()

        assertThat(response.extract().asString()).isEqualTo("date;total\r\n05/12/2026;96558,00\r\n")
    }

    @AfterEach
    fun closeServer() {
        server.close()
    }

    private val server = ChunkedResponseServer()

    /**
     * Answers one request with a chunked body, sending its headers first and its chunks a moment later, as a server
     * that writes the body while it reads what goes in it. Hand-written: it is the wire format of HTTP/1.1.
     */
    private class ChunkedResponseServer: AutoCloseable {
        private val socket = ServerSocket(0)
        val port get() = socket.localPort

        init {
            CompletableFuture.runAsync {
                socket.accept().use { connection ->
                    val request = connection.getInputStream().bufferedReader()
                    while (!request.readLine().isNullOrEmpty()) continue
                    val output = connection.getOutputStream()
                    output.write(CHUNKED_CSV_HEADERS.toByteArray())
                    output.flush()
                    Thread.sleep(WRITING_THE_BODY_MS)
                    output.write(chunk("date;total\r\n") + chunk("05/12/2026;96558,00\r\n") + "0\r\n\r\n".toByteArray())
                    output.flush()
                }
            }
        }

        override fun close() = socket.close()

        private fun chunk(text: String) = "${Integer.toHexString(text.length)}\r\n$text\r\n".toByteArray()

        private companion object {
            const val WRITING_THE_BODY_MS = 200L
            const val CHUNKED_CSV_HEADERS =
                "HTTP/1.1 200 OK\r\nContent-Type: text/csv\r\nTransfer-Encoding: chunked\r\n\r\n"
        }
    }
}
