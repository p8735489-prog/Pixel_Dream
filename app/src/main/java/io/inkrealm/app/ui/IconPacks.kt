package io.inkrealm.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.inkrealm.app.R

/** 应用内可换图标的位置。 */
enum class IconKey(val material: ImageVector) {
    DRAW(Icons.Rounded.Palette), SHUFFLE(Icons.Rounded.Shuffle), STORE(Icons.Rounded.Storefront),
    GALLERY(Icons.Rounded.Collections), TOOLS(Icons.Rounded.AutoFixHigh), SETTINGS(Icons.Rounded.Tune),
    NEW(Icons.Rounded.NoteAdd), IMPORT(Icons.Rounded.AddPhotoAlternate), MORE(Icons.Rounded.MoreVert),
    ADVANCED(Icons.Rounded.Build),
}

/**
 * 图标包。素材来自 github.com/godwin159/icons-d2：
 * 像素 = Pixelarticons（MIT）、Solar = 480 Design（CC BY 4.0）、贴纸 = withicons（MIT）。
 */
enum class IconPack(val label: String, @DrawableRes private val ids: IntArray?, private val multicolor: Boolean = false) {
    PIXEL("像素", intArrayOf(R.drawable.ic_px_draw, R.drawable.ic_px_shuffle, R.drawable.ic_px_store, R.drawable.ic_px_gallery, R.drawable.ic_px_tools, R.drawable.ic_px_settings, R.drawable.ic_px_new, R.drawable.ic_px_import, R.drawable.ic_px_more, R.drawable.ic_px_advanced)),
    SOLAR("Solar", intArrayOf(R.drawable.ic_solar_draw, R.drawable.ic_solar_shuffle, R.drawable.ic_solar_store, R.drawable.ic_solar_gallery, R.drawable.ic_solar_tools, R.drawable.ic_solar_settings, R.drawable.ic_solar_new, R.drawable.ic_solar_import, R.drawable.ic_solar_more, R.drawable.ic_solar_advanced)),
    STICKER("彩色贴纸", intArrayOf(R.drawable.ic_st_draw, R.drawable.ic_st_shuffle, R.drawable.ic_st_store, R.drawable.ic_st_gallery, R.drawable.ic_st_tools, R.drawable.ic_st_settings, R.drawable.ic_st_new, R.drawable.ic_st_import, R.drawable.ic_st_more, R.drawable.ic_st_advanced), true),
    MATERIAL("Material", null);

    @Composable
    fun Draw(key: IconKey, description: String?, modifier: Modifier = Modifier) {
        val tint = if (multicolor) Color.Unspecified else LocalContentColor.current
        val ids = ids
        if (ids == null) Icon(key.material, description, modifier.size(24.dp), tint)
        else Icon(painterResource(ids[key.ordinal]), description, modifier.size(24.dp), tint)
    }
}

@Composable
fun AppIcon(key: IconKey, description: String? = null, modifier: Modifier = Modifier) {
    val pack = LocalThemeController.current?.state?.iconPack ?: IconPack.PIXEL
    pack.Draw(key, description, modifier)
}
