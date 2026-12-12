@file:Suppress("ClassName")

package dev.botta.trantor.test.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture

@Tag("slow")
class RequestBuilderTest {
    @Test
    fun `closes its connection once it has the response, so a server that stops does not wait for it`() {
        RequestBuilder("http://localhost:${server.port}").get("/ping").exec()

        assertThat(server.closedByClient.get()).isTrue()
    }

    @AfterEach
    fun closeServer() {
        server.close()
    }

    private val server = OneRequestServer()

    /** Answers one request, without asking to close the connection, and waits to see what the client does with it. */
    private class OneRequestServer: AutoCloseable {
        private val socket = ServerSocket(0)
        val port get() = socket.localPort

        val closedByClient: CompletableFuture<Boolean> = CompletableFuture.supplyAsync {
            socket.accept().use { connection ->
                connection.soTimeout = KEPT_ALIVE_AFTER_MS
                val request = connection.getInputStream().bufferedReader()
                while (!request.readLine().isNullOrEmpty()) continue
                connection.getOutputStream().write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray())

                try {
                    request.read() == END_OF_STREAM
                } catch (_: SocketTimeoutException) {
                    false
                }
            }
        }

        override fun close() = socket.close()

        private companion object {
            const val KEPT_ALIVE_AFTER_MS = 2_000
            const val END_OF_STREAM = -1
        }
    }
}
