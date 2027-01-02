package io.inkrealm.app.agent

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import io.inkrealm.app.i18n.tr
import io.inkrealm.app.ui.*
import io.inkrealm.app.ui.liquid.GlassParams
import io.inkrealm.app.ui.liquid.glass

/** 对话页的面板：液态玻璃风格是真玻璃，M3E 用色调面。 */
@Composable
private fun Pane(modifier: Modifier, shape: Shape, color: Color, content: @Composable () -> Unit) {
    val backdrop = LocalGlassBackdrop.current
    if (uiStyle() == UiStyle.GLASS && backdrop != null) {
        val params = LocalThemeController.current?.state?.glass ?: GlassParams()
        Box(modifier.glass(backdrop, params, shape, color = color)) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
        }
    } else Surface(modifier, shape = shape, color = color, content = content)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AgentScreen(agent: AgentViewModel, vm: MainViewModel, modifier: Modifier = Modifier) {
    var settings by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf(false) }
    // 对话模型的选择与管理就在对话页里
    var choosing by remember { mutableStateOf(false) }
    val onModels = { choosing = true }
    if (choosing) AppAlertDialog(
        onDismissRequest = { choosing = false },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { ChatModelSection(agent) { choosing = false } } },
        confirmButton = { AppTextButton(onClick = { choosing = false }) { Text(tr("完成")) } },
    )
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(agent::attach) }
    val c = MaterialTheme.colorScheme
    val glassy = uiStyle() == UiStyle.GLASS
    LaunchedEffect(Unit) { while (true) { agent.pollEngine(); kotlinx.coroutines.delay(1500) } }
    LaunchedEffect(agent.lines.size, agent.lines.lastOrNull()?.steps?.size, agent.lines.lastOrNull()?.text?.length) { if (agent.lines.isNotEmpty()) { list.animateScrollToItem(agent.lines.lastIndex); list.scrollBy(10_000f) } }

    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pane(Modifier.weight(1f, fill = false), CircleShape, c.surfaceContainerHigh) {
                Row(Modifier.clickable(onClick = onModels).padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(agent.title, 36.dp)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(agent.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        val engine = agent.engine
                        Text(
                            if (agent.useApi) "API" else if (engine == null) tr("GGUF 引擎未运行") else tr("GGUF 引擎运行中 · {0}", engine.name),
                            maxLines = 1, style = MaterialTheme.typography.labelSmall, color = if (engine != null && !agent.useApi) c.primary else c.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Pane(Modifier, CircleShape, c.surfaceContainerHigh) {
                Row {
                    IconButton(onClick = { agent.show(false) }) { Icon(Icons.Outlined.Brush, tr("返回绘画")) }
                    IconButton(onClick = { records = true }) { Icon(Icons.Outlined.History, tr("对话记录")) }
                    IconButton(onClick = agent::newChat) { Icon(Icons.Outlined.Add, tr("新对话")) }
                    IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Tune, tr("设置")) }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize().fadeEdges(), state = list, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 20.dp),
            ) {
                items(agent.lines, key = { it.key }) { line ->
                    Column(Modifier.animateItem()) {
                        Bubble(line, agent)
                        // 回复下面的快捷操作：复制；最后一条还能重新回答
                        if (!line.user && line.text.isNotBlank() && agent.working == null) {
                            val clipboard = LocalClipboardManager.current
                            Row {
                                IconButton(onClick = { clipboard.setText(AnnotatedString(line.text)) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.ContentCopy, tr("复制"), Modifier.size(18.dp), tint = c.onSurfaceVariant)
                                }
                                if (line.key == agent.lines.lastOrNull()?.key) IconButton(onClick = { agent.regenerate(vm) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Refresh, tr("重新生成"), Modifier.size(18.dp), tint = c.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            if (agent.lines.isEmpty()) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(agent.title, 72.dp)
                Text(tr("想画点什么？"), style = MaterialTheme.typography.headlineSmall)
            }
        }
        AnimatedVisibility(vm.busy) {
            Pane(Modifier.fillMaxWidth(), MaterialTheme.shapes.large, c.tertiaryContainer) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(vm.status ?: tr("生成中"), style = MaterialTheme.typography.labelLarge)
                        SmoothLinearWavyProgressIndicator(vm.progress ?: 0f, Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    AppTextButton(onClick = vm::stopGenerating) { Text(tr("停止绘画")) }
                }
            }
        }
        agent.error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall, maxLines = 5) }
        Pane(Modifier.fillMaxWidth().animateContentSize(), RoundedCornerShape(28.dp), c.surfaceContainerHigh) {
            Column(Modifier.padding(8.dp)) {
                AnimatedVisibility(agent.working != null) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (glassy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else LoadingIndicator(Modifier.size(28.dp))
                        Text(agent.working.orEmpty(), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                    }
                }
                agent.attachment?.let {
                    Image(it.asImageBitmap(), tr("当前图片"), Modifier.padding(8.dp).size(72.dp).clip(RoundedCornerShape(16.dp)).clickable { agent.attachment = null }, contentScale = ContentScale.Crop)
                }
                TextField(
                    input, { input = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr("输入消息与 AI 聊天")) }, maxLines = 5,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onModels) { Avatar(agent.title, 30.dp) }
                    Toggle(agent.think, Icons.Outlined.Lightbulb, tr("深度思考")) { agent.think = !agent.think; agent.save() }
                    Toggle(agent.webSearch, Icons.Outlined.Language, tr("联网搜索")) { agent.webSearch = !agent.webSearch; agent.save() }
                    Spacer(Modifier.weight(1f))
                    if (agent.vision) IconButton(onClick = { pick.launch("image/*") }) { Icon(Icons.Outlined.Add, tr("添加图片")) }
                    FilledIconButton(onClick = { if (agent.working != null) agent.stop() else { agent.send(input, vm); input = "" } }) {
                        AnimatedContent(agent.working != null, label = "send") { busy ->
                            Icon(if (busy) Icons.Outlined.Stop else Icons.Outlined.ArrowUpward, if (busy) tr("停止对话") else tr("发送"))
                        }
                    }
                }
            }
        }
    }
    if (settings) AgentSettings(agent) { agent.save(); settings = false }
    if (records) Records(agent) { records = false }
}

