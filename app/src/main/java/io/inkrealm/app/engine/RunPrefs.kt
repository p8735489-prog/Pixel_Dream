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

    private const val KEY_SPECTRUM = "dit_spectrum"
    private const val KEY_KEEP = "dit_keep_runners"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun runOn(context: Context): RunOn = RunOn.fromName(prefs(context).getString(KEY_RUN_ON, null))

    fun setRunOn(context: Context, on: RunOn) {
        prefs(context).edit().putString(KEY_RUN_ON, on.name).apply()
    }

    /** 跳步预测（Spectrum）：更快但画面略软，默认关。 */
    fun spectrum(context: Context): Boolean = prefs(context).getBoolean(KEY_SPECTRUM, false)

    fun setSpectrum(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_SPECTRUM, on).apply()
    }

    /** 出图后权重常驻内存。上游只在 v79 上测过，所以更老的架构默认关。 */
    fun keepRunners(context: Context, arch: Int): Boolean = prefs(context).getBoolean(KEY_KEEP, arch >= 79)

    fun setKeepRunners(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP, on).apply()
    }

    /** 8s Gen 3 / 4 的 INT8 矩阵单元，默认开。 */
    fun int8Hmx(context: Context): Boolean = prefs(context).getBoolean(KEY_INT8_HMX, true)

    fun setInt8Hmx(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_INT8_HMX, on).apply()
    }

    fun mmap(context: Context): Boolean = prefs(context).getBoolean("dit_mmap", false)

    fun setMmap(context: Context, on: Boolean) = prefs(context).edit().putBoolean("dit_mmap", on).apply()

    /** 均衡：按各项设置；极速：INT8 + 跳步 + 8 线程；画质：16 位、不跳步。 */
    fun mode(context: Context): SpeedMode {
        val saved = prefs(context).getString("dit_mode", null)
        // 兼容旧版本的“画质优先”开关
        if (saved == null && prefs(context).getBoolean("dit_quality", false)) return SpeedMode.QUALITY
        return SpeedMode.entries.firstOrNull { it.name == saved } ?: SpeedMode.BALANCED
    }

    fun setMode(context: Context, mode: SpeedMode) = prefs(context).edit().putString("dit_mode", mode.name).apply()

    /** 文本编码和解码用的 CPU 线程数，0 为自动。 */
    fun threads(context: Context): Int = prefs(context).getInt("dit_threads", 0)

    fun setThreads(context: Context, n: Int) = prefs(context).edit().putInt("dit_threads", n).apply()
}

enum class SpeedMode(val label: String) { BALANCED("均衡"), FAST("极速"), TURBO("超速"), QUALITY("画质优先") }
