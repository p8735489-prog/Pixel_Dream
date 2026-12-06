package io.inkrealm.app.core

/** 超分模型的一个下载包：按芯片分档，文件名是 `upscaler_<tier>.bin`。 */
data class UpscalerBuild(val tier: String, val bytes: Long, val minArch: Int, val minVtcmMb: Int)

data class UpscalerSpec(
    val id: String,
    val label: String,
    val about: String,
    val remoteDir: String,
    val builds: List<UpscalerBuild>,
) {
    /** 本机能加载的那一档；null 表示这颗芯片跑不了。 */
    fun buildFor(chip: Chip): UpscalerBuild? =
        if (!chip.qualcomm) null
        else builds.firstOrNull { chip.arch >= it.minArch && chip.vtcmMb >= it.minVtcmMb }

    fun url(build: UpscalerBuild): String = "${UpscalerCatalog.BASE}$remoteDir/upscaler_${build.tier}.bin"
}

/**
 * 超分模型清单。超分不是 checkpoint：它是一个散文件，引擎在 `/upscale` 请求里按路径加载，
 * 用完就释放，所以可以和正在跑的扩散模型共用同一个引擎进程。
 */
object UpscalerCatalog {
    const val BASE = "https://huggingface.co/xororz/upscaler/resolve/main/"

    /** 安装到磁盘上的文件名，引擎按请求头里的绝对路径打开它。 */
    const val FILE = "upscaler.bin"

    private const val ARCH_8GEN2 = 73
    private const val ARCH_8GEN1 = 69
    private const val ARCH_MIN = 68

    val all: List<UpscalerSpec> = listOf(
        UpscalerSpec(
            "upscaler_anime", "Anime 4x",
            "RealESRGAN x4plus anime 6B：适合插画和二次元。拿去放大照片会把皮肤和布料纹理抹平。",
            "realesrgan_x4plus_anime_6b",
            listOf(
                UpscalerBuild("8gen2", 8_353_936L, ARCH_8GEN2, 8),
                UpscalerBuild("8gen1", 11_286_672L, ARCH_8GEN1, 8),
                UpscalerBuild("min", 10_492_056L, ARCH_MIN, 2),
            ),
        ),
        UpscalerSpec(
            "upscaler_realistic", "Realistic 4x",
            "4x UltraSharp V2 Lite：适合照片和写实渲染。",
            "4x_UltraSharpV2_Lite",
            listOf(
                UpscalerBuild("8gen2", 23_461_888L, ARCH_8GEN2, 8),
                UpscalerBuild("8gen1", 23_662_592L, ARCH_8GEN1, 8),
                UpscalerBuild("min", 21_647_360L, ARCH_MIN, 2),
            ),
        ),
    )

    fun byId(id: String): UpscalerSpec? = all.firstOrNull { it.id == id }
}
