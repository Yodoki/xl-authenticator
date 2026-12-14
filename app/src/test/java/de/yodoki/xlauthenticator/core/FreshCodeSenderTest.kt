package de.yodoki.xlauthenticator.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class FreshCodeSenderTest {
    private val totp = Totp("12345678901234567890".toByteArray())

    private fun recordingLauncher(paths: MutableList<String>): ServerSocket {
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            runCatching {
                while (true) server.accept().use { c ->
                    val buf = ByteArray(1024)
                    val n = c.getInputStream().read(buf)
                    synchronized(paths) { paths += String(buf, 0, n).substringAfter("GET ").substringBefore(" ") }
                    c.getOutputStream().write("HTTP/1.1 200 OK\n\n{\"app\":\"XIVLauncher\"}".toByteArray())
                }
            }
        }
        return server
    }

    @Test
    fun waitsForNextWindowWhenCodeIsAboutToExpire() = runBlocking {
        val paths = mutableListOf<String>()
        recordingLauncher(paths).use { server ->
            val target = LauncherTarget(name = "pc", host = "127.0.0.1", port = server.localPort)
            // Pretend it is 1 s before the window ends; the fake clock moves with real time.
            val now = System.currentTimeMillis()
            val base = 1_111_111_109_000L
            val clock = { base + (System.currentTimeMillis() - now) }
            var waited = false
            val results = FreshCodeSender(LauncherClient()).send(totp, listOf(target), clock, onWaiting = { if (it) waited = true })
            assertTrue(waited)
            assertTrue(results.getValue(target.id).isSuccess)
            assertEquals("/ffxivlauncher/" + totp.codeAt(1_111_111_110_000L), paths.single())
        }
    }

    @Test
    fun keepsTryingUntilTheLauncherStartsListening() = runBlocking {
        // Reserve a free port, close it, and only start listening there a moment later,
        // like XIVLauncher does after showing its OTP dialog.
        val port = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { it.localPort }
        val target = LauncherTarget(name = "pc", host = "127.0.0.1", port = port)
        val paths = mutableListOf<String>()
        val server = AtomicReference<ServerSocket?>(null)
        thread(isDaemon = true) {
            Thread.sleep(1_000)
            val s = ServerSocket(port, 5, InetAddress.getLoopbackAddress())
            server.set(s)
            run {
                runCatching {
                    while (true) s.accept().use { c ->
                        val buf = ByteArray(1024)
                        val n = c.getInputStream().read(buf)
                        synchronized(paths) { paths += String(buf, 0, n) }
                        c.getOutputStream().write("HTTP/1.0 200 OK\n\n{\"app\":\"XIVLauncher\"}".toByteArray())
                    }
                }
            }
        }
        try {
            var waitedForLauncher = false
            val results = FreshCodeSender(LauncherClient(), retryDelayMillis = 100).send(
                totp, listOf(target), { 1_111_111_100_000L },
                patienceMillis = 5_000,
                onWaitingForLauncher = { if (it) waitedForLauncher = true },
            )
            assertTrue(waitedForLauncher)
            assertTrue(results.getValue(target.id).isSuccess)
            assertEquals(1, paths.size)
        } finally {
            server.get()?.close()
        }
    }

    @Test
    fun withoutPatienceAClosedPortFailsAtOnce() = runBlocking {
        val port = ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { it.localPort }
        val target = LauncherTarget(name = "pc", host = "127.0.0.1", port = port)
        val results = FreshCodeSender(LauncherClient()).send(totp, listOf(target), { 1_111_111_100_000L })
        assertEquals(SendOutcome.PortClosed, results.getValue(target.id))
    }

    @Test
    fun summaryNamesDeliveredTargets() {
        val a = LauncherTarget(name = "PC", host = "1.2.3.4")
        val b = LauncherTarget(name = "", host = "deck")
        assertEquals(
            SendSummary.Delivered(listOf("PC")),
            summarize(listOf(a, b), mapOf(a.id to SendOutcome.Delivered(null), b.id to SendOutcome.Timeout)),
        )
        assertEquals(
            SendSummary.Delivered(listOf("deck")),
            summarize(listOf(a, b), mapOf(a.id to SendOutcome.PortClosed, b.id to SendOutcome.Delivered("x"))),
        )
        assertEquals(
            SendSummary.LauncherNotWaiting,
            summarize(listOf(a, b), mapOf(a.id to SendOutcome.PortClosed, b.id to SendOutcome.Timeout)),
        )
    }
}
