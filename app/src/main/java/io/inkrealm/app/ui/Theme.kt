package io.inkrealm.app.ui

import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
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
import androidx.compose.material3.LocalContentColor
import io.inkrealm.app.ui.liquid.GlassParams
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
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
/** 形状按一个基准圆角等比缩放，0 就是直角。 */
private fun shapesFor(corner: Float) = Shapes(
    extraSmall = RoundedCornerShape((corner * 0.3f).dp),
    small = RoundedCornerShape((corner * 0.45f).dp),
    medium = RoundedCornerShape((corner * 0.6f).dp),
    large = RoundedCornerShape((corner * 0.75f).dp),
    extraLarge = RoundedCornerShape(corner.dp),
)

/** 取色来源：壁纸，或固定的种子色。 */
enum class Palette(val label: String, val seed: Long?) {
    WALLPAPER("跟随壁纸", null), BLUE("海蓝", 0xFF4F6BED), GREEN("苔绿", 0xFF4C7A3F),
    PINK("樱粉", 0xFFD4537E), ORANGE("暖橙", 0xFFD9730D), GRAY("石墨", 0xFF6B7280),
}

enum class Intensity(val label: String, val style: PaletteStyle) {
    SOFT("柔和", PaletteStyle.Neutral), BALANCED("均衡", PaletteStyle.TonalSpot), VIVID("鲜艳", PaletteStyle.Vibrant),
}

enum class ProgressStyle(val label: String) { WAVY("波浪"), LINEAR("直线"), CIRCLE("圆环") }

enum class DarkMode(val label: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }

/** 界面风格。 */
enum class UiStyle(val label: String) { M3E("Material 3 Expressive"), GLASS("液态玻璃"), MIUIX("Miuix") }

data class ThemeState(
    val ui: UiStyle = UiStyle.M3E, val glass: GlassParams = GlassParams(),
    val darkMode: DarkMode = DarkMode.SYSTEM,
    val font: FontChoice = FontChoice.SYSTEM, val fontStamp: Long = 0L,   // 换了导入的字体时变一下，触发重新加载
    val palette: Palette = Palette.WALLPAPER, val intensity: Intensity = Intensity.BALANCED,
    val corner: Float = 28f, val progress: ProgressStyle = ProgressStyle.WAVY,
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
                ui = UiStyle.entries.firstOrNull { it.name == prefs.getString("ui", null) } ?: UiStyle.M3E,
                glass = GlassParams(
                    opacity = prefs.getFloat("gOpacity", 0.4f), blur = prefs.getFloat("gBlur", 8f),
                    refractionHeight = prefs.getFloat("gHeight", 24f), refractionAmount = prefs.getFloat("gAmount", 24f),
                    dispersion = prefs.getBoolean("gDispersion", false),
                    saturation = prefs.getFloat("gSaturation", 1.5f), depth = prefs.getBoolean("gDepth", false),
                ),
                palette = Palette.entries.firstOrNull { it.name == prefs.getString("palette", null) } ?: Palette.WALLPAPER,
                intensity = Intensity.entries.firstOrNull { it.name == prefs.getString("intensity", null) } ?: Intensity.BALANCED,
                corner = prefs.getFloat("corner", 28f),
                progress = ProgressStyle.entries.firstOrNull { it.name == prefs.getString("progress", null) } ?: ProgressStyle.WAVY,
                darkMode = DarkMode.entries.getOrElse(prefs.getInt("dark", 0)) { DarkMode.SYSTEM },
                font = FontChoice.entries.firstOrNull { it.name == prefs.getString("font", null) } ?: FontChoice.SYSTEM,
            ),
        ) { st -> prefs.edit().putString("ui", st.ui.name)
                .putFloat("gOpacity", st.glass.opacity).putFloat("gBlur", st.glass.blur)
                .putFloat("gHeight", st.glass.refractionHeight).putFloat("gAmount", st.glass.refractionAmount)
                .putBoolean("gDispersion", st.glass.dispersion)
                .putFloat("gSaturation", st.glass.saturation).putBoolean("gDepth", st.glass.depth).putString("palette", st.palette.name).putString("intensity", st.intensity.name)
                .putFloat("corner", st.corner).putString("progress", st.progress.name).putInt("dark", st.darkMode.ordinal).putString("font", st.font.name).apply() }
    }
    val st = controller.state
    val typography = remember(st.font, st.fontStamp) { InkTypography.withFont(fontFamilyFor(context, st.font)) }
    val dark = when (st.darkMode) {
        DarkMode.SYSTEM -> isSystemInDarkTheme()
        DarkMode.LIGHT -> false
        DarkMode.DARK -> true
    }
    // 壁纸 + 均衡 用系统原生的动态配色；其它组合从种子色生成
    val baseScheme = remember(st.palette, st.intensity, dark) {
        if (st.palette == Palette.WALLPAPER && st.intensity == Intensity.BALANCED) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            val seed = st.palette.seed?.let { Color(it) } ?: Color(context.getColor(android.R.color.system_accent1_500))
            dynamicColorScheme(seedColor = seed, isDark = dark, isAmoled = false, style = st.intensity.style)
        }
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
    // 始终套着 MiuixTheme，只换配色：按风格分两条组合分支的话，切换时整棵界面树会重建、状态全丢
    val seed = st.palette.seed?.let { Color(it) }
    val miuix = remember(seed, dark) {
        top.yukonga.miuix.kmp.theme.ThemeController(ColorSchemeMode.MonetSystem, keyColor = seed, isDark = dark)
    }
    CompositionLocalProvider(LocalThemeController provides controller) {
        MiuixTheme(controller = miuix) {
            val m = MiuixTheme.colorScheme
            val scheme = if (st.ui == UiStyle.GLASS) baseScheme.copy(
                surfaceContainerLow = baseScheme.surfaceContainerLow.copy(alpha = 0.55f),
                surfaceContainer = baseScheme.surfaceContainer.copy(alpha = 0.55f),
                surfaceContainerHigh = baseScheme.surfaceContainerHigh.copy(alpha = 0.6f),
            ) else if (st.ui != UiStyle.MIUIX) baseScheme else baseScheme.copy(
                primary = m.primary, onPrimary = m.onPrimary,
                primaryContainer = m.primaryContainer, onPrimaryContainer = m.onPrimaryContainer,
                secondaryContainer = m.secondaryContainer, onSecondaryContainer = m.onSecondaryContainer,
                background = m.background, onBackground = m.onBackground,
                surface = m.surface, onSurface = m.onSurface, onSurfaceVariant = m.onSurfaceVariantSummary,
                surfaceContainerLow = m.surfaceContainer, surfaceContainer = m.surfaceContainer,
                surfaceContainerHigh = m.surfaceContainerHigh, surfaceContainerHighest = m.surfaceContainerHighest,
                outline = m.outline, outlineVariant = m.dividerLine, error = m.error,
            )
            MaterialExpressiveTheme(
                colorScheme = scheme,
                motionScheme = MotionScheme.expressive(),
                shapes = remember(st.corner) { shapesFor(st.corner) },
                typography = typography,
            ) {
                // 根上给默认文字颜色：不在 Surface 里的文字否则一直是黑色，深色模式看不见
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
            }
        }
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
