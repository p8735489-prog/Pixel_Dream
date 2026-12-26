package io.inkrealm.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 侧边面板：项目（历史）、设置（常用参数）、工具（重绘/扩图/超分）、商店（下载模型）、高级。 */
enum class Panel(val label: String, val icon: ImageVector) {
    PROJECTS("项目", Icons.Outlined.Collections),
    SETTINGS("设置", Icons.Outlined.Tune),
    TOOLS("工具", Icons.Outlined.Brush),
    STORE("商店", Icons.Outlined.Storefront),
    ADVANCED("高级", Icons.Outlined.Build),
}

/** 半展开面板。整个应用只有一个工作台界面，其它功能都从底部升起。 */
private enum class Sheet(val title: String) { MODEL("模型"), STORE("商店"), SETTINGS("设置"), GALLERY("图库"), TOOLS("工具") }

private enum class SettingsTab(val label: String) { PARAMS("参数"), OUTPUT("出图"), LOOK("外观"), ADVANCED("高级") }

@Composable
fun MainScreen(vm: MainViewModel) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::openImage)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    var sheetName by rememberSaveable { mutableStateOf(if (vm.models.isEmpty()) Sheet.STORE.name else null) }
    var tab by rememberSaveable { mutableStateOf(SettingsTab.PARAMS) }
    val sheet = sheetName?.let(Sheet::valueOf)
    val open = { s: Sheet -> sheetName = if (sheetName == s.name) null else s.name }
    val close = { sheetName = null }

    BackHandler(enabled = sheet != null) { close() }
    // 开始生成、或在图库里点开一张图后，收起面板露出画布
    LaunchedEffect(vm.busy) { if (vm.busy) close() }
    var shown by remember { mutableStateOf(vm.image) }
    LaunchedEffect(vm.image) {
        if (vm.image !== shown && sheetName == Sheet.GALLERY.name) close()
        shown = vm.image
    }

    val motion = MaterialTheme.motionScheme
    BoxWithConstraints(Modifier.fillMaxSize().gridPaper()) {
        // 面板高度固定为屏幕的七成左右，永远不盖住顶部状态栏
        val sheetHeight = maxHeight * 0.68f
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TopRow(vm, open, openPicker)
            CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
            PromptPill(vm, Modifier.widthIn(max = 640.dp).fillMaxWidth()) { tab = SettingsTab.PARAMS; sheetName = Sheet.SETTINGS.name }
            Spacer(Modifier.height(64.dp))   // 给悬浮标签栏留位置
        }

        AnimatedVisibility(sheet != null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.24f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = close),
            )
        }

        var last by remember { mutableStateOf(Sheet.MODEL) }
        if (sheet != null) last = sheet
        AnimatedVisibility(
            sheet != null,
            Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp),
            enter = slideInVertically(motion.defaultSpatialSpec()) { it },
            exit = slideOutVertically(motion.fastSpatialSpec()) { it },
        ) {
            val corner = LocalThemeController.current?.state?.corner?.dp ?: 28.dp
            Surface(
                Modifier.fillMaxWidth().height(sheetHeight),
                shape = RoundedCornerShape(topStart = corner, topEnd = corner),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
            ) {
                Column(Modifier.navigationBarsPadding().padding(bottom = 68.dp)) {
                    var dragged by remember { mutableFloatStateOf(0f) }
                    Column(
                        Modifier.fillMaxWidth().draggable(
                            rememberDraggableState { dragged += it }, Orientation.Vertical,
                            onDragStopped = { if (dragged > 80f) close(); dragged = 0f },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 10.dp).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)))
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(last.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = close) { Icon(Icons.Outlined.ExpandMore, "收起") }
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (last) {
                            Sheet.MODEL -> ModelList(vm, onPicked = close) { sheetName = Sheet.STORE.name }
                            Sheet.STORE -> PanelContent(Panel.STORE, vm)
                            Sheet.GALLERY -> PanelContent(Panel.PROJECTS, vm)
                            Sheet.TOOLS -> PanelContent(Panel.TOOLS, vm)
                            Sheet.SETTINGS -> SettingsSheet(vm, openPicker, tab) { tab = it }
                        }
                    }
                }
            }
        }

        FloatingTabs(sheet, Modifier.align(Alignment.BottomCenter), open)

        vm.error?.let { message ->
            AlertDialog(
                onDismissRequest = { vm.error = null },
                confirmButton = { TextButton(onClick = { vm.error = null }) { Text("知道了") } },
                text = { Text(message) },
            )
        }
    }
}

