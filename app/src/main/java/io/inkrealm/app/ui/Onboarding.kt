package io.inkrealm.app.ui

import androidx.compose.material.icons.outlined.Public
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.LaunchedEffect
import io.inkrealm.app.engine.DownloadTier

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import io.inkrealm.app.ui.liquid.glass
import io.inkrealm.app.ui.liquid.GlassParams
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.inkrealm.app.i18n.I18n
import io.inkrealm.app.i18n.Lang
import io.inkrealm.app.i18n.tr

/** 语言名称：各语言用自己的文字，只有“跟随系统”随当前语言翻译。 */
fun languageName(lang: Lang): String = if (lang == Lang.SYSTEM) tr("跟随系统") else lang.selfName

private const val PAGES = 5

/** 首次启动引导：欢迎和风格 → 语言 → 高通运行库 → 完成。 */
@Composable
fun Onboarding(vm: MainViewModel, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = page > 0) { page-- }
    val accent = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surface
    val backdrop = rememberLayerBackdrop()
    val glass = uiStyle() == UiStyle.GLASS
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().then(if (glass) Modifier.layerBackdrop(backdrop) else Modifier).background(bg)
                .background(Brush.linearGradient(0f to Color.Transparent, 0.55f to Color.Transparent, 1f to accent.copy(alpha = 0.35f))),
        )
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop.takeIf { glass }) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp)) {
                Box(Modifier.height(56.dp).offset(x = (-12).dp), contentAlignment = Alignment.CenterStart) {
                    if (page > 0) IconButton(onClick = { page-- }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, tr("返回")) }
                }
                AnimatedContent(
                    page,
                    // 内容滚到底部时渐隐，不再被按钮区齐头切断
                    Modifier.weight(1f).fillMaxWidth()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - 40.dp.toPx(), endY = size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                    label = "onboarding",
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (slideInHorizontally { it / 3 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 * dir } + fadeOut())
                    },
                ) { p ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        when (p) {
                            0 -> Welcome()
                            1 -> Language()
                            2 -> Network(vm)
                            3 -> Runtime(vm)
                            else -> Finished()
                        }
                        Spacer(Modifier.height(48.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(PAGES) { i ->
                        val width by animateDpAsState(if (i == page) 24.dp else 8.dp, label = "dot")
                        val color by animateColorAsState(MaterialTheme.colorScheme.onSurface.copy(alpha = if (i == page) 1f else 0.2f), label = "dotColor")
                        Box(Modifier.padding(horizontal = 4.dp).size(width, 8.dp).background(color, CircleShape))
                    }
                }
                AppButton(
                    onClick = { if (page < PAGES - 1) page++ else onDone() },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text(if (page < PAGES - 1) tr("下一步") else tr("开始使用"), style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.height(16.dp))
            }
        }
        // 引导页里下载运行库失败也要让人看到
        vm.error?.let { AppNotice(it, null, onShareLog = vm::shareLog) { vm.error = null } }
    }
}

/** 大标题 + 圆形图标徽章 + 一行说明。 */
@Composable
private fun Headline(title: String, icon: ImageVector, subtitle: String) {
    Text(title, fontSize = 40.sp, lineHeight = 50.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(12.dp))
    Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    Spacer(Modifier.height(16.dp))
    Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.height(24.dp))
}

/** 斜着拼在一起、轻轻浮动的功能色块。 */
@Composable
private fun Tiles() {
    val move = rememberInfiniteTransition(label = "tiles")
    val t by move.animateFloat(-4f, 4f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "float")
    val c = MaterialTheme.colorScheme
    val tiles = listOf(
        Triple(Icons.Outlined.Brush, c.surfaceContainerHighest, c.onSurface),
        Triple(Icons.Outlined.AutoAwesome, c.primary, c.onPrimary),
        Triple(Icons.Outlined.Movie, c.inverseSurface, c.inverseOnSurface),
    )
    Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center) {
        tiles.forEachIndexed { i, (icon, fill, content) ->
            Box(
                Modifier.graphicsLayer { rotationZ = -12f; translationY = ((i - 1) * -18 + if (i % 2 == 0) t else -t).dp.toPx() }
                    .size(96.dp, 120.dp).background(fill, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, Modifier.size(40.dp), tint = content) }
        }
    }
}

@Composable
private fun Welcome() {
    Headline(tr("欢迎使用\nPixel Dream"), Icons.Outlined.AutoAwesome, tr("开源的端侧 AI 影像创作工具 · 本地推理，数据不离开设备"))
    Tiles()
    val controller = LocalThemeController.current ?: return
    Text(tr("界面风格"), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    UiStyle.entries.forEach { s ->
        Choice(tr(s.label), controller.state.ui == s) { controller.update { it.copy(ui = s) } }
    }
}

@Composable
private fun Language() {
    val context = LocalContext.current
    Headline(tr("选择语言"), Icons.Outlined.Translate, tr("默认跟随系统语言"))
    Lang.entries.forEach { l -> Choice(languageName(l), I18n.lang == l) { I18n.choose(context, l) } }
}

@Composable
private fun Network(vm: MainViewModel) {
    Headline(tr("下载设置"), Icons.Outlined.Public, tr("按所在地区选择下载源，并设定下载线程"))
    // 没选过时按系统地区预选
    LaunchedEffect(Unit) {
        if (!vm.mirrorChosen) vm.updateMirror(android.content.res.Resources.getSystem().configuration.locales[0].country == "CN")
    }
    Choice(tr("中国大陆 · hf-mirror.com 镜像"), vm.mirror) { vm.updateMirror(true) }
    Choice(tr("其他地区 · huggingface.co 官方"), !vm.mirror) { vm.updateMirror(false) }
    Spacer(Modifier.height(16.dp))
    Text(tr("下载线程"), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DownloadTier.entries.filter { it <= vm.downloadTier }.flatMap { it.options }.forEach { n ->
            AppFilterChip(vm.downloadThreads == n, { vm.updateThreads(n) }, label = { Text(tr("{0}线程", n)) })
        }
    }
}

@Composable
private fun Runtime(vm: MainViewModel) {
    Headline(tr("高通运行库"), Icons.Outlined.Memory, tr("NPU 推理所需的前置组件"))
    RuntimeCard(vm)
    Spacer(Modifier.height(12.dp))
    Text(tr("支持后台下载，亦可稍后在商店中获取。"), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Finished() {
    Headline(tr("配置完成\n欢迎使用"), Icons.Outlined.Check, tr("从商店获取首个模型，开启创作"))
    Tiles()
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val style = uiStyle()
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(if (style == UiStyle.GLASS) 32.dp else 16.dp)
    val backdrop = LocalGlassBackdrop.current
    val params = LocalThemeController.current?.state?.glass ?: GlassParams()
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .then(if (backdrop != null) Modifier.glass(backdrop, params, shape) else Modifier),
        shape = shape,
        color = when {
            backdrop != null -> if (selected) c.primary.copy(alpha = 0.25f) else Color.Transparent
            selected -> c.primaryContainer
            else -> c.surfaceContainer
        },
        contentColor = c.onSurface,
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (selected) Icon(Icons.Outlined.Check, null)
        }
    }
}
