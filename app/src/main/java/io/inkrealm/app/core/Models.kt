package io.inkrealm.app.core

/** 引擎的 --type 参数，决定走哪条推理管线。 */
enum class EngineType(val flag: String, val needsNpu: Boolean, val isSdxl: Boolean) {
    SD15_NPU("sd15npu", true, false),
    SD15_CPU("sd15cpu", false, false),
    /** 9 通道 inpaint UNet：和 sd15npu 同样的文件布局，但模型能“看见”要补的洞。 */
    SD15_INPAINT("sd15npu_inpaint", true, false),
    SDXL_NPU("sdxl", true, true),
    SDXL_MNN("sdxlmnn", false, true),
    ANIMA("anima", true, false),
    KLEIN("klein", true, false),
    ZIMAGE("zimage", true, false),
    KREA2("krea2", true, false),
    QWEN21("qwen21", true, false),
    IRIS("iris", true, false),
    /** Wan 视频模型：走 /video 接口，输出 MP4，不是单张图。 */
    WAN("wan", true, false);

    /** DiT 模型走单独下载的 DiT 引擎，不是 QNN 预编译图。 */
    val isDit: Boolean get() = this == KLEIN || this == ZIMAGE || this == KREA2 || this == QWEN21 || this == IRIS || this == WAN

    /** 只有 SD 1.5 的 NPU / CPU 图能在 512 附近自选尺寸；其余都是固定画布。 */
    val freeSize: Boolean get() = this == SD15_CPU || this == SD15_INPAINT

    companion object {
        fun fromFlag(flag: String): EngineType? = entries.firstOrNull { it.flag == flag }
    }
}

/** 手机芯片能力。arch 是 Hexagon 版本号，0 表示未知或不是骁龙。 */
data class Chip(val soc: String, val arch: Int, val vtcmMb: Int, val qualcomm: Boolean)

/** 同一个模型针对不同芯片的一个下载包。bytes 是精确大小，用于校验完整性。 */
data class ModelBuild(val file: String, val bytes: Long, val minArch: Int, val minVtcmMb: Int)

data class ModelSpec(
    val id: String,
    val label: String,
    val type: EngineType,
    val baseUrl: String,
    val builds: List<ModelBuild>,   // 按优先级从高到低排列
    val prompt: String,
    val negative: String,
    val steps: Int = 20,
    val cfg: Float = 7f,
    val sampler: String = "dpm",
) {
    /** 挑出本机能跑的最优下载包；返回 null 表示这台手机跑不了。 */
    fun buildFor(chip: Chip): ModelBuild? =
        if (!chip.qualcomm) null
        else builds.firstOrNull { chip.arch >= it.minArch && chip.vtcmMb >= it.minVtcmMb }
}

object Chips {
    /** 芯片型号 → Hexagon 版本（数据来自 Nightmare 的 DeviceProbe，是实测表，不要凭猜测添加）。 */
    private val ARCH = mapOf(
        "SM8350" to 68,
        "SM8450" to 69, "SM8475" to 69,
        "SM8550" to 73, "SM8550P" to 73, "QCS8550" to 73, "QCM8550" to 73,
        "SM8650" to 75, "SM8650P" to 75,
        "SM8750" to 79, "SM8750P" to 79,
        "SM8850" to 81, "SM8850P" to 81,
        // 8 Gen 5：上游实测三次均为 v81（DeviceProbe.SOC_TO_ARCH）；不入表时按部件号会掉到 v68 最低档
        "SM8845" to 81,
        "SM8975" to 85,
        "SM8735" to 73, "SM8635" to 73, "SM7675" to 73,
    )
    private val VTCM_8MB = setOf(
        "SM8450", "SM8475", "SM8550", "SM8550P", "QCS8550", "QCM8550",
        "SM8650", "SM8650P", "SM8750", "SM8750P", "SM8850", "SM8850P",
        "SM8975", "SM8735", "SM8845",
    )

    fun describe(socModel: String, manufacturer: String): Chip {
        val soc = socModel.uppercase()
        val qualcomm = soc in ARCH || manufacturer.uppercase().let { "QUALCOMM" in it || it == "QTI" }
        // 表里没有的骁龙按最低档处理：宁可慢，也不能加载不兼容的模型
        val arch = ARCH[soc] ?: if (qualcomm) 68 else 0
        val vtcm = if (soc in VTCM_8MB) 8 else if (soc in VTCM_4MB) 4 else if (qualcomm) 2 else 0
        return Chip(soc, arch, vtcm, qualcomm)
    }

