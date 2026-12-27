package io.inkrealm.app.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 开源商店的审核规则：只放行能确认家族、引擎能跑（或本机能转换）的 DiT 主模型。 */
object OpenStore {
    /** 一个张量：形状按 safetensors 的顺序（外层在前）。 */
    data class Tensor(val shape: List<Long>, val dtype: String)

    /** 审核通过后的结果：companion 是商店里提供文本编码器等配套文件的模型 id。 */
    data class Verdict(val family: DitFamily, val companion: String, val convert: String?)

    /** message 是中文原文，界面显示时再翻译。 */
    class Rejected(message: String) : Exception(message)

    private val PREFIXES = listOf("model.diffusion_model.", "diffusion_model.", "net.")

    fun safetensors(json: String): Map<String, Tensor> {
        val o = org.json.JSONObject(json)
        return o.keys().asSequence().filter { it != "__metadata__" }.associateWith { name ->
            val t = o.getJSONObject(name)
            val s = t.getJSONArray("shape")
            Tensor((0 until s.length()).map { s.getLong(it) }, t.optString("dtype"))
        }
    }

    /** 解析 GGUF 文件头（只需要张量表）；数据不够长时抛异常。 */
    fun gguf(bytes: ByteArray): Map<String, Tensor> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (b.int != 0x46554747) throw Rejected("不是有效的 GGUF 文件")
        if (b.int < 2) throw Rejected("不是有效的 GGUF 文件")
        val tensors = b.long
        val kvs = b.long
        if (tensors !in 1..100_000 || kvs !in 0..10_000) throw Rejected("不是有效的 GGUF 文件")
        fun string(): String {
            val n = b.long.toInt()
            require(n in 0..b.remaining())
            return String(ByteArray(n).also { b.get(it) }, Charsets.UTF_8)
        }
        fun skip(type: Int) {
            when (type) {
                0, 1, 7 -> b.get()
                2, 3 -> b.short
                4, 5, 6 -> b.int
                10, 11, 12 -> b.long
                8 -> string()
                9 -> {
                    val item = b.int
                    val count = b.long
                    require(count in 0..b.remaining())
                    repeat(count.toInt()) { skip(item) }
                }
                else -> throw Rejected("不是有效的 GGUF 文件")
            }
        }
        repeat(kvs.toInt()) { string(); skip(b.int) }
        return buildMap {
            repeat(tensors.toInt()) {
                val name = string()
                val dims = LongArray(b.int.also { require(it in 0..8) }) { b.long }
                val type = b.int
                b.long
                put(name, Tensor(dims.reversed(), "GGML_$type"))
            }
        }
    }

    /** @param int8 文件头里带 comfy_quant 条目。 */
    fun review(tensors: Map<String, Tensor>, gguf: Boolean, int8: Boolean = false): Verdict {
        val t = tensors.mapKeys { (name, _) -> PREFIXES.fold(name) { s, p -> s.removePrefix(p) } }
        val names = t.keys
        if (names.any { "lora_" in it }) throw Rejected("这是 LoRA，不是 DiT 主模型")
        if (names.any { "distilled_guidance_layer." in it }) throw Rejected("这看起来是 Chroma 检查点，目前引擎跑不了，无法导入")
        if (int8 || names.any { "comfy_quant" in it }) throw Rejected("int8 权重，引擎不支持")
        val dtypes = t.values.map { it.dtype }.toSet()
        fun has(prefix: String) = names.any { it.startsWith(prefix) }
        fun width(name: String) = t[name]?.shape?.firstOrNull()

        val verdict = when {
            has("llm_adapter.") -> Verdict(DitFamily.ANIMA_DIT, "anima_turbo_1_1", if (gguf) null else "anima")
            "y_embedder.layer_pool.weight" in names && has("pixel_blocks.") ->
                Verdict(DitFamily.IRIS, "iris_3b_turbo", if (gguf) null else "iris")
            has("noise_refiner.") && t["cap_embedder.0.weight"]?.shape == listOf(2560L) ->
                Verdict(DitFamily.ZIMAGE, "z_image_turbo", null)
            has("double_stream_modulation_img.") && width("img_in.weight") == 3072L ->
                Verdict(DitFamily.FLUX2, "flux2_klein_4b", null)
            has("double_stream_modulation_img.") && width("img_in.weight") == 4096L ->
                Verdict(DitFamily.FLUX2, "flux2_klein_9b", null)
            has("double_blocks.") && has("vector_in.") && t["img_in.weight"]?.shape == listOf(3072L, 64L) ->
                Verdict(DitFamily.FLUX1, "flux1_dev", null)
            else -> throw Rejected("无法确认是受支持的 DiT 家族")
        }
        if (!gguf) {
            if (verdict.convert != null) {
                if (dtypes.any { it != "F16" && it != "BF16" && it != "F32" }) throw Rejected("只能转换 16 位或 32 位权重")
            } else if (verdict.family != DitFamily.ANIMA_DIT && dtypes.none { it.startsWith("F8") }) {
                // 没有本机转换器的家族，只接受引擎能直接读的 fp8
                throw Rejected("该家族无法在本机转换，请选择 GGUF 或 fp8 版本")
            }
        }
        return verdict
    }

    fun candidateLora(path: String, bytes: Long): Boolean =
        path.lowercase().endsWith(".safetensors") && bytes in 1_000L..3_000_000_000L

    /** 只放行能挂到 DiT 上的 LoRA：必须是 LoRA 权重，且不是 SD/SDXL 的 UNet、CLIP 结构。 */
    fun reviewLora(names: Set<String>) {
        if (names.none { n -> listOf("lora_A", "lora_B", "lora_down", "lora_up").any { it in n } }) {
            throw Rejected("不是 LoRA 权重文件")
        }
        val unet = listOf("down_blocks", "up_blocks", "input_blocks", "output_blocks", "lora_te")
        if (names.any { n -> unet.any { it in n } }) throw Rejected("这是 SD/SDXL LoRA，DiT 引擎无法使用")
    }

    /** 仓库里可能是 DiT 主模型的文件：按扩展名、大小和路径粗筛，是否放行由 [review] 决定。 */
    fun candidate(path: String, bytes: Long): Boolean {
        val p = path.lowercase()
        if (!(p.endsWith(".safetensors") || p.endsWith(".gguf")) || bytes < 500_000_000L) return false
        if (Regex("""-\d{5}-of-\d{5}""").containsMatchIn(p)) return false   // 分片权重装不了
        return listOf("lora", "text_encoder", "vae/", "clip", "t5", "mmproj").none { it in p }
    }

    private val IMAGE = Regex("""!\[[^\]]*]\(\s*([^)\s]+)|<img[^>]+src\s*=\s*["']([^"']+)|^\s*url:\s*["']?([^"'\s]+)""", RegexOption.MULTILINE)

    /** 模型页图片：优先取说明文档里第一张图（跳过徽章），没有就取仓库里的图片文件。 */
    fun pageImage(repo: String, readme: String, files: List<String>): String? {
        fun picture(s: String) = s.substringBefore('?').lowercase().let { p -> listOf(".png", ".jpg", ".jpeg", ".webp").any(p::endsWith) }
        val link = IMAGE.findAll(readme).map { m -> m.groupValues.drop(1).first { it.isNotEmpty() } }.firstOrNull(::picture)
        val found = link ?: files.firstOrNull(::picture) ?: return null
        return when {
            found.startsWith("https://") -> found.replace("/blob/", "/resolve/")
            "://" in found -> null
            else -> "https://huggingface.co/$repo/resolve/main/" + found.removePrefix("./").removePrefix("/").replace(" ", "%20")
        }
    }
}
