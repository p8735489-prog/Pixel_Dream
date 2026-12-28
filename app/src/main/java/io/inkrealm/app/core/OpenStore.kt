package io.inkrealm.app.core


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

    /** @param int8 文件头里带 comfy_quant 条目。 */
    fun review(tensors: Map<String, Tensor>, int8: Boolean = false): Verdict {
        val t = tensors.mapKeys { (name, _) -> PREFIXES.fold(name) { s, p -> s.removePrefix(p) } }
        val names = t.keys
        if (names.any { "lora_" in it }) throw Rejected("这是 LoRA，不是 DiT 主模型")
        if (names.any { "distilled_guidance_layer." in it }) throw Rejected("这看起来是 Chroma 检查点，目前引擎跑不了，无法导入")
        if (int8 || names.any { "comfy_quant" in it }) throw Rejected("int8 权重，引擎不支持")
        val dtypes = t.values.map { it.dtype }.toSet()
        fun has(prefix: String) = names.any { it.startsWith(prefix) }
        fun width(name: String) = t[name]?.shape?.firstOrNull()

        val verdict = when {
            has("llm_adapter.") -> Verdict(DitFamily.ANIMA_DIT, "anima_turbo_1_1", "anima")
            "y_embedder.layer_pool.weight" in names && has("pixel_blocks.") ->
                Verdict(DitFamily.IRIS, "iris_3b_turbo", "iris")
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
        if (verdict.convert != null) {
            if (dtypes.any { it != "F16" && it != "BF16" && it != "F32" }) throw Rejected("只能转换 16 位或 32 位权重")
        } else if (dtypes.none { it.startsWith("F8") }) {
            // 没有本机转换器的家族，只接受引擎能直接读的 fp8
            throw Rejected("该家族无法在本机转换，请选择 fp8 版本")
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

    /** 本机能用的家族关键字。没有转换器的家族只有 fp8 可用，需要 v79 以上的 NPU。 */
    fun searchTerms(arch: Int): List<String> =
        listOf("anima", "iris") + if (arch >= 79) listOf("z-image", "flux.2 klein", "flux.1") else emptyList()

    /** 强制锁定：仓库名或标签必须属于本机支持的家族，且不是 GGUF 仓库。 */
    fun supportedRepo(id: String, tags: List<String>, arch: Int): Boolean {
        val text = (listOf(id) + tags).joinToString(" ").lowercase()
        if ("gguf" in text) return false
        val names = mutableListOf("""anima(?![a-z])""", """(?<![a-z])iris(?![a-z])""")
        if (arch >= 79) names += listOf("""z[-_. ]?image""", """flux[-_. ]?2[-_. ]?klein""", """flux[-_. ]?1(?![0-9])""")
        return names.any { Regex(it).containsMatchIn(text) }
    }

    /** 仓库里可能是 DiT 主模型的文件：按扩展名、大小和路径粗筛，是否放行由 [review] 决定。 */
    fun candidate(path: String, bytes: Long): Boolean {
        val p = path.lowercase()
        if (!p.endsWith(".safetensors") || bytes < 500_000_000L) return false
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
