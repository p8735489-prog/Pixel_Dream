package io.inkrealm.app.core

// DiT 的内存规划和启动参数，移植自 Nightmare 的 DitMemoryPlan / BackendProcess / DitRoute（只保留文生图用到的部分）。
// 对照上游 327104b7：运行模式（DitRoute.RunOn）、INT8 矩阵单元（hmxEnv）、8s Gen 3/4 路线、Krea 2 内存实测值。

/** 这些芯片（v69，8 Gen 1 系）的 NPU 在 DiT 上会卡死，上游靠 HexAnima 或整个跑 CPU；本版本不开放。 */
private val DIT_UNSUPPORTED_SOCS = setOf("SM8450", "SM8475", "SM7475")
private val DIT_SKEL_ARCHES = setOf(73, 75, 79, 81, 85)
private const val GIB = 1L shl 30

/** 引擎 --dit_params 里“整个模型在 CPU”和“只有解码在 CPU”的后端写法（上游 BlankDiagnosis）。 */
const val BACKEND_CPU_ALL = "diffusion=CPU,te=CPU,vae=CPU"
const val BACKEND_CPU_VAE = "diffusion=HTP0,te=HTP0,vae=CPU"

/**
 * 用户可选的运行方式（上游 DitRoute.RunOn 的子集）。
 * GPU 没有搬：它需要另一个 OpenCL 版引擎和一套内存门槛。
 */
enum class RunOn(val label: String, val hint: String) {
    AUTO("自动", "按芯片和模型自动选择；支持的模型在 NPU 上用 INT8 更快"),
    NPU("NPU（16 位）", "不用 INT8，画面与旧版本一致，较慢"),
    NPU_INT8("NPU INT8", "强制 INT8 矩阵单元；画面会和 16 位略有不同"),
    CPU("CPU", "整个模型跑在 CPU 上，很慢，只用于排查问题");