/** 内容滚到上下边缘时渐隐，和任何背景都能接上。 */
private fun Modifier.fadeEdges(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val edge = (24.dp.toPx() / size.height).coerceIn(0f, 0.4f)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** 模型头像：M3E 用表现力形状，液态玻璃用圆形。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Avatar(name: String, size: Dp) {
    val shape = if (uiStyle() == UiStyle.GLASS) CircleShape else MaterialShapes.Cookie9Sided.toShape()
    Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Text(name.firstOrNull()?.uppercase() ?: "P", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.45f).sp)
    }
}

@Composable
private fun Toggle(on: Boolean, icon: ImageVector, label: String, click: () -> Unit) {
    val c = MaterialTheme.colorScheme
    IconButton(onClick = click, colors = IconButtonDefaults.iconButtonColors(containerColor = if (on) c.secondaryContainer else Color.Transparent, contentColor = if (on) c.primary else c.onSurfaceVariant)) {
        Icon(icon, label)
    }
}

@Composable
private fun Bubble(line: ChatLine, agent: AgentViewModel) {
    val c = MaterialTheme.colorScheme
    if (line.steps.isNotEmpty()) { Timeline(line.steps); return }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.user) Alignment.CenterEnd else Alignment.CenterStart) {
        val content: @Composable () -> Unit = {
            Column(Modifier.padding(if (line.image != null) 0.dp else if (line.user) 14.dp else 4.dp)) {
                line.image?.let { image ->
                    // 按图片比例排版，圆角才能落在图片本身上；点按可交给对话模型反推
                    Image(
                        image.asImageBitmap(), null,
                        Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height)
                            .clip(RoundedCornerShape(20.dp)).clickable(enabled = agent.vision) { agent.attachment = image },
                        contentScale = ContentScale.Crop,
                    )
                }
                if (line.text.isNotEmpty()) SelectionContainer {
                    if (line.user) Text(line.text, Modifier.padding(if (line.image != null) 8.dp else 0.dp))
                    else Markdown(line.text, Modifier.padding(if (line.image != null) 6.dp else 0.dp))
                }
            }
        }
        if (line.user) Pane(Modifier.widthIn(max = 300.dp), RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp), c.primaryContainer, content)
        else Box(if (line.image != null) Modifier.widthIn(max = 300.dp) else Modifier.fillMaxWidth()) { content() }
    }
}

/** 思考与工具调用的时间线卡片。步骤多时只露出最后两步。 */
@Composable
private fun Timeline(steps: List<Step>) {
    var all by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    Pane(Modifier.fillMaxWidth().animateContentSize(), RoundedCornerShape(24.dp), c.surfaceContainer) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            if (steps.size > 2) Row(Modifier.fillMaxWidth().clickable { all = !all }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (all) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null, Modifier.size(20.dp), tint = c.primary)
                Text(if (all) tr("收起") else tr("再显示 {0} 步", steps.size - 2), Modifier.padding(start = 12.dp), color = c.primary, style = MaterialTheme.typography.labelLarge)
            }
            val from = if (all) 0 else (steps.size - 2).coerceAtLeast(0)
            for (i in from until steps.size) key(i) { StepRow(steps[i], last = i == steps.lastIndex) }
        }
    }
}

