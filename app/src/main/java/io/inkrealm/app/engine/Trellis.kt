package io.inkrealm.app.engine

import android.content.Context
import android.graphics.Bitmap
import io.inkrealm.app.core.Chip
import io.inkrealm.app.i18n.tr
import java.io.File
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * 图片转 3D：TRELLIS.2（MIT）的 8 位 GGUF，程序取自 Nightmare Mobile（CC BY-NC 4.0）的 solid-engine-2。
 * 七个模型文件按阶段加载，内存里同时只有一个。
 */
class Trellis(private val context: Context) {
    private val models = File(context.filesDir, "trellis2")
    private val program = File(context.filesDir, "solid-engine")
    val results = File(context.filesDir, "objects").apply { mkdirs() }

    fun installed(): Boolean = PARTS.all { File(models, it.first).length() == it.second } && FILES.all { File(program, it.first).length() == it.second }

    fun missingBytes(): Long = PARTS.sumOf { if (File(models, it.first).length() == it.second) 0L else it.second }

    suspend fun download(onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        models.mkdirs()
        program.mkdirs()
        if (models.usableSpace < missingBytes() + 300_000_000L) throw IOException(tr("存储空间不足"))
        var before = 0L
        val total = PARTS.sumOf { it.second } + ZIP_BYTES
        if (FILES.any { File(program, it.first).length() != it.second }) {
            val zip = File(program, "engine.zip")
            Downloader.fetch(ZIP_URL, zip, ZIP_BYTES, ZIP_SHA) { onProgress(it.toFloat() / total) }
            ZipInputStream(zip.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val name = File(entry.name).name
                    if (name.isNotEmpty() && name != "." && name != "..") File(program, name).outputStream().use { input.copyTo(it) }
                }
            }
            zip.delete()
        }
        before += ZIP_BYTES
        for ((name, bytes, sha) in PARTS) {
            Downloader.fetch(BASE + name, File(models, name), bytes, sha) { onProgress((before + it).toFloat() / total) }
            before += bytes
        }
    }

    fun delete() { models.deleteRecursively(); program.deleteRecursively() }

    /** [picture] 需已抠成透明底。返回生成的 GLB。进度按“阶段 + 步数”回调。 */
    suspend fun make(picture: Bitmap, seed: Long, onProgress: (stage: String, fraction: Float) -> Unit): File = withContext(Dispatchers.IO) {
        val work = File(context.cacheDir, "solid").apply { deleteRecursively(); mkdirs() }
        try {
            val input = File(work, "input.png")
            input.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val out = File(work, "model.glb")
            // 应用目录里的程序不能直接执行，经系统链接器启动
            val command = listOf(
                "/system/bin/linker64", File(program, FILES[0].first).absolutePath,
                input.absolutePath, out.absolutePath, "--models", models.absolutePath, "--seed", seed.toString(),
                "--res", "512", "--backend", "HTP", "--progress", "--ask",
            )
            val dsp = listOf(program.absolutePath, "/vendor/lib/rfsa/adsp", "/vendor/dsp/cdsp", "/system/lib/rfsa/adsp", "/dsp").joinToString(";")
            val process = ProcessBuilder(command).directory(work).redirectErrorStream(true).apply {
                environment()["ADSP_LIBRARY_PATH"] = dsp
                environment()["DSP_LIBRARY_PATH"] = dsp
                environment()["LD_LIBRARY_PATH"] = listOf(program.absolutePath, "/system/lib64", "/vendor/lib64").joinToString(":")
                environment()["GGML_HEXAGON_LIBHTP_DIR"] = program.absolutePath
                environment()["TRELLIS_THREADS"] = Runtime.getRuntime().availableProcessors().coerceIn(1, 8).toString()
                environment()["TMPDIR"] = work.absolutePath
            }.start()
            drive(process, onProgress)
            if (!out.isFile || out.length() == 0L) throw IOException(tr("3D 生成失败：{0}", "empty"))
            val kept = File(results, "${System.currentTimeMillis()}.glb")
            if (!out.renameTo(kept)) out.copyTo(kept)
            kept
        } finally {
            work.deleteRecursively()
        }
    }

    private suspend fun drive(process: Process, onProgress: (String, Float) -> Unit) {
        val lines = LinkedBlockingQueue<String>()
        val reader = Thread { runCatching { process.inputStream.bufferedReader().forEachLine { lines.put(it) } } }.apply { isDaemon = true; start() }
        var stage = ""
        var base = 0f
        var span = 0f
        var done = false
        var error: String? = null
        var tail = ""
        var heard = System.currentTimeMillis()
        try {
            while (true) {
                coroutineContext.ensureActive()
                val gone = !process.isAlive && !reader.isAlive
                val line = lines.poll(if (gone) 0 else 250, TimeUnit.MILLISECONDS)
                if (line == null) {
                    if (gone) break
                    if (System.currentTimeMillis() - heard > SILENT_MS) { error = "timeout"; break }
                    continue
                }
                heard = System.currentTimeMillis()
                DiagLog.add("3D $line")
                tail = line
                when (val said = SolidLine.of(line)) {
                    is SolidLine.Stage -> {
                        stage = said.name
                        base = (said.n - 1f) / said.of
                        span = 1f / said.of
                        onProgress(stage, base)
                        runCatching { process.outputStream.run { write("go\n".toByteArray()); flush() } }
                    }
                    is SolidLine.Step -> if (said.of > 0) onProgress(stage, base + span * said.step / said.of)
                    is SolidLine.Done -> { done = true; break }
                    is SolidLine.Error -> error = said.text
                    null -> Unit
                }
            }
            if (done) process.waitFor(10, TimeUnit.SECONDS)
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
        error?.let { throw IOException(tr("3D 生成失败：{0}", it)) }
        if (!done) throw IOException(tr("3D 生成失败：{0}", tail.takeLast(200)))
    }

    companion object {
        /** 引擎只为这几代 NPU 编译。 */
        fun supported(chip: Chip, ramBytes: Long) =
            chip.qualcomm && chip.arch in setOf(73, 75, 79, 81) && (ramBytes == 0L || ramBytes > 10_500_000_000L)

        private const val SILENT_MS = 180_000L
        private const val BASE = "https://huggingface.co/ilintar/trellis2-gguf/resolve/b351a711f70feb136c98297c501a69b28586e594/q8/"
        private const val ZIP_URL = "https://github.com/AbrahamPaulJ/nightmare-mobile/releases/download/solid-engine-2/solid-engine-2.zip"
        private const val ZIP_BYTES = 4_321_146L
        private const val ZIP_SHA = "9193846a287abbb85abdd99f1b05e7d7196c69b9eaed31e6905f0d9aef9104ab"
        private val FILES = listOf(
            "lib3d_trellis-cli.so" to 3_445_320L,
            "libggml-htp-v73.so" to 1_061_968L, "libggml-htp-v75.so" to 1_150_832L,
            "libggml-htp-v79.so" to 1_183_664L, "libggml-htp-v81.so" to 1_179_600L,
        )
        private val PARTS = listOf(
            Triple("dinov3.gguf", 323_657_920L, "0dd4ffd4b46a248f5b7d49c35275d68461fbf73f57ddb4c1fa8afb4f7bb45a0d"),
            Triple("ss_flow.gguf", 1_376_059_040L, "ea6d8a42b20661a5c6a52e5ffbdc1df7aca9b212792193873b418c69f871422c"),
            Triple("ss_dec.gguf", 147_379_392L, "2790b5eecb261cc877d9bf175ce2bd6dd48cd65be8c042c5f5bc023dfca01cf7"),
            Triple("shape_flow_512.gguf", 1_376_125_952L, "29b639f4ff22ded8f91b619376a835f64b9874b0ebcadb9ac6c305195bf5d1f9"),
            Triple("shape_dec.gguf", 881_361_568L, "0de7c7a675022dd8696d526a9279e5a50b2a35c8a79452f434a72dc53d40f169"),
            Triple("tex_flow_512.gguf", 1_376_178_176L, "389a2cbdda59d53b21e5989650d9d36b7ac603266eaef06712cd07a9fc377210"),
            Triple("tex_dec.gguf", 881_344_576L, "88b4fced46455e02f316664d5c43584a311921dd9a1cdc1b7b7d981cca9214d4"),
        )
    }
}

/** 引擎的进度行，形如 `@3d stage 1/5 look need=1000 steps=1`。 */
sealed interface SolidLine {
    data class Stage(val n: Int, val of: Int, val name: String) : SolidLine
    data class Step(val step: Int, val of: Int) : SolidLine
    data object Done : SolidLine
    data class Error(val text: String) : SolidLine

    companion object {
        fun of(line: String): SolidLine? {
            val w = line.trim().split(' ').filter { it.isNotEmpty() }
            if (w.size < 2 || w[0] != "@3d") return null
            fun part() = w.getOrNull(2)?.split('/')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }
            return when (w[1]) {
                "stage" -> part()?.let { (n, of) -> w.getOrNull(3)?.let { Stage(n, of, it) } }
                "step" -> part()?.let { (i, of) -> Step(i, of) }
                "done" -> Done
                "error" -> Error(w.drop(2).joinToString(" "))
                else -> null
            }
        }
    }
}
