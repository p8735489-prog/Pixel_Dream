package io.inkrealm.app.engine

import io.inkrealm.app.i18n.tr
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import io.inkrealm.app.core.SseParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GenRequest(
    val prompt: String,
    val negative: String,
    val steps: Int,
    val cfg: Float,
    val seed: Long,
    val sampler: String,
    val width: Int,
    val height: Int,
    val useGpu: Boolean,
    val reference: Bitmap?,   // 非空就是图生图
    val strength: Float,
    val preview: Boolean,
    val previewStride: Int = 2,
    /** 局部重绘的遮罩：白色是要重画的区域，必须和 [reference] 一起给。 */
    val mask: Bitmap? = null,
    /** SDXL / Anima 的非 1:1 输出，如 "16:9"；null 表示按 width/height 原样出图。 */
    val aspectRatio: String? = null,
    /** 变体种子：和主种子按强度混合，得到“像但不完全一样”的图。 */
    val subseed: Long = 0L,
    val subseedStrength: Float = 0f,
    /** 高清修复：把大图切块做图生图再拼回去。 */
    val ultrafix: Boolean = false,
    val tileSize: Int = 0,
    val loras: List<Pair<String, Double>> = emptyList(),   // (文件路径, 强度)，模型自带 LoRA
)

/** 调用引擎的 /generate 接口，边生成边回报进度。 */
object EngineClient {
    /** 视频请求。frames 必须是 4n+1，宽高必须是 16 的倍数（引擎会校验）。 */
    data class VideoRequest(
        val prompt: String, val negative: String, val steps: Int, val cfg: Float, val seed: Long,
        val width: Int, val height: Int, val frames: Int, val fps: Int,
        val image: Bitmap? = null, val loras: List<Pair<String, Double>> = emptyList(),
        val out: java.io.File,
    )

    data class VideoResult(val file: java.io.File, val width: Int, val height: Int, val frames: Int, val fps: Int)

