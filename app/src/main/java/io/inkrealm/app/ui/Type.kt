package io.inkrealm.app.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// 字阶沿用 M3 的字号/行高（全部是 sp，会跟随系统字体缩放），字重参考 Local Dream 的取舍：
// Display / Headline 是"大标题"角色，用 Bold / SemiBold；Title / Body / Label 保持安静，
// 只有 labelLarge 用 SemiBold，让按钮文字有分量。
private fun style(weight: FontWeight, size: Int, line: Int, spacing: Float) = TextStyle(
    fontFamily = FontFamily.Default, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp,
)

val InkTypography = Typography(
    displayLarge = style(FontWeight.Bold, 57, 64, -0.25f),
    displayMedium = style(FontWeight.Bold, 45, 52, 0f),
    displaySmall = style(FontWeight.SemiBold, 36, 44, 0f),
    headlineLarge = style(FontWeight.Bold, 32, 40, 0f),
    headlineMedium = style(FontWeight.SemiBold, 28, 36, 0f),
    headlineSmall = style(FontWeight.Normal, 24, 32, 0f),
    titleLarge = style(FontWeight.Medium, 22, 28, 0f),
    titleMedium = style(FontWeight.Medium, 16, 24, 0.15f),
    titleSmall = style(FontWeight.Medium, 14, 20, 0.1f),
    bodyLarge = style(FontWeight.Normal, 16, 24, 0.5f),
    bodyMedium = style(FontWeight.Normal, 14, 20, 0.25f),
    bodySmall = style(FontWeight.Normal, 12, 16, 0.4f),
    labelLarge = style(FontWeight.SemiBold, 14, 20, 0.1f),
    labelMedium = style(FontWeight.Medium, 12, 16, 0.5f),
    labelSmall = style(FontWeight.Medium, 11, 16, 0.5f),
)
