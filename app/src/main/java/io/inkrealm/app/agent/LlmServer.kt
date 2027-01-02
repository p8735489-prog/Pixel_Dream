package io.inkrealm.app.agent

import android.content.Context
import io.inkrealm.app.i18n.tr
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.util.UUID

enum class Compute { CPU, GPU, NPU }

/** llama.cpp 的 llama-server 子进程，只监听本机回环地址。 */
class LlmServer(private val context: Context) {
    data class Endpoint(val base: String, val key: String)

    private var process: Process? = null
    private var running: Pair<String, Endpoint>? = null
    val log = File(context.cacheDir, "llm.log")

    fun stop() {
        process?.let { it.destroy(); runCatching { it.waitFor() } }
        process = null
        running = null
    }

    /** 正在运行时返回实际使用的计算单元，否则为空。 */
    fun status(): Compute? = active.takeIf { process?.isAlive == true && running != null }
    private var active = Compute.CPU

    /** GPU 或 NPU 启动失败时自动退回 CPU。 */
    suspend fun ensure(model: LlmModel, compute: Compute, mmap: Boolean): Endpoint {
        val id = "${model.file.path}|$compute|$mmap"
        running?.takeIf { it.first == id && process?.isAlive == true }?.let { return it.second }
        stop()
        var used = compute
        val endpoint = try {
            start(model, compute, mmap)
        } catch (e: IOException) {
            if (compute == Compute.CPU) throw e
            stop()
            used = Compute.CPU
            start(model, used, mmap)
        }
        active = used
        running = id to endpoint
        return endpoint
    }

    private suspend fun start(model: LlmModel, compute: Compute, mmap: Boolean): Endpoint {
        val native = context.applicationInfo.nativeLibraryDir
        // GPU 版单独编译：设备没有 OpenCL 时不会连累 CPU 和 NPU
        val exe = File(native, if (compute == Compute.GPU) "libllamaserver_gpu.so" else "libllamaserver.so")
        if (!exe.isFile) throw IOException(tr("安装包缺少对话引擎"))
        val libs = File(context.filesDir, "llmlibs").apply { mkdirs() }
        context.assets.list("llmlibs").orEmpty().forEach { name ->
            val out = File(libs, name)
            context.assets.open("llmlibs/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
        }
        val port = ServerSocket(0).use { it.localPort }
        val key = UUID.randomUUID().toString()
        val command = mutableListOf(
            exe.path, "-m", model.file.path, "--host", "127.0.0.1", "--port", "$port",
            "--api-key", key, "-c", "4096", "--jinja",
        )
        if (model.vision) command += listOf("--mmproj", model.mmproj.path)
        command += if (compute == Compute.CPU) listOf("--device", "none") else listOf("-ngl", "99")
        if (!mmap) command += "--no-mmap"
        val builder = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log)
        builder.environment().apply {
            val vendor = if (compute == Compute.GPU) ":/vendor/lib64:/system/vendor/lib64" else ""
            put("LD_LIBRARY_PATH", "$native:${libs.path}$vendor")
            put("ADSP_LIBRARY_PATH", "${libs.path};/vendor/lib64/rfsa/adsp;/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp")
        }
        val started = builder.start()
        process = started
        repeat(600) {
            if (!started.isAlive) throw IOException(tr("对话引擎启动失败") + "\n" + log.readLines().takeLast(6).joinToString("\n"))
            if (healthy(port)) return Endpoint("http://127.0.0.1:$port/v1", key)
            delay(500)
        }
        throw IOException(tr("对话引擎启动超时"))
    }

    private fun healthy(port: Int): Boolean = runCatching {
        val c = URL("http://127.0.0.1:$port/health").openConnection() as HttpURLConnection
        c.connectTimeout = 1_000
        c.readTimeout = 2_000
        try { c.responseCode == 200 } finally { c.disconnect() }
    }.getOrDefault(false)
}
