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
import io.inkrealm.app.ui.MainViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 渲染应用真实界面并保存为 PNG，供宣传片使用。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi")
class ScreenShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun settle() { rule.mainClock.advanceTimeBy(1500) }
    private fun shot(name: String) { settle(); rule.onRoot().captureRoboImage("../shots/$name.png") }
    private fun tap(label: String) {
        rule.onAllNodes(hasContentDescription(label) or hasText(label), useUnmergedTree = true).onFirst().performClick()
        settle()
    }

    @Test fun capture() {
        // 没装 Gradle 插件时需要手动开启录制
        System.setProperty("roborazzi.test.record", "true")
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // 放两个占位模型目录，让界面显示已安装状态
        listOf("SDXL Lightning", "Anima").forEach {
            val dir = File(ctx.filesDir, "models/$it").apply { mkdirs() }
            File(dir, "type.txt").writeText(EngineType.entries.first().flag)
        }
        I18n.load(ctx)
        val vm = MainViewModel(ctx as Application)
        rule.mainClock.autoAdvance = false
        rule.setContent { InkTheme { MainScreen(vm) } }
        shot("01_home")
        rule.runOnUiThread { vm.prompt = "黄昏时分，山谷上的暖色天空"; vm.negative = "" }
        shot("02_prompt")
        tap("更多"); shot("03_menu"); tap("更多")
        tap("SDXL Lightning".takeIf { vm.model?.label == it } ?: "Anima"); shot("04_models_menu")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
        for ((label, file) in listOf("图库" to "05_gallery", "工具" to "06_tools", "模型" to "07_models", "商店" to "08_store", "设置" to "09_settings")) {
            runCatching {
                tap(label); shot(file)
                if (label == "设置") { tap("外观"); shot("10_look"); tap("高级"); shot("11_advanced") }
                rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; settle()
            }.onFailure { println("$file: $it") }
        }
    }
}
