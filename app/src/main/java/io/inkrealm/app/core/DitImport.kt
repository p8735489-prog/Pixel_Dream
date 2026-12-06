package io.inkrealm.app.core

import java.io.File

/**
 * 用户自己导入的 DiT 模型：商店里的 DiT 都有固定文件清单，导入的没有，
 * 所以让用户选家族，App 据此决定 `--type`、采样器、步数和启动参数。
 */
enum class DitFamily(
    val label: String,
    val type: EngineType,
    val steps: Int,
    val cfg: Float,
    val sampler: String = "euler",
    val needsVae: Boolean = true,
) {
    FLUX2("FLUX.2 Klein", EngineType.KLEIN, 4, 1f),
    ZIMAGE("Z-Image", EngineType.ZIMAGE, 8, 1f),
    KREA2("Krea 2", EngineType.KREA2, 8, 1f),
    FLUX3("FLUX.3 Klein", EngineType.KREA2, 16, 1f),
    MOSS("MOSS-Image", EngineType.KREA2, 8, 1f),
    FIBO2("Fibo 2.0", EngineType.KREA2, 30, 5f),
    QWEN21("Qwen Image 2.1", EngineType.QWEN21, 20, 1f),
    IRIS("Iris 3B", EngineType.IRIS, 4, 1f, needsVae = false);

    /** DiT 引擎启动时按家族拼参数用的名字。 */
    val family: String get() = name.lowercase()
}

object DitImport {
    /** 记录导入时选的家族，Backend 启动引擎时读它。 */
    const val MARKER = "dit.json"

    private val DIT_FILES = setOf("dit.gguf", "dit.safetensors")

    /** 这堆文件像不像一个 DiT 模型包；返回 null 表示认不出来，否则返回缺的必需文件。 */
    fun missing(files: Set<String>, family: DitFamily): List<String> = buildList {
        if (files.none { it in DIT_FILES }) add("dit.gguf 或 dit.safetensors")
        if ("llm.gguf" !in files) add("llm.gguf")
        if ("tokenizer.json" !in files) add("tokenizer.json")
        if (family.needsVae && "vae.safetensors" !in files) add("vae.safetensors")
    }

    /** 读导入模型目录里的家族标记。 */
    fun familyOf(dir: File): DitFamily? = runCatching {
        val o = org.json.JSONObject(File(dir, MARKER).readText())
        DitFamily.valueOf(o.getString("family"))
    }.getOrNull()

    fun writeMarker(dir: File, family: DitFamily) {
        File(dir, MARKER).writeText(
            org.json.JSONObject().put("family", family.name).put("type", family.type.flag).toString(),
        )
    }
}
