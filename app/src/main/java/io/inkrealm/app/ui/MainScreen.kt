@file:OptIn(ExperimentalMaterial3Api::class)

package io.inkrealm.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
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

/**
 * 一级导航目的地。排版照 Now in Android：手机底部 NavigationBar、平板左侧 NavigationRail，
 * 选中项换成实心图标；只有第一个目的地（绘画）有渐变背景，其余页面是纯色底。
 * 「高级」不占导航位，从顶栏右上角溢出菜单进入（对应 NiA 顶栏右侧的设置入口）。
 */
private enum class Dest(val label: String, val icon: ImageVector, val selectedIcon: ImageVector, val panel: Panel?) {
    DRAW("创作", Icons.Rounded.Palette, Icons.Rounded.Palette, null),
    STORE("商店", Icons.Rounded.Storefront, Icons.Rounded.Storefront, Panel.STORE),
    PROJECTS("图库", Icons.Rounded.Collections, Icons.Rounded.Collections, Panel.PROJECTS),
    // 下面两个不占导航位，从右上角菜单进入
    TOOLS("工具", Icons.Outlined.AutoFixHigh, Icons.Rounded.AutoFixHigh, Panel.TOOLS),
    SETTINGS("设置", Icons.Outlined.Tune, Icons.Rounded.Tune, Panel.SETTINGS),
}

private val navDests = listOf(Dest.DRAW, Dest.STORE, Dest.PROJECTS)

