package io.inkrealm.app.flow

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.snapshotFlow
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.engine.RunPrefs
import io.inkrealm.app.engine.SpeedMode
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.MainViewModel
import kotlinx.coroutines.flow.first
import java.io.IOException

private data class ModelValue(val id: String, val loras: Map<String, Float>, val mode: SpeedMode?)

/** 按顺序执行节点图。运行结束后还原模式、LoRA 和图生图开关。 */
class FlowRunner(private val context: Context, private val vm: MainViewModel) {
    suspend fun run(graph: Graph, onNode: (Int) -> Unit, onImage: (Int, Bitmap) -> Unit) {
        val (order, missing) = graph.order()
        if (missing != null) throw IOException(tr("“{0}”的“{1}”还没有接线", tr(missing.first.type.label), tr(missing.second.label)))
        if (order.isEmpty()) throw IOException(tr("没有可运行的节点"))
        if (vm.busy) throw IOException(tr("正在生成其它图片，请稍后"))

        val mode = RunPrefs.mode(context)
        val loras = vm.loraOn.toMap()
        val reference = vm.useAsReference
        val batch = vm.batch
        val values = HashMap<Int, Any>()
        try {
            vm.batch = 1
            for (node in order) {
                onNode(node.id)
                fun input(name: String) = graph.links.firstOrNull { it.to == node.id && it.input == name }?.let { values[it.from] }
                val p = node.params
                values[node.id] = when (node.type) {
                    NodeType.PROMPT -> p["text"].orEmpty()
                    NodeType.IMAGE -> vm.image ?: throw IOException(tr("画布上没有图片"))
                    NodeType.MODEL -> ModelValue(p["model"] ?: vm.model?.id ?: throw IOException(tr("请先下载或导入模型")), emptyMap(), null)
                    NodeType.LORA -> (input("model") as ModelValue).let { m ->
                        val name = p["lora"] ?: throw IOException(tr("请在 LoRA 节点里选一个 LoRA"))
                        m.copy(loras = m.loras + (name to (p["weight"]?.toFloatOrNull() ?: 1f)))
                    }
                    NodeType.MODE -> (input("model") as ModelValue).copy(mode = SpeedMode.entries.firstOrNull { it.name == p["mode"] } ?: SpeedMode.BALANCED)
                    NodeType.GENERATE, NodeType.REFINE -> draw(
                        node, input("model") as ModelValue, input("prompt") as String, input("negative") as? String, input("image") as? Bitmap, mode,
                    )
                    NodeType.UPSCALE -> upscale(input("image") as Bitmap)
                    NodeType.SAVE -> {
                        vm.useImage(input("image") as Bitmap)
                        vm.save()
                        input("image") as Bitmap
                    }
                }
                (values[node.id] as? Bitmap)?.let { onImage(node.id, it) }
            }
        } finally {
            RunPrefs.setMode(context, mode)
            vm.loraOn.clear()
            vm.loraOn.putAll(loras)
            vm.useAsReference = reference
            vm.batch = batch
        }
    }

    private suspend fun draw(node: Node, value: ModelValue, prompt: String, negative: String?, image: Bitmap?, mode: SpeedMode): Bitmap {
        val p = node.params
        val model = vm.models.firstOrNull { it.id == value.id } ?: throw IOException(tr("没有这个模型"))
        if (model.type == EngineType.WAN) throw IOException(tr("节点工作流暂不支持视频模型"))
        if (prompt.isBlank()) throw IOException(tr("提示词为空"))
        if (vm.model?.id != model.id) vm.select(model)
        RunPrefs.setMode(context, value.mode ?: mode)
        vm.loraOn.clear()
        vm.loraOn.putAll(value.loras)
        vm.prompt = prompt
        vm.negative = negative.orEmpty()
        p["steps"]?.toIntOrNull()?.let { vm.steps = it.coerceIn(1, 60) }
        p["cfg"]?.toFloatOrNull()?.let { vm.cfg = it.coerceIn(1f, 20f) }
        p["size"]?.split('x')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { vm.size = it[0] to it[1] }
        vm.seedText = p["seed"].orEmpty()
        if (node.type == NodeType.REFINE) vm.strength = p["strength"]?.toFloatOrNull()?.coerceIn(0.05f, 1f) ?: 0.35f
        vm.useImage(image)
        vm.useAsReference = image != null
        return finish { vm.generate() }
    }

    private suspend fun upscale(image: Bitmap): Bitmap {
        vm.useImage(image)
        return finish { vm.upscale() }
    }

    /** 启动一个画布任务并等它结束；没有出新图就当失败。 */
    private suspend fun finish(start: () -> Unit): Bitmap {
        vm.error = null
        val before = vm.image
        start()
        snapshotFlow { vm.busy }.first { !it }
        val after = vm.image
        if (after == null || after === before) throw IOException(vm.error ?: tr("生成失败"))
        return after
    }
}
