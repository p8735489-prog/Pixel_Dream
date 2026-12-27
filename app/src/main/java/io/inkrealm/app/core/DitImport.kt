package io.inkrealm.app.core

import io.inkrealm.app.i18n.tr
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
    IRIS("Iris 3B", EngineType.IRIS, 4, 1f, needsVae = false),
    ANIMA_DIT("Anima DiT", EngineType.KREA2, 10, 1f),
    H3IMAGE("MiniMax H3 Image", EngineType.KREA2, 6, 1f),
    FLUX1("FLUX.1", EngineType.KREA2, 20, 1f);

    /** DiT 引擎启动时按家族拼参数用的名字。 */
    val family: String get() = name.lowercase()
}

object DitImport {
    /** 记录导入时选的家族，Backend 启动引擎时读它。 */
    const val MARKER = "dit.json"

    private val DIT_FILES = setOf("dit.gguf", "dit.safetensors")

    /** 这堆文件像不像一个 DiT 模型包；返回 null 表示认不出来，否则返回缺的必需文件。 */
    fun missing(files: Set<String>, family: DitFamily): List<String> = buildList {
        if (files.none { it in DIT_FILES }) add(tr("dit.gguf 或 dit.safetensors"))
        if ("llm.gguf" !in files) add("llm.gguf")
        if ("tokenizer.json" !in files) add("tokenizer.json")
        if (family.needsVae && "vae.safetensors" !in files) add("vae.safetensors")
    }

    /** 已安装模型缺少的必需文件；没有对应家族时不检查。 */
    fun missingFor(dir: File, family: String): List<String> {
        val known = DitFamily.entries.firstOrNull { it.family == family } ?: return emptyList()
        return missing(dir.list().orEmpty().filter { File(dir, it).length() > 0 }.toSet(), known)
    }

    /** 读导入模型目录里的家族标记。 */
    fun familyOf(dir: File): DitFamily? = runCatching {
        val o = org.json.JSONObject(File(dir, MARKER).readText())
        DitFamily.valueOf(o.getString("family"))
    }.getOrNull()

    /** 导入时记下的个别参数：与家族默认值不同的步数、CFG，以及模型自带的加速 LoRA。 */
    data class Extra(val steps: Int? = null, val cfg: Float? = null, val lora: String? = null)

    fun extraOf(dir: File): Extra = runCatching {
        val o = org.json.JSONObject(File(dir, MARKER).readText())
        Extra(
            o.optInt("steps").takeIf { it > 0 },
            o.optDouble("cfg").takeIf { !it.isNaN() }?.toFloat(),
            o.optString("lora").takeIf { it.isNotEmpty() },
        )
    }.getOrDefault(Extra())

    fun writeMarker(dir: File, family: DitFamily, extra: Extra = Extra()) {
        val o = org.json.JSONObject().put("family", family.name).put("type", family.type.flag)
        extra.steps?.let { o.put("steps", it) }
        extra.cfg?.let { o.put("cfg", it.toDouble()) }
        extra.lora?.let { o.put("lora", it) }
        File(dir, MARKER).writeText(o.toString())
    }

    /**
     * Chroma（Chroma1-HD 等）是 FLUX.1 的分支：用 `distilled_guidance_layer.` 换掉 time_in / vector_in / guidance_in，
     * 所以只剩 FLUX.2 的四个名字，会被误认成 Klein 4B，白拷几个 GB 后启动才崩（上游 GitHub #201）。引擎跑不了，导入时直接拒绝。
     */
    fun isChroma(header: String): Boolean = "distilled_guidance_layer." in header

    /** 导入包里的 safetensors 头是 Chroma 时返回提示，否则 null。 */
    fun chromaProblem(header: String): String? =
        if (isChroma(header)) tr("这看起来是 Chroma 检查点，目前引擎跑不了，无法导入") else null

    /** 读 safetensors 文件头的 JSON 文本；不是 safetensors 或头太大（超过 16 MB）返回 null。 */
    fun safetensorsHeader(file: File): String? = runCatching {
        file.inputStream().use { input ->
            val len = ByteArray(8)
            var got = 0
            while (got < 8) { val n = input.read(len, got, 8 - got); if (n < 0) return null; got += n }
            var n = 0L
            for (i in 7 downTo 0) n = (n shl 8) or (len[i].toLong() and 0xFF)
            if (n !in 2..(16L shl 20)) return null
            val buf = ByteArray(n.toInt())
            var read = 0
            while (read < buf.size) { val r = input.read(buf, read, buf.size - read); if (r < 0) return null; read += r }
            String(buf, Charsets.UTF_8)
        }
    }.getOrNull()
}
