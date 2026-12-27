package io.inkrealm.app.core

/** LoRA 预设：一组带固定权重的 LoRA，像手机应用文件夹一样命名和取用。 */
data class LoraPreset(
    val id: String,
    val name: String,
    val items: Map<String, Float>,
    val prompt: String = "",
)

/** 固定提示词：拼在用户提示词前面；做法参照 Nightmare 的 PromptPrefix。 */
fun joinPrompt(prefix: String, prompt: String): String {
    val p = prefix.trim().trimEnd(',', ' ')
    val text = prompt.trim().trimStart(',', ' ')
    if (p.isEmpty()) return prompt
    if (text.isEmpty()) return p
    if (text.startsWith(p, ignoreCase = true)) return text
    return "$p, $text"
}