    /** 只有 4 MB VTCM 的芯片（8s Gen 3，实测）：高于 min 档的 2，低于 8gen2 档的 8。上游 SOC_HAS_4MB_VTCM。 */
    private val VTCM_4MB = setOf("SM8635")

    /**
     * NPU 没有 fp16 执行单元的芯片：8s Gen 4 / 8s Gen 3（都是 v73）。
     * 它们的 DiT 走 INT8 矩阵单元路线；上游 DeviceProbe.NO_FP16_SOCS / DIT_NO_HMX_SOCS。
     */
    val NO_FP16_SOCS = mapOf("SM8735" to "8s Gen 4", "SM8635" to "8s Gen 3")

    fun noFp16(chip: Chip): Boolean = chip.qualcomm && chip.soc in NO_FP16_SOCS

    fun isKnown(chip: Chip): Boolean = chip.soc in ARCH
}

object Catalog {
    private const val SD15 = "https://huggingface.co/xororz/sd-qnn/resolve/main/"
    private const val SDXL = "https://huggingface.co/xororz/sdxl-qnn/resolve/main/"

    private const val NEG = "lowres, bad anatomy, bad hands, missing fingers, worst quality, low quality, blurry, watermark,"

    private fun sd15(id: String, label: String, stem: String, b2: Long, b1: Long, bMin: Long, prompt: String) =
        ModelSpec(
            id, label, EngineType.SD15_NPU, SD15,
            listOf(
                ModelBuild("${stem}_qnn2.28_8gen2.zip", b2, 73, 8),
                ModelBuild("${stem}_qnn2.28_8gen1.zip", b1, 69, 8),
                ModelBuild("${stem}_qnn2.28_min.zip", bMin, 68, 2),
            ),
            prompt, NEG,
        )

    private fun sdxl(id: String, label: String, stem: String, bytes: Long) =
        ModelSpec(
            id, label, EngineType.SDXL_NPU, SDXL,
            listOf(ModelBuild("${stem}_qnn2.28_8gen3.zip", bytes, 75, 8)),
            "masterpiece, best quality, a quiet lake at sunrise, mist, detailed", NEG,
        )

    private const val ANIMA = "https://huggingface.co/xororz/anima-qnn/resolve/main/"
    private fun anima(id: String, label: String, stem: String, bytes: Long) =
        ModelSpec(
            id, label, EngineType.ANIMA, ANIMA,
            listOf(ModelBuild("${stem}_qnn2.28_8gen3.zip", bytes, 75, 8)),
            "masterpiece, best quality, 1girl, solo, looking at viewer, outdoors", "",
            steps = 10, cfg = 1f, sampler = "euler",   // Turbo 蒸馏模型，步数和 CFG 都要低
        )

    // 9 通道 inpaint UNet：局部重绘时模型能真正“看见”要补的洞，效果比普通模型按遮罩混合好得多。
    private const val INPAINT = "https://huggingface.co/AbrahamPJ/absolutereality-inpainting-qnn/resolve/main/"

    private fun inpaint(id: String, label: String, stem: String, b2: Long, bMin: Long, prompt: String) =
        ModelSpec(
            id, label, EngineType.SD15_INPAINT, INPAINT,
            listOf(
                ModelBuild("${stem}_qnn2.28fix228c_8gen2.zip", b2, 73, 8),
                ModelBuild("${stem}_qnn2.28fix228c_min.zip", bMin, 68, 2),
            ),
            prompt, NEG,
        )

