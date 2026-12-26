package io.inkrealm.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.layout.heightIn

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop

import io.inkrealm.app.i18n.tr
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
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.inkrealm.app.ui.liquid.*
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

    var sheetName by rememberSaveable { mutableStateOf<String?>(null) }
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
    val theme = LocalThemeController.current?.state ?: ThemeState()
    val isGlass = theme.ui == UiStyle.GLASS
    // 两层取样源：纸面给输入框用；整个工作台给浮在上面的面板和标签栏用（玻璃不能取样自己所在的层）
    val paperColor = MaterialTheme.colorScheme.surface
    val paper = rememberLayerBackdrop { drawRect(paperColor); drawContent() }
    val workbench = rememberLayerBackdrop { drawRect(paperColor); drawContent() }
    // 面板内容单独再录一层：浮在面板上的标签栏要折射的是面板内容，不是它后面的画布
    val sheetLayer = rememberLayerBackdrop { drawRect(paperColor); drawContent() }
    val stacked = rememberCombinedBackdrop(workbench, sheetLayer)
    val floatingSource = if (sheet != null) stacked else workbench
    var menu by remember { mutableStateOf(false) }
    BackHandler(enabled = menu) { menu = false }
    val barSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        when (theme.ui) { UiStyle.M3E -> 88.dp; UiStyle.GLASS -> 88.dp }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 面板高度固定为屏幕的七成左右，永远不盖住顶部状态栏
        val sheetHeight = maxHeight * 0.68f
        Box(Modifier.fillMaxSize().then(if (isGlass) Modifier.layerBackdrop(workbench) else Modifier)) {
        Box(Modifier.fillMaxSize().then(if (isGlass) Modifier.layerBackdrop(paper) else Modifier).background(paperColor))
        Column(
            Modifier.fillMaxSize().safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.padding(horizontal = 12.dp)) { TopRow(vm, open, paper.takeIf { isGlass }) { menu = true } }
            CompositionLocalProvider(LocalGlassBackdrop provides paper.takeIf { isGlass }) {
                CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
            }
            if (isGlass) IosPromptBar(vm, paper) { tab = SettingsTab.PARAMS; sheetName = Sheet.SETTINGS.name }
            else PromptPill(vm, Modifier.padding(horizontal = 12.dp).widthIn(max = 640.dp).fillMaxWidth(), paper.takeIf { isGlass }) { tab = SettingsTab.PARAMS; sheetName = Sheet.SETTINGS.name }
            Spacer(Modifier.height(80.dp))   // 给悬浮标签栏留位置
        }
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
            val shape = RoundedCornerShape(topStart = corner, topEnd = corner)
            Box(if (isGlass) Modifier.layerBackdrop(sheetLayer) else Modifier) {
            Surface(
                // 面板上文字多，玻璃底色至少 75%，保证看得清
                Modifier.fillMaxWidth().height(sheetHeight).then(if (isGlass) Modifier.glass(workbench, theme.glass, shape, 0.85f, edge = false) else Modifier),
                shape = shape,
                color = if (isGlass) Color.Transparent else MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = if (isGlass) 0.dp else 8.dp,
            ) {
                Column {
                    var dragged by remember { mutableFloatStateOf(0f) }
                    Column(
                        Modifier.fillMaxWidth().draggable(
                            rememberDraggableState { dragged += it }, Orientation.Vertical,
                            onDragStopped = { if (dragged > 80f) close(); dragged = 0f },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 10.dp).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)))
                        if (isGlass) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(tr(last.title), Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(
                                onClick = close,
                                modifier = Modifier.align(Alignment.CenterEnd).size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                            ) { Icon(Icons.Outlined.Close, tr("收起"), Modifier.size(20.dp)) }
                        } else
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(last.title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            IconButton(onClick = close) { Icon(Icons.Outlined.ExpandMore, tr("收起")) }
                        }
                    }
                    CompositionLocalProvider(
                        LocalBarPadding provides PaddingValues(bottom = barSpace),
                        LocalGlassBackdrop provides workbench.takeIf { isGlass },
                    ) {
                    Box(Modifier.weight(1f).fillMaxWidth().then(if (last == Sheet.SETTINGS) Modifier else Modifier.fadeTop())) {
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
            }
        }

        // 雾：浅色模式是白雾，深色模式是黑雾；只在上下，左右什么都不放
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp)
                .background(Brush.verticalGradient(listOf(paperColor.copy(alpha = 0.85f), paperColor.copy(alpha = 0f)))),
        )
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(barSpace + 24.dp)
                .background(Brush.verticalGradient(listOf(paperColor.copy(alpha = 0f), paperColor.copy(alpha = 0.85f)))),
        )

        val tabsModifier = Modifier.align(Alignment.BottomCenter)
        when (theme.ui) {
            UiStyle.M3E -> FloatingTabs(sheet, tabsModifier, open)
            UiStyle.GLASS -> GlassTabs(sheet, tabsModifier, floatingSource, theme.glass, open)
        }

        if (menu) {
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) { menu = false }) {
                CompositionLocalProvider(LocalGlassBackdrop provides floatingSource.takeIf { isGlass }) {
                    GlassCard(
                        Modifier.align(if (isGlass) Alignment.TopStart else Alignment.TopEnd).statusBarsPadding().padding(top = 60.dp, start = 12.dp, end = 12.dp).width(200.dp),
                        color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(28.dp),
                    ) {
                        Spacer(Modifier.height(8.dp))
                        MenuRow(tr("新画布")) { menu = false; vm.newCanvas() }
                        MenuRow(tr("导入图片")) { menu = false; openPicker() }
                        MenuRow(tr("保存"), vm.image != null) { menu = false; vm.save() }
                        MenuRow(tr("分享"), vm.image != null) { menu = false; vm.share() }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }

        vm.error?.let { message -> AppNotice(message, workbench.takeIf { isGlass }) { vm.error = null } }
    }
}

