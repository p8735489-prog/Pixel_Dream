@file:OptIn(ExperimentalMaterial3Api::class)

package io.inkrealm.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.togetherWith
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

/** 底部/侧边的五个主页签；设置（高级）收进右上角的小按钮，和 TagAI 的布局一致。 */
enum class Panel(val label: String, val icon: ImageVector) {
    PROJECTS("记录", Icons.Outlined.Collections),
    SETTINGS("参数", Icons.Outlined.Tune),
    TOOLS("工具", Icons.Outlined.Brush),
    STORE("模型", Icons.Outlined.Storefront),
    ADVANCED("高级", Icons.Outlined.Settings),
}

/** 底部导航里出现的页签（“生成”是首页，不在 Panel 里）。 */
private enum class Tab(val label: String, val icon: ImageVector, val panel: Panel?) {
    CREATE("生成", Icons.Outlined.Palette, null),
    PARAMS("参数", Icons.Outlined.Tune, Panel.SETTINGS),
    TOOLS("工具", Icons.Outlined.Brush, Panel.TOOLS),
    STORE("模型", Icons.Outlined.Storefront, Panel.STORE),
    HISTORY("记录", Icons.Outlined.Collections, Panel.PROJECTS),
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        uri?.let(vm::openImage)
    }
    val openPicker = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    var tab by rememberSaveable { mutableStateOf(if (vm.models.isEmpty()) Tab.STORE else Tab.CREATE) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    // 系统返回键：先关高级页，再回到“生成”首页
    BackHandler(enabled = showAdvanced || tab != Tab.CREATE) {
        if (showAdvanced) showAdvanced = false else tab = Tab.CREATE
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Scaffold(
            topBar = {
                InkTopBar(
                    vm, showAdvanced, openPicker,
                    onModel = { tab = Tab.STORE; showAdvanced = false },
                    onSettings = { showAdvanced = !showAdvanced },
                )
            },
            bottomBar = {
                if (!wide) NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t && !showAdvanced,
                            onClick = { tab = t; showAdvanced = false },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { inner ->
            Row(Modifier.fillMaxSize().padding(inner)) {
                if (wide) NavigationRail {
                    Spacer(Modifier.weight(1f))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t && !showAdvanced,
                            onClick = { tab = t; showAdvanced = false },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
                // 页签切换用 M3 的共享轴动画（沿用 TagAI 的 Motion 参数）
                AnimatedContent(
                    targetState = if (showAdvanced) null else tab,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    transitionSpec = {
                        val forward = (targetState?.ordinal ?: 99) >= (initialState?.ordinal ?: 99)
                        if (forward) (sharedAxisXEnter() togetherWith sharedAxisXExit())
                        else (sharedAxisXPopEnter() togetherWith sharedAxisXPopExit())
                    },
                    label = "page",
                ) { page ->
                    when {
                        page == null -> AdvancedPanel(vm)
                        page == Tab.CREATE -> CreatePage(vm, openPicker, wide)
                        else -> Box(Modifier.fillMaxSize().widthIn(max = 720.dp)) { PanelContent(page?.panel ?: Panel.SETTINGS, vm) }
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

/** 首页：画布 + 提示词面板；平板上右侧再常驻一块参数面板。 */
@Composable
private fun CreatePage(vm: MainViewModel, openPicker: () -> Unit, wide: Boolean) {
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxHeight().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CanvasArea(vm, Modifier.weight(1f).fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            PromptPanel(vm, openPicker, Modifier.widthIn(max = 640.dp).fillMaxWidth())
        }
        if (wide) {
            Surface(
                Modifier.width(360.dp).fillMaxHeight().padding(vertical = 8.dp).padding(end = 12.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) { SettingsPanel(vm) }
        }
    }
}

/** 顶栏：模型名（点开去换模型）+ 常用动作；最右边是设置小按钮。 */
@Composable
private fun InkTopBar(
    vm: MainViewModel,
    inAdvanced: Boolean,
    openPicker: () -> Unit,
    onModel: () -> Unit,
    onSettings: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    CenterAlignedTopAppBar(
        title = {
            if (inAdvanced) {
                Text("高级设置")
            } else {
                Row(
                    Modifier.clip(MaterialTheme.shapes.extraSmall).clickable(onClick = onModel).padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        vm.model?.label ?: "点这里去下载模型",
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Icon(Icons.Outlined.ArrowDropDown, null)
                }
            }
        },
        navigationIcon = {
            if (inAdvanced) IconButton(onClick = onSettings) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "返回") }
        },
        actions = {
            if (!inAdvanced) {
                IconButton(onClick = vm::save, enabled = vm.image != null) { Icon(Icons.Outlined.FileDownload, "保存") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "更多") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("新画布" ) }, leadingIcon = { Icon(Icons.Outlined.NoteAdd, null) },
                            onClick = { menu = false; vm.newCanvas() },
                        )
                        DropdownMenuItem(
                            text = { Text("导入图片") }, leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null) },
                            onClick = { menu = false; openPicker() },
                        )
                        DropdownMenuItem(
                            text = { Text("分享") }, leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            enabled = vm.image != null,
                            onClick = { menu = false; vm.share() },
                        )
                    }
                }
                IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "高级设置") }
            }
        },
    )
}
