package io.inkrealm.app.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.net.Uri
import io.inkrealm.app.MainActivity

/** 可切换的桌面图标，名字对应清单里的 activity-alias。 */
enum class LauncherIcon(val alias: String, val label: String) {
    WHITE("IconWhite", "白色"), GRAY("IconGray", "灰色"), BLACK("IconBlack", "黑色"), MONET("IconMonet", "莫奈取色");

    private fun component(context: Context) = ComponentName(context.packageName, "io.inkrealm.app.$alias")

    private fun enabled(context: Context): Boolean =
        when (context.packageManager.getComponentEnabledSetting(component(context))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> this == WHITE
            else -> false
        }

    /** 先启用新图标再停用其他，避免桌面上一个入口都没有。 */
    fun apply(context: Context) {
        fun set(icon: LauncherIcon, on: Boolean) = context.packageManager.setComponentEnabledSetting(
            icon.component(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        set(this, true)
        entries.filter { it != this }.forEach { set(it, false) }
    }

    companion object {
        fun current(context: Context): LauncherIcon = entries.firstOrNull { it.enabled(context) } ?: WHITE
    }
}

/** 系统不允许用相册图片替换应用图标，只能固定一个带该图片的桌面快捷方式。返回是否已发出请求。 */
fun pinPhotoIcon(context: Context, uri: Uri): Boolean = runCatching {
    val source = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val scale = 432f / minOf(info.size.width, info.size.height)
        if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
    }
    val side = minOf(source.width, source.height)
    val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
    val manager = context.getSystemService(ShortcutManager::class.java)
    val shortcut = ShortcutInfo.Builder(context, "photo-${System.currentTimeMillis()}")
        .setShortLabel("Pixel Dream")
        .setIcon(Icon.createWithAdaptiveBitmap(Bitmap.createScaledBitmap(square, 432, 432, true)))
        .setIntent(Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
        .build()
    manager.isRequestPinShortcutSupported && manager.requestPinShortcut(shortcut, null)
}.getOrDefault(false)
