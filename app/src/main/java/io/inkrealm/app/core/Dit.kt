package io.inkrealm.app.core

// DiT 的内存规划和启动参数，移植自 Nightmare 的 DitMemoryPlan / BackendProcess（只保留文生图用到的部分）。

/** 这些芯片的 NPU 矩阵单元在 DiT 上会算错，上游需要特殊绕行，本版本先不开放。 */
private val DIT_UNSUPPORTED_SOCS = setOf("SM8735", "SM8635", "SM8450", "SM8475", "SM7475")
private val DIT_SKEL_ARCHES = setOf(73, 75, 79, 81, 85)
private const val GIB = 1L shl 30

/** 挑出本机能跑的最优一套文件；null 表示跑不了。 */
fun DitSpec.buildFor(chip: Chip, ramBytes: Long): DitBuild? =
    if (!chip.qualcomm || !Chips.isKnown(chip) || chip.soc in DIT_UNSUPPORTED_SOCS) null
    else builds.firstOrNull { chip.arch >= it.minArch && (it.minRamBytes == 0L || ramBytes >= it.minRamBytes) }

data class DitLaunch(val args: List<String>, val env: Map<String, String>)

fun ditLaunch(spec: DitSpec, chip: Chip, ramBytes: Long, availBytes: Long): DitLaunch {
    val old = chip.arch < 79
    // 限制引擎占用的显存（GiB）
    val budget: String? = when {
        old -> if (chip.arch < 75) "2.0" else "2.75"
        spec.family == "fibo2" && availBytes < 8_100_000_000L -> "4"
        spec.family in setOf("krea2", "zimage", "flux1", "ideogram", "h3image", "moss") -> {
            val whole = if (ramBytes >= 13 * GIB) 7_400_000_000L else 5_800_000_000L
            when {
                availBytes >= whole + 2_000_000_000L -> null
                availBytes >= 6_600_000_000L -> "5"
                else -> "4"
            }
        }
        else -> null
    }
    if (spec.family == "wan") {
        // 视频走自己的内存预算（按片段长度算），不套图像模型的显存规则
        val env = buildMap {
            if (chip.arch in DIT_SKEL_ARCHES) put("GGML_HEXAGON_ARCH", chip.arch.toString())
            if (old) {
                put("GGML_HEXAGON_OPFUSION", "0")
                put("GGML_HEXAGON_OPFILTER", if (chip.arch < 75) "CONV_2D_UPSCALE|CONCAT|SWIGLU" else "CONV_2D_UPSCALE|CONCAT")
            }
        }
        return DitLaunch(if (old) listOf("--dit_params_backend", "all=disk") else emptyList(), env)
    }
    val args = buildList {
        val stream = old || budget != null || (spec.family == "zimage" && ramBytes < 13 * GIB)
        if (spec.family == "zimage" || spec.id == "flux2_klein_9b") add("--lowram")
        if (stream) { add("--dit_params_backend"); add("all=disk") }
        add("--no_img2img")
    }
    val env = buildMap {
        budget?.let { put("DIT_MAX_VRAM", it) }
        if (spec.family == "flux2" || spec.family == "flux3" || spec.family == "fibo2") put("NM_VAE_TILE_LATENT", "16")
        // Anima/Iris：MUL_MAT_ADD 融合会把加法算错，出黑图或噪点，关掉这一项
        if (spec.family == "anima_dit" || spec.family == "iris") put("GGML_HEXAGON_OPFUSION", "246")
        // FLUX.1：两个文本编码器都放 CPU，DiT 与 VAE 放 NPU（上游实测配置）
        if (spec.family == "flux1") put("NM_DIT_BACKEND", "diffusion=HTP0,te=CPU,vae=HTP0")
        if (spec.family == "fibo2" || spec.family == "h3image") put("NM_VAE_TILE_LATENT", "16")
        if (spec.id == "nitrofusion2") put("NM_DIT_FLOW_SHIFT", "6")
        if (chip.arch in DIT_SKEL_ARCHES) put("GGML_HEXAGON_ARCH", chip.arch.toString())
        if (old) {   // v79 以下一律不融合
            put("GGML_HEXAGON_OPFUSION", "0")
            put("GGML_HEXAGON_OPFILTER", if (chip.arch < 75) "CONV_2D_UPSCALE|CONCAT|SWIGLU" else "CONV_2D_UPSCALE|CONCAT")
        }
    }
    return DitLaunch(args, env)
}