@Composable
fun MainScreen(vm: MainViewModel) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::openImage)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    // 还没有模型时直接落在商店，其余情况落在绘画
    var destIndex by rememberSaveable { mutableIntStateOf(if (vm.models.isEmpty()) Dest.STORE.ordinal else 0) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    val dest = Dest.entries[destIndex]

    BackHandler(enabled = advanced || dest != Dest.DRAW) {
        if (advanced) advanced = false else destIndex = Dest.DRAW.ordinal
    }

    // 渐变只给绘画页（NiA 只给 For You 渐变）；其余页面纯色，视觉上更安静
    val showGradient = dest == Dest.DRAW && !advanced
    val select = { d: Dest -> advanced = false; destIndex = d.ordinal }

    BoxWithConstraints(
        Modifier.fillMaxSize().then(
            if (showGradient) Modifier.gradientBackground()
            else Modifier.background(MaterialTheme.colorScheme.background)
        )
    ) {
        val wide = maxWidth >= 600.dp
        val motion = MaterialTheme.motionScheme
        // 首页用固定的小标题栏；其他页用会折叠的大标题栏（两种行为各建一个，按页面选用）
        val pinnedBehavior = TopAppBarDefaults.pinnedScrollBehavior()
        val collapsingBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        val scrollBehavior = if (advanced || dest != Dest.DRAW) collapsingBehavior else pinnedBehavior
        val topBar: @Composable () -> Unit = {
            MainTopBar(vm, dest, advanced, openPicker,
                onBack = { advanced = false },
                onStore = { select(Dest.STORE) },
                onAdvanced = { advanced = true }, onDest = select, scrollBehavior = scrollBehavior)
        }
        // 换页时大标题栏复位为展开
        LaunchedEffect(destIndex, advanced) {
            collapsingBehavior.state.heightOffset = 0f
            collapsingBehavior.state.contentOffset = 0f
        }
        val content: @Composable (PaddingValues, Boolean) -> Unit = { padding, isWide ->
            Box(
                Modifier.fillMaxSize().consumeWindowInsets(padding)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            ) {
                AnimatedContent(
                    targetState = if (advanced) -1 else destIndex,
                    transitionSpec = {
                        // 切换一级页面：按左右顺序滑入 + 淡入淡出；进入「高级」同理
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(motion.defaultSpatialSpec()) { it / 8 * dir } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.fastSpatialSpec()) { -it / 8 * dir } + fadeOut(motion.fastEffectsSpec()))
                    },
                    label = "destination",
                ) { target ->
                    // 离场页面保留自己原来的留白，切换时不会因为顶栏高度变化而跳一下
                    var frozen by remember { mutableStateOf(padding) }
                    if (target == (if (advanced) -1 else destIndex)) frozen = padding
                    CompositionLocalProvider(LocalBarPadding provides frozen) {
                        when {
                            target == -1 -> PanelContent(Panel.ADVANCED, vm)
                            Dest.entries[target] == Dest.DRAW ->
                                Box(Modifier.padding(frozen)) { DrawPage(vm, openPicker, isWide, onStore = { select(Dest.STORE) }) }
                            else -> PanelContent(Dest.entries[target].panel!!, vm)
                        }
                    }
                }
            }
        }

        if (wide) {
            // 平板：左侧 NavigationRail + 内容（绘画页内部再分「画布 | 设置」两栏，类似 NiA 的列表-详情）
            Row(Modifier.fillMaxSize()) {
                NavigationRail {
                    Spacer(Modifier.weight(1f))
                    navDests.forEach { d ->
                        if (d == Dest.STORE) NavigationRailItem(
                            selected = false,
                            enabled = !vm.busy,
                            onClick = { select(Dest.DRAW); vm.randomGenerate() },
                            icon = { Icon(Icons.Rounded.Shuffle, null) },
                            label = { Text("随机") },
                        )
                        NavigationRailItem(
                            selected = !advanced && d == dest,
                            onClick = { select(d) },
                            icon = { Icon(if (!advanced && d == dest) d.selectedIcon else d.icon, null) },
                            label = { Text(d.label) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                Scaffold(
                    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = topBar,
                ) { padding -> content(padding, true) }
            }
        } else {
            // 手机：顶部透明居中标题栏 + 底部 NavigationBar
            Scaffold(
                modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = topBar,
                bottomBar = {
                    FloatingNavBar(
                        selected = if (advanced) null else dest, busy = vm.busy, onSelect = select,
                        onRandom = { select(Dest.DRAW); vm.randomGenerate() },
                    )
                },
            ) { padding -> content(padding, false) }
        }

        vm.error?.let { message ->
            AlertDialog(
                onDismissRequest = { vm.error = null },
                confirmButton = { TextButton(onClick = { vm.error = null }) { Text("知道了") } },
                text = { Text(message) },
            )
        }
    }
}

/**
 * 顶栏：
 * · 绘画页（首页，布局保持不变）：透明的居中小标题栏，标题是当前模型名（点开去商店），左边「新画布」，
 *   右边导入图片 + 溢出菜单（保存/分享/高级）。
 * · 其他页（项目/工具/商店/设置/高级）：照 Local Dream 用 LargeTopAppBar，往下滑折叠成小标题；
 *   高级页左边是返回键，其余页右边是溢出菜单。
 */
@Composable
private fun MainTopBar(
    vm: MainViewModel, dest: Dest, advanced: Boolean, openPicker: () -> Unit,
    onBack: () -> Unit, onStore: () -> Unit, onAdvanced: () -> Unit, onDest: (Dest) -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    var menu by remember { mutableStateOf(false) }
    val large = advanced || dest != Dest.DRAW
    val title = if (advanced) "高级" else dest.label

    val navIcon: @Composable () -> Unit = {
        when {
            advanced -> IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
            dest == Dest.DRAW -> IconButton(onClick = vm::newCanvas) { Icon(Icons.Outlined.NoteAdd, "新画布") }
        }
    }
    val actions: @Composable RowScope.() -> Unit = {
        if (dest == Dest.DRAW && !advanced) {
            IconButton(onClick = openPicker) { Icon(Icons.Outlined.AddPhotoAlternate, "导入图片") }
        }
        if (!advanced) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (dest == Dest.DRAW) {
                    DropdownMenuItem(
                        text = { Text("保存") }, leadingIcon = { Icon(Icons.Outlined.FileDownload, null) },
                        enabled = vm.image != null, onClick = { menu = false; vm.save() },
                    )
                    DropdownMenuItem(
                        text = { Text("分享") }, leadingIcon = { Icon(Icons.Outlined.Share, null) },
                        enabled = vm.image != null, onClick = { menu = false; vm.share() },
                    )
                }
                listOf(Dest.TOOLS, Dest.SETTINGS).forEach { d ->
                    DropdownMenuItem(
                        text = { Text(d.label) }, leadingIcon = { Icon(d.icon, null) },
                        onClick = { menu = false; onDest(d) },
                    )
                }
                DropdownMenuItem(
                    text = { Text("高级") }, leadingIcon = { Icon(Icons.Outlined.Build, null) },
                    onClick = { menu = false; onAdvanced() },
                )
            }
        }
    }

    val veil = MaterialTheme.colorScheme.surface   // 浅色模式下就是白色
    Box(Modifier.background(Brush.verticalGradient(0f to veil.copy(alpha = 0.90f), 0.55f to veil.copy(alpha = 0.60f), 1f to veil.copy(alpha = 0f)))) {
    if (large) {
        LargeTopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = navIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
        )
    } else {
        CenterAlignedTopAppBar(
            title = {
                Row(Modifier.clickable(onClick = onStore), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        vm.model?.label ?: "点这里去商店下载模型",
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Icon(Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            navigationIcon = navIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
        )
    }
}
    }
}

/** 底部悬空的胶囊 Tab 栏（M3 Expressive 的 HorizontalFloatingToolbar）。 */
@Composable
private fun FloatingNavBar(selected: Dest?, busy: Boolean, onSelect: (Dest) -> Unit, onRandom: () -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
        HorizontalFloatingToolbar(expanded = true) {
            navDests.forEach { d ->
                if (d == Dest.STORE) NavPill("随机", Icons.Rounded.Shuffle, false, !busy, onRandom)
                NavPill(d.label, if (d == selected) d.selectedIcon else d.icon, d == selected, true) { onSelect(d) }
            }
        }
    }
}

@Composable
private fun NavPill(label: String, icon: ImageVector, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val scheme = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) scheme.secondaryContainer else Color.Transparent, motion.defaultEffectsSpec(), label = "navPill")
    val content = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    Column(
        Modifier.pressScale(0.92f).clip(CircleShape).background(container)
            .selectable(selected, enabled = enabled, role = Role.Tab, onClick = onClick)
            .widthIn(min = 68.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = content)
        Text(label, style = MaterialTheme.typography.labelSmall, color = content)
    }
}
