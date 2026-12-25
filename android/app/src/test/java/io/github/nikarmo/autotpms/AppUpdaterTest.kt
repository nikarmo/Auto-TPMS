package io.github.nikarmo.autotpms

import io.github.nikarmo.autotpms.data.AppUpdateInfo
import io.github.nikarmo.autotpms.data.AppUpdater
import io.github.nikarmo.autotpms.data.UpdateStep
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.concurrent.thread
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun onlyANewerBuildFromTheProjectPageIsOffered() {
        val url = "https://nikarmo.github.io/Auto-TPMS/AutoTPMS-109.apk"
        assertEquals(AppUpdateInfo(109, "0.1.0+b9", url), AppUpdater.newerThan(108, 109, "0.1.0+b9", "AutoTPMS-109.apk"))
        assertNull(AppUpdater.newerThan(109, 109, "0.1.0+b9", "AutoTPMS-109.apk"))
        assertNull(AppUpdater.newerThan(110, 109, "0.1.0+b9", "AutoTPMS-109.apk"))
        for (name in listOf("https://example.com/a.apk", "../AutoTPMS-109.apk", "AutoTPMS-109.apk?x")) {
            assertThrows(IOException::class.java) { AppUpdater.newerThan(108, 109, "x", name) }
        }
    }

    private fun serve(status: String, length: Int, body: ByteArray, use: (String) -> Unit) {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    @Suppress("ControlFlowWithEmptyBody")
                    while (!reader.readLine().isNullOrEmpty()) {}
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 $status\r\nContent-Length: $length\r\nConnection: close\r\n\r\n".toByteArray())
                        write(body)
                        flush()
                    }
                }
            }
            use("http://127.0.0.1:${server.localPort}/a.apk")
        }
    }

    @Test
    fun onlyConnectionProblemsBlameTheConnection() {
        val target = File(System.getProperty("java.io.tmpdir"), "unused.apk")
        fun stepFor(url: String) = AppUpdater.failedStep(
            assertThrows(IOException::class.java) { AppUpdater.download(url, target) {} },
        )
        serve("404 Not Found", 0, ByteArray(0)) { assertEquals(UpdateStep.CHECK_FAILED, stepFor(it)) }
        val closedPort = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }
        assertEquals(UpdateStep.OFFLINE, stepFor("http://127.0.0.1:$closedPort/a.apk"))
    }

    @Test
    fun onlyACompleteDownloadGetsItsFinalName() {
        val dir = Files.createTempDirectory("updates").toFile()
        val target = File(dir, "AutoTPMS-109.apk")
        val body = ByteArray(200_000) { (it % 251).toByte() }
        try {
            serve("200 OK", body.size + 1, body) { url ->
                assertThrows(IOException::class.java) { AppUpdater.download(url, target) {} }
            }
            serve("404 Not Found", body.size, body) { url ->
                assertThrows(IOException::class.java) { AppUpdater.download(url, target) {} }
            }
            assertFalse(target.exists())

            val percents = mutableListOf<Int>()
            serve("200 OK", body.size, body) { url -> AppUpdater.download(url, target) { percents.add(it) } }
            assertArrayEquals(body, target.readBytes())
            assertEquals(100, percents.last())
        } finally {
            dir.deleteRecursively()
        }
    }
}