/** 顶部悬浮按键：左边模型胶囊，右边一组图标胶囊。 */
@Composable
private fun TopRow(vm: MainViewModel, open: (Sheet) -> Unit, backdrop: Backdrop?, onMenu: () -> Unit) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        val ios = uiStyle() == UiStyle.GLASS
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ios) {
                GlassCard(color = MaterialTheme.colorScheme.surface, shape = CircleShape, floating = true) {
                    IconButton(onClick = onMenu, modifier = Modifier.size(48.dp)) { AppIcon(IconKey.MORE, tr("更多")) }
                }
                Spacer(Modifier.width(8.dp))
            }
            Box(Modifier.weight(1f), contentAlignment = if (ios) Alignment.Center else Alignment.CenterStart) {
                GlassCard(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(50), floating = true) {
                    Row(
                        Modifier.clickable { open(Sheet.MODEL) }.height(48.dp).padding(start = 18.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(vm.model?.label ?: tr("未选择模型"), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Icon(Icons.Outlined.ExpandMore, null)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassCard(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(50), floating = true) {
                Row(Modifier.height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { open(Sheet.GALLERY) }) { AppIcon(IconKey.GALLERY, tr("图库")) }
                    IconButton(onClick = { open(Sheet.TOOLS) }) { AppIcon(IconKey.TOOLS, tr("工具")) }
                    if (!ios) IconButton(onClick = onMenu) { AppIcon(IconKey.MORE, tr("更多")) }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
        style = MaterialTheme.typography.bodyLarge,
    )
}

/** 列表滚到标题下面时渐隐，不留一条硬边。 */
private fun Modifier.fadeTop(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 20.dp.toPx()), blendMode = BlendMode.DstIn)
    }

/** 胶囊输入框：＋ 打开参数面板，右侧生成（带张数）。 */
@Composable
private fun PromptPill(vm: MainViewModel, modifier: Modifier, backdrop: Backdrop?, onMore: () -> Unit) {
    val shape = MaterialTheme.shapes.extraLarge
    val params = LocalThemeController.current?.state?.glass ?: GlassParams()
    Surface(
        if (backdrop != null) modifier.glass(backdrop, params, shape) else modifier,
        shape = shape,
        color = if (backdrop != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            val color = MaterialTheme.colorScheme.onSurface
            BasicTextField(
                vm.prompt, { vm.prompt = it }, Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 3,
                decorationBox = { inner ->
                    Box {
                        if (vm.prompt.isEmpty()) Text(tr("描述画面"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMore) { Icon(Icons.Outlined.Add, tr("参数")) }
                IconButton(onClick = vm::randomGenerate, enabled = !vm.busy) { AppIcon(IconKey.SHUFFLE, tr("随机")) }
                Spacer(Modifier.weight(1f))
                GenerateButton(vm)
            }
        }
    }
}

@Composable
private fun IosPromptBar(vm: MainViewModel, backdrop: Backdrop, onMore: () -> Unit) {
    val params = LocalThemeController.current?.state?.glass ?: GlassParams()
    val color = MaterialTheme.colorScheme.onSurface
    Row(Modifier.padding(horizontal = 12.dp).widthIn(max = 640.dp).fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        IconButton(onClick = onMore, modifier = Modifier.size(52.dp).glass(backdrop, params, CircleShape)) {
            Icon(Icons.Outlined.Add, tr("参数"), tint = color)
        }
        Spacer(Modifier.width(8.dp))
        Row(
            Modifier.weight(1f).heightIn(min = 52.dp).glass(backdrop, params, RoundedCornerShape(26.dp)).padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                vm.prompt, { vm.prompt = it }, Modifier.weight(1f).padding(vertical = 12.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = color),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), maxLines = 3,
                decorationBox = { inner ->
                    Box {
                        if (vm.prompt.isEmpty()) Text(tr("描述画面"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                },
            )
            IconButton(onClick = vm::randomGenerate, enabled = !vm.busy) { AppIcon(IconKey.SHUFFLE, tr("随机")) }
            GenerateButton(vm)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingTabs(selected: Sheet?, modifier: Modifier, open: (Sheet) -> Unit) {
    Surface(
        modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 8.dp).widthIn(max = 420.dp),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        ShortNavigationBar(containerColor = Color.Transparent, windowInsets = WindowInsets(0.dp)) {
            tabs.forEach { (s, icon) ->
                val on = s == selected
                ShortNavigationBarItem(
                    selected = on,
                    onClick = { open(s) },
                    icon = {
                        Crossfade(on, label = "tabIcon") { filled ->
                            Icon(if (filled) filledTab(s) else icon, null)
                        }
                    },
                    label = { Text(tr(s.title)) },
                )
            }
        }
    }
}

private fun filledTab(s: Sheet) = when (s) {
    Sheet.MODEL -> Icons.Filled.Memory
    Sheet.STORE -> Icons.Filled.Storefront
    else -> Icons.Filled.Tune
}

private val tabs = listOf(
    Sheet.MODEL to Icons.Outlined.Memory, Sheet.STORE to Icons.Outlined.Storefront, Sheet.SETTINGS to Icons.Outlined.Tune,
)

/** 液态玻璃标签栏：按住放大、可左右拖动、指示器带形变。 */
@Composable
private fun GlassTabs(selected: Sheet?, modifier: Modifier, backdrop: Backdrop, params: GlassParams, open: (Sheet) -> Unit) {
    val index = tabs.indexOfFirst { it.first == selected }
    var last by remember { mutableIntStateOf(0) }
    if (index >= 0) last = index
    // 组件内部只记住第一次传入的回调
    val current by rememberUpdatedState(selected)
    val openTab by rememberUpdatedState(open)
    LiquidBottomTabs(
        selectedTabIndex = remember { { last } },
        onTabSelected = remember { { i -> if (tabs[i].first != current) openTab(tabs[i].first) } },
        backdrop = backdrop,
        tabsCount = tabs.size,
        modifier = modifier.navigationBarsPadding().padding(horizontal = 32.dp, vertical = 8.dp).widthIn(max = 420.dp),
        glass = params,
    ) {
        tabs.forEach { (s, icon) ->
            LiquidBottomTab({ open(s) }) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
                Text(tr(s.title), color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** 液态玻璃分段标签：按住放大、可拖动。 */
@Composable
private fun GlassSegments(labels: List<String>, index: Int, modifier: Modifier, backdrop: Backdrop, params: GlassParams, onTab: (Int) -> Unit) {
    var shown by remember { mutableIntStateOf(index) }
    shown = index
    // 组件内部只记住第一次传入的回调
    val current by rememberUpdatedState(index)
    val select by rememberUpdatedState(onTab)
    LiquidBottomTabs(
        selectedTabIndex = remember { { shown } },
        onTabSelected = remember { { i -> if (i != current) select(i) } },
        backdrop = backdrop,
        tabsCount = labels.size,
        modifier = modifier,
        glass = params,
    ) {
        labels.forEachIndexed { i, label ->
            LiquidBottomTab({ select(i) }) {
                Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun ModelList(vm: MainViewModel, onPicked: () -> Unit, onStore: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 12.dp)) {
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
                    Text((if (m.type.needsNpu) "NPU" else "CPU") + if (current) tr(" · 使用中") else "", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (vm.models.isEmpty()) AppTextButton(onClick = onStore) { Text(tr("还没有模型，去商店下载")) }
    }
}

@Composable
private fun SettingsSheet(vm: MainViewModel, openPicker: () -> Unit, tab: SettingsTab, onTab: (SettingsTab) -> Unit) {
    Column {
        if (LocalThemeController.current?.state?.ui == UiStyle.GLASS) {
            val under = MaterialTheme.colorScheme.surface
            GlassSegments(
                SettingsTab.entries.map { tr(it.label) }, tab.ordinal, Modifier.padding(horizontal = 12.dp),
                rememberCanvasBackdrop { drawRect(under) }, LocalThemeController.current?.state?.glass ?: GlassParams(),
            ) { onTab(SettingsTab.entries[it]) }
        } else {
            PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = Color.Transparent) {
                SettingsTab.entries.forEach { t -> Tab(t == tab, { onTab(t) }, text = { Text(tr(t.label)) }) }
            }
        }
        AnimatedContent(tab, Modifier.padding(top = 4.dp).weight(1f).fillMaxWidth().fadeTop(), label = "settingsTab", transitionSpec = {
            (fadeIn() + expandVertically()) togetherWith fadeOut()
        }) { t ->
            when (t) {
                SettingsTab.PARAMS -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(12.dp)) {
                    PromptPanel(vm, openPicker, Modifier.fillMaxWidth())
                }
                SettingsTab.OUTPUT -> PanelContent(Panel.SETTINGS, vm)
                SettingsTab.LOOK -> AppearancePanel()
                SettingsTab.ADVANCED -> PanelContent(Panel.ADVANCED, vm)
            }
        }
    }
}
