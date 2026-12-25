package io.inkrealm.app.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Material 3 Expressive 主题：
// ① 颜色：Android 12+（本应用 minSdk 31，所以始终如此）用壁纸取色（Monet），Surface Container 五级层次随之而来；
//    回退方案只在取色不可用时使用，同样给全了所有颜色角色（含 surfaceContainer 五级），不会混入基线紫色。
// ② 形状：沿用 M3 官方默认五档（4/8/12/16/28），大小由组件角色决定，不整体放大。
// ③ 动效：使用 Expressive 的 MotionScheme（空间弹簧 + 效果弹簧）。

// 以下数值取自 M3 官方蓝色基线色板（Theme Builder 的标准输出），只作回退。
private val FallbackLight = lightColorScheme(
    primary = Color(0xFF0061A4), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD1E4FF), onPrimaryContainer = Color(0xFF001D36),
    secondary = Color(0xFF535F70), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD7E3F8), onSecondaryContainer = Color(0xFF101C2B),
    tertiary = Color(0xFF6B5778), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF2DAFF), onTertiaryContainer = Color(0xFF251431),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFDFCFF), onBackground = Color(0xFF1A1C1E),
    surface = Color(0xFFFDFCFF), onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFDFE2EB), onSurfaceVariant = Color(0xFF43474E),
    outline = Color(0xFF73777F), outlineVariant = Color(0xFFC3C7CF),
    inverseSurface = Color(0xFF2F3033), inverseOnSurface = Color(0xFFF1F0F4), inversePrimary = Color(0xFF9ECAFF),
    surfaceTint = Color(0xFF0061A4), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFDFCFF), surfaceDim = Color(0xFFDCDCDF),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF7F7FA),
    surfaceContainer = Color(0xFFF1F1F4), surfaceContainerHigh = Color(0xFFECEBEE),
    surfaceContainerHighest = Color(0xFFE6E6E9),
)

private val FallbackDark = darkColorScheme(
    primary = Color(0xFF9ECAFF), onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF00497D), onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBBC7DB), onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858), onSecondaryContainer = Color(0xFFD7E3F8),
    tertiary = Color(0xFFD6BEE4), onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF523F5F), onTertiaryContainer = Color(0xFFF2DAFF),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF111418), onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF111418), onSurface = Color(0xFFE2E2E6),
    surfaceVariant = Color(0xFF43474E), onSurfaceVariant = Color(0xFFC3C7CF),
    outline = Color(0xFF8D9199), outlineVariant = Color(0xFF43474E),
    inverseSurface = Color(0xFFE2E2E6), inverseOnSurface = Color(0xFF2F3033), inversePrimary = Color(0xFF0061A4),
    surfaceTint = Color(0xFF9ECAFF), scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF37393E), surfaceDim = Color(0xFF111418),
    surfaceContainerLowest = Color(0xFF0C0E11), surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024), surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),
)

// 形状刻度参考 Local Dream（Expressive 把圆角整体抬高一档）：
// extraSmall→芯片/提示条 8，small→输入框/菜单 12，medium→普通卡片 16，large→主要卡片 20，extraLarge→弹窗/大面板/主按钮 28。
// 按组件角色取用，不是所有东西都用同一个大圆角。
private val M3Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

enum class DarkMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

data class ThemeState(val dynamicColor: Boolean = true, val darkMode: DarkMode = DarkMode.SYSTEM, val iconPack: IconPack = IconPack.PIXEL,
    val font: FontChoice = FontChoice.SYSTEM, val fontStamp: Long = 0L,   // 换了导入的字体时变一下，触发重新加载
)

/** 外观设置：保存在 SharedPreferences，设置页通过 LocalThemeController 读写。 */
class ThemeController(initial: ThemeState, private val persist: (ThemeState) -> Unit) {
    var state by mutableStateOf(initial)
        private set

    fun update(transform: (ThemeState) -> ThemeState) {
        val next = transform(state)
        if (next != state) {
            state = next
            persist(next)
        }
    }
}

val LocalThemeController = compositionLocalOf<ThemeController?> { null }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InkTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val controller = remember {
        val prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
        ThemeController(
            ThemeState(
                dynamicColor = prefs.getBoolean("dynamic", true),
                darkMode = DarkMode.entries.getOrElse(prefs.getInt("dark", 0)) { DarkMode.SYSTEM },
                iconPack = IconPack.entries.firstOrNull { it.name == prefs.getString("icons", null) } ?: IconPack.PIXEL,
                font = FontChoice.entries.firstOrNull { it.name == prefs.getString("font", null) } ?: FontChoice.SYSTEM,
            ),
        ) { st -> prefs.edit().putBoolean("dynamic", st.dynamicColor).putInt("dark", st.darkMode.ordinal).putString("icons", st.iconPack.name).putString("font", st.font.name).apply() }
    }
    val st = controller.state
    val typography = remember(st.font, st.fontStamp) { InkTypography.withFont(fontFamilyFor(context, st.font)) }
    val dark = when (st.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    val scheme = when {
        st.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> FallbackDark
        else -> FallbackLight
    }
    // 手动选了与系统相反的明暗时，状态栏/导航栏图标颜色要跟着变，否则看不清
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insets = WindowCompat.getInsetsController(window, view)
                insets.isAppearanceLightStatusBars = !dark
                insets.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalThemeController provides controller) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = MotionScheme.expressive(),
            shapes = M3Shapes,
            typography = typography,
            content = content,
        )
    }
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
