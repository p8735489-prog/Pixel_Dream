package io.inkrealm.app

import io.inkrealm.app.i18n.I18n
import io.inkrealm.app.ui.Onboarding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.inkrealm.app.ui.InkTheme
import io.inkrealm.app.ui.MainScreen
import io.inkrealm.app.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 通知权限只影响前台服务的通知是否可见
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        I18n.load(this)
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        setContent {
            InkTheme {
                var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                if (onboarded) MainScreen(vm) else Onboarding(vm) {
                    prefs.edit().putBoolean("onboarded", true).apply()
                    onboarded = true
                }
            }
        }
    }
}
