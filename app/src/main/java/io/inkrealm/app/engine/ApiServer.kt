package io.inkrealm.app.engine

import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ApiResponse(val status: Int, val type: String, val body: ByteArray) {
    companion object {
        fun json(status: Int, text: String) = ApiResponse(status, "application/json; charset=utf-8", text.toByteArray())
    }
}

/** 局域网 HTTP 接口。只接受带正确令牌的请求。 */
object ApiServer {
    const val PORT = 3737
    private const val MAX_BODY = 64 * 1024
    private var server: ServerSocket? = null
    val running get() = server != null

    fun address(): String {
        val ip = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .sortedByDescending { it.name.startsWith("wlan") }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
        return "http://${ip ?: "127.0.0.1"}:$PORT"
    }

    fun start(token: String, handler: (method: String, path: String, body: String) -> ApiResponse) {
        stop()
        val socket = ServerSocket(PORT)
        server = socket
        val pool = ThreadPoolExecutor(4, 4, 10, TimeUnit.SECONDS, ArrayBlockingQueue(8))
        thread(isDaemon = true, name = "api-accept") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { pool.execute { serve(client, token, handler) } }.onFailure { client.close() }
            }
            pool.shutdownNow()
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun line(input: InputStream): String {
        val out = StringBuilder()
        while (out.length < 8192) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) break
            if (c != '\r'.code) out.append(c.toChar())
        }
        return out.toString()
    }

    private fun serve(client: Socket, token: String, handler: (String, String, String) -> ApiResponse) {
        client.use {
            runCatching {
                client.soTimeout = 10_000
                val input = client.getInputStream().buffered()
                val request = line(input).split(' ')
                var length = 0
                var auth = ""
                var count = 0
                while (count++ < 64) {
                    val header = line(input)
                    if (header.isEmpty()) break
                    val name = header.substringBefore(':').trim().lowercase()
                    val value = header.substringAfter(':').trim()
                    if (name == "content-length") length = value.toIntOrNull() ?: 0
                    if (name == "authorization") auth = value
                }
                val allowed = MessageDigest.isEqual(auth.toByteArray(), "Bearer $token".toByteArray())
                val response = when {
                    request.size < 2 -> ApiResponse.json(400, """{"error":"bad request"}""")
                    !allowed -> ApiResponse.json(401, """{"error":"unauthorized"}""")
                    length < 0 || length > MAX_BODY -> ApiResponse.json(413, """{"error":"body too large"}""")
                    else -> {
                        val body = ByteArray(length)
                        var got = 0
                        while (got < length) {
                            val n = input.read(body, got, length - got)
                            if (n < 0) break
                            got += n
                        }
                        handler(request[0], request[1].substringBefore('?'), String(body, 0, got, Charsets.UTF_8))
                    }
                }
                val out = client.getOutputStream()
                out.write(
                    "HTTP/1.1 ${response.status} OK\r\nContent-Type: ${response.type}\r\nContent-Length: ${response.body.size}\r\nConnection: close\r\n\r\n".toByteArray(),
                )
                out.write(response.body)
                out.flush()
            }
        }
    }
}