    val all: List<ModelSpec> = listOf(
        sd15("absolutereality", "AbsoluteReality", "AbsoluteReality", 1_054_661_172, 1_059_732_796, 993_451_663,
            "masterpiece, best quality, realistic, a cat on grass,"),
        sd15("anythingv5", "Anything V5", "AnythingV5", 1_057_820_237, 1_061_290_117, 995_100_213,
            "masterpiece, best quality, 1girl, solo, white hair,"),
        sd15("chilloutmix", "ChilloutMix", "ChilloutMix", 1_069_856_038, 1_073_617_353, 1_007_485_231,
            "RAW photo, best quality, realistic, portrait, white shirt"),
        sd15("cuteyukimix", "CuteYukiMix", "CuteYukiMix", 1_057_299_173, 1_059_582_346, 993_526_703,
            "masterpiece, best quality, 1girl, solo, cute,"),
        sd15("qteamix", "QteaMix", "QteaMix", 1_056_615_116, 1_061_160_208, 995_347_176,
            "chibi, best quality, 1girl, solo, pink hair,"),
        inpaint("absreality_inpaint", "AbsoluteReality Inpaint", "AbsoluteRealityInpaint",
            1_232_146_314, 1_298_100_138,
            "masterpiece, best quality, realistic, a cat on grass,"),
        sdxl("sdxl_base", "SDXL Base 1.0", "sdxl_base", 3_753_226_114),
        sdxl("sdxl_dreamshaper", "DreamShaper XL", "dreamshaper", 3_753_755_544),
        sdxl("sdxl_juggernaut", "Juggernaut XL", "juggernaut", 3_747_687_306),
        sdxl("sdxl_realvis", "RealVis XL v5", "realvis_xl_v5", 3_499_694_289),
        sdxl("sdxl_epicrealism", "epiCRealism XL", "epic_realism", 3_502_991_005),
        sdxl("sdxl_cyberrealistic", "CyberRealistic v10", "cyber_realistic_v10", 3_745_235_842),
        sdxl("sdxl_illustrious", "Illustrious v16", "illustrious_v16", 3_726_876_852),
        sdxl("sdxl_animagine", "Animagine v4", "animagine_v4", 3_752_469_362),
        sdxl("sdxl_pony", "Pony Diffusion v6 XL", "ponydiffusion_v6xl", 3_725_876_252),
        sdxl("sdxl_novaanime", "NovaAnime v19", "novaanime_v19", 3_732_162_768),
        anima("anima_base", "Anima Base v1", "anima_base_v1_turbo", 4_290_828_128),
        anima("anima_yume", "AnimaYume v1", "animayume_v1_turbo", 4_287_096_388),
        anima("anima_cyberrealistic", "CyberRealistic v3", "cyberrealistic_v3_turbo", 4_853_683_064),
        anima("anima_miaomiao", "MiaoMiao v1.4", "miaomiao_v1.4_turbo", 4_299_044_507),
        anima("anima_novaanime25", "NovaAnime v2.5", "novaanime_v2.5_turbo", 4_290_744_025),
        anima("anima_novaanime3", "NovaAnime v3", "novaanime_v3_turbo", 4_292_018_537),
        anima("anima_rin_flanime", "Rin FlAnime v1", "rin_flanime_v1_turbo", 4_854_654_219),
        anima("anima_sam_realistic", "SAM Anima Realistic v2.3", "sam_anima_realistic_v2.3_turbo", 4_290_163_015),
        anima("anima_wai", "WAI Anima v1", "wai_anima_v1_turbo", 4_281_870_655),
    )

    fun byId(id: String): ModelSpec? = all.firstOrNull { it.id == id }

    /** 导入的 zip 没有元数据，靠里面的文件名判断类型。null 表示认不出来。 */
    fun detectType(files: Set<String>): EngineType? {
        // Anima 没有 pos_emb.bin，要先单独判断
        if (files.containsAll(listOf("tokenizer.json", "tokenizer_t5.json", "token_emb.bin", "clip.bin", "unet_part1.bin", "unet_part2.bin", "vae_decoder.bin"))) {
            return EngineType.ANIMA
        }
        if (!files.containsAll(listOf("tokenizer.json", "token_emb.bin", "pos_emb.bin"))) return null
        val sdxl = "token_emb_2.bin" in files
        return when {
            sdxl && files.containsAll(listOf("clip.mnn", "clip_2.mnn", "unet.mnn", "vae_decoder.mnn")) -> EngineType.SDXL_MNN
            sdxl && files.containsAll(listOf("clip.mnn", "clip_2.mnn", "unet.bin", "vae_decoder.bin")) -> EngineType.SDXL_NPU
            !sdxl && files.containsAll(listOf("clip_v2.mnn", "unet.mnn", "vae_decoder.mnn")) -> EngineType.SD15_CPU
            !sdxl && files.containsAll(listOf("clip_v2.mnn", "unet.bin", "vae_decoder.bin")) -> EngineType.SD15_NPU
            else -> null
        }
    }
}
