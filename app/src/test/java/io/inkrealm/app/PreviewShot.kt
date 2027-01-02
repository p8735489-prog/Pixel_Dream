package io.inkrealm.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.materialkolor.rememberDynamicColorScheme
import io.inkrealm.app.ui.RamUse
import io.inkrealm.app.ui.StatusMeter
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 预览图：进度条和内存条是应用里的真实组件，卡片其余部分按主页摆放。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h600dp-420dpi", application = android.app.Application::class)
class PreviewShot {
    @get:Rule val rule = createComposeRule()

    @Test fun promptCard() {
        System.setProperty("roborazzi.test.record", "true")
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MaterialExpressiveTheme(colorScheme = rememberDynamicColorScheme(Color(0xFF525E88), isDark = false, isAmoled = false)) {
                Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("prismatic bokeh, foreground blur, depth of field, chromatic aberration, close-up, dynamic composition, highly detailed", style = MaterialTheme.typography.bodyMedium)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Text("text, daytime, flat lighting, soft pastel, 3d render", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("步数 8", "CFG 1.0", "1024×1024").forEach {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge) }
                                }
                            }
                            StatusMeter(true, 0.63f, "正在生成 5 / 8", RamUse(6764573491, 10522669875, 16106127360))
                            HorizontalDivider()
                            StatusMeter(true, 0.63f, "正在生成 5 / 8", RamUse(6764573491, 10522669875, 16106127360), ring = true)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                listOf(Icons.Outlined.AttachFile, Icons.Outlined.RemoveCircleOutline, Icons.Outlined.Shuffle).forEach { IconButton({}) { Icon(it, null) } }
                                Spacer(Modifier.weight(1f))
                                Button({}, Modifier.height(56.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
                                    Icon(Icons.Outlined.Stop, null); Spacer(Modifier.width(8.dp)); Text("停止")
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(2000)
        rule.onRoot().captureRoboImage("build/preview/prompt-card.png")
    }
}
