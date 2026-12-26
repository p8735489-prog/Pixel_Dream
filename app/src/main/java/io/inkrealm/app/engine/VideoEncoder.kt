package io.inkrealm.app.engine

import io.inkrealm.app.i18n.tr
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.DataInputStream
import java.io.File
import java.io.IOException

/**
 * 把引擎写出的 NMV1 原始帧文件编码成 H.264 MP4。
 * 文件格式："NMV1"，然后四个小端 int32：宽、高、帧数、fps，之后每帧是 RGB8 原始字节。
 * 帧是逐帧从磁盘读的，不会把整段视频（几百 MB）放进内存。
 */
object VideoEncoder {
    fun encode(nmv1: File, mp4: File, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        DataInputStream(nmv1.inputStream().buffered(1 shl 20)).use { input ->
            val magic = ByteArray(4).also { input.readFully(it) }
            if (String(magic, Charsets.US_ASCII) != "NMV1") throw IOException(tr("不是引擎输出的视频帧文件"))
            val head = ByteArray(16).also { input.readFully(it) }
            val b = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val w = b.int; val h = b.int; val count = b.int; val fps = b.int.coerceAtLeast(1)
            if (w <= 0 || h <= 0 || w % 2 != 0 || h % 2 != 0 || count <= 0) throw IOException(tr("视频头不合法"))

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, (w * h * fps * 0.12).toInt().coerceAtLeast(2_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            mp4.delete()
            val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val muxer = MediaMuxer(mp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var track = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            val rgb = ByteArray(w * h * 3)
            val frameUs = 1_000_000L / fps
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.start()

                fun drain(end: Boolean) {
                    while (true) {
                        val idx = codec.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                        when {
                            idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) return
                            idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true
                            }
                            idx >= 0 -> {
                                val buf = codec.getOutputBuffer(idx)!!
                                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                                if (info.size > 0 && started) {
                                    buf.position(info.offset); buf.limit(info.offset + info.size)
                                    muxer.writeSampleData(track, buf, info)
                                }
                                codec.releaseOutputBuffer(idx, false)
                                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                            }
                        }
                    }
                }

                for (i in 0 until count) {
                    input.readFully(rgb)
                    var inIdx = codec.dequeueInputBuffer(10_000)
                    while (inIdx < 0) { drain(false); inIdx = codec.dequeueInputBuffer(10_000) }
                    val image = codec.getInputImage(inIdx) ?: throw IOException(tr("编码器不给输入图像"))
                    fillYuv(image, rgb, w, h)
                    codec.queueInputBuffer(inIdx, 0, w * h * 3 / 2, i * frameUs, 0)
                    drain(false)
                    onProgress(i + 1, count)
                }
                var last = codec.dequeueInputBuffer(10_000)
                while (last < 0) { drain(false); last = codec.dequeueInputBuffer(10_000) }
                codec.queueInputBuffer(last, 0, 0, count * frameUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drain(true)
            } finally {
                runCatching { codec.stop() }; codec.release()
                if (started) runCatching { muxer.stop() }
                muxer.release()
            }
        }
    }

    /** RGB → YUV420（BT.601），按编码器给的 Image 平面布局写入，兼容 planar 与 semi-planar。 */
    private fun fillYuv(image: android.media.Image, rgb: ByteArray, w: Int, h: Int) {
        val (py, pu, pv) = image.planes.let { Triple(it[0], it[1], it[2]) }
        val yBuf = py.buffer; val uBuf = pu.buffer; val vBuf = pv.buffer
        for (y in 0 until h) {
            for (x in 0 until w) {
                val o = (y * w + x) * 3
                val r = rgb[o].toInt() and 0xFF; val g = rgb[o + 1].toInt() and 0xFF; val b = rgb[o + 2].toInt() and 0xFF
                yBuf.put(y * py.rowStride + x * py.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte())
                if (y % 2 == 0 && x % 2 == 0) {
                    val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                    uBuf.put((y / 2) * pu.rowStride + (x / 2) * pu.pixelStride, u)
                    vBuf.put((y / 2) * pv.rowStride + (x / 2) * pv.pixelStride, v)
                }
            }
        }
    }
}
