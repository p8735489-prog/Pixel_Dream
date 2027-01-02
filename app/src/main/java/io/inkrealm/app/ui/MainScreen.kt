package io.inkrealm.app.ui

import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.Animatable
import androidx.lifecycle.viewmodel.compose.viewModel
import io.inkrealm.app.agent.AgentViewModel
import io.inkrealm.app.agent.AgentScreen
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.inkrealm.app.engine.H3Engine
import io.inkrealm.app.core.Chips
import io.inkrealm.app.core.INT8_FAMILIES
import io.inkrealm.app.core.DitImport
import io.inkrealm.app.core.DitCatalog
import io.inkrealm.app.core.Inspect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.asComposePath
import androidx.graphics.shapes.toPath
import androidx.graphics.shapes.Morph
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.filled.Brush
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.outlined.Check

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize

import androidx.compose.animation.Crossfade
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Tune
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
private enum class Sheet(val title: String) { CREATE("出图"), MODEL("模型"), STORE("商店"), SETTINGS("设置"), GALLERY("图库") }

private enum class TopMenu { NONE, MODEL, MORE }

private enum class SettingsTab(val label: String) { LOOK("外观"), ADVANCED("高级") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val dialogs = remember { GlassDialogHost() }
    val glass = LocalThemeController.current?.state?.ui == UiStyle.GLASS
    CompositionLocalProvider(LocalGlassDialogHost provides dialogs.takeIf { glass }) { Workbench(vm, dialogs) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Workbench(vm: MainViewModel, dialogs: GlassDialogHost) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::openImage)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    var sheetName by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(SettingsTab.LOOK) }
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
    val agent = viewModel<AgentViewModel>()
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
    var menu by remember { mutableStateOf(TopMenu.NONE) }
    var showGroup by rememberSaveable { mutableStateOf(false) }
    var showFlow by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(vm.model?.id) { vm.warmUp() }
    val update = vm.update
    if (update != null && vm.updatePrompt) AppAlertDialog(
        onDismissRequest = {},   // 点空白处不关闭
        title = { Text(tr("发现新版本 {0}", update.version)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(update.notes.replace("## ", ""))
            }
        },
        confirmButton = {
            AppTextButton(onClick = {
                vm.dismissUpdate()
                runCatching { uriHandler.openUri(update.url) }
            }) { Text(tr("前往 GitHub 更新")) }
        },
        dismissButton = { AppTextButton(onClick = vm::dismissUpdate) { Text(tr("以后再说")) } },
    )
    // 有更新弹窗时先不弹点星提示
    if (vm.askStar && !vm.updatePrompt) AppAlertDialog(
        onDismissRequest = vm::postponeStar,
        title = { Text(tr("喜欢 Pixel Dream 吗？")) },
        text = { Text(tr("你已经打开应用很多次了。愿意在 GitHub 上为项目点亮一颗星吗？")) },
        confirmButton = {
            AppTextButton(onClick = {
                vm.dismissStar()
                runCatching { uriHandler.openUri("https://github.com/p8735489-prog/Pixel_Dream") }
            }) { Text(tr("去点亮")) }
        },
        dismissButton = {
            Row {
                AppTextButton(onClick = vm::dismissStar) { Text(tr("不再提示")) }
                AppTextButton(onClick = vm::postponeStar) { Text(tr("以后再说")) }
            }
        },
    )
    BackHandler(enabled = menu != TopMenu.NONE) { menu = TopMenu.NONE }
    // 弹出时按目标高度立即隐藏；收起时等键盘降到标签栏高度附近再上滑，否则动画会被键盘挡住
    val density = LocalDensity.current
    val barHeight = with(density) { 96.dp.roundToPx() }
    val typing = WindowInsets.imeAnimationTarget.getBottom(density) > 0 || WindowInsets.ime.getBottom(density) > barHeight
    val focus = LocalFocusManager.current
    var wasTyping by remember { mutableStateOf(false) }
    LaunchedEffect(typing) {
        if (wasTyping && !typing) focus.clearFocus()
        wasTyping = typing
    }
    val barSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
        when (theme.ui) { UiStyle.M3E -> 88.dp; UiStyle.GLASS -> 88.dp }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 面板高度固定为屏幕的七成左右，永远不盖住顶部状态栏
        val sheetHeight = maxHeight * 0.86f
        val screenHeight = maxHeight
        // 有背景图时上下的雾淡一些，不然图片被盖住
        val fog = if (theme.background != 0L || !isGlass) 0.35f else 0.85f
        val tint = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().then(if (isGlass) Modifier.layerBackdrop(workbench) else Modifier)) {
        Box(Modifier.fillMaxSize().then(if (isGlass) Modifier.layerBackdrop(paper) else Modifier).background(paperColor)) {
            // M3E 背景带一层淡淡的主题色渐变
            if (theme.background == 0L && !isGlass) Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(tint.primaryContainer.copy(alpha = 0.55f), tint.primaryContainer.copy(alpha = 0.08f), tint.tertiaryContainer.copy(alpha = 0.45f)),
            )))
            if (theme.background != 0L) Wallpaper(theme.background) else if (!isGlass) HomeBackground(vm.busy)
        }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.updateBanner) UpdateBanner(vm)
            // 绘画页和对话页之间带动画切换
            AnimatedContent(
                agent.active, Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = { (fadeIn(tween(320)) + scaleIn(tween(320), initialScale = 0.92f)) togetherWith fadeOut(tween(160)) },
                label = "agent",
            ) { chatting ->
                if (chatting) CompositionLocalProvider(LocalGlassBackdrop provides paper.takeIf { isGlass }) { AgentScreen(agent, vm, { sheetName = Sheet.MODEL.name }, Modifier.fillMaxSize()) }
                else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.padding(horizontal = 12.dp)) { TopRow(vm, open, paper.takeIf { isGlass }, { menu = TopMenu.MODEL }) { menu = TopMenu.MORE } }
                CompositionLocalProvider(LocalGlassBackdrop provides paper.takeIf { isGlass }) {
                    CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
                }
                CompositionLocalProvider(LocalGlassBackdrop provides paper.takeIf { isGlass }) {
                    // 键盘弹出或小屏时面板自己滚动，不把画布挤没
                    Box(Modifier.padding(horizontal = 12.dp).widthIn(max = 640.dp).heightIn(max = screenHeight * if (typing) 0.45f else 0.52f).verticalScroll(rememberScrollState())) {
                        PromptPanel(vm, openPicker, Modifier.fillMaxWidth())
                    }
                }
                }
            }
            val reserve by animateDpAsState(if (typing) 0.dp else 80.dp, label = "tabReserve")
            Spacer(Modifier.height(reserve.coerceAtLeast(0.dp)))   // 给悬浮标签栏留位置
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
        // 面板跟着手指下移；松手时不够远就弹回去
        val drag = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val haptic = LocalHapticFeedback.current
        val dismissDistance = with(density) { sheetHeight.toPx() } * 0.2f
        LaunchedEffect(sheet != null) { if (sheet != null) drag.snapTo(0f) }
        LaunchedEffect(sheet) { if (sheet != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        AnimatedVisibility(
            sheet != null,
            Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp),
            enter = slideInVertically(motion.defaultSpatialSpec()) { it },
            exit = slideOutVertically(motion.fastSpatialSpec()) { it },
        ) {
            val corner = LocalThemeController.current?.state?.corner?.dp ?: 28.dp
            val shape = RoundedCornerShape(topStart = corner, topEnd = corner)
            Box(Modifier.offset { IntOffset(0, drag.value.roundToInt()) }.then(if (isGlass) Modifier.layerBackdrop(sheetLayer) else Modifier)) {
            Surface(
                // 面板上文字多：底色比普通玻璃浓一些，并加大模糊，保证看得清
                Modifier.fillMaxWidth().height(sheetHeight).then(if (isGlass) Modifier.glass(workbench, theme.glass.copy(blur = maxOf(theme.glass.blur, 20f)), shape, (theme.glass.opacity + if (last == Sheet.GALLERY) 0.05f else 0.3f).coerceAtMost(1f), edge = false, refract = false) else Modifier),
                shape = shape,
                color = if (isGlass) Color.Transparent else MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shadowElevation = if (isGlass) 0.dp else 8.dp,
            ) {
                Column {
                    Column(
                        Modifier.fillMaxWidth().draggable(
                            rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } }, Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (drag.value > dismissDistance || velocity > 1200f) close()
                                else drag.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
                            },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.padding(top = 10.dp).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)))
                        if (isGlass) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            SheetTitle(last, Modifier.align(Alignment.Center), MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            IconButton(
                                onClick = close,
                                modifier = Modifier.align(Alignment.CenterEnd).size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
                            ) { Icon(Icons.Outlined.Close, tr("收起"), Modifier.size(20.dp)) }
                        } else
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SheetTitle(last, Modifier.weight(1f), MaterialTheme.typography.titleLarge)
                            IconButton(onClick = close) { Icon(Icons.Outlined.ExpandMore, tr("收起")) }
                        }
                    }
                    CompositionLocalProvider(
                        LocalBarPadding provides PaddingValues(bottom = barSpace),
                        LocalGlassBackdrop provides workbench.takeIf { isGlass },
                    ) {
                    AnimatedContent(
                        last, Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                        transitionSpec = {
                            // 按标签栏顺序决定方向：往右的标签从右边进来
                            val side = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 380f)) { side * it / 3 } +
                                fadeIn(tween(220, delayMillis = 60)) + scaleIn(tween(300), initialScale = 0.95f)) togetherWith
                                (slideOutHorizontally(tween(220)) { -side * it / 4 } + fadeOut(tween(110)) + scaleOut(tween(220), targetScale = 0.97f))
                        },
                        label = "sheetContent",
                    ) { page ->
                        Box(Modifier.fillMaxSize().then(if (page == Sheet.SETTINGS) Modifier else Modifier.fadeTop())) {
                            when (page) {
                                Sheet.MODEL -> ModelList(vm, agent, onDraw = { agent.show(false); close() }, onChat = close) { sheetName = Sheet.STORE.name }
                                Sheet.STORE -> PanelContent(Panel.STORE, vm)
                                Sheet.GALLERY -> PanelContent(Panel.PROJECTS, vm)
                                Sheet.CREATE -> PanelContent(Panel.SETTINGS, vm)
                                Sheet.SETTINGS -> SettingsSheet(vm, openPicker, tab) { tab = it }
                            }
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
                .background(Brush.verticalGradient(listOf(paperColor.copy(alpha = fog), paperColor.copy(alpha = 0f)))),
        )
        if (!typing) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(barSpace + 24.dp)
                .background(Brush.verticalGradient(listOf(paperColor.copy(alpha = 0f), paperColor.copy(alpha = fog)))),
        )

        // 键盘弹出时标签栏向下滑出屏幕；键盘完全收起后再滑回原位
        AnimatedVisibility(
            !typing, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(320, easing = Motion.Standard)) { it },
            exit = slideOutVertically(tween(150, easing = Motion.EmphasizedAccelerate)) { it },
        ) {
            when (theme.ui) {
                UiStyle.M3E -> FloatingTabs(sheet, Modifier, open)
                UiStyle.GLASS -> GlassTabs(sheet, Modifier, floatingSource, theme.glass, open)
            }
        }

        if (menu != TopMenu.NONE) {
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null) { menu = TopMenu.NONE })
        }
        // 收起动画期间保留原来的菜单内容
        var shownMenu by remember { mutableStateOf(TopMenu.MORE) }
        if (menu != TopMenu.NONE) shownMenu = menu
        val start = isGlass || shownMenu == TopMenu.MODEL
        val origin = TransformOrigin(if (start) 0.15f else 0.85f, 0f)
        AnimatedVisibility(
            menu != TopMenu.NONE,
            Modifier.align(if (start) Alignment.TopStart else Alignment.TopEnd).statusBarsPadding()
                .padding(top = 36.dp),
            enter = scaleIn(spring(dampingRatio = 0.65f, stiffness = 420f), initialScale = 0.4f, transformOrigin = origin) + fadeIn(),
            exit = scaleOut(spring(stiffness = 700f), targetScale = 0.6f, transformOrigin = origin) + fadeOut(),
        ) {
            CompositionLocalProvider(LocalGlassBackdrop provides floatingSource.takeIf { isGlass }) {
                GlassCard(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 24.dp, bottom = 24.dp).width(if (shownMenu == TopMenu.MODEL) 260.dp else 200.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(24.dp), floating = true,
                ) {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                            if (shownMenu == TopMenu.MODEL) {
                                vm.models.forEach { item ->
                                    MenuRow(item.label, !vm.busy, selected = item.id == vm.model?.id) { menu = TopMenu.NONE; vm.select(item) }
                                }
                                val chats = agent.models.map { Triple(it.name, !agent.useApi && agent.local?.name == it.name) { agent.choose(it.name) } } +
                                    agent.apis.map { Triple(it.model, agent.useApi && agent.api?.id == it.id) { agent.chooseApi(it.id) } }
                                if (chats.isNotEmpty()) {
                                    HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                                    Text(tr("对话模型"), Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    chats.forEach { (name, current, pick) -> MenuRow(name, selected = current) { menu = TopMenu.NONE; pick(); agent.show(true) } }
                                }
                                MenuRow(tr("前往商店")) { menu = TopMenu.NONE; open(Sheet.STORE) }
                            } else {
                                MenuRow(tr("节点工作流")) { menu = TopMenu.NONE; showFlow = true }
                                MenuRow(tr("新画布")) { menu = TopMenu.NONE; vm.newCanvas() }
                                MenuRow(tr("导入图片")) { menu = TopMenu.NONE; openPicker() }
                                MenuRow(tr("保存"), vm.image != null) { menu = TopMenu.NONE; vm.save() }
                                MenuRow(tr("分享"), vm.image != null) { menu = TopMenu.NONE; vm.share() }
                                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                                MenuRow(tr("赞助")) {
                                    menu = TopMenu.NONE
                                    runCatching { uriHandler.openUri("https://ifdian.net/a/cubaicuan") }
                                }
                                MenuRow(tr("交流群")) { menu = TopMenu.NONE; showGroup = true }
                                MenuRow(tr("项目代码")) {
                                    menu = TopMenu.NONE
                                    runCatching { uriHandler.openUri("https://github.com/p8735489-prog/Pixel_Dream") }
                                }
                            }
                    }
                }
            }
        }

        if (vm.editingMask) MaskEditor(vm)
        if (showFlow) io.inkrealm.app.flow.FlowScreen(vm) { showFlow = false }
        if (isGlass) GlassDialogLayer(dialogs, floatingSource)
        if (showGroup) GroupDialog { showGroup = false }

        vm.error?.let { message -> AppNotice(message, workbench.takeIf { isGlass }, onShareLog = vm::shareLog) { vm.error = null } }
    }
}

