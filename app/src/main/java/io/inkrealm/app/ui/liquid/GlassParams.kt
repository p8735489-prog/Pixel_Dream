package io.inkrealm.app.ui.liquid

/** 液态玻璃的可调参数。长度单位都是 dp。 */
data class GlassParams(
    val opacity: Float = 0.15f,            // 玻璃底色不透明度
    val blur: Float = 8f,                 // 模糊半径
    val refractionHeight: Float = 24f,    // 折射带宽度
    val refractionAmount: Float = 24f,    // 折射强度
    val dispersion: Boolean = false,      // 色散
    val saturation: Float = 1.5f,         // 背景鲜艳度
    val depth: Boolean = false,           // 景深折射
)
