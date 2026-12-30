package io.inkrealm.app.convert

import java.io.File
import java.io.IOException

/**
 * 16/32 位 MOSS-Image `.safetensors` → 引擎可直接加载的 Q8_0 GGUF。
 * 规则移植自 Nightmare Mobile 的 MossGguf（CC BY-NC）：时间/视频嵌入与末层保留 F32，其余二维权重 Q8_0。
 */
object MossGguf {
    private val F32_PREFIXES = listOf("time_embedding.", "video_embedder.", "final_linear_video.")

    internal val rule = object : SafetensorsGguf.Rule() {
        override val prefixes = listOf("model.diffusion_model.")
        override val kv = listOf("general.architecture" to "moss_image")
        override val kvU32 = listOf("general.quantization_version" to 2, "general.file_type" to 7)
        // 有的检查点把行缩放存成 [out, 1]，引擎只认一维
        override fun sourceShape(name: String, shape: LongArray): LongArray =
            if (name.endsWith(".weight_scale")) longArrayOf(shape.fold(1L) { a, b -> a * b }) else shape
        override fun keep(name: String): Boolean = !name.endsWith(".comfy_quant")
        override fun check(names: List<String>) {
            if (names.none { it.startsWith("shared_block_modulation.") } || names.none { it.startsWith("video_embedder.") }) {
                throw IOException("not a MOSS-Image DiT")
            }
        }
        override fun type(name: String, outShape: LongArray, dtype: String): Int =
            if (outShape.size == 1 || outShape.last() % 32 != 0L || F32_PREFIXES.any { name.startsWith(it) }) SafetensorsGguf.F32
            else SafetensorsGguf.Q8_0
    }

    /** 只有纯 16/32 位权重才转换；fp8、int8 不走这里。 */
    fun converts(headerJson: String): Boolean = runCatching {
        val h = org.json.JSONObject(headerJson)
        val weights = h.keys().asSequence().filter { it.contains("layers.") && it.endsWith(".weight") }.map { h.getJSONObject(it) }.toList()
        weights.none { it.getString("dtype").startsWith("F8_") || it.getString("dtype") == "I8" } &&
            weights.any { it.getJSONArray("shape").length() == 2 && it.getString("dtype") in setOf("F16", "BF16", "F32") }
    }.getOrDefault(false)

    val converter = Converter { src, dst, onProgress, isCancelled -> SafetensorsGguf.convert(src, dst, rule, onProgress, isCancelled) }
}