/** 方格纸背景。 */
@Composable
private fun Modifier.gridPaper(): Modifier {
    val paper = MaterialTheme.colorScheme.surface
    val line = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    return background(paper).drawBehind {
        val step = 20.dp.toPx()
        var x = step
        while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height)); x += step }
        var y = step
        while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y)); y += step }
    }
}

@Composable
private fun TopRow(vm: MainViewModel, open: (Sheet) -> Unit, openPicker: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable { open(Sheet.MODEL) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(vm.model?.label ?: "未选择模型", Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Icon(Icons.Outlined.ExpandMore, null)
        }
        IconButton(onClick = { open(Sheet.GALLERY) }) { AppIcon(IconKey.GALLERY, "图库") }
        IconButton(onClick = { open(Sheet.TOOLS) }) { AppIcon(IconKey.TOOLS, "工具") }
        Box {
            IconButton(onClick = { menu = true }) { AppIcon(IconKey.MORE, "更多") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("新画布") }, { menu = false; vm.newCanvas() })
                DropdownMenuItem({ Text("导入图片") }, { menu = false; openPicker() })
                DropdownMenuItem({ Text("保存") }, { menu = false; vm.save() }, enabled = vm.image != null)
                DropdownMenuItem({ Text("分享") }, { menu = false; vm.share() }, enabled = vm.image != null)
            }
        }
    }
}

/** 胶囊输入框：＋ 打开参数面板，右侧生成（带张数）。 */
@Composable
private fun PromptPill(vm: MainViewModel, modifier: Modifier, onMore: () -> Unit) {
    Surface(modifier, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            val color = MaterialTheme.colorScheme.onSurface
            BasicTextField(
                vm.prompt, { vm.prompt = it }, Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 3,
                decorationBox = { inner ->
                    Box {
                        if (vm.prompt.isEmpty()) Text("描述画面", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMore) { Icon(Icons.Outlined.Add, "参数") }
                IconButton(onClick = vm::randomGenerate, enabled = !vm.busy) { AppIcon(IconKey.SHUFFLE, "随机") }
                Spacer(Modifier.weight(1f))
                GenerateButton(vm)
            }
        }
    }
}

@Composable
private fun FloatingTabs(selected: Sheet?, modifier: Modifier, open: (Sheet) -> Unit) {
    Surface(
        modifier.navigationBarsPadding().padding(bottom = 8.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 6.dp,
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Sheet.MODEL, Sheet.STORE, Sheet.SETTINGS).forEach { s ->
                val on = s == selected
                Surface(
                    onClick = { open(s) },
                    shape = RoundedCornerShape(50),
                    color = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(s.title, Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ModelList(vm: MainViewModel, onPicked: () -> Unit, onStore: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        vm.models.forEach { m ->
            val current = m.id == vm.model?.id
            Surface(
                onClick = { vm.select(m); onPicked() },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = MaterialTheme.shapes.large,
                color = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(m.label, style = MaterialTheme.typography.titleSmall)
                    Text((if (m.type.needsNpu) "NPU" else "CPU") + if (current) " · 使用中" else "", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (vm.models.isEmpty()) TextButton(onClick = onStore) { Text("还没有模型，去商店下载") }
    }
}

@Composable
private fun SettingsSheet(vm: MainViewModel, openPicker: () -> Unit, tab: SettingsTab, onTab: (SettingsTab) -> Unit) {
    Column {
        PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.surface) {
            SettingsTab.entries.forEach { t -> Tab(t == tab, { onTab(t) }, text = { Text(t.label) }) }
        }
        AnimatedContent(tab, Modifier.weight(1f).fillMaxWidth(), label = "settingsTab", transitionSpec = {
            (fadeIn() + expandVertically()) togetherWith fadeOut()
        }) { t ->
            when (t) {
                SettingsTab.PARAMS -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    PromptPanel(vm, openPicker, Modifier.fillMaxWidth())
                }
                SettingsTab.OUTPUT -> PanelContent(Panel.SETTINGS, vm)
                SettingsTab.LOOK -> AppearancePanel()
                SettingsTab.ADVANCED -> PanelContent(Panel.ADVANCED, vm)
            }
        }
    }
}
