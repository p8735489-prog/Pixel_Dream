package io.inkrealm.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * TagAI 的滑动式底栏（IosMorphingSegmentedControl）：选中胶囊用弹簧滑到目标位置，
 * 手指在栏上横向拖动也能切换；图标选中时弹一下。参数照搬 TagAI。
 */
@Composable
fun <T> SegmentedNavBar(
    options: List<Triple<T, String, ImageVector>>,
    current: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tabBarOpacity: Float = 0.72f,
) {
    if (options.isEmpty()) return
    val selectedIndex = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
    val haptic = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = tabBarOpacity.coerceIn(0f, 1f)))
            .padding(5.dp)
            .pointerInput(options.size, current) {
                var last = -1
                detectHorizontalDragGestures(
                    onDragStart = { last = -1 },
                    onHorizontalDrag = { change, _ ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val idx = ((change.position.x / w) * options.size).toInt().coerceIn(0, options.size - 1)
                        if (idx != last) {
                            last = idx
                            if (options[idx].first != current) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(options[idx].first)
                            }
                        }
                    },
                )
            },
    ) {
        val segmentWidth = maxWidth / options.size.toFloat()
        val sliderOffset by animateDpAsState(
            segmentWidth * selectedIndex.toFloat(),
            spring(stiffness = 520f, dampingRatio = 0.78f), label = "segmentSliderOffset",
        )
        Box(
            Modifier.offset(x = sliderOffset).width(segmentWidth).fillMaxHeight()
                .padding(horizontal = 2.dp).clip(RoundedCornerShape(21.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, option ->
                val selected = index == selectedIndex
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val itemScale by animateFloatAsState(
                    if (pressed) 0.95f else 1f, spring(stiffness = 700f, dampingRatio = 0.58f), label = "navItemPress",
                )
                val color by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    tween(140), label = "navColor",
                )
                val iconScale by animateFloatAsState(
                    if (selected) 1.2f else 1f, spring(dampingRatio = 0.45f, stiffness = 380f), label = "navIconBounce",
                )
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .graphicsLayer { scaleX = itemScale; scaleY = itemScale }
                        .clip(RoundedCornerShape(28.dp))
                        .clickable(interactionSource = source, indication = null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option.first)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(option.third, null, tint = color,
                        modifier = Modifier.size(21.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                    Spacer(Modifier.height(2.dp))
                    Text(option.second, color = color, style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
