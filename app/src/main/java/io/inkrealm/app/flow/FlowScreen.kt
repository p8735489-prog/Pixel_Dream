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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import io.inkrealm.app.core.sizesFor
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
private fun inputAt(n: Node, index: Int) = Offset(n.x + 12f, n.y + NODE_HEADER + index * NODE_ROW + NODE_ROW / 2)
private fun outputAt(n: Node) = Offset(n.x + NODE_WIDTH - 12f, n.y + NODE_HEADER + NODE_ROW / 2)

// 和电脑端节点界面一致的深色配色
private val Canvas0 = Color(0xFF202020)
private val NodeBody = Color(0xFF353535)
private val NodeTitle = Color(0xFF2B2B2B)
private val WidgetBack = Color(0xFF222222)
private val Label = Color(0xFF999999)
private val Value = Color(0xFFDDDDDD)
private val RunBlue = Color(0xFF2D8CF0)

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

private fun color(type: Port): Color = when (type) {
    Port.TEXT -> Color(0xFFFFA931)
    Port.MODEL -> Color(0xFFB39DDB)
    Port.IMAGE -> Color(0xFF64B5F6)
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
    var adding by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val density = LocalDensity.current.density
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
        scale = minOf(1f, (canvas.width - 2 * margin) / width, (canvas.height - 2 * margin) / height).coerceAtLeast(0.5f)
        pan = Offset(maxOf(margin, (canvas.width - width * scale) / 2) - left * density * scale, maxOf(margin, (canvas.height - height * scale) / 2) - top * density * scale)
    }
    LaunchedEffect(canvas != IntSize.Zero) { fit() }

    MaterialTheme(colorScheme = darkColorScheme(primary = RunBlue, onPrimary = Color.White)) {
    Surface(Modifier.fillMaxSize(), color = NodeTitle, contentColor = Value) {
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
                Modifier.weight(1f).fillMaxWidth().clipToBounds().background(Canvas0).onSizeChanged { canvas = it }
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
                    val cell = 20f * unit
                    fun grid(horizontal: Boolean) {
                        val offset = if (horizontal) pan.y else pan.x
                        val length = if (horizontal) size.height else size.width
                        var index = floor(-offset / cell).toInt()
                        var at = offset + index * cell
                        while (at <= length) {
                            val major = index.mod(5) == 0
                            val tint = Color.White.copy(alpha = if (major) 0.1f else 0.045f)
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
                        val bend = maxOf(40f * unit, kotlin.math.abs(b.x - a.x) / 2)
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
                            onParam = { key, value ->
                                graph.node(node.id)?.let { n ->
                                    val params = if (value.isEmpty()) n.params - key else n.params + (key to value)
                                    change(graph.copy(nodes = graph.nodes.map { if (it.id == n.id) it.copy(params = params) else it }))
                                }
                            },
                            onMove = { delta -> graph.node(node.id)?.let { n -> change(graph.copy(nodes = graph.nodes.map { if (it.id == n.id) it.copy(x = it.x + delta.x / density, y = it.y + delta.y / density) else it })) } },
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
            Surface(color = NodeTitle, contentColor = Value) {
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
    }
}

@Composable
private fun NodeCard(
    node: Node, graph: Graph, vm: MainViewModel, active: Boolean, picked: Int?, preview: Bitmap?, modifier: Modifier,
    onParam: (String, String) -> Unit, onMove: (Offset) -> Unit, onDelete: () -> Unit, onOutput: () -> Unit,
    onInput: (String) -> Unit, onPull: (Offset) -> Unit, onRelease: () -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.width(NODE_WIDTH.dp).background(NodeBody, shape).border(if (active) 2.dp else 1.dp, if (active) Color(0xFF4CAF50) else Color(0xFF111111), shape)) {
        // 标题栏：拖动移动节点
        Row(
            Modifier.fillMaxWidth().height(NODE_HEADER.dp).background(NodeTitle, RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                .pointerInput(Unit) { detectDragGestures { change, delta -> change.consume(); move(delta) } }.padding(start = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(10.dp).background(node.type.output?.let(::color) ?: Label, CircleShape))
            Text(tr(node.type.label), Modifier.weight(1f).padding(start = 8.dp), color = Value, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Box(Modifier.size(34.dp).clickable(onClick = onDelete), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, tr("删除"), Modifier.size(15.dp), tint = Label) }
        }
        // 端口：输入在左，输出在右上
        repeat(maxOf(node.type.inputs.size, 1)) { row ->
            Row(Modifier.fillMaxWidth().height(NODE_ROW.dp), verticalAlignment = Alignment.CenterVertically) {
                val input = node.type.inputs.getOrNull(row)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (input != null) Row(Modifier.fillMaxSize().clickable { onInput(input.name) }.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val linked = graph.links.any { it.to == node.id && it.input == input.name }
                        Dot(color(input.type), linked, picked != null && graph.accepts(picked, node.id, input.name))
                        Text(tr(input.label) + if (input.required) "" else tr("（可选）"), Modifier.padding(start = 4.dp), color = Value, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                val output = node.type.output
                if (row == 0 && output != null) Row(
                    Modifier.fillMaxHeight().clickable(onClick = onOutput)
                        .pointerInput(Unit) { detectDragGestures(onDragEnd = { release() }, onDragCancel = { release() }) { change, delta -> change.consume(); pull(delta) } }
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when (output) { Port.TEXT -> tr("文本"); Port.MODEL -> tr("模型"); Port.IMAGE -> tr("图片") },
                        Modifier.padding(end = 4.dp), color = Value, style = MaterialTheme.typography.labelMedium,
                    )
                    Dot(color(output), true, picked == node.id)
                }
            }
        }
        node.type.widgets.forEach { key -> Widget(node, key, vm) { onParam(key, it) } }
        preview?.let {
            Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().height(NODE_PREVIEW.dp).padding(8.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.height(NODE_PADDING.dp))
    }
}

/** 节点上的参数控件：文本框、下拉选择、或带左右箭头的数值。 */
@Composable
private fun Widget(node: Node, key: String, vm: MainViewModel, set: (String) -> Unit) {
    val value = node.params[key].orEmpty()
    val style = MaterialTheme.typography.labelMedium
    val frame = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)
    if (key == "text") {
        // 输入中的文字先留在本地，避免每个字都读写整张图时光标跳动
        var text by remember(node.id) { mutableStateOf(value) }
        BasicTextField(
            text, { text = it; set(it) }, frame.height((NODE_TEXT - 6).dp).background(WidgetBack, RoundedCornerShape(6.dp)).padding(8.dp),
            textStyle = style.copy(color = Value), cursorBrush = SolidColor(Value),
            decorationBox = { field -> if (text.isEmpty()) Text(tr("提示词"), color = Label, style = style); field() },
        )
        return
    }
    val name = when (key) {
        "model" -> tr("模型")
        "lora" -> "LoRA"
        "weight" -> tr("强度")
        "mode" -> tr("画质模式")
        "size" -> tr("尺寸")
        "steps" -> tr("步数")
        "cfg" -> "CFG"
        "seed" -> tr("种子")
        else -> tr("重绘强度")
    }
    val pill = frame.height((NODE_WIDGET - 6).dp).background(WidgetBack, CircleShape)
    // 数值类：步长、下限、上限、默认值
    val range = when (key) {
        "weight" -> listOf(0.05f, 0f, 2f, 1f)
        "steps" -> listOf(1f, 1f, 60f, vm.steps.toFloat())
        "cfg" -> listOf(0.5f, 1f, 20f, vm.cfg)
        "strength" -> listOf(0.05f, 0.05f, 1f, 0.35f)
        else -> null
    }
    if (range != null) {
        val (step, min, max, fallback) = range
        val number = value.toFloatOrNull() ?: fallback
        fun format(v: Float) = if (key == "steps") v.roundToInt().toString() else "%.2f".format(java.util.Locale.ROOT, v)
        Row(pill, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().width(34.dp).clickable { set(format((number - step).coerceIn(min, max))) }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChevronLeft, tr("减少"), Modifier.size(18.dp), tint = Label) }
            Text(name, color = Label, style = style)
            Text(format(number), Modifier.weight(1f), color = Value, style = style, textAlign = TextAlign.End)
            Box(Modifier.fillMaxHeight().width(34.dp).clickable { set(format((number + step).coerceIn(min, max))) }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.ChevronRight, tr("增加"), Modifier.size(18.dp), tint = Label) }
        }
        return
    }
    if (key == "seed") {
        Row(pill.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = Label, style = style)
            BasicTextField(
                value, { set(it.filter(Char::isDigit).take(10)) }, Modifier.weight(1f), singleLine = true,
                textStyle = style.copy(color = Value, textAlign = TextAlign.End), cursorBrush = SolidColor(Value),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                decorationBox = { field -> Box(contentAlignment = Alignment.CenterEnd) { if (value.isEmpty()) Text(tr("随机"), color = Value, style = style); field() } },
            )
        }
        return
    }
    val options: List<Pair<String, String>> = when (key) {
        "model" -> listOf("" to tr("当前模型")) + vm.models.map { it.id to it.label }
        "lora" -> vm.userLoras.map { it.name to it.nameWithoutExtension }
        "mode" -> SpeedMode.entries.map { it.name to tr(it.label) }
        else -> listOf("" to tr("沿用当前参数")) + (vm.model?.let { sizesFor(it.type) }.orEmpty()).map { "${it.first}x${it.second}" to "${it.first}×${it.second}" }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        Row(pill.clip(CircleShape).clickable { open = true }.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, color = Label, style = style)
            Text(
                options.firstOrNull { it.first == value }?.second ?: if (key == "mode") tr(SpeedMode.BALANCED.label) else tr("点按选择"),
                Modifier.weight(1f).padding(start = 8.dp), color = Value, style = style, textAlign = TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(open, { open = false }) {
            if (options.isEmpty()) DropdownMenuItem({ Text(tr("还没有 LoRA，请在 LoRA 页面导入或下载")) }, { open = false })
            options.forEach { (id, label) -> DropdownMenuItem({ Text(label) }, { set(id); open = false }) }
        }
    }
}

@Composable
private fun Dot(color: Color, filled: Boolean, highlight: Boolean) {
    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (highlight) 16.dp else 11.dp).background(if (filled) color else Color.Transparent, CircleShape).border(2.dp, color, CircleShape))
    }
}
