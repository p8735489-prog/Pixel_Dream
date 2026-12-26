package io.inkrealm.app.engine

import io.inkrealm.app.core.Chip

/** 下载线程档位。高档位按芯片和内存开放；所有下载（模型、运行库、DiT 引擎、超分）都用同一个设置。 */
enum class DownloadTier(val label: String, val options: List<Int>) {
    NORMAL("普通", listOf(8, 16)), ADVANCED("进阶", listOf(32, 64)), HIGH("高级", listOf(256, 512));

    companion object {
        fun highest(chip: Chip, ramBytes: Long): DownloadTier {
            val ramGb = ramBytes / 1_000_000_000L
            return when {
                chip.qualcomm && chip.arch >= 73 && ramGb >= 7 -> HIGH
                (chip.qualcomm && chip.arch >= 69) || ramGb >= 7 -> ADVANCED
                else -> NORMAL
            }
        }
    }
}
