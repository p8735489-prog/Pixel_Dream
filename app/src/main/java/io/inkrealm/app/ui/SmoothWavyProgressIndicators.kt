package io.inkrealm.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier

/** 波浪进度条（M3 Expressive），进度值先过一层 Motion.Progress 缓动，数值跳变时也是平滑前进。照搬 TagAI。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SmoothLinearWavyProgressIndicator(progress: Float, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = Motion.Progress,
        label = "linearProgress",
    )
    LinearWavyProgressIndicator(progress = { animated }, modifier = modifier)
}

/** 不定进度（准备中、加载引擎）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IndeterminateWavyProgressIndicator(modifier: Modifier = Modifier) {
    LinearWavyProgressIndicator(modifier = modifier)
}
