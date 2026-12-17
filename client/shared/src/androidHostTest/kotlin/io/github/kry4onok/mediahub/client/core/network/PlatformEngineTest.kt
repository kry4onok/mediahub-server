package io.github.kry4onok.mediahub.client.core.network

import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlatformEngineTest {
    @Test
    fun connectionLostAfterPostBodyDoesNotReplayMutation() =
        runBlocking {
            ServerSocket(0).use { server ->
                server.soTimeout = 1_500
                val calls = AtomicInteger()
                val observed = mutableListOf<String>()
                val receiver =
                    thread(isDaemon = true) {
                        try {
                            while (true) {
                                server.accept().use { socket ->
                                    socket.soTimeout = 2_000
                                    val reader = socket.getInputStream().bufferedReader()
                                    val request = reader.readLine()
                                    var length = 0
                                    while (true) {
                                        val header = reader.readLine() ?: break
                                        if (header.isEmpty()) break
                                        if (header.startsWith("Content-Length:", ignoreCase = true)) {
                                            length =
                                                header.substringAfter(':').trim().toInt()
                                        }
                                    }
                                    val body = CharArray(length)
                                    var read = 0
                                    while (read < length) {
                                        val count = reader.read(body, read, length - read)
                                        if (count < 0) break
                                        read += count
                                    }
                                    observed += "$request ${body.concatToString()}"
                                    calls.incrementAndGet()
                                    // Request received, result may have committed; no response is delivered.
                                }
                            }
                        } catch (_: SocketTimeoutException) {
                            // No second request within the engine's reconnect window.
                        }
                    }
                ApiClient(ServerAddress.parse("http://127.0.0.1:${server.localPort}"), platformHttpClient()) { "jwt" }.use {
                    assertFailsWith<ApiFailure> { it.addEntry("test-media") }
                }
                receiver.join(5_000)
                assertTrue(!receiver.isAlive)
                assertEquals(1, calls.get())
                assertTrue(observed.single().startsWith("POST /api/v1/library/items HTTP/1.1"))
                assertTrue(observed.single().contains("test-media"))
            }
        }
}