@Composable
private fun SheetTitle(sheet: Sheet, modifier: Modifier, style: TextStyle) {
    AnimatedContent(
        sheet, modifier,
        transitionSpec = {
            val side = if (targetState.ordinal > initialState.ordinal) 1 else -1
            (slideInVertically { side * it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically { -side * it / 2 } + fadeOut(tween(100)))
        },
        label = "sheetTitle",
    ) { Text(tr(it.title), style = style) }
}

/** 顶部悬浮按键：左边模型胶囊，右边一组图标胶囊。 */
@Composable
private fun TopRow(vm: MainViewModel, open: (Sheet) -> Unit, backdrop: Backdrop?, onModel: () -> Unit, onMenu: () -> Unit) {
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
                        Modifier.clickable(onClick = onModel).height(48.dp).padding(start = 18.dp, end = 12.dp),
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
                    if (!ios) IconButton(onClick = onMenu) { AppIcon(IconKey.MORE, tr("更多")) }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(label: String, enabled: Boolean = true, selected: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label, Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (selected) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** 列表滚到标题下面时渐隐，不留一条硬边。 */
private fun Modifier.fadeTop(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = 20.dp.toPx()), blendMode = BlendMode.DstIn)
    }

@Composable
private fun FloatingTabs(selected: Sheet?, modifier: Modifier, open: (Sheet) -> Unit) {
    val motion = MaterialTheme.motionScheme
    Surface(
        modifier.navigationBarsPadding().padding(bottom = 10.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp,
    ) {
        Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEach { (s, icon) ->
                val on = s == selected
                val fill by animateColorAsState(
                    if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    motion.defaultEffectsSpec(), label = "tabFill",
                )
                Surface(
                    onClick = { open(s) },
                    shape = CircleShape,
                    color = fill,
                    contentColor = if (on) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Row(
                        Modifier.height(48.dp).animateContentSize(motion.defaultSpatialSpec()).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Crossfade(on, label = "tabIcon") { filled -> Icon(if (filled) filledTab(s) else icon, tr(s.title)) }
                        if (on) {
                            Spacer(Modifier.width(8.dp))
                            Text(tr(s.title), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun filledTab(s: Sheet) = when (s) {
    Sheet.CREATE -> Icons.Filled.Brush
    Sheet.MODEL -> Icons.Filled.Memory
    Sheet.STORE -> Icons.Filled.Storefront
    else -> Icons.Filled.Tune
}

private val tabs = listOf(
    Sheet.CREATE to Icons.Outlined.Brush, Sheet.MODEL to Icons.Outlined.Memory, Sheet.STORE to Icons.Outlined.Storefront, Sheet.SETTINGS to Icons.Outlined.Tune,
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
        modifier = modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 460.dp),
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
private fun ModelList(vm: MainViewModel, agent: AgentViewModel, onDraw: () -> Unit, onChat: () -> Unit, onStore: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 12.dp)) {
        Text(tr("绘画模型"), Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.titleMedium)
        vm.models.forEach { m ->
            val current = m.id == vm.model?.id
            Surface(
                onClick = { vm.select(m); onDraw() },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                shape = MaterialTheme.shapes.large,
                color = (if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .copy(alpha = if (uiStyle() == UiStyle.GLASS) 0.45f else 1f),
            ) {
                Row(Modifier.padding(if (vm.showCovers) 12.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (vm.showCovers) {
                        Cover(vm, "m_" + m.id, repoOf(m.id))
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(m.label, style = MaterialTheme.typography.titleSmall)
                        // 读文件头放到后台，列表先显示出来
                        val precision by produceState<String?>(null, m.id) {
                            value = withContext(Dispatchers.IO) { if (m.id == H3Engine.MODEL_ID) "INT4" else Inspect.precision(m.dir) }
                        }
                        Text(
                            (if (m.type.needsNpu) "NPU" else "CPU") + (precision?.let { " · $it" } ?: "") + if (current) tr(" · 使用中") else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (m.type.isDit) {
                            val family = DitCatalog.byId(m.id)?.family ?: DitImport.familyOf(m.dir)?.family
                            val differs = family in INT8_FAMILIES && vm.chip.arch in 75..81 && !Chips.noFp16(vm.chip)
                            Text(
                                if (differs) tr("画质优先：改用 16 位运算") else tr("画质优先：无区别"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (differs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (vm.models.isEmpty()) AppTextButton(onClick = onStore) { Text(tr("暂无模型，前往商店下载")) }
        io.inkrealm.app.agent.ChatModelSection(agent, onChat)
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
                SettingsTab.LOOK -> AppearancePanel()
                SettingsTab.ADVANCED -> PanelContent(Panel.ADVANCED, vm)
            }
        }
    }
}

/** 顶部窄红条：点击去更新页，右侧叉号静默 24 小时。 */
@Composable
private fun UpdateBanner(vm: MainViewModel) {
    val update = vm.update ?: return
    val uri = LocalUriHandler.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.error)
            .clickable { runCatching { uri.openUri(update.url) } }
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tr("发现新版本 {0}", update.version), Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelLarge,
        )
        Box(Modifier.size(32.dp).clip(CircleShape).clickable(onClick = vm::hideUpdate), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Close, tr("关闭"), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onError)
        }
    }
}

/** M3E 主页背景：两个花形齿轮，一边反向慢转一边在两种形状间变形。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.HomeBackground(busy: Boolean) {
    val c = MaterialTheme.colorScheme
    // 0 是闲置，1 是生成中；中间值连续过渡，所以加速和减速都没有跳变
    val boost = animateFloatAsState(if (busy) 1f else 0f, tween(1_200, easing = FastOutSlowInEasing), label = "boost")
    val turn = remember { mutableFloatStateOf(0f) }
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                // 闲置 12°/秒、6 秒变形一次；生成时 150°/秒、0.8 秒变形一次
                turn.floatValue = (turn.floatValue + seconds * (12f + 138f * boost.value)) % 360f
                phase.floatValue = (phase.floatValue + seconds * (1f / 6f + (1.25f - 1f / 6f) * boost.value)) % 2f
            }
        }
    }
    val big = remember { Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Sunny) }
    val small = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie6Sided) }
    val bigColor = c.primaryContainer.copy(alpha = 0.6f)
    val smallColor = c.tertiaryContainer.copy(alpha = 0.55f)
    val path = remember { android.graphics.Path() }
    Box(
        Modifier.fillMaxSize().drawBehind {
            fun gear(shape: Morph, color: Color, x: Float, y: Float, side: Float, degrees: Float) {
                // 形状的坐标是 0..1，先移到位置，再绕自身中心旋转并放大
                val progress = (1f - kotlin.math.cos(phase.floatValue * Math.PI.toFloat())) / 2f
                val outline = shape.toPath(progress, path).asComposePath()
                withTransform({
                    translate(x - side / 2, y - side / 2)
                    rotate(degrees, Offset(side / 2, side / 2))
                    scale(side, side, Offset.Zero)
                }) { drawPath(outline, color) }
            }
            gear(big, bigColor, size.width * 0.92f, size.height * 0.24f, size.width * 0.72f, turn.floatValue)
            gear(small, smallColor, size.width * 0.05f, size.height * 0.53f, size.width * 0.58f, -turn.floatValue)
        },
    )
}
