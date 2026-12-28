package io.inkrealm.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import io.inkrealm.app.i18n.tr
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** MiniMax H3 加速引擎：独立进程 libh3run.so，模型不变时复用。仅支持 v73 / v75 的文生图。 */
class H3Engine(private val context: Context) {
    companion object {
        const val MODEL_ID = "minimax_h3_fast"
    }

    @Volatile private var process: Process? = null
    private var reader: BufferedReader? = null
    private var dir: String? = null
    private val log = ArrayDeque<String>()

    fun logTail(): List<String> = synchronized(log) { log.toList() }

    fun stop() {
        process?.let {
            it.destroyForcibly()
            it.waitFor(3, TimeUnit.SECONDS)
        }
        process = null
        reader = null
        dir = null
    }

    private fun start(modelDir: File) {
        if (process?.isAlive == true && dir == modelDir.absolutePath) return
        stop()
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val exe = File(nativeDir, "libh3run.so")
        val engine = File(nativeDir, "libh3_engine.so")
        if (!exe.exists() || !engine.exists()) throw IOException(tr("APK 里没有引擎文件，请用 GitHub Actions 构建的安装包"))
        // DSP 端文件单独放一个目录，避免和另一套引擎的同名文件混用
        val skels = File(context.filesDir, "h3libs").apply { mkdirs() }
        for (name in context.assets.list("h3libs").orEmpty()) {
            val out = File(skels, name)
            context.assets.open("h3libs/$name").use { input -> out.outputStream().use { input.copyTo(it) } }
            out.setReadable(true, false)
        }
        val dsp = "${skels.absolutePath};/vendor/lib/rfsa/adsp;/vendor/dsp/cdsp;/dsp"
        synchronized(log) { log.clear() }
        val p = ProcessBuilder(exe.absolutePath, engine.absolutePath, modelDir.absolutePath).apply {
            directory(File(nativeDir))
            redirectErrorStream(true)
            environment()["LD_LIBRARY_PATH"] = "$nativeDir:/system/lib64:/vendor/lib64:/vendor/lib64/egl"
            environment()["ADSP_LIBRARY_PATH"] = dsp
            environment()["DSP_LIBRARY_PATH"] = dsp
            environment()["LOCALDREAM_FAST_KERNELS"] = "1"
        }.start()
        process = p
        reader = p.inputStream.bufferedReader()
        dir = modelDir.absolutePath
        await("READY") { _, _ -> }
    }

    /** 读输出直到指定标记，期间回报进度。进程退出或报错时抛出。 */
    private fun await(tag: String, onStep: (Int, Int) -> Unit): String {
        val input = reader ?: throw IOException(tr("引擎加载超时"))
        while (true) {
            val line = input.readLine() ?: break
            val parts = line.split(' ')
            when {
                parts[0] == tag -> return line
                parts[0] == "STEP" && parts.size == 3 -> onStep(parts[1].toInt(), parts[2].toInt())
                else -> synchronized(log) {
                    log.addLast(line)
                    if (log.size > 200) log.removeFirst()
                }
            }
            if (parts[0] == "ERR") break
        }
        val why = synchronized(log) { log.lastOrNull { it.startsWith("ERR ") } ?: log.lastOrNull() } ?: tr("没有日志输出")
        stop()
        throw IOException(tr("引擎启动失败：{0}", why))
    }

    suspend fun generate(
        modelDir: File, prompt: String, negative: String, width: Int, height: Int,
        steps: Int, cfg: Float, seed: Long, onStep: (Int, Int) -> Unit,
    ): Bitmap = withContext(Dispatchers.IO) {
        // 读输出是阻塞的，取消时直接结束进程让它返回
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val watcher = launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { if (!finished.get()) process?.destroyForcibly() }
        }
        val out = File(context.cacheDir, "h3.rgb")
        try {
            start(modelDir)
            fun b64(s: String) = Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP).ifEmpty { "-" }
            val line = "$width $height $steps $cfg $seed ${b64(out.absolutePath)} ${b64(prompt)} ${b64(negative)}\n"
            process!!.outputStream.apply { write(line.toByteArray()); flush() }
            val (w, h, channels) = await("DONE", onStep).split(' ').drop(1).map { it.toInt() }
            val bytes = out.readBytes()
            val pixels = IntArray(w * h) { i ->
                val o = i * channels
                (0xFF shl 24) or ((bytes[o].toInt() and 0xFF) shl 16) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or (bytes[o + 2].toInt() and 0xFF)
            }
            Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            ensureActive()
            throw e
        } finally {
            finished.set(true)
            watcher.cancel()
            out.delete()
        }
    }
}
