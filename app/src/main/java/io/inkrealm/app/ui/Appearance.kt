package io.inkrealm.app.ui

import io.inkrealm.app.i18n.I18n
import io.inkrealm.app.i18n.Lang

import io.inkrealm.app.i18n.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 外观定制：每一项点开向下展开。 */
@Composable
fun AppearancePanel() {
    val controller = LocalThemeController.current ?: return
    val state = controller.state
    var expanded by rememberSaveable { mutableStateOf<String?>(tr("界面风格")) }

    @Composable
    fun Group(title: String, summary: String, body: @Composable ColumnScope.() -> Unit) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { expanded = if (expanded == title) null else title }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr(title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Icon(if (expanded == title) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
                AnimatedVisibility(expanded == title) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                }
            }
        }
    }

    @Composable
    fun <T> Chips(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o -> AppFilterChip(o == selected, { onPick(o) }, label = { Text(label(o)) }) }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(LocalBarPadding.current).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Group(tr("界面风格"), tr(state.ui.label)) {
            Chips(UiStyle.entries, state.ui, { tr(it.label) }) { v -> controller.update { it.copy(ui = v) } }
            if (state.ui == UiStyle.GLASS) {
                val g = state.glass
                @Composable
                fun Param(name: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, set: (Float) -> Unit) {
                    Text("$name  $shown")
                    ThemedSlider(value, set, range)
                }
                Param(tr("底色浓度"), g.opacity, 0f..1f, "${(g.opacity * 100).roundToInt()}%") { v -> controller.update { it.copy(glass = it.glass.copy(opacity = v)) } }
                Param(tr("模糊"), g.blur, 0f..24f, "${g.blur.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(blur = v)) } }
                Param(tr("折射宽度"), g.refractionHeight, 0f..48f, "${g.refractionHeight.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(refractionHeight = v)) } }
                Param(tr("折射强度"), g.refractionAmount, 0f..64f, "${g.refractionAmount.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(refractionAmount = v)) } }
                Param(tr("鲜艳度"), g.saturation, 0.5f..2f, "${(g.saturation * 100).roundToInt()}%") { v -> controller.update { it.copy(glass = it.glass.copy(saturation = v)) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("景深折射"), Modifier.weight(1f))
                    ThemedSwitch(g.depth) { v -> controller.update { it.copy(glass = it.glass.copy(depth = v)) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("色散"), Modifier.weight(1f))
                    ThemedSwitch(g.dispersion) { v -> controller.update { it.copy(glass = it.glass.copy(dispersion = v)) } }
                }
                if (android.os.Build.VERSION.SDK_INT < 33) Text(tr("折射需要 Android 13 以上，本机只显示模糊"))
                AppTextButton(onClick = { controller.update { it.copy(glass = io.inkrealm.app.ui.liquid.GlassParams()) } }) { Text(tr("恢复默认")) }
            }
        }
        val context0 = LocalContext.current
        Group(tr("自定义背景图"), if (state.background != 0L) tr("已启用") else tr("无")) {
            var failed by remember { mutableStateOf(false) }
            val scope0 = rememberCoroutineScope()
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) scope0.launch {
                    failed = !withContext(Dispatchers.IO) { importBackground(context0, uri) }
                    if (!failed) controller.update { it.copy(background = System.currentTimeMillis()) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTonalButton(onClick = { pick.launch("image/*") }) { Text(tr("从相册选择")) }
                if (state.background != 0L) AppTextButton(onClick = { controller.update { it.copy(background = 0L) } }) { Text(tr("移除背景")) }
            }
            if (failed) Text(tr("图片读取失败"), color = MaterialTheme.colorScheme.error)
        }
        Group(tr("语言"), languageName(I18n.lang)) {
            Chips(Lang.entries, I18n.lang, { languageName(it) }) { I18n.choose(context0, it) }
        }
        if (state.ui != UiStyle.GLASS) Group(tr("配色"), "${tr(state.palette.label)} · ${tr(state.intensity.label)}") {
            Text(tr("莫奈取色预设"))
            Chips(Palette.entries, state.palette, { tr(it.label) }) { v -> controller.update { it.copy(palette = v) } }
            Text(tr("激进程度"))
            Chips(Intensity.entries, state.intensity, { tr(it.label) }) { v -> controller.update { it.copy(intensity = v) } }
        }
        var icon by remember { mutableStateOf(LauncherIcon.current(context0)) }
        Group(tr("应用图标"), tr(icon.label)) {
            Chips(LauncherIcon.entries, icon, { tr(it.label) }) { v -> v.apply(context0); icon = v }
            var failed by remember { mutableStateOf(false) }
            val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) failed = !pinPhotoIcon(context0, uri)
            }
            AppTonalButton(onClick = { photo.launch("image/*") }) { Text(tr("从相册选图，添加到桌面")) }
            Text(tr("相册图片只能生成桌面快捷方式。切换后桌面可能需要几秒刷新。"), style = MaterialTheme.typography.bodySmall)
            if (failed) Text(tr("添加失败，请检查桌面是否允许创建快捷方式"), color = MaterialTheme.colorScheme.error)
        }
        Group(tr("深色模式"), tr(state.darkMode.label)) {
            Chips(DarkMode.entries, state.darkMode, { tr(it.label) }) { v -> controller.update { it.copy(darkMode = v) } }
        }
        Group(tr("形状"), tr("圆角 {0}", state.corner.roundToInt())) {
            Text(tr("从直角到大圆角无级调节"))
            ThemedSlider(state.corner, { v -> controller.update { it.copy(corner = v) } }, 0f..40f)
        }
        Group(tr("进度条"), tr(state.progress.label)) {
            Chips(ProgressStyle.entries, state.progress, { tr(it.label) }) { v -> controller.update { it.copy(progress = v) } }
            SmoothLinearWavyProgressIndicator(0.6f, Modifier.fillMaxWidth())
        }
        Group(tr("字体"), tr(state.font.label)) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var fontError by remember { mutableStateOf(false) }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                val ok = withContext(Dispatchers.IO) { importFont(context, uri) }
                fontError = !ok
                if (ok) controller.update { it.copy(font = FontChoice.CUSTOM, fontStamp = System.currentTimeMillis()) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FontChoice.entries.filter { it != FontChoice.CUSTOM || hasCustomFont(context) }.forEach { f ->
                AppFilterChip(
                    selected = state.font == f,
                    onClick = { controller.update { it.copy(font = f) } },
                    label = { Text(tr(f.label)) },
                )
            }
        }
        AppOutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(tr("导入字体文件（TTF / OTF）")) }
        if (fontError) Text(tr("这个文件不是可用的字体"), color = MaterialTheme.colorScheme.error)
        }
    }
}
