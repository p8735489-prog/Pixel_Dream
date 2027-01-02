package io.inkrealm.app.flow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.inkrealm.app.engine.SpeedMode
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// 节点尺寸固定，连接点位置直接算出来
private const val WIDTH = 200f
private const val HEADER = 44f
private const val ROW = 36f

private fun inputAt(n: Node, index: Int) = Offset(n.x, n.y + HEADER + index * ROW + ROW / 2)
private fun outputAt(n: Node) = Offset(n.x + WIDTH, n.y + HEADER + n.type.inputs.size * ROW + ROW / 2)

@Composable
private fun color(type: Port): Color = when (type) {
    Port.TEXT -> MaterialTheme.colorScheme.tertiary
    Port.MODEL -> MaterialTheme.colorScheme.primary
    Port.IMAGE -> MaterialTheme.colorScheme.error
}

/** 节点工作流：拖动节点，从输出点拉线到输入点。 */
@Composable
fun FlowScreen(vm: MainViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("flow", 0) }
    var graph by remember {
        mutableStateOf(runCatching { Graph.fromJson(prefs.getString("graph", null)!!) }.getOrElse { Graph.template(false, false) })
    }
    fun change(next: Graph) {
        graph = next
        prefs.edit().putString("graph", next.toJson()).apply()
    }
    var pan by remember { mutableStateOf(Offset.Zero) }
    // 正在拉的线：起点节点和手指位置
    var pulling by remember { mutableStateOf<Pair<Int, Offset>?>(null) }
    var picked by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var adding by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val density = LocalDensity.current.density
    val c = MaterialTheme.colorScheme
    fun stop() { job?.cancel(); vm.stopGenerating() }
    BackHandler { stop(); onClose() }

    Surface(Modifier.fillMaxSize(), color = c.surface) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { stop(); onClose() }) { Icon(Icons.Outlined.Close, tr("关闭")) }
                Text(tr("节点工作流"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, tr("添加节点")) }
                FilledIconButton(onClick = {
                    if (job?.isActive == true) stop() else {
                        problem = null
                        job = scope.launch {
                            try {
                                FlowRunner(context, vm).run(graph) { running = it }
                                problem = tr("运行完成")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                problem = e.message
                            } finally {
                                running = null
                            }
                        }
                    }
                }) { Icon(if (running != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, if (running != null) tr("停止") else tr("运行")) }
            }
            if (running != null) SmoothLinearWavyProgressIndicator(vm.progress ?: 0f, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            (problem ?: vm.status.takeIf { running != null })?.let {
                Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium, maxLines = 3)
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .pointerInput(Unit) { detectDragGestures { change, delta -> change.consume(); pan += delta / density } }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { picked = null },
            ) {
                val colors = Port.entries.associateWith { color(it) }
                Canvas(Modifier.fillMaxSize()) {
                    fun wire(from: Offset, to: Offset, tint: Color) {
                        val a = (from + pan) * density
                        val b = (to + pan) * density
                        val bend = maxOf(60f * density, kotlin.math.abs(b.x - a.x) / 2)
                        drawPath(Path().apply { moveTo(a.x, a.y); cubicTo(a.x + bend, a.y, b.x - bend, b.y, b.x, b.y) }, tint, style = Stroke(3f * density))
                    }
                    graph.links.forEach { link ->
                        val from = graph.node(link.from) ?: return@forEach
                        val to = graph.node(link.to) ?: return@forEach
                        val index = to.type.inputs.indexOfFirst { it.name == link.input }
                        if (index >= 0) wire(outputAt(from), inputAt(to, index), colors.getValue(from.type.output!!))
                    }
                    pulling?.let { (id, at) -> graph.node(id)?.let { wire(outputAt(it), at, colors.getValue(it.type.output!!)) } }
                }
                graph.nodes.forEach { node ->
                    key(node.id) {
                        NodeCard(
                            node, graph, vm, active = running == node.id, picked = picked,
                            modifier = Modifier.offset { IntOffset(((node.x + pan.x) * density).roundToInt(), ((node.y + pan.y) * density).roundToInt()) },
                            onMove = { delta -> graph.node(node.id)?.let { n -> change(graph.copy(nodes = graph.nodes.map { if (it.id == n.id) it.copy(x = it.x + delta.x / density, y = it.y + delta.y / density) else it })) } },
                            onEdit = { editing = node.id },
                            onDelete = { change(graph.remove(node.id)) },
                            onOutput = { picked = if (picked == node.id) null else node.id },
                            onInput = { input ->
                                val from = picked
                                if (from != null) { change(graph.connect(from, node.id, input)); picked = null }
                                else change(graph.copy(links = graph.links.filterNot { it.to == node.id && it.input == input }))
                            },
                            onPull = { delta ->
                                val start = pulling?.second ?: graph.node(node.id)?.let(::outputAt) ?: return@NodeCard
                                pulling = node.id to start + delta / density
                            },
                            onRelease = {
                                pulling?.let { (id, at) ->
                                    // 松手时接到最近且类型合适的输入点
                                    graph.nodes.flatMap { n -> n.type.inputs.mapIndexed { i, input -> Triple(n, input, (inputAt(n, i) - at).getDistance()) } }
                                        .filter { it.third < 48f && graph.accepts(id, it.first.id, it.second.name) }
                                        .minByOrNull { it.third }?.let { change(graph.connect(id, it.first.id, it.second.name)) }
                                }
                                pulling = null
                            },
                        )
                    }
                }
            }
        }
    }

    if (adding) AppAlertDialog(
        onDismissRequest = { adding = false },
        title = { Text(tr("添加节点")) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                NodeType.entries.forEach { type ->
                    AppTextButton(onClick = { change(graph.add(type, 40f - pan.x, 40f - pan.y)); adding = false }, modifier = Modifier.fillMaxWidth()) { Text(tr(type.label)) }
                }
                HorizontalDivider()
                Text(tr("套用模板"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                listOf(tr("基础出图") to (false to false), tr("出图后超分") to (false to true), tr("超分再精修") to (true to true)).forEach { (label, t) ->
                    AppTextButton(onClick = { change(Graph.template(t.first, t.second)); pan = Offset.Zero; adding = false }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                }
            }
        },
        confirmButton = { AppTextButton(onClick = { adding = false }) { Text(tr("取消")) } },
    )
    editing?.let { id ->
        graph.node(id)?.let { node ->
            NodeEditor(node, vm, { editing = null }) { params ->
                change(graph.copy(nodes = graph.nodes.map { if (it.id == id) it.copy(params = params.filterValues { v -> v.isNotBlank() }) else it }))
                editing = null
            }
        }
    }
}

@Composable
private fun NodeCard(
    node: Node, graph: Graph, vm: MainViewModel, active: Boolean, picked: Int?, modifier: Modifier,
    onMove: (Offset) -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onOutput: () -> Unit,
    onInput: (String) -> Unit, onPull: (Offset) -> Unit, onRelease: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val move by rememberUpdatedState(onMove)
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    val p = node.params
    val summary = when (node.type) {
        NodeType.PROMPT -> p["text"] ?: tr("点按编辑")
        NodeType.MODEL -> vm.models.firstOrNull { it.id == p["model"] }?.label ?: tr("当前模型")
        NodeType.LORA -> p["lora"]?.substringBeforeLast('.')?.let { "$it · ${p["weight"] ?: "1.0"}" } ?: tr("点按编辑")
        NodeType.MODE -> tr(SpeedMode.entries.firstOrNull { it.name == p["mode"] }?.label ?: SpeedMode.BALANCED.label)
        NodeType.GENERATE, NodeType.REFINE -> listOfNotNull(p["size"], p["steps"]?.let { tr("步数 {0}", it) }, p["cfg"]?.let { "CFG $it" }).joinToString(" · ").ifEmpty { tr("沿用当前参数") }
        else -> null
    }
    Box(modifier.width(WIDTH.dp)) {
        Column(
            Modifier.fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(20.dp))
                .border(if (active) 2.dp else 1.dp, if (active) c.primary else c.outlineVariant, RoundedCornerShape(20.dp)),
        ) {
            Row(
                Modifier.fillMaxWidth().height(HEADER.dp).pointerInput(Unit) { detectDragGestures { change, delta -> change.consume(); move(delta) } }.padding(start = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr(node.type.label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                IconButton(onClick = onDelete, Modifier.size(36.dp)) { Icon(Icons.Outlined.Close, tr("删除"), Modifier.size(16.dp)) }
            }
            node.type.inputs.forEach { input ->
                val linked = graph.links.any { it.to == node.id && it.input == input.name }
                val open = picked != null && graph.accepts(picked, node.id, input.name)
                Row(Modifier.fillMaxWidth().height(ROW.dp).clickable { onInput(input.name) }, verticalAlignment = Alignment.CenterVertically) {
                    Dot(color(input.type), linked, open)
                    Text(tr(input.label) + if (input.required) "" else tr("（可选）"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            node.type.output?.let { type ->
                Row(
                    Modifier.fillMaxWidth().height(ROW.dp).clickable(onClick = onOutput)
                        .pointerInput(Unit) { detectDragGestures(onDragEnd = { release() }, onDragCancel = { release() }) { change, delta -> change.consume(); pull(delta) } },
                    horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("输出"), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall)
                    Dot(color(type), true, picked == node.id)
                }
            }
            summary?.let {
                Text(it, Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelMedium, color = c.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun Dot(color: Color, filled: Boolean, highlight: Boolean) {
    val size = if (highlight) 20.dp else 14.dp
    Box(Modifier.padding(horizontal = 4.dp).size(size).background(if (filled) color else color.copy(alpha = 0.2f), CircleShape).border(2.dp, color, CircleShape))
}

@Composable
private fun NodeEditor(node: Node, vm: MainViewModel, onClose: () -> Unit, onDone: (Map<String, String>) -> Unit) {
    var params by remember(node.id) { mutableStateOf(node.params) }
    fun set(key: String, value: String) { params = params + (key to value) }
    @Composable
    fun field(key: String, label: String, lines: Int = 1) =
        OutlinedTextField(params[key].orEmpty(), { set(key, it) }, Modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines, singleLine = lines == 1)
    @Composable
    fun choices(key: String, options: List<Pair<String, String>>) = options.forEach { (value, label) ->
        AppFilterChip(params[key] == value, { set(key, value) }, label = { Text(label) })
    }
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr(node.type.label)) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (node.type) {
                    NodeType.PROMPT -> field("text", tr("提示词"), 4)
                    NodeType.MODEL -> choices("model", vm.models.map { it.id to it.label })
                    NodeType.LORA -> {
                        if (vm.userLoras.isEmpty()) Text(tr("还没有 LoRA，请在 LoRA 页面导入或下载"))
                        choices("lora", vm.userLoras.map { it.name to it.nameWithoutExtension })
                        field("weight", tr("强度"))
                    }
                    NodeType.MODE -> choices("mode", SpeedMode.entries.map { it.name to tr(it.label) })
                    NodeType.GENERATE, NodeType.REFINE -> {
                        field("size", tr("尺寸（如 1024x1024）"))
                        field("steps", tr("步数"))
                        field("cfg", "CFG")
                        field("seed", tr("种子（留空随机）"))
                        if (node.type == NodeType.REFINE) field("strength", tr("重绘强度（0.05 到 1）"))
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = { AppTextButton(onClick = { onDone(params) }) { Text(tr("确定")) } },
        dismissButton = { AppTextButton(onClick = onClose) { Text(tr("取消")) } },
    )
}
