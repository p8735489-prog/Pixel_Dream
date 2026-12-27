package io.inkrealm.app

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import io.inkrealm.app.core.EngineType
import io.inkrealm.app.i18n.I18n
import io.inkrealm.app.ui.InkTheme
import io.inkrealm.app.ui.MainScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import org.robolectric.util.ReflectionHelpers
import io.inkrealm.app.ui.MainViewModel

/** 渲染应用真实界面并保存为 PNG，供宣传片使用。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class ScreenShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settle() { repeat(4) { rule.mainClock.advanceTimeBy(700); rule.waitForIdle() } }
    private fun shot(name: String) { settle(); rule.onRoot().captureRoboImage("../shots/$name.png") }
    private fun tap(label: String) {
        rule.onAllNodes(hasContentDescription(label) or hasText(label), useUnmergedTree = true).onFirst().performClick()
        settle()
    }

    private fun start(glass: Boolean = false, engine: EngineType = EngineType.entries.first()): MainViewModel {
        System.setProperty("roborazzi.test.record", "true")
        ReflectionHelpers.setStaticField(Build::class.java, "SOC_MODEL", "SM8650")
        ReflectionHelpers.setStaticField(Build::class.java, "SOC_MANUFACTURER", "QTI")
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("theme", 0).edit()
            .putString("ui", if (glass) "GLASS" else "M3E").putString("palette", "BLUE")
            .putString("intensity", "SOFT").putInt("dark", 1).commit()
        // 占位模型目录，让界面显示已安装状态
        listOf("SDXL Lightning", "Anima").forEach {
            val dir = File(ctx.filesDir, "models/$it").apply { mkdirs() }
            File(dir, "type.txt").writeText(engine.flag)
        }
        I18n.load(ctx)
        val vm = MainViewModel(ctx as Application)
        rule.mainClock.autoAdvance = false
        rule.setContent { InkTheme { MainScreen(vm) } }
        settle()
        rule.runOnUiThread { vm.prompt = "黄昏时分，山谷上的暖色天空"; vm.negative = "" }
        return vm
    }

    /** 代码绘制的示意风景，作为画布上的图片。 */
    private fun picture(): Uri {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bmp = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, 1024f, 0xFF78AAF0.toInt(), 0xFFFFD6BE.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1024f, 1024f, p)
        p.shader = null
        p.color = 0xFFFFF1C8.toInt(); c.drawCircle(740f, 300f, 90f, p)
        listOf(Triple(600f, 0xFF7896BE, 0f), Triple(740f, 0xFF50769E, 2f), Triple(870f, 0xFF2E527A, 4f)).forEach { (base, color, ph) ->
            val path = Path().apply {
                moveTo(0f, 1024f)
                for (x in 0..1024 step 8) lineTo(x.toFloat(), base + 60f * kotlin.math.sin(x * 0.008f + ph))
                lineTo(1024f, 1024f); close()
            }
            p.color = color.toInt(); c.drawPath(path, p)
        }
        val f = File(ctx.cacheDir, "demo.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(f)
    }

    private fun sheet(label: String, file: String) { start(); tap(label); shot(file) }

    @Test fun home() { start(); shot("01_home") }
    @Test fun menu() { start(); tap("更多"); shot("02_menu") }
    @Test fun gallery() = sheet("图库", "03_gallery")
    @Test fun tools() = sheet("工具", "04_tools")
    @Test fun models() = sheet("模型", "05_models")
    @Test fun store() = sheet("商店", "06_store")
    @Test fun settings() = sheet("设置", "07_settings")
    @Test fun look() { start(); tap("设置"); tap("外观"); shot("08_look") }
    @Test fun advanced() { start(); tap("设置"); tap("高级"); shot("09_advanced") }
    @Test fun canvas() {
        val vm = start()
        rule.runOnUiThread { vm.openImage(picture()) }
        Thread.sleep(3000); settle(); shot("10_canvas")
    }
    @Test fun glassHome() { start(glass = true); shot("11_glass") }
    @Test fun glassSettings() { start(glass = true); tap("设置"); shot("12_glass_settings") }
}