    /** 文生视频 / 图生视频。引擎把原始 RGB 帧写进 [VideoRequest.out]（NMV1 格式），进度走 SSE。 */
    suspend fun video(s: Session, r: VideoRequest, onStep: (Int, Int) -> Unit): VideoResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("prompt", r.prompt).put("negative_prompt", r.negative)
            .put("steps", r.steps).put("cfg", r.cfg.toDouble()).put("seed", r.seed)
            .put("width", r.width).put("height", r.height)
            .put("frames", r.frames).put("fps", r.fps)
            .put("out", r.out.absolutePath)
        r.image?.let { body.put("image", encode(it)) }
        if (r.loras.isNotEmpty()) {
            body.put("loras", org.json.JSONArray().also { arr ->
                r.loras.forEach { (path, mult) -> arr.put(JSONObject().put("path", path).put("multiplier", mult)) }
            })
        }
        val conn = URL("http://127.0.0.1:${s.port}/video").openConnection() as HttpURLConnection
        val watcher = launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { conn.disconnect() }
        }
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.readTimeout = 60 * 60_000   // 视频一次要跑很久
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("X-Nightmare-Token", s.token)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode != 200) {
                throw IOException(conn.errorStream?.bufferedReader()?.readText() ?: "HTTP ${conn.responseCode}")
            }
            var result: VideoResult? = null
            val parser = SseParser { event, data ->
                if (!data.trimStart().startsWith("{")) return@SseParser
                val json = JSONObject(data)
                when (event) {
                    "progress" -> onStep(json.optInt("step"), json.optInt("total_steps", 1).coerceAtLeast(1))
                    "complete" -> result = VideoResult(
                        java.io.File(json.getString("path")), json.getInt("width"), json.getInt("height"),
                        json.getInt("frames"), json.optInt("fps", r.fps),
                    )
                    "error" -> throw IOException(json.optString("message", tr("引擎出错")))
                }
            }
            conn.inputStream.bufferedReader().use { reader ->
                while (result == null) {
                    val line = reader.readLine() ?: break
                    parser.line(line)
                }
                parser.finish()
            }
            result ?: throw IOException(tr("引擎没有返回视频"))
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            throw e
        } finally {
            watcher.cancel()
        }
    }

    /** 暂停 / 继续（给手机散热用）：引擎会在步与步之间等待。 */
    suspend fun pause(s: Session, paused: Boolean) = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL("http://127.0.0.1:${s.port}/pause").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"; conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("X-Nightmare-Token", s.token)
            conn.outputStream.use { it.write(JSONObject().put("paused", paused).toString().toByteArray()) }
            conn.responseCode; conn.disconnect()
        }
    }

    suspend fun generate(s: Session, r: GenRequest, onStep: (Int, Int, Bitmap?) -> Unit): Bitmap = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("prompt", r.prompt)
            .put("negative_prompt", r.negative)
            .put("steps", r.steps)
            .put("cfg", r.cfg.toDouble())
            .put("seed", r.seed)
            .put("scheduler", r.sampler)
            .put("width", r.width)
            .put("height", r.height)
            .put("use_opencl", r.useGpu)
            .put("output_format", "png")
        if (r.preview && !r.ultrafix) {
            body.put("show_diffusion_process", true).put("show_diffusion_stride", r.previewStride).put("preview_format", "jpeg")
        }
        r.aspectRatio?.takeIf { it != "1:1" }?.let { body.put("aspect_ratio", it) }
        if (r.subseed != 0L && r.subseedStrength > 0f) {
            body.put("subseed", r.subseed).put("subseed_strength", r.subseedStrength.toDouble())
        }
        if (r.ultrafix) {
            body.put("ultrafix", true)
            if (r.tileSize > 0) body.put("tile_size", r.tileSize)
        }
        if (r.loras.isNotEmpty()) {
            body.put("loras", org.json.JSONArray().also { arr ->
                r.loras.forEach { (path, mult) -> arr.put(JSONObject().put("path", path).put("multiplier", mult)) }
            })
        }
        r.reference?.let {
            body.put("image", encode(it))
            body.put("denoise_strength", r.strength.toDouble())
        }
        r.mask?.let { body.put("mask", encode(it)) }

        val conn = URL("http://127.0.0.1:${s.port}/generate").openConnection() as HttpURLConnection
        // 用户点“停止”时断开连接，引擎发现客户端走了就会中止计算
        val watcher = launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                conn.disconnect()
            }
        }
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.readTimeout = 30 * 60_000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("X-Nightmare-Token", s.token)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            if (conn.responseCode != 200) {
                throw IOException(conn.errorStream?.bufferedReader()?.readText() ?: "HTTP ${conn.responseCode}")
            }
            var result: Bitmap? = null
            val parser = SseParser { event, data ->
                val json = JSONObject(data)
                when (event) {
                    "progress" -> {
                        // 开了实时预览时，进度事件里带一张中间图
                        val jpeg = json.optString("image").takeIf { it.isNotEmpty() }?.let { Base64.decode(it, Base64.DEFAULT) }
                        val preview = jpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                        onStep(json.getInt("step"), json.getInt("total_steps"), preview)
                    }
                    "complete" -> {
                        val png = Base64.decode(json.getString("image"), Base64.DEFAULT)
                        result = BitmapFactory.decodeByteArray(png, 0, png.size)
                    }
                    "error" -> throw IOException(json.optString("message", tr("引擎出错")))
                }
            }
            conn.inputStream.bufferedReader().use { reader ->
                while (result == null) {
                    val line = reader.readLine() ?: break
                    parser.line(line)
                }
            }
            result ?: throw IOException(tr("引擎没有返回图片"))
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()   // 主动取消时不当作错误
            throw e
        } finally {
            watcher.cancel()
        }
    }

    /**
     * 超分：把 RGB 原始字节直接发给 /upscale，引擎按请求头里的超分模型路径加载，返回一张 JPEG。
     * QNN / MNN 超分模型固定 x4；导入的 ESRGAN 按模型自己的倍数。
     */
    suspend fun upscale(
        s: Session,
        source: Bitmap,
        upscalerPath: String,
        useOpenCl: Boolean,
    ): Bitmap = withContext(Dispatchers.IO) {
        val w = source.width
        val h = source.height
        val rgb = ByteArray(w * h * 3)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            rgb[i * 3] = (p shr 16 and 0xFF).toByte()
            rgb[i * 3 + 1] = (p shr 8 and 0xFF).toByte()
            rgb[i * 3 + 2] = (p and 0xFF).toByte()
        }
        val conn = URL("http://127.0.0.1:${s.port}/upscale").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.readTimeout = 20 * 60_000
            conn.setRequestProperty("Content-Type", "application/octet-stream")
            conn.setRequestProperty("X-Nightmare-Token", s.token)
            conn.setRequestProperty("X-Image-Width", w.toString())
            conn.setRequestProperty("X-Image-Height", h.toString())
            conn.setRequestProperty("X-Upscaler-Path", upscalerPath)
            if (useOpenCl) conn.setRequestProperty("X-Use-OpenCL", "true")
            conn.outputStream.use { it.write(rgb) }
            if (conn.responseCode != 200) {
                throw IOException(conn.errorStream?.bufferedReader()?.readText() ?: tr("超分失败：HTTP {0}", conn.responseCode))
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException(tr("超分结果解码失败"))
        } finally {
            conn.disconnect()
        }
    }

    private fun encode(bitmap: Bitmap): String {
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    }
}
