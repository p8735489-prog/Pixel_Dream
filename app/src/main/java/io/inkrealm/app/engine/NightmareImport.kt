package io.inkrealm.app.engine

import io.inkrealm.app.core.DitFamily
import io.inkrealm.app.core.DitImport

/**
 * Nightmare / Local Dream 模型目录的识别规则：用空的标记文件说明家族；
 * 文本编码器、VAE 等零件可能不在本目录，而是由 `<零件>.ref`、`parts-from` 或 `_dit_shared` 指向别处。
 */
object NightmareImport {
    private val MARKS = listOf(
        "ZIMAGE" to DitFamily.ZIMAGE, "KLEIN" to DitFamily.FLUX2, "QWEN_IMAGE_2_1" to DitFamily.QWEN21,
        "zimage.dit" to DitFamily.ZIMAGE, "flux2.dit" to DitFamily.FLUX2, "KREA2" to DitFamily.KREA2,
        "ANIMADIT" to DitFamily.ANIMA_DIT, "MOSS" to DitFamily.MOSS, "FLUX3" to DitFamily.FLUX3,
        "FLUX1" to DitFamily.FLUX1, "FIBO2" to DitFamily.FIBO2, "H3IMAGE" to DitFamily.H3IMAGE,
    )
    private val PARTS = listOf(
        "llm.gguf", "llm_vision.gguf", "vae.safetensors", "tokenizer.json", "clip_l.safetensors", "clipproj.safetensors",
    )
    private val SPEED_LORAS = listOf("lora_latest.safetensors", "dmd8.safetensors")
    private val AUX = setOf("adetailer", "atrparse", "movenet", "promptgen")
    private val FEW_STEP = Regex("(?i)turbo|dmd|lightning|hyper|lcm|fast|(?<![0-9])(4|6|8|10)[-_ ]?steps?")

    /** 辅助目录不是绘画模型，不在列表里显示。 */
    fun isAux(name: String) = name.startsWith("_") || name in AUX

    fun familyOf(files: Set<String>): DitFamily? = MARKS.firstOrNull { it.first in files }?.second

    /** 返回“目标文件名 → 源文件完整路径”。借用的零件只在同一个模型根目录内查找。 */
    fun resolve(dir: String, files: List<String>, source: FileSource): Map<String, String> {
        val root = dir.substringBeforeLast('/')
        val listed = HashMap<String, Set<String>>()
        fun has(folder: String, name: String) = name in listed.getOrPut(folder) { source.list(folder).orEmpty().toSet() }
        fun text(path: String) = runCatching { source.open(path).use { it.readBytes().decodeToString().trim() } }.getOrNull()

        /** `.ref` 里写的是绝对路径：目录搬过位置时按“同级目录/同名文件”查找。 */
        fun referenced(folder: String, name: String): String? {
            if (!has(folder, "$name.ref")) return null
            val parts = text("$folder/$name.ref")?.split('/') ?: return null
            if (parts.size < 2 || ".." in parts) return null
            val owner = "$root/${parts[parts.size - 2]}"
            return "$owner/${parts.last()}".takeIf { has(owner, parts.last()) }
        }

        val out = LinkedHashMap<String, String>()
        files.filterNot { it.endsWith(".ref") || it.endsWith(".part") || it.endsWith(".tmp") }
            .forEach { out[it] = "$dir/$it" }
        val donor = if ("parts-from" in files) {
            text("$dir/parts-from")?.takeIf { it.isNotEmpty() && '/' !in it && it != ".." }?.let { "$root/$it" }
        } else null
        val wanted = PARTS + if ("MOSS" in files) SPEED_LORAS else emptyList()
        for (name in wanted) {
            if (name in out) continue
            val found = referenced(dir, name)
                ?: donor?.let { d -> "$d/$name".takeIf { has(d, name) } ?: referenced(d, name) }
                ?: "$root/_dit_shared/$name".takeIf { name in PARTS && has("$root/_dit_shared", name) }
            if (found != null) out[name] = found
        }
        return out
    }

    /** 与家族默认值不同的参数，沿用 Nightmare 的做法。 */
    fun extra(name: String, family: DitFamily, files: Set<String>): DitImport.Extra = when {
        family == DitFamily.ANIMA_DIT && "ANIMA29" in files -> DitImport.Extra(28, 4f)
        family != DitFamily.MOSS -> DitImport.Extra()
        "MOSSFAST" in files || FEW_STEP.containsMatchIn(name) -> DitImport.Extra()
        else -> {
            val lora = SPEED_LORAS.firstOrNull { it in files }.takeIf { "MOSSNOSPEED" !in files }
            if (lora != null) DitImport.Extra(8, 1f, lora) else DitImport.Extra(25, 3f)
        }
    }
}