@Composable
private fun StepRow(step: Step, last: Boolean) {
    // 最后一个工具步骤默认展开，思考默认收起
    var chosen by remember { mutableStateOf<Boolean?>(null) }
    val open = chosen ?: (last && !step.thought)
    val c = MaterialTheme.colorScheme
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "chevron")
    val icon = when {
        step.thought -> Icons.Outlined.Lightbulb
        step.name == "generate_image" -> Icons.Outlined.Brush
        step.name == "web_search" -> Icons.Outlined.Language
        step.name == "search_images" || step.name == "view_image" -> Icons.Outlined.Image
        else -> Icons.Outlined.Terminal
    }
    val title = if (step.thought) tr("思考了 {0} 秒", "%.1f".format(step.millis / 1000f)) else when (step.name) {
        "list_models" -> tr("查看绘画模型")
        "select_model" -> tr("切换绘画模型")
        "list_loras" -> tr("查看 LoRA")
        "set_lora" -> tr("设置 LoRA")
        "generate_image" -> tr("开始绘画")
        "web_search" -> tr("联网搜索")
        "search_images" -> tr("搜索图片")
        "view_image" -> tr("查看图片")
        else -> step.name
    }
    Column {
        Row(Modifier.fillMaxWidth().clickable { chosen = !open }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(20.dp), tint = c.onSurfaceVariant)
            Text(title, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
            if (step.output == null) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            else if (!step.thought) Text("%.1fs".format(step.millis / 1000f), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant)
            Icon(Icons.Outlined.ChevronRight, null, Modifier.padding(start = 6.dp).size(18.dp).rotate(turn), tint = c.onSurfaceVariant)
        }
        AnimatedVisibility(open) {
            SelectionContainer {
                Column(Modifier.padding(start = 32.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (step.input.isNotBlank() && step.input != "{}") Text(step.input, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    step.output?.let {
                        Surface(color = c.surfaceContainerLowest.copy(alpha = 0.6f), shape = RoundedCornerShape(12.dp)) {
                            Text(it.take(1500), Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall, maxLines = 12, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Records(agent: AgentViewModel, close: () -> Unit) {
    var asking by remember { mutableStateOf<ChatInfo?>(null) }
    AppAlertDialog(
        onDismissRequest = close,
        title = { Text(tr("对话记录")) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (agent.chats.isEmpty()) Text(tr("暂无记录"))
                agent.chats.forEach { chat ->
                    Row(Modifier.fillMaxWidth().clickable { agent.openChat(chat.id); close() }, verticalAlignment = Alignment.CenterVertically) {
                        Text(chat.title.ifBlank { tr("图片对话") }, Modifier.weight(1f), maxLines = 1)
                        IconButton(onClick = { asking = chat }) { Icon(Icons.Outlined.Delete, tr("删除")) }
                    }
                }
            }
        },
        confirmButton = { AppTextButton(onClick = close) { Text(tr("确定")) } },
    )
    ConfirmDelete(asking?.title?.ifBlank { tr("图片对话") }, { asking = null }) { asking?.let { agent.deleteChat(it.id) }; asking = null }
}

@Composable
private fun AgentSettings(agent: AgentViewModel, close: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = close,
        title = { Text(tr("设置")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("计算单元"), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Compute.entries.forEach { unit -> AppFilterChip(agent.compute == unit, { agent.compute = unit }, label = { Text(unit.name) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("内存映射加载（mmap）"), Modifier.weight(1f))
                    ThemedSwitch(agent.mmap) { agent.mmap = it }
                }
                if (agent.engine != null) AppTonalButton(onClick = agent::stopEngine) { Text(tr("停止对话引擎")) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("联网搜索"), Modifier.weight(1f))
                    ThemedSwitch(agent.webSearch) { agent.webSearch = it }
                }
                if (agent.webSearch) {
                    Text(tr("搜索来源"), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SearchSource.entries.forEach { s -> AppFilterChip(agent.source == s, { agent.source = s }, label = { Text(s.label) }) }
                    }
                    if (agent.source.needsKey) OutlinedTextField(agent.searchKey, { agent.searchKey = it }, Modifier.fillMaxWidth(), label = { Text("API Key") }, singleLine = true)
                }
            }
        },
        confirmButton = { AppTextButton(onClick = close) { Text(tr("确定")) } },
    )
}
