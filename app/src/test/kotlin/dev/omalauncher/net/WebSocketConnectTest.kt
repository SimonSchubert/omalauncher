package dev.omalauncher.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketAddress
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class WebSocketConnectTest {
    private val first = InetAddress.getByName("127.0.0.1")
    private val second = InetAddress.getByName("127.0.0.2")
    private val other = InetAddress.getByName("::1")

    private class UnresponsiveSocket : Socket() {
        val started = CountDownLatch(1)
        private val closedByCaller = CountDownLatch(1)

        override fun connect(endpoint: SocketAddress, timeout: Int) {
            started.countDown()
            if (closedByCaller.await(5, TimeUnit.SECONDS)) throw IOException("closed")
            throw IOException("caller failed to enforce deadline")
        }

        override fun close() {
            closedByCaller.countDown()
            super.close()
        }
    }

    @Test fun fallsBackQuickly() {
        ServerSocket(0, 1, other).use { server ->
            val stalled = UnresponsiveSocket()
            val began = System.nanoTime()
            val connected =
                WebSocket.connectTcp(listOf(first, second, other), server.localPort, 15_000) {
                    when (it) {
                        first -> stalled
                        second -> UnresponsiveSocket()
                        else -> Socket()
                    }
                }
            connected.use {
                assertEquals(other, it.inetAddress)
                val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)
                assertTrue("took $elapsed ms", elapsed in 200L..1_999L)
                assertEquals(0L, stalled.started.count)
                assertTrue(stalled.isClosed)
                server.soTimeout = 1_000
                server.accept().use { peer -> assertEquals(it.localPort, peer.port) }
            }
        }
    }

    @Test fun failsWithTheFirstError() {
        val port = ServerSocket(0).use { it.localPort }
        val e =
            runCatching { WebSocket.connectTcp(listOf(first, other), port, 5_000) }
                .exceptionOrNull()
        assertTrue("$e", e is IOException && e.suppressed.size == 1)
    }

    @Test fun timesOut() {
        val stalled = UnresponsiveSocket()
        val began = System.nanoTime()
        val e = runCatching { WebSocket.connectTcp(listOf(first), 9, 500) { stalled } }.exceptionOrNull()
        assertTrue("$e", e is SocketTimeoutException)
        val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began)
        assertTrue("took $elapsed ms", elapsed in 450L..1_999L)
        assertEquals(0L, stalled.started.count)
        assertTrue(stalled.isClosed)
    }
}
