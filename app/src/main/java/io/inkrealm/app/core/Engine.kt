package io.inkrealm.app.core

/** 引擎认识的采样器名字（显示名 to 接口值）。 */
val SAMPLERS = listOf(
    "DPM++ 2M" to "dpm",
    "DPM++ 2M Karras" to "dpm_karras",
    "DPM++ 2M SDE" to "dpm_sde",
    "Euler" to "euler",
    "Euler a" to "euler_a",
    "LCM" to "lcm",
)

/** 画布尺寸：NPU 模型是预编译的固定尺寸；SD1.5 的 CPU 模型可以自选。 */
fun sizesFor(type: EngineType): List<Pair<Int, Int>> = when {
    type == EngineType.WAN -> listOf(832 to 480, 480 to 832, 640 to 384, 384 to 640)   // 视频边长要是 16 的倍数
    type == EngineType.IRIS -> listOf(1024 to 1024, 896 to 1200, 1200 to 896, 896 to 1344, 1344 to 896, 752 to 1344, 1344 to 752)
    type.isDit -> listOf(1024 to 1024, 768 to 768, 512 to 512, 768 to 1024, 1024 to 768, 832 to 1216, 1216 to 832)
    type.isSdxl || type == EngineType.ANIMA -> listOf(1024 to 1024)
    type == EngineType.SD15_NPU || type == EngineType.SD15_INPAINT -> listOf(512 to 512)
    else -> listOf(512 to 512, 512 to 768, 768 to 512)
}

/**
 * SDXL / Anima 的图是固定 1024 的，引擎靠 `aspect_ratio` 在 1024 画布上重绘中间一块再裁掉，
 * 所以它们能出非 1:1 的图。1:1 时不需要这个参数。
 */
fun aspectRatiosFor(type: EngineType): List<Pair<String, String>> =
    if (type.isSdxl || type == EngineType.ANIMA) {
        listOf(
            "1:1" to "1:1", "3:2" to "3:2", "2:3" to "2:3", "4:3" to "4:3", "3:4" to "3:4",
            "16:9" to "16:9", "9:16" to "9:16", "21:9" to "21:9", "9:21" to "9:21",
        )
    } else {
        emptyList()
    }

/** 某个宽高比对应的实际输出像素（引擎按 1024 画布换算，短边对齐 8）。 */
fun aspectSize(ratio: String): Pair<Int, Int> {
    val (rw, rh) = ratio.split(":").mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: return 1024 to 1024
    return if (rw >= rh) {
        val h = ((1024.0 * rh) / rw).toInt() / 8 * 8
        1024 to maxOf(h, 8)
    } else {
        val w = ((1024.0 * rw) / rh).toInt() / 8 * 8
        maxOf(w, 8) to 1024
    }
}

/** 不同管线支持的采样器不一样。 */
fun samplersFor(type: EngineType): List<Pair<String, String>> = when {
    type.isDit -> listOf("Euler" to "euler", "Euler a" to "euler_a", "LCM" to "lcm")
    type == EngineType.ANIMA -> listOf("Euler" to "euler", "Euler a" to "euler_a")
    else -> SAMPLERS
}

/** 拼出引擎进程的启动命令行。 */
fun launchCommand(
    exe: String,
    type: EngineType,
    modelDir: String,
    libDir: String?,
    port: Int,
    lowRam: Boolean,
    img2img: Boolean = true,
): List<String> = buildList {
    add(exe)
    add("--type"); add(type.flag)
    add("--model_dir"); add(modelDir)
    if (libDir != null) { add("--lib_dir"); add(libDir) }
    add("--port"); add(port.toString())
    if (lowRam) add("--lowram")
    if (!img2img) add("--no_img2img")   // 模型包没带 VAE 编码器
}

/** 解析引擎返回的 SSE 流：每凑齐一个事件就回调 (事件名, 数据)。 */
class SseParser(private val onEvent: (String, String) -> Unit) {
    private var event = "message"
    private val data = StringBuilder()

    /** 流结束时把没有空行收尾的最后一个事件也交出去。 */
    fun finish() = line("")

    fun line(raw: String) {
        when {
            raw.isEmpty() -> {
                if (data.isNotEmpty()) onEvent(event, data.toString())
                event = "message"
                data.setLength(0)
            }
            raw.startsWith("event:") -> event = raw.substring(6).trim()
            raw.startsWith("data:") -> data.append(raw.substring(5).removePrefix(" "))
        }
    }
}
