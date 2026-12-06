package io.inkrealm.app.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// 纯 Material 3 主题，思路来自 Local Dream / TagAI：
// ① Android 12+ 优先用壁纸取色（Monet）；② 取不到时回退到一套固定的蓝色方案；
// ③ 圆角取 M3 推荐的 12/16/24/32/40，不再自己造一套红色强调色。

private val FallbackLight = lightColorScheme(
    primary = Color(0xFF1565C0),
    secondary = Color(0xFF42A5F5),
    background = Color(0xFFF4F8FF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFDDEBFF),
    secondaryContainer = Color(0xFFCFE3FF),
    onSecondaryContainer = Color(0xFF0B1D34),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val FallbackDark = darkColorScheme(
    primary = Color(0xFF90CAF9),
    secondary = Color(0xFF64B5F6),
    background = Color(0xFF07101F),
    surface = Color(0xFF101A2A),
    surfaceVariant = Color(0xFF1F2B3F),
    secondaryContainer = Color(0xFF19324D),
    onSecondaryContainer = Color(0xFFE3F2FD),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val M3Shapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

@Composable
fun InkTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> FallbackDark
        else -> FallbackLight
    }
    MaterialTheme(colorScheme = scheme, shapes = M3Shapes, content = content)
}

/**
 * 页面渐变背景，照 TagAI 的 appThemedBackground：
 * 竖向从“带一点 surfaceVariant 的底色”过渡到纯底色，右上角再叠一团主色光晕。
 */
@Composable
fun Modifier.gradientBackground(): Modifier {
    val bg = MaterialTheme.colorScheme.background
    val top = androidx.compose.ui.graphics.lerp(bg, MaterialTheme.colorScheme.surfaceVariant, 0.38f)
    val glow = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    return this
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(top, bg)))
        .background(
            androidx.compose.ui.graphics.Brush.radialGradient(
                colors = listOf(glow, Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(360f, -120f),
                radius = 1000f,
            ),
        )
}
