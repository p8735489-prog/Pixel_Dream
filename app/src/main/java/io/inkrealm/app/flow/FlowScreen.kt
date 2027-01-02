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
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.floor
import io.inkrealm.app.engine.SpeedMode
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// 节点尺寸固定，连接点位置直接算出来
private fun inputAt(n: Node, index: Int) = Offset(n.x, n.y + NODE_HEADER + index * NODE_ROW + NODE_ROW / 2)
private fun outputAt(n: Node) = Offset(n.x + NODE_WIDTH, n.y + NODE_HEADER + n.type.inputs.size * NODE_ROW + NODE_ROW / 2)

private fun icon(type: NodeType) = when (type) {
    NodeType.PROMPT -> Icons.Outlined.TextFields
    NodeType.IMAGE -> Icons.Outlined.Image
    NodeType.MODEL -> Icons.Outlined.Memory
    NodeType.LORA -> Icons.Outlined.Extension
    NodeType.MODE -> Icons.Outlined.Speed
    NodeType.GENERATE -> Icons.Outlined.Brush
    NodeType.REFINE -> Icons.Outlined.AutoFixHigh
    NodeType.UPSCALE -> Icons.Outlined.ZoomIn
    NodeType.SAVE -> Icons.Outlined.SaveAlt
}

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
    // 屏幕坐标 = pan + 图坐标 × 密度 × scale
    var pan by remember { mutableStateOf(Offset.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var canvas by remember { mutableStateOf(IntSize.Zero) }
    val previews = remember { mutableStateMapOf<Int, Bitmap>() }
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
    fun fit() {
        if (canvas == IntSize.Zero || graph.nodes.isEmpty()) return
        val left = graph.nodes.minOf { it.x }
        val top = graph.nodes.minOf { it.y }
        val width = (graph.nodes.maxOf { it.x } + NODE_WIDTH - left) * density
        val height = (graph.nodes.maxOf { it.y + graph.height(it, it.id in previews) } - top) * density
        val margin = 16f * density
        // 太小就看不清字，宁可让它超出一屏往下滑
        scale = minOf(1f, (canvas.width - 2 * margin) / width, (canvas.height - 2 * margin) / height).coerceAtLeast(0.62f)
        pan = Offset((canvas.width - width * scale) / 2 - left * density * scale, maxOf(margin, (canvas.height - height * scale) / 2) - top * density * scale)
    }
    LaunchedEffect(canvas != IntSize.Zero) { fit() }

    Surface(Modifier.fillMaxSize(), color = c.surface) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { stop(); onClose() }) { Icon(Icons.Outlined.Close, tr("关闭")) }
                Text(tr("节点工作流"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            if (running != null) SmoothLinearWavyProgressIndicator(vm.progress ?: 0f, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            (problem ?: vm.status.takeIf { running != null })?.let {
                Text(it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium, maxLines = 3)
            }
            val colors = Port.entries.associateWith { color(it) }
            Box(
                Modifier.weight(1f).fillMaxWidth().clipToBounds().background(c.surfaceContainerLowest).onSizeChanged { canvas = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { centroid, delta, zoom, _ ->
                            val next = (scale * zoom).coerceIn(0.4f, 1.6f)
                            pan = centroid - (centroid - pan) * (next / scale) + delta
                            scale = next
                        }
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { picked = null },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // 方格纸：小格 24dp，每 5 格一条粗线
                    val unit = density * scale
                    val cell = 24f * unit
                    fun grid(horizontal: Boolean) {
                        val offset = if (horizontal) pan.y else pan.x
                        val length = if (horizontal) size.height else size.width
                        var index = floor(-offset / cell).toInt()
                        var at = offset + index * cell
                        while (at <= length) {
                            val major = index.mod(5) == 0
                            val tint = c.outlineVariant.copy(alpha = if (major) 0.8f else 0.35f)
                            if (horizontal) drawLine(tint, Offset(0f, at), Offset(size.width, at), if (major) 1.5f * density else density * 0.75f)
                            else drawLine(tint, Offset(at, 0f), Offset(at, size.height), if (major) 1.5f * density else density * 0.75f)
                            index++
                            at += cell
                        }
                    }
                    grid(true)
                    grid(false)
                    fun wire(from: Offset, to: Offset, tint: Color) {
                        val a = pan + from * unit
                        val b = pan + to * unit
                        val bend = maxOf(60f * unit, kotlin.math.abs(b.x - a.x) / 2)
                        val path = Path().apply { moveTo(a.x, a.y); cubicTo(a.x + bend, a.y, b.x - bend, b.y, b.x, b.y) }
                        drawPath(path, tint.copy(alpha = 0.25f), style = Stroke(9f * unit, cap = StrokeCap.Round))
                        drawPath(path, tint, style = Stroke(3f * unit, cap = StrokeCap.Round))
                    }
                    graph.links.forEach { link ->
                        val from = graph.node(link.from) ?: return@forEach
                        val to = graph.node(link.to) ?: return@forEach
                        val index = to.type.inputs.indexOfFirst { it.name == link.input }
                        if (index >= 0) wire(outputAt(from), inputAt(to, index), colors.getValue(from.type.output!!))
                    }
                    pulling?.let { (id, at) -> graph.node(id)?.let { wire(outputAt(it), at, colors.getValue(it.type.output!!)) } }
                }
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = pan.x; translationY = pan.y; scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }) {
                graph.nodes.forEach { node ->
                    key(node.id) {
                        NodeCard(
                            node, graph, vm, active = running == node.id, picked = picked, preview = previews[node.id],
                            modifier = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).offset { IntOffset((node.x * density).roundToInt(), (node.y * density).roundToInt()) },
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
            Surface(color = c.surfaceContainer) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    @Composable
                    fun tool(icon: ImageVector, label: String, click: () -> Unit) {
                        Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = click).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(icon, null)
                            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    tool(Icons.Outlined.Add, tr("节点")) { adding = true }
                    tool(Icons.Outlined.Dashboard, tr("排版")) { change(graph.arrange(previews.keys.toSet())); fit() }
                    tool(Icons.Outlined.FitScreen, tr("适应")) { fit() }
                    Spacer(Modifier.weight(1f))
                    Button(onClick = {
                        if (job?.isActive == true) stop() else {
                            problem = null
                            previews.clear()
                            job = scope.launch {
                                try {
                                    FlowRunner(context, vm).run(graph, { running = it }) { id, image -> previews[id] = image }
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
                    }, modifier = Modifier.height(52.dp)) {
                        Icon(if (running != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow, null)
                        Text(if (running != null) tr("停止") else tr("运行"), Modifier.padding(start = 6.dp))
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
                    AppTextButton(onClick = {
                        // 放到当前视野中间
                        val center = (Offset(canvas.width / 2f, canvas.height / 3f) - pan) / (density * scale)
                        change(graph.add(type, center.x - NODE_WIDTH / 2, center.y))
                        adding = false
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(icon(type), null, Modifier.size(20.dp))
                        Text(tr(type.label), Modifier.weight(1f).padding(start = 12.dp))
                    }
                }
                HorizontalDivider()
                Text(tr("套用模板"), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
                listOf(tr("基础出图") to (false to false), tr("出图后超分") to (false to true), tr("超分再精修") to (true to true)).forEach { (label, t) ->
                    AppTextButton(onClick = { change(Graph.template(t.first, t.second)); previews.clear(); fit(); adding = false }, modifier = Modifier.fillMaxWidth()) { Text(label) }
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
    node: Node, graph: Graph, vm: MainViewModel, active: Boolean, picked: Int?, preview: Bitmap?, modifier: Modifier,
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
    Box(modifier.width(NODE_WIDTH.dp)) {
        Column(
            Modifier.fillMaxWidth().background(c.surfaceContainerHigh, RoundedCornerShape(20.dp))
                .border(if (active) 2.dp else 1.dp, if (active) c.primary else c.outlineVariant, RoundedCornerShape(20.dp)),
        ) {
            Row(
                Modifier.fillMaxWidth().height(NODE_HEADER.dp).background(color(node.type.output ?: Port.IMAGE).copy(alpha = 0.16f), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).pointerInput(Unit) { detectDragGestures { change, delta -> change.consume(); move(delta) } }.padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon(node.type), null, Modifier.padding(end = 8.dp).size(18.dp))
                Text(tr(node.type.label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                IconButton(onClick = onDelete, Modifier.size(36.dp)) { Icon(Icons.Outlined.Close, tr("删除"), Modifier.size(16.dp)) }
            }
            node.type.inputs.forEach { input ->
                val linked = graph.links.any { it.to == node.id && it.input == input.name }
                val open = picked != null && graph.accepts(picked, node.id, input.name)
                Row(Modifier.fillMaxWidth().height(NODE_ROW.dp).clickable { onInput(input.name) }, verticalAlignment = Alignment.CenterVertically) {
                    Dot(color(input.type), linked, open)
                    Text(tr(input.label) + if (input.required) "" else tr("（可选）"), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            node.type.output?.let { type ->
                Row(
                    Modifier.fillMaxWidth().height(NODE_ROW.dp).clickable(onClick = onOutput)
                        .pointerInput(Unit) { detectDragGestures(onDragEnd = { release() }, onDragCancel = { release() }) { change, delta -> change.consume(); pull(delta) } },
                    horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr("输出"), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall)
                    Dot(color(type), true, picked == node.id)
                }
            }
            Box(Modifier.fillMaxWidth().height(NODE_FOOTER.dp).padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (summary != null) Row(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(c.surfaceContainerHighest).clickable(onClick = onEdit).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Outlined.Edit, null, Modifier.size(14.dp), tint = c.primary)
                }
            }
            preview?.let {
                Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(NODE_PREVIEW.dp).padding(8.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Crop)
            }
        }
    }
}

@Composable
private fun Dot(color: Color, filled: Boolean, highlight: Boolean) {
    val size = if (highlight) 24.dp else 18.dp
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
