package io.inkrealm.app.core

import java.io.DataInputStream
import java.io.File

/** 只读文件头，认出权重精度和 LoRA 适用的模型家族；认不出返回 null。 */
object Inspect {
    private val GGUF_TYPES = mapOf(
        0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 6 to "Q5_0", 7 to "Q5_1", 8 to "Q8_0", 9 to "Q2_K",
        10 to "Q3_K", 11 to "Q4_K", 12 to "Q5_K", 13 to "Q6_K", 24 to "INT8", 30 to "BF16",
    )

    /** 模型目录里 DiT 主权重占元素最多的类型。 */
    fun precision(dir: File): String? = runCatching {
        val gguf = File(dir, "dit.gguf")
        val st = File(dir, "dit.safetensors")
        when {
            gguf.isFile -> ggufPrecision(gguf)
            st.isFile -> DitImport.safetensorsHeader(st)?.let { json ->
                dominant(OpenStore.safetensors(json).values.map { it.dtype to it.shape.fold(1L, Long::times) })
            }
            else -> null
        }
    }.getOrNull()

    private fun dominant(entries: List<Pair<String, Long>>): String? =
        entries.groupBy({ it.first }, { it.second }).maxByOrNull { it.value.sum() }?.key

    internal fun ggufPrecision(file: File): String? =
        ggufTensors(file)?.let { list -> dominant(list.map { it.second.dtype to it.second.shape.fold(1L, Long::times) }) }

    /** GGUF 里的张量名、形状（换成 safetensors 的外层在前顺序）和类型；不是 GGUF 返回 null。 */
    fun ggufTensors(file: File): List<Pair<String, OpenStore.Tensor>>? = DataInputStream(file.inputStream().buffered()).use { input ->
        fun u32() = Integer.reverseBytes(input.readInt())
        fun u64() = java.lang.Long.reverseBytes(input.readLong())
        fun skip(n: Long) {
            var left = n
            while (left > 0) {
                val done = input.skip(left)
                if (done <= 0) { input.readByte(); left-- } else left -= done
            }
        }
        fun string() { val n = u64(); require(n in 0..(1L shl 24)); skip(n) }
        fun name(): String {
            val n = u64()
            require(n in 0..(1L shl 16))
            return ByteArray(n.toInt()).also { input.readFully(it) }.decodeToString()
        }
        fun value(type: Int) {
            when (type) {
                0, 1, 7 -> skip(1)
                2, 3 -> skip(2)
                4, 5, 6 -> skip(4)
                10, 11, 12 -> skip(8)
                8 -> string()
                9 -> {
                    val item = u32()
                    val count = u64()
                    require(count in 0..10_000_000L)
                    repeat(count.toInt()) { value(item) }
                }
                else -> error("未知的 GGUF 类型 $type")
            }
        }
        if (u32() != 0x46554747) return null   // "GGUF"
        u32()
        val tensors = u64()
        val pairs = u64()
        require(tensors in 0..100_000L && pairs in 0..100_000L)
        repeat(pairs.toInt()) { string(); value(u32()) }
        List(tensors.toInt()) {
            val tensor = name()
            val shape = List(u32()) { u64() }.reversed()
            val type = u32()
            u64()
            tensor to OpenStore.Tensor(shape, GGUF_TYPES[type] ?: "type$type")
        }
    }

    /** 按 LoRA 文件头里的底模说明和张量名判断家族。 */
    fun loraFamily(header: String): String? {
        val o = runCatching { org.json.JSONObject(header) }.getOrNull() ?: return null
        val meta = o.optJSONObject("__metadata__")
        val declared = listOf("ss_base_model_version", "modelspec.architecture", "base_model")
            .joinToString(" ") { meta?.optString(it).orEmpty() }.lowercase()
        listOf(
            "z-image" to "Z-Image", "zimage" to "Z-Image", "krea" to "Krea 2", "anima" to "Anima", "qwen" to "Qwen Image",
            "flux2" to "FLUX.2", "flux.2" to "FLUX.2", "flux" to "FLUX.1", "wan" to "Wan", "sdxl" to "SDXL", "stable-diffusion-xl" to "SDXL",
        ).firstOrNull { it.first in declared }?.let { return it.second }
        val names = o.keys().asSequence().filter { it != "__metadata__" }.toList()
        fun has(s: String) = names.any { s in it }
        return when {
            has("double_stream_modulation") -> "FLUX.2"
            has("txtfusion") -> "Krea 2"
            has("llm_adapter") || has("adaln_modulation_self_attn") -> "Anima"
            has("noise_refiner") || has("context_refiner") || (has("layers.") && has("adaLN_modulation")) -> "Z-Image"
            has("img_mlp") && has("transformer_blocks") -> "Qwen Image"
            has("video_embedder") || has("shared_block_modulation") -> "MOSS-Image"
            has("double_blocks") || has("single_transformer_blocks") -> "FLUX"
            has("cross_attn") && has("self_attn") -> "Wan"
            has("input_blocks") || has("down_blocks") || has("lora_te") -> "SD / SDXL"
            else -> null
        }
    }
}
