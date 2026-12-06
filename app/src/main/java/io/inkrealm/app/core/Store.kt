package io.inkrealm.app.core

import java.util.Locale

/** 商店里的模型家族分类。 */
enum class Family(val label: String) { SD15("SD 1.5"), SDXL("SDXL"), ANIMA("Anima"), DIT("DiT"), VIDEO("视频") }

/** 商店里的一行：runnable 表示本机能不能跑。 */
data class StoreEntry(
    val id: String,
    val label: String,
    val family: Family,
    val bytes: Long,
    val runnable: Boolean,
    val needsNpu: Boolean,
)

fun storeEntries(chip: Chip, ramBytes: Long): List<StoreEntry> =
    Catalog.all.map { s ->
        val build = s.buildFor(chip)
        val family = when {
            s.type == EngineType.ANIMA -> Family.ANIMA
            s.type.isSdxl -> Family.SDXL
            else -> Family.SD15
        }
        StoreEntry(s.id, s.label, family, (build ?: s.builds.first()).bytes, build != null, s.type.needsNpu)
    } + DitCatalog.all.map { d ->
        val build = d.buildFor(chip, ramBytes)
        val files = (build ?: d.builds.first()).files
        StoreEntry(d.id, d.label, if (d.type == EngineType.WAN) Family.VIDEO else Family.DIT, files.sumOf { if (it.convert != null) it.sourceBytes else it.bytes }, build != null, true)
    }

/** 搜索 + 家族 + 只看本机可用；已安装的不再出现在“可下载”里。 */
fun filterStore(
    all: List<StoreEntry>,
    query: String,
    family: Family?,
    onlyRunnable: Boolean,
    installed: Set<String>,
): List<StoreEntry> {
    val q = query.trim().lowercase()
    return all.filter { e ->
        e.id !in installed &&
            (family == null || e.family == family) &&
            (!onlyRunnable || e.runnable) &&
            (q.isEmpty() || q in e.label.lowercase() || q in e.id.lowercase())
    }
}

fun formatBytes(b: Long): String = when {
    b >= 1_000_000_000L -> String.format(Locale.ROOT, "%.1f GB", b / 1e9)
    b >= 1_000_000L -> "${b / 1_000_000} MB"
    else -> "${b / 1000} KB"
}
