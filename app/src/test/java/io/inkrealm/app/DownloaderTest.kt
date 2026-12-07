package io.inkrealm.app

import io.inkrealm.app.engine.Downloader
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import java.nio.file.Files
import java.util.Random
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * 下载器的回归测试，重点是 0.4.1 那个最严重的 bug：
 * 并发模式先把 `.part` 撑到目标大小，中断后再按长度判断"下完了"，于是整个下载被跳过，
 * 一个**全零的完整文件**被改名成模型文件，模型直接坏掉。
 */
class DownloaderTest {
    private val size = 8L shl 20          // 8 MB，超过 4 MB 的分块门槛
    private val threads = 4               // 每段 2 MB

    @Test
    fun interruptedDownloadIsNotMistakenForComplete() = runBlocking {
        val body = body()
        val served = java.util.Collections.synchronizedList(mutableListOf<String?>())
        val server = serve(body) { served += it }
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            Downloader.threads = threads
            val dest = File(dir, "model.gguf")
            // 0.4.1 的现场：.part 已经是目标大小的全零文件，分段标记一个都没写（进程被杀）
            RandomAccessFile(File(dest.path + ".part"), "rw").use { it.setLength(body.size.toLong()) }

            Downloader.fetch(url(server), dest, body.size.toLong(), null) {}

            check(dest.length() == body.size.toLong()) { "成品大小不对" }
            check(dest.readBytes().contentEquals(body)) { "续传得到了一个全零的完整文件" }
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun resumeOnlyFetchesTheSegmentsThatAreMissing() = runBlocking {
        val body = body()
        val served = java.util.Collections.synchronizedList(mutableListOf<String?>())
        val server = serve(body) { served += it }
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            Downloader.threads = threads
            val dest = File(dir, "model.gguf")
            val part = File(dest.path + ".part")
            val seg = (body.size / threads).toInt()
            // 第一段已经下完并落盘，标记也写了；其余三段没有
            RandomAccessFile(part, "rw").use {
                it.setLength(body.size.toLong())
                it.seek(0)
                it.write(body, 0, seg)
            }
            File(part.path + ".0").writeText(seg.toString())

            Downloader.fetch(url(server), dest, body.size.toLong(), null) {}

            check(dest.readBytes().contentEquals(body)) { "续传后内容不对" }
            check(served.none { it?.startsWith("bytes=0-") == true }) { "已下完的第一段被重下了：$served" }
            check(served.count { it != null } == threads - 1) { "应该只补三段，实际请求：$served" }
            // 成功后标记和 .part 都要清掉，不能在模型目录里留一堆垃圾
            check(dir.listFiles()!!.map { it.name } == listOf("model.gguf")) { "残留文件：${dir.list()!!.toList()}" }
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun blankFileIsRejectedWhenThereIsNoHash() = runBlocking {
        val dir = Files.createTempDirectory("dl").toFile()
        try {
            val blank = File(dir, "blank.bin")
            blank.writeBytes(ByteArray(1 shl 20))
            check(Downloader.looksBlank(blank)) { "全零文件应该被判为坏档" }
            val real = File(dir, "real.bin")
            real.writeBytes(body())
            check(!Downloader.looksBlank(real)) { "正常文件被误判成全零" }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun url(server: MiniServer) = "http://127.0.0.1:${server.port}/f"

    /** 固定的伪随机内容：不会是全零，也不会和别的大小混淆。 */
    private fun body(): ByteArray = ByteArray(size.toInt()).also { Random(20261206).nextBytes(it) }

    /** 用纯 java.net 写的最小 HTTP 服务器（Android 单元测试的类路径里没有 com.sun.net.httpserver）。 */
    private class MiniServer(private val socket: ServerSocket) {
        val port: Int get() = socket.localPort
        fun stop(@Suppress("UNUSED_PARAMETER") delay: Int) = runCatching { socket.close() }
    }

    /** 一个支持 Range 的本地文件服务器；[onRange] 记下每次请求的 Range 头（HEAD 为 null）。 */
    private fun serve(body: ByteArray, onRange: (String?) -> Unit): MiniServer {
        val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    client.use { c ->
                        runCatching {
                            val reader = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                            val first = reader.readLine() ?: return@runCatching
                            var range: String? = null
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("Range:", ignoreCase = true)) range = line.substringAfter(":").trim()
                            }
                            onRange(range)
                            val out = c.getOutputStream()
                            when {
                                first.startsWith("HEAD") -> {
                                    out.write("HTTP/1.1 200 OK\r\nAccept-Ranges: bytes\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                }
                                range == null -> {
                                    out.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                                    out.write(body)
                                }
                                else -> {
                                    val (from, to) = range!!.removePrefix("bytes=").split("-").map { it.toLong() }
                                    val slice = body.copyOfRange(from.toInt(), (to + 1).toInt())
                                    out.write(
                                        ("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-$to/${body.size}\r\n" +
                                            "Content-Length: ${slice.size}\r\nConnection: close\r\n\r\n").toByteArray(),
                                    )
                                    out.write(slice)
                                }
                            }
                            out.flush()
                        }
                    }
                }
            }
        }
        return MiniServer(socket)
    }
}