    companion object {
        fun fromName(name: String?): RunOn = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/**
 * 上游逐个让用户肉眼验收过 INT8 画面的家族（DitRoute.INT8_FAMILIES）：MOSS、Krea 2、Anima、FLUX.2、Z-Image。
 * 家族没有验收就不进「自动」，也不给选。
 */
val INT8_FAMILIES = setOf("moss", "krea2", "anima_dit", "flux2", "zimage")

/** 8s Gen 3 / 8s Gen 4：NPU 没有 fp16 矩阵单元，DiT 走 INT8 矩阵单元。 */
fun Chip.ditNoHmx(): Boolean = Chips.noFp16(this)

/** INT8 矩阵单元的内核只在 v73～v81 的 skel 里有（上游 I8_HMX_ARCHES）。 */
private fun Chip.i8Hmx(enabled: Boolean): Boolean = enabled && ditNoHmx() && arch in 73..81

/** 这颗芯片根本跑不了这个模型：Iris 在无 fp16 矩阵单元的芯片上出噪点，上游 chipBlocked。 */
private fun DitSpec.chipBlocked(chip: Chip): Boolean = family == "iris" && chip.ditNoHmx()

/** 挑出本机能跑的最优一套文件；null 表示跑不了。 */
fun DitSpec.buildFor(chip: Chip, ramBytes: Long): DitBuild? =
    if (!chip.qualcomm || !Chips.isKnown(chip) || chip.soc in DIT_UNSUPPORTED_SOCS || chipBlocked(chip) ||
        (id == "minimax_h3_fast" && chip.arch >= 79)) null
    else builds.firstOrNull { b ->
        val ramOk = b.minRamBytes == 0L || ramBytes >= b.minRamBytes
        // 8s 系用更低的门槛（MOSS）：它们是 v73，按架构会被当成 8 Gen 2
        val arch = chip.arch >= b.minArch || (b.noFp16MinArch > 0 && chip.ditNoHmx() && chip.arch >= b.noFp16MinArch)
        arch && ramOk
    }

/** 本机跑不了时的原因（中文原文和参数，界面再翻译）；null 表示能跑。判断顺序与 [buildFor] 一致。 */
fun DitSpec.unusableReason(chip: Chip, ramBytes: Long): Pair<String, String>? {
    if (buildFor(chip, ramBytes) != null) return null
    val minArch = builds.minOf { it.minArch }
    val minRam = builds.minOf { it.minRamBytes }
    return when {
        !chip.qualcomm -> "需要高通骁龙芯片" to ""
        !Chips.isKnown(chip) || chip.soc in DIT_UNSUPPORTED_SOCS || chipBlocked(chip) -> "该芯片不支持此模型：{0}" to chip.soc
        chip.arch < minArch -> "需要 Hexagon v{0} 或更新" to minArch.toString()
        ramBytes < minRam -> "运行内存不足，需要约 {0} GB" to ((minRam shr 30) + 2).toString()
        else -> "该芯片不支持此模型：{0}" to chip.soc
    }
}

/** MiniMax H3 有两个版本，列表里只显示适合本机架构的那个。 */
fun hiddenForArch(id: String, arch: Int): Boolean =
    if (arch >= 79) id == "minimax_h3_fast" else id == "minimax_h3_image"

data class DitLaunch(val args: List<String>, val env: Map<String, String>)

/** 这次启动是否用 INT8 乘法（GGML_HEXAGON_W8A8）：用户选了 INT8，或「自动」且这个家族验收过。 */
fun int8Wanted(spec: DitSpec, chip: Chip, runOn: RunOn, int8Helps: Boolean = true): Boolean {
    // 8s 系本来就只有 INT8 这一个矩阵单元，由 hmxEnv 的专用分支处理
    if (chip.ditNoHmx() || chip.arch !in 75..81 || spec.family !in INT8_FAMILIES || !int8Helps) return false
    return runOn == RunOn.NPU_INT8 || runOn == RunOn.AUTO
}

/** 8s 系上解码也走 NPU 的家族（上游 int8Decode：FLUX.2 的解码器，MOSS 同用）。 */
private val INT8_DECODE_FAMILIES = setOf("moss", "flux2")

/** v73 的屏蔽算子表（上游 lowArchOpFilter）：INT8-only 的启动已经修好卷积，不再屏蔽 CONV_2D_UPSCALE/SITU。 */
fun lowArchOpFilter(arch: Int, int8Only: Boolean = false): String = when {
    int8Only -> if (arch < 75) "CONCAT|SWIGLU" else "CONCAT"
    arch < 75 -> "CONV_2D_UPSCALE|CONCAT|SWIGLU|SITU"
    else -> "CONV_2D_UPSCALE|CONCAT"
}

/** 矩阵单元相关的环境变量（上游 BackendProcess.hmxEnv）。 */
fun hmxEnv(spec: DitSpec, chip: Chip, runOn: RunOn, int8Hmx: Boolean = true, int8Helps: Boolean = true): Map<String, String> = when {
    int8Wanted(spec, chip, runOn, int8Helps) -> mapOf("GGML_HEXAGON_W8A8" to "1")
    !chip.ditNoHmx() -> emptyMap()
    chip.i8Hmx(int8Hmx) -> buildMap {
        put("GGML_HEXAGON_W8A8", "1")
        put("GGML_HEXAGON_HMX_I8ONLY", "1")
        put("NM_CONV3D_I8", "0")   // 上游 1.6.500 引擎要求和 I8ONLY 一起设置
        // 没有 fp16 矩阵单元时 VAE 的卷积在 NPU 上会崩，解码默认放 CPU；FLUX.2 / MOSS 的解码器有 INT8 卷积可以留在 NPU
        if (spec.family !in INT8_DECODE_FAMILIES) put("NM_DIT_BACKEND", BACKEND_CPU_VAE)
    }
    else -> mapOf("GGML_HEXAGON_NHMX" to "0", "NM_DIT_BACKEND" to BACKEND_CPU_VAE)
}

/** Klein 4B 文生图整个放进内存的估算（上游 kleinFootprint，S25 12GB 实测）：5.13 GB + 0.66 GB/百万像素。 */
fun kleinWholeBytes(width: Int, height: Int): Long =
    (5_130_000_000.0 + 660_000_000.0 * width.toLong() * height / 1_000_000.0).toLong()

/** 12GB 机型实际上报约 11 GiB。 */
const val KEEP_RUNNERS_RAM = 10_500_000_000L
private val SPECTRUM_FAMILIES = setOf("anima_dit", "moss")

/** 启动后至少要留出的空闲内存（上游 DitMemoryPlan.FLOOR）。 */
const val DIT_FLOOR_BYTES = 2_000_000_000L

fun ditLaunch(
    spec: DitSpec,
    chip: Chip,
    ramBytes: Long,
    availBytes: Long,
    runOn: RunOn = RunOn.AUTO,
    int8Hmx: Boolean = true,
    int8Helps: Boolean = true,
    width: Int = 1024,
    height: Int = 1024,
    budgetCap: Double? = null,
    spectrum: Boolean = false,
    keepRunners: Boolean = false,
    mmap: Boolean = false,
    threads: Int = 0,
): DitLaunch {
    val old = chip.arch < 79
    val big = ramBytes >= 13 * GIB
    // 限制引擎占用的显存（GiB）
    val planned: String? = when {
        old -> if (chip.arch < 75) "2.0" else "2.75"
        spec.family == "fibo2" && availBytes < 8_100_000_000L -> "4"
        spec.family in setOf("krea2", "zimage", "flux1", "ideogram", "h3image", "moss") -> {
            // Krea 2 整个加载实测 12GB 机型约 7.7 GB、16GB 机型约 7.4 GB（上游 2026-12-19 修正：旧值 5.8 偏低，
            // 实测会被 lmkd 杀掉）；5 GiB 档在 12GB 机型约 5.4 GB。12GB 机型启动后留 1.5 GB，大内存机型留 2 GB。
            val whole = if (big) 7_400_000_000L else 7_700_000_000L
            val floor = if (big) DIT_FLOOR_BYTES else 1_500_000_000L
            val five = if (big) 4_600_000_000L else 5_400_000_000L
            when {
                availBytes >= whole + floor -> null
                availBytes >= five + floor -> "5"
                else -> "4"
            }
        }
        // Klein 4B（上游 #170）：整个放进去会把 12GB 机型从 5.4 GB 空闲压到 0.5 GB，被系统杀掉
        spec.family == "flux2" && spec.id != "flux2_klein_9b" ->
            if (availBytes >= kleinWholeBytes(width, height) + DIT_FLOOR_BYTES) null else "2.75"
        else -> null
    }
    // NPU 拒绝过映射的模型：用记下的更小预算
    val budget = if (budgetCap != null && (planned?.toDoubleOrNull() ?: Double.MAX_VALUE) > budgetCap) budgetCap.toString() else planned
    val i8Only = chip.i8Hmx(int8Hmx)
    // 低架构（v73/v75）要屏蔽个别算子；INT8-only 的 8s 系不再屏蔽卷积
    fun MutableMap<String, String>.lowArch() {
        put("GGML_HEXAGON_OPFUSION", "0")
        put("GGML_HEXAGON_OPFILTER", lowArchOpFilter(chip.arch, i8Only))
    }
    if (spec.family == "wan") {
        // 视频走自己的内存预算（按片段长度算），不套图像模型的显存规则
        val env = buildMap {
            if (chip.arch in DIT_SKEL_ARCHES) put("GGML_HEXAGON_ARCH", chip.arch.toString())
            putAll(hmxEnv(spec, chip, runOn, int8Hmx, int8Helps))
            // 8 Elite 系 6 个 HVX 线程会让每段视频变成闪烁的色块，只给视频限 4 个（上游 hvxEnv，#169/#186）
            put("GGML_HEXAGON_NHVX", "4")
            if (old) lowArch()
            if (runOn == RunOn.CPU) put("NM_DIT_BACKEND", BACKEND_CPU_ALL)
        }
        return DitLaunch(if (old) listOf("--dit_params_backend", "all=disk") else emptyList(), env)
    }
    val args = buildList {
        val stream = old || budget != null || (spec.family == "zimage" && ramBytes < 13 * GIB)
        // Klein 4B 也开 te=disk：文本编码器 1.7 GB 编码完就释放（上游 2026-12-19 实测，空闲内存 0.67→2.08 GB 且不慢）
        if (spec.family == "zimage" || spec.family == "flux2") add("--lowram")
        if (stream) { add("--dit_params_backend"); add("all=disk") }
        add("--no_img2img")
    }
    val env = buildMap {
        budget?.let { put("DIT_MAX_VRAM", it) }
        if (spec.family == "flux2" || spec.family == "flux3" || spec.family == "fibo2" || spec.family == "moss") put("NM_VAE_TILE_LATENT", "16")
        // Anima/Iris：MUL_MAT_ADD 融合会把加法算错，出黑图或噪点，关掉这一项
        if (spec.family == "anima_dit" || spec.family == "iris") put("GGML_HEXAGON_OPFUSION", "246")
        // FLUX.1：两个文本编码器都放 CPU，DiT 与 VAE 放 NPU（上游实测配置）
        if (spec.family == "flux1") put("NM_DIT_BACKEND", "diffusion=HTP0,te=CPU,vae=HTP0")
        if (spec.family == "fibo2" || spec.family == "h3image") put("NM_VAE_TILE_LATENT", "16")
        if (spec.id == "nitrofusion2") put("NM_DIT_FLOW_SHIFT", "6")
        if (chip.arch in DIT_SKEL_ARCHES) put("GGML_HEXAGON_ARCH", chip.arch.toString())
        putAll(hmxEnv(spec, chip, runOn, int8Hmx, int8Helps))
        // MOSS 的 DiT 不再每张图后丢掉重读（引擎 dit/171）：只在空闲内存放得下 DiT 再加 2.5 GB 时
        if (spec.family == "moss" && budget == null && !old && runOn != RunOn.CPU) {
            val dit = spec.builds.firstOrNull()?.files?.firstOrNull { it.name.startsWith("dit.") }?.bytes ?: 0L
            if (dit > 0 && availBytes >= dit + 2_500_000_000L) put("NM_KEEP_DIT", "1")
        }
        // 上游的两个提速开关。常驻权重只给 Anima（MOSS 开了会卡死），且要 12GB 级内存
        if (runOn != RunOn.CPU) {
            if (keepRunners && spec.family == "anima_dit" && ramBytes >= KEEP_RUNNERS_RAM) put("NM_KEEP_RUNNERS", "1")
            if (spectrum && spec.family in SPECTRUM_FAMILIES) put("NM_SPECTRUM", "4")
        }
        if (mmap) put("NM_DIT_MMAP", "1")
        if (threads > 0) put("NM_DIT_THREADS", threads.toString())
        // 超大尺寸：VAE 分小块解码，压低解码时的内存峰值
        if (isHugeSize(width, height)) put("NM_VAE_TILE_LATENT", "16")
        if (old) lowArch()   // v79 以下一律不融合
        // 用户选了 CPU：整个 DiT 在 CPU，放在 FLUX.1 的后端设置之后，所以覆盖它
        if (runOn == RunOn.CPU) put("NM_DIT_BACKEND", BACKEND_CPU_ALL)
    }
    return DitLaunch(args, env)
}

/** 2048×1536 及以上。 */
fun isHugeSize(width: Int, height: Int): Boolean = width.toLong() * height >= 2048L * 1536
