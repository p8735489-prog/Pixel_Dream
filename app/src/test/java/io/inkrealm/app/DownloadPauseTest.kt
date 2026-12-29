package io.inkrealm.app

import io.inkrealm.app.engine.Downloader
import java.io.File
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 慢网络下暂停应立即生效，再次下载从断点接上。卡死的读取靠安卓的 disconnect 打断，桌面 JVM 无法模拟。 */
class DownloadPauseTest {
    private val data = ByteArray(3 shl 20) { (it % 251 + 1).toByte() }

    @Test
    fun pauseThenResume() = runBlocking {
        val stall = java.util.concurrent.atomic.AtomicBoolean(true)
        val starts = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val reader = socket.getInputStream().bufferedReader()
                        var from = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            if (line.startsWith("Range: bytes=")) from = line.substringAfter('=').substringBefore('-').toInt()
                        }
                        starts.add(from)
                        val out = socket.getOutputStream()
                        val status = if (from > 0) "206 Partial Content" else "200 OK"
                        out.write("HTTP/1.1 $status\r\nContent-Length: ${data.size - from}\r\nConnection: close\r\n\r\n".toByteArray())
                        if (stall.get()) {
                            out.write(data, from, 2 shl 20)
                            out.flush()
                            for (i in 0 until 300) {   // 之后模拟极慢的网络
                                Thread.sleep(100)
                                out.write(data, from + (2 shl 20) + i * 1024, 1024)
                                out.flush()
                            }
                        } else out.write(data, from, data.size - from)
                        socket.close()
                    }
                }
            }
        }
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val dest = File(dir, "m.bin")
        val url = "http://127.0.0.1:${server.localPort}/m"
        var seen = 0L
        val job = launch(Dispatchers.IO) { Downloader.fetch(url, dest, data.size.toLong()) { seen = it } }
        withTimeout(10_000) { while (seen < (2 shl 20)) delay(20) }
        withTimeout(5_000) { job.cancelAndJoin() }
        stall.set(false)
        Downloader.fetch(url, dest, data.size.toLong()) {}
        assertTrue(starts.last() >= (1 shl 20))
        assertArrayEquals(data, dest.readBytes())
        server.close()
        dir.deleteRecursively()
        Unit
    }
}
