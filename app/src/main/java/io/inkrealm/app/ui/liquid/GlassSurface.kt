package io.inkrealm.app.ui.liquid

import androidx.compose.ui.graphics.GraphicsLayerScope
import com.kyant.backdrop.shadow.Shadow

import com.kyant.backdrop.highlight.Highlight

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.colorControls

/** 把一块区域画成液态玻璃。折射需要 Android 13+，更低版本由库自动只保留模糊。 */
@Composable
fun Modifier.glass(backdrop: Backdrop, params: GlassParams, shape: Shape, minOpacity: Float = 0f, color: Color = Color.Unspecified, edge: Boolean = true, shadow: Boolean = false,
    refract: Boolean = true,
    layer: (GraphicsLayerScope.() -> Unit)? = null,
): Modifier {
    val tint = color.takeOrElse { MaterialTheme.colorScheme.surfaceContainer }.copy(alpha = params.opacity.coerceAtLeast(minOpacity))
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        shadow = if (shadow) ({ Shadow.Default }) else null,
        layerBlock = layer,
        highlight = if (edge) ({ Highlight.Default }) else null,
        effects = {
            colorControls(saturation = params.saturation)
            blur(params.blur.dp.toPx())
            if (refract) lens(params.refractionHeight.dp.toPx(), params.refractionAmount.dp.toPx(), depthEffect = params.depth, chromaticAberration = params.dispersion)
        },
        onDrawSurface = { drawRect(tint) },
    )
}
