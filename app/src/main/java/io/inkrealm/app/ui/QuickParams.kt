package io.inkrealm.app.ui

import androidx.compose.ui.window.PopupProperties
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import io.inkrealm.app.i18n.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.inkrealm.app.core.samplersFor
import io.inkrealm.app.core.schedulesFor
import io.inkrealm.app.core.splitSampler
import io.inkrealm.app.core.withSampler
import io.inkrealm.app.core.sizesFor
import kotlin.math.roundToInt

private enum class Editing { STEPS, CFG, SEED }

/** 提示词面板里的参数快捷栏：不用打开抽屉就能改步数、CFG、尺寸、采样器、种子。 */
@Composable
fun QuickParams(vm: MainViewModel) {
    var editing by remember { mutableStateOf<Editing?>(null) }
    val type = vm.model?.type ?: return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AppAssistChip(onClick = { editing = Editing.STEPS }, label = { Text(tr("步数 {0}", vm.steps)) })
        AppAssistChip(onClick = { editing = Editing.CFG }, label = { Text("CFG ${"%.1f".format(vm.cfg)}") })
        MenuChip("${vm.size.first}×${vm.size.second}", sizesFor(type).map { s -> "${s.first}×${s.second}" to { vm.size = s } })
        val samplers = samplersFor(type)
        val (base, suffix) = splitSampler(vm.sampler)
        MenuChip(
            samplers.firstOrNull { it.second == base }?.first ?: base,
            samplers.map { (label, value) -> label to { vm.sampler = withSampler(type, vm.sampler, value) } },
        )
        val schedules = schedulesFor(type, vm.sampler)
        if (schedules.isNotEmpty()) MenuChip(
            schedules.firstOrNull { it.second == suffix }?.first ?: "Normal",
            schedules.map { (label, value) -> label to { vm.sampler = base + value } },
        )
        if (type == io.inkrealm.app.core.EngineType.WAN) {
            // 视频：帧数必须是 4n+1，按 24fps 换算成秒数方便选
            MenuChip(
                tr("时长 %.1f秒").format((vm.videoFrames - 1).toFloat() / vm.videoFps),
                (if (vm.model?.id?.endsWith("a14b") == true) listOf(17, 33, 49) else listOf(17, 33, 49, 81)).map { n -> tr("{0} 帧 ≈ %.1f 秒", n).format((n - 1).toFloat() / vm.videoFps) to { vm.videoFrames = n } },
            )
            MenuChip("${vm.videoFps} fps", listOf(16, 24).map { f -> "$f fps" to { vm.videoFps = f } })
        }
        if (type.isDit) LoraChip(vm)
        AppAssistChip(onClick = { editing = Editing.SEED }, label = { Text(tr("种子 {0}", vm.seedText.ifEmpty { tr("随机") })) })
    }

    when (editing) {
        Editing.STEPS -> NumberDialog(tr("步数"), vm.steps.toFloat(), 1f..60f, true, { editing = null }) { vm.steps = it.roundToInt() }
        Editing.CFG -> NumberDialog("CFG", vm.cfg, 1f..20f, false, { editing = null }) { vm.cfg = it }
        Editing.SEED -> SeedDialog(vm) { editing = null }
        null -> Unit
    }
}

@Composable
private fun MenuChip(current: String, options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        AppAssistChip(onClick = { open = true }, label = { Text(current) })
        if (options.size > 5) {
            if (open) SlideBar(current, options) { open = false }
        } else AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
        }
    }
}

/** 浮在按钮上方的子弹窗，出现和消失都带缩放淡入淡出。 */
@Composable
private fun Floating(onClose: () -> Unit, content: @Composable (dismiss: () -> Unit) -> Unit) {
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    val position = remember(margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
                IntOffset((windowSize.width - popupContentSize.width) / 2, (anchorBounds.top - popupContentSize.height - margin).coerceAtLeast(0))
        }
    }
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    val dismiss = { state.targetState = false }
    // 退场动画放完才真正移除弹窗
    LaunchedEffect(state.isIdle, state.currentState) { if (state.isIdle && !state.currentState && !state.targetState) onClose() }
    Popup(position, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
        AnimatedVisibility(
            state,
            enter = fadeIn(tween(220)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = 500f), 0.8f, TransformOrigin(0.5f, 1f)) + slideInVertically { it / 4 },
            exit = fadeOut(tween(150)) + scaleOut(tween(150), 0.85f, TransformOrigin(0.5f, 1f)),
        ) {
            Box(Modifier.padding(12.dp)) { content(dismiss) }
        }
    }
}

/** 横向滑动选择栏，打开时停在当前项附近。 */
@Composable
private fun SlideBar(current: String, options: List<Pair<String, () -> Unit>>, onClose: () -> Unit) {
    val list = rememberLazyListState((options.indexOfFirst { it.first == current } - 1).coerceAtLeast(0))
    Floating(onClose) { dismiss ->
        Surface(Modifier.widthIn(max = 640.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
            LazyRow(state = list, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(options) { (label, action) ->
                    AppFilterChip(label == current, { action(); dismiss() }, label = { Text(label) })
                }
            }
        }
    }
}

@Composable
private fun LoraChip(vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        val count = vm.userLoras.count { it.name in vm.loraOn }
        AppAssistChip(onClick = { open = true }, label = { Text(if (count == 0) "LoRA" else "LoRA $count") })
        if (open) Floating({ open = false }) {
            Surface(Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                    if (vm.userLoras.isEmpty()) Text(tr("还没有 LoRA，请在 LoRA 页面导入或下载"))
                    vm.userLoras.forEach { file ->
                        val weight = vm.loraOn[file.name]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(file.nameWithoutExtension, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                                if (weight != null) Text("%.2f".format(weight), style = MaterialTheme.typography.labelSmall)
                            }
                            ThemedSwitch(weight != null) { on -> vm.setLora(file.name, if (on) 1f else null) }
                        }
                        if (weight != null) ThemedSlider(weight, { vm.setLora(file.name, it) }, 0f..2f)
                    }
                }
            }
        }
    }
}

/** 滑块和手动输入都支持。 */
@Composable
private fun NumberDialog(
    title: String,
    initial: Float,
    range: ClosedFloatingPointRange<Float>,
    integer: Boolean,
    onClose: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    fun format(v: Float) = if (integer) v.roundToInt().toString() else ((v * 10).roundToInt() / 10f).toString()
    var text by remember { mutableStateOf(format(initial)) }
    val value = text.toFloatOrNull()?.coerceIn(range.start, range.endInclusive)
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    text, { text = it.take(5) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                ThemedSlider(value ?: initial, { text = format(it) }, range)
            }
        },
        confirmButton = {
            AppTextButton(onClick = { value?.let(onConfirm); onClose() }, enabled = value != null) { Text(tr("确定")) }
        },
        dismissButton = { AppTextButton(onClick = onClose) { Text(tr("取消")) } },
    )
}

@Composable
private fun SeedDialog(vm: MainViewModel, onClose: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("种子")) },
        text = {
            Column {
                OutlinedTextField(
                    vm.seedText, { text -> vm.seedText = text.filter(Char::isDigit).take(10) },
                    singleLine = true, placeholder = { Text(tr("留空为随机")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                AppTextButton(onClick = { vm.seedText = "" }) { Text(tr("改为随机")) }
                vm.lastSeed?.let { seed ->
                    AppTextButton(onClick = { vm.seedText = seed.toString() }) { Text(tr("沿用上次 {0}", seed)) }
                }
            }
        },
        confirmButton = { AppTextButton(onClick = onClose) { Text(tr("确定")) } },
    )
}
