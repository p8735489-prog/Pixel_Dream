package io.inkrealm.app.engine

import android.content.Context
import io.inkrealm.app.core.RunOn

/**
 * DiT 运行方式的持久化（上游 Prefs 的 Run on / ditInt8Hmx）。
 * 单独一个小文件：ViewModel 不用改，Backend 每次启动引擎时直接读，高级页直接写。
 * 引擎的这些参数是启动时绑定的，所以 [Backend] 把它们并进复用判断，改了会在下次生成时自动重启引擎。
 */
object RunPrefs {
    private const val FILE = "run_prefs"
    private const val KEY_RUN_ON = "run_on"
    private const val KEY_INT8_HMX = "dit_int8_hmx"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun runOn(context: Context): RunOn = RunOn.fromName(prefs(context).getString(KEY_RUN_ON, null))

    fun setRunOn(context: Context, on: RunOn) {
        prefs(context).edit().putString(KEY_RUN_ON, on.name).apply()
    }

    /** 8s Gen 3 / 4 的 INT8 矩阵单元，默认开。 */
    fun int8Hmx(context: Context): Boolean = prefs(context).getBoolean(KEY_INT8_HMX, true)

    fun setInt8Hmx(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_INT8_HMX, on).apply()
    }
}
