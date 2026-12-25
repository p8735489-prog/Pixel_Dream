package io.inkrealm.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

/** 顶栏、底栏和菜单用到的图标。 */
enum class IconKey(val material: ImageVector) {
    DRAW(Icons.Rounded.Palette), SHUFFLE(Icons.Rounded.Shuffle), STORE(Icons.Rounded.Storefront),
    GALLERY(Icons.Rounded.Collections), TOOLS(Icons.Rounded.AutoFixHigh), SETTINGS(Icons.Rounded.Tune),
    NEW(Icons.Rounded.NoteAdd), IMPORT(Icons.Rounded.AddPhotoAlternate), MORE(Icons.Rounded.MoreVert),
    ADVANCED(Icons.Rounded.Build),
}

@Composable
fun AppIcon(key: IconKey, description: String? = null, modifier: Modifier = Modifier) {
    Icon(key.material, description, modifier)
}
