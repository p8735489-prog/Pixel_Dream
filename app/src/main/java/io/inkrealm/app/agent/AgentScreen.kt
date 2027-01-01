package io.inkrealm.app.agent

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

@Composable
fun AgentScreen(agent: AgentViewModel, vm: MainViewModel, modifier: Modifier = Modifier) {
    var settings by remember { mutableStateOf(false) }
    var records by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(agent::attach) }
    val c = MaterialTheme.colorScheme
    LaunchedEffect(agent.lines.size) { if (agent.lines.isNotEmpty()) list.animateScrollToItem(agent.lines.lastIndex) }

    Column(modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Pane(Modifier.fillMaxWidth(), CircleShape, c.surfaceContainerHigh) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { agent.show(false) }) { Icon(Icons.Outlined.Brush, tr("返回绘画")) }
                Text(agent.title, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { records = true }) { Icon(Icons.Outlined.History, tr("对话记录")) }
                IconButton(onClick = agent::newChat) { Icon(Icons.Outlined.Add, tr("新对话")) }
                IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Tune, tr("设置")) }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 20.dp),
            ) {
                items(agent.lines, key = { it.key }) { line -> Bubble(line, agent) }
            }
            // 顶部和底部的渐变，深色模式下自动是深色
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(c.surface.copy(alpha = 0.9f), c.surface.copy(alpha = 0f)))))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp).background(Brush.verticalGradient(listOf(c.surface.copy(alpha = 0f), c.surface.copy(alpha = 0.9f)))))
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
        agent.working?.let {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(it, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.labelMedium)
                AppTextButton(onClick = agent::stop) { Text(tr("停止对话")) }
            }
        }
        agent.error?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall, maxLines = 5) }
        agent.attachment?.let {
            Image(it.asImageBitmap(), tr("当前图片"), Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).clickable { agent.attachment = null }, contentScale = ContentScale.Crop)
        }
        Pane(Modifier.fillMaxWidth(), RoundedCornerShape(32.dp), c.surfaceContainerHigh) {
            Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (agent.vision) IconButton(onClick = { pick.launch("image/*") }) { Icon(Icons.Outlined.Image, tr("添加图片")) }
                TextField(
                    input, { input = it }, Modifier.weight(1f), placeholder = { Text(tr("描述画面")) }, maxLines = 4,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
                FilledIconButton(onClick = { agent.send(input, vm); input = "" }, enabled = agent.working == null) {
                    Icon(Icons.AutoMirrored.Outlined.Send, tr("发送"))
                }
            }
        }
    }
    if (settings) AgentSettings(agent) { agent.save(); settings = false }
    if (records) Records(agent) { records = false }
}

@Composable
private fun Bubble(line: ChatLine, agent: AgentViewModel) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (line.user) Alignment.CenterEnd else Alignment.CenterStart) {
        val shape = RoundedCornerShape(24.dp, 24.dp, if (line.user) 6.dp else 24.dp, if (line.user) 24.dp else 6.dp)
        Pane(Modifier.widthIn(max = 300.dp).animateContentSize(), shape, if (line.user) c.primaryContainer else c.surfaceContainerHigh) {
            Column(Modifier.padding(if (line.image != null) 8.dp else 14.dp)) {
                line.image?.let { image ->
                    // 按图片比例排版，圆角才能落在图片本身上；点按可交给对话模型反推
                    Image(
                        image.asImageBitmap(), null,
                        Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height)
                            .clip(RoundedCornerShape(20.dp)).clickable(enabled = agent.vision) { agent.attachment = image },
                        contentScale = ContentScale.Crop,
                    )
                }
                if (line.text.isNotEmpty()) SelectionContainer { Text(line.text, Modifier.padding(if (line.image != null) 6.dp else 0.dp)) }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("使用 NPU"), Modifier.weight(1f))
                    ThemedSwitch(agent.npu) { agent.npu = it }
                }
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
