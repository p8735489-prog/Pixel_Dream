package io.inkrealm.app.ui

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
    var expanded by rememberSaveable { mutableStateOf<String?>("界面风格") }

    @Composable
    fun Group(title: String, summary: String, body: @Composable ColumnScope.() -> Unit) {
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable { expanded = if (expanded == title) null else title }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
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
            options.forEach { o -> FilterChip(o == selected, { onPick(o) }, label = { Text(label(o)) }) }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Group("界面风格", state.ui.label) {
            Chips(UiStyle.entries, state.ui, { it.label }) { v -> controller.update { it.copy(ui = v) } }
            if (state.ui == UiStyle.GLASS) {
                val g = state.glass
                @Composable
                fun Param(name: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, set: (Float) -> Unit) {
                    Text("$name  $shown")
                    ThemedSlider(value, set, range)
                }
                Param("底色浓度", g.opacity, 0f..1f, "${(g.opacity * 100).roundToInt()}%") { v -> controller.update { it.copy(glass = it.glass.copy(opacity = v)) } }
                Param("模糊", g.blur, 0f..24f, "${g.blur.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(blur = v)) } }
                Param("折射宽度", g.refractionHeight, 0f..48f, "${g.refractionHeight.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(refractionHeight = v)) } }
                Param("折射强度", g.refractionAmount, 0f..64f, "${g.refractionAmount.roundToInt()}") { v -> controller.update { it.copy(glass = it.glass.copy(refractionAmount = v)) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("色散", Modifier.weight(1f))
                    ThemedSwitch(g.dispersion) { v -> controller.update { it.copy(glass = it.glass.copy(dispersion = v)) } }
                }
                if (android.os.Build.VERSION.SDK_INT < 33) Text("折射需要 Android 13 以上，本机只显示模糊")
                TextButton(onClick = { controller.update { it.copy(glass = io.inkrealm.app.ui.liquid.GlassParams()) } }) { Text("恢复默认") }
            }
        }
        Group("配色", "${state.palette.label} · ${state.intensity.label}") {
            Text("莫奈取色预设")
            Chips(Palette.entries, state.palette, { it.label }) { v -> controller.update { it.copy(palette = v) } }
            Text("激进程度")
            Chips(Intensity.entries, state.intensity, { it.label }) { v -> controller.update { it.copy(intensity = v) } }
        }
        Group("深色模式", state.darkMode.label) {
            Chips(DarkMode.entries, state.darkMode, { it.label }) { v -> controller.update { it.copy(darkMode = v) } }
        }
        Group("形状", "圆角 ${state.corner.roundToInt()}") {
            Text("从直角到大圆角无级调节")
            ThemedSlider(state.corner, { v -> controller.update { it.copy(corner = v) } }, 0f..40f)
        }
        Group("进度条", state.progress.label) {
            Chips(ProgressStyle.entries, state.progress, { it.label }) { v -> controller.update { it.copy(progress = v) } }
            SmoothLinearWavyProgressIndicator(0.6f, Modifier.fillMaxWidth())
        }
        Group("字体", state.font.label) {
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
                FilterChip(
                    selected = state.font == f,
                    onClick = { controller.update { it.copy(font = f) } },
                    label = { Text(f.label) },
                )
            }
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入字体文件（TTF / OTF）") }
        if (fontError) Text("这个文件不是可用的字体", color = MaterialTheme.colorScheme.error)
        }
    }
}
