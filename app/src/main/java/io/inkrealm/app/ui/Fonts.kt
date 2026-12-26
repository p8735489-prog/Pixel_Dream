package io.inkrealm.app.ui

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.ExperimentalTextApi

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import io.inkrealm.app.R
import java.io.File

/** 可切换的界面字体。像素和思源宋体内置（SIL OFL 1.1）；其它字体由用户自己导入。 */
enum class FontChoice(val label: String) {
    SYSTEM("系统默认"), GOOGLE("Google Sans"), PIXEL("像素"), SERIF("思源宋体"), CUSTOM("导入的字体")
}

private fun customFontFile(context: Context) = File(context.filesDir, "custom_font")

fun hasCustomFont(context: Context) = customFontFile(context).exists()

/** 把用户选的字体复制进应用目录；不是有效字体就返回 false，原来的保持不变。在后台线程调用。 */
fun importFont(context: Context, uri: Uri): Boolean = runCatching {
    val tmp = File(context.filesDir, "custom_font.tmp")
    context.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().use { input.copyTo(it) } }
    val ok = runCatching { Typeface.Builder(tmp).build() != null }.getOrDefault(false)
    if (ok) tmp.renameTo(customFontFile(context)) else { tmp.delete(); false }
}.getOrDefault(false)

@OptIn(ExperimentalTextApi::class)
fun fontFamilyFor(context: Context, choice: FontChoice): FontFamily? = when (choice) {
    FontChoice.SYSTEM -> null
    FontChoice.GOOGLE -> FontFamily(
        listOf(400, 500, 600, 700).map { w ->
            Font(R.font.google_sans_flex, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
        },
    )
    FontChoice.PIXEL -> FontFamily(Font(R.font.fusion_pixel))
    FontChoice.SERIF -> FontFamily(Font(R.font.source_han_serif))
    FontChoice.CUSTOM -> customFontFile(context).takeIf { it.exists() }
        ?.let { runCatching { FontFamily(Typeface.createFromFile(it)) }.getOrNull() }
}

fun Typography.withFont(family: FontFamily?): Typography = if (family == null) this else copy(
    displayLarge = displayLarge.copy(fontFamily = family), displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family), headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family), headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family), titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family), bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family), bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family), labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)
