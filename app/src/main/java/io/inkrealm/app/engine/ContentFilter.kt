package io.inkrealm.app.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.system.Os
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 本地内容过滤：OpenNSFW2（MIT），ONNX 模型与 Nightmare 使用的是同一份，预处理也一致。
 * 只在手机上推理，图片不会上传。所有方法都会阻塞，请在后台线程调用。
 */
object ContentFilter {
    private const val PATH = "/AbrahamPJ/nightmare-nsfw-filter/resolve/43bb6b5b39547e3a34939268d808321dfbeb6cbc/opennsfw2.onnx"
    private const val BYTES = 12_200_336L
    private const val THRESHOLD = 0.5f
    private var session: OrtSession? = null

    private fun file(context: Context) = File(context.filesDir, "opennsfw2.onnx")

    fun installed(context: Context) = file(context).length() == BYTES

    fun install(context: Context, mirror: Boolean) {
        if (installed(context)) return
        val host = if (mirror) "https://hf-mirror.com" else "https://huggingface.co"
        val part = File(context.filesDir, "opennsfw2.onnx.part")
        val connection = URL(host + PATH).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
        if (part.length() != BYTES || !part.renameTo(file(context))) {
            part.delete()
            throw IOException("content filter download incomplete")
        }
    }

    /** 图片是否应当隐藏。检测不了时抛异常，调用方按“不显示”处理。 */
    @Synchronized
    fun blocks(context: Context, image: Bitmap): Boolean {
        // 关掉 ONNX Runtime 自带的数据上报，必须在库加载之前设置
        Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
        val env = OrtEnvironment.getEnvironment()
        val s = session ?: env.createSession(file(context).absolutePath, OrtSession.SessionOptions()).also { session = it }
        // 256² 缩放、JPEG 往返、居中裁 224²、BGR 减均值
        val scaled = Bitmap.createScaledBitmap(image, 256, 256, true)
        val jpeg = ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
        val pixels = IntArray(256 * 256)
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size).getPixels(pixels, 0, 256, 0, 0, 256, 256)
        val input = ByteBuffer.allocateDirect(4 * 3 * 224 * 224).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for ((shift, mean) in listOf(0 to 104f, 8 to 117f, 16 to 123f)) {
            for (y in 0 until 224) for (x in 0 until 224) {
                input.put(((pixels[(y + 16) * 256 + x + 16] ushr shift) and 0xFF) - mean)
            }
        }
        input.rewind()
        val score = OnnxTensor.createTensor(env, input, longArrayOf(1, 3, 224, 224)).use { tensor ->
            s.run(mapOf(s.inputNames.first() to tensor)).use { result -> (result.get(0) as OnnxTensor).floatBuffer.get(1) }
        }
        return score > THRESHOLD
    }

    /** 视频取 8 帧，任意一帧超线就隐藏；读不出帧也按隐藏处理。 */
    fun blocksVideo(context: Context, file: File): Boolean {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val us = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000
            var looked = 0
            for (i in 0 until 8) {
                val frame = retriever.getFrameAtTime(us * i / 7, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                if (blocks(context, frame)) return true
                looked++
            }
            return looked == 0
        } finally {
            retriever.release()
        }
    }
}
