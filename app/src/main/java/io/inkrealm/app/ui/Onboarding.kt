package io.inkrealm.app.ui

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

private const val PAGES = 4

/** 首次启动引导：欢迎和风格 → 语言 → 高通运行库 → 完成。 */
@Composable
fun Onboarding(vm: MainViewModel, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = page > 0) { page-- }
    val accent = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.surface
    Box(
        Modifier.fillMaxSize().background(bg)
            .background(Brush.linearGradient(0f to Color.Transparent, 0.62f to Color.Transparent, 1f to accent.copy(alpha = 0.55f))),
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp)) {
            AnimatedContent(
                page, Modifier.weight(1f).fillMaxWidth(), label = "onboarding",
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally { it / 3 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 * dir } + fadeOut())
                },
            ) { p ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(48.dp))
                    when (p) {
                        0 -> Welcome()
                        1 -> Language()
                        2 -> Runtime(vm)
                        else -> Finished()
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(PAGES) { i ->
                    val width by animateDpAsState(if (i == page) 28.dp else 16.dp, label = "dash")
                    val color by animateColorAsState(MaterialTheme.colorScheme.onSurface.copy(alpha = if (i == page) 1f else 0.25f), label = "dashColor")
                    Box(Modifier.padding(end = 8.dp).size(width, 5.dp).background(color, CircleShape))
                }
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = { if (page < PAGES - 1) page++ else onDone() },
                    shape = CircleShape, color = bg,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface),
                ) {
                    Box(Modifier.size(96.dp, 52.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, if (page < PAGES - 1) tr("下一步") else tr("开始使用"))
                    }
                }
            }
        }
        // 引导页里下载运行库失败也要让人看到
        vm.error?.let { AppNotice(it, null) { vm.error = null } }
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
    Headline(tr("欢迎使用\n像素梦"), Icons.Outlined.AutoAwesome, tr("开源项目 · 在手机上本地画图、生成视频，图片不上传"))
    Tiles()
    val controller = LocalThemeController.current ?: return
    Text(tr("选一个界面风格，之后能在设置里改"), style = MaterialTheme.typography.labelLarge)
    Spacer(Modifier.height(8.dp))
    UiStyle.entries.forEach { s ->
        Choice(tr(s.label), controller.state.ui == s) { controller.update { it.copy(ui = s) } }
    }
}

@Composable
private fun Language() {
    val context = LocalContext.current
    Headline(tr("选择语言"), Icons.Outlined.Translate, tr("默认跟随安卓系统"))
    Lang.entries.forEach { l -> Choice(languageName(l), I18n.lang == l) { I18n.choose(context, l) } }
}

@Composable
private fun Runtime(vm: MainViewModel) {
    Headline(tr("高通运行库"), Icons.Outlined.Memory, tr("请问是否下载高通运行库前置？"))
    RuntimeCard(vm)
    Spacer(Modifier.height(12.dp))
    Text(tr("不想现在下也可以直接下一步，之后在商店里下载。开始下载后可以继续往后走。"), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Finished() {
    Headline(tr("设置完成\n欢迎使用"), Icons.Outlined.Check, tr("去商店下载一个模型，就能开始画了"))
    Tiles()
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (selected) Icon(Icons.Outlined.Check, null)
        }
    }
}
