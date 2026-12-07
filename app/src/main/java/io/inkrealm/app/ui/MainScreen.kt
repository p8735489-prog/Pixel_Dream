@file:OptIn(ExperimentalMaterial3Api::class)

package io.inkrealm.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** 四个侧边页：项目（历史）、设置（常用参数）、工具（重绘/扩图/超分）、商店（下载模型）、高级。 */
enum class Panel(val label: String, val icon: ImageVector) {
    PROJECTS("项目", Icons.Outlined.Collections),
    SETTINGS("设置", Icons.Outlined.Tune),
    TOOLS("工具", Icons.Outlined.Brush),
    STORE("商店", Icons.Outlined.Storefront),
    ADVANCED("高级", Icons.Outlined.Build),
}

@Composable
fun MainScreen(vm: MainViewModel) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::openImage)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    var panel by remember { mutableStateOf(if (vm.models.isEmpty()) Panel.STORE else Panel.SETTINGS) }
    var sheet by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().gradientBackground()) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            // 平板：左侧窄导航栏 + 常驻设置面板 + 画布（参考图布局）
            Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                SideNav(panel) { panel = it }
                Surface(
                    Modifier.width(380.dp).fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surface,
                ) { PanelContent(panel, vm) }
                Column(
                    Modifier.weight(1f).fillMaxHeight().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TopBar(vm, openPicker, onMenu = null, onModel = { panel = Panel.STORE })
                    CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
                    PromptPanel(vm, openPicker, Modifier.widthIn(max = 640.dp))
                }
            }
        } else {
            // 手机：绘画主页排版不变（顶栏 + 画布 + 底部提示词面板）；
            // 其余页面仿 Local Dream：整页推入，顶部带标题和返回键
            var page by rememberSaveable { mutableStateOf<Panel?>(if (vm.models.isEmpty()) Panel.STORE else null) }
            var menuOpen by remember { mutableStateOf(false) }
            // 退出动画期间 page 已经是 null，记住最后一个页面避免内容闪空
            var lastPanel by remember { mutableStateOf(Panel.SETTINGS) }
            page?.let { lastPanel = it }
            BackHandler(enabled = page != null) { page = null }
            AnimatedContent(
                targetState = page != null,
                transitionSpec = {
                    if (targetState) (sharedAxisXEnter() togetherWith sharedAxisXExit())
                    else (sharedAxisXPopEnter() togetherWith sharedAxisXPopExit())
                },
                label = "phonePage",
            ) { inPanel ->
                if (!inPanel) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            TopBar(vm, openPicker, onMenu = { menuOpen = true }, onModel = { page = Panel.STORE })
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                Panel.entries.forEach { item ->
                                    DropdownMenuItem(
                                        text = { Text(item.label) },
                                        leadingIcon = { Icon(item.icon, null) },
                                        onClick = { menuOpen = false; page = item },
                                    )
                                }
                            }
                        }
                        CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
                        PromptPanel(vm, openPicker, Modifier.fillMaxWidth())
                    }
                } else {
                    // 其余页面照 TagAI 排版：MediumTopAppBar（下滑折叠）+ 20dp 边距 + 底部滑动胶囊导航
                    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
                    val transparent = androidx.compose.ui.graphics.Color.Transparent
                    Scaffold(
                        containerColor = transparent,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            MediumTopAppBar(
                                title = { Text(lastPanel.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold) },
                                navigationIcon = {
                                    IconButton(onClick = { page = null }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回绘画") }
                                },
                                scrollBehavior = scroll,
                                colors = TopAppBarDefaults.mediumTopAppBarColors(
                                    containerColor = transparent, scrolledContainerColor = transparent,
                                ),
                            )
                        },
                        bottomBar = {
                            SegmentedNavBar(
                                options = Panel.entries.map { Triple(it, it.label, it.icon) },
                                current = lastPanel,
                                onSelect = { page = it },
                                modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
                            )
                        },
                    ) { inner ->
                        AnimatedContent(
                            targetState = lastPanel,
                            transitionSpec = {
                                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                                (slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 380f)) { it / 6 * dir } + fadeIn(tween(220))) togetherWith
                                    (slideOutHorizontally(tween(180)) { -it / 6 * dir } + fadeOut(tween(120)))
                            },
                            label = "panelSwitch",
                            modifier = Modifier
                                .fillMaxSize().padding(inner)
                                .padding(horizontal = 8.dp)   // 面板内部自带 12dp，合计约 TagAI 的 20dp
                                .nestedScroll(scroll.nestedScrollConnection)
                                .fadeTopEdge(14.dp),
                        ) { p -> PanelContent(p, vm) }
                    }
                }
            }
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

/** 参考图的窄导航栏：图标在上、文字在下，选中项左边一条强调色竖条。 */
@Composable
private fun SideNav(current: Panel, onSelect: (Panel) -> Unit) {
    Column(
        Modifier.width(76.dp).fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Panel.entries.forEach { item ->
            val selected = current == item
            Box(Modifier.fillMaxWidth().height(68.dp), contentAlignment = Alignment.Center) {
                // 选中指示条贴左边
                if (selected) {
                    Box(
                        Modifier.align(Alignment.CenterStart).width(3.dp).height(32.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                }
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color.Transparent
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        item.icon, item.label, Modifier.size(22.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label, style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(vm: MainViewModel, openPicker: () -> Unit, onMenu: (() -> Unit)?, onModel: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,   // 顶栏透明，直接浮在渐变背景上
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onMenu != null) {
                IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "菜单") }
            } else {
                Spacer(Modifier.width(10.dp))
            }
            // 点模型名直接去商店换模型
            Row(
                Modifier.weight(1f).clickable(onClick = onModel).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    vm.model?.label ?: "点这里去商店下载模型",
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                Icon(Icons.Outlined.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = vm::newCanvas) { Icon(Icons.Outlined.NoteAdd, "新画布") }
            IconButton(onClick = openPicker) { Icon(Icons.Outlined.AddPhotoAlternate, "导入图片") }
            IconButton(onClick = vm::save, enabled = vm.image != null) { Icon(Icons.Outlined.FileDownload, "保存") }
            IconButton(onClick = vm::share, enabled = vm.image != null) { Icon(Icons.Outlined.Share, "分享") }
        }
    }
}
