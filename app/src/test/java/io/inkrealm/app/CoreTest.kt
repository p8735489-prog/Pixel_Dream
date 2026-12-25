package io.inkrealm.app

import io.inkrealm.app.convert.AnimaGguf
import io.inkrealm.app.convert.IrisGguf
import io.inkrealm.app.convert.converterFor
import io.inkrealm.app.core.*
import org.junit.Test

/**
 * 核心逻辑的回归测试：清单、芯片判断、启动参数、SSE 解析，以及**转换器和清单之间的大小契约**。
 *
 * ⚠ 0.4.1 时这个文件躺在仓库根目录的 `tests/` 下，不属于任何 Gradle 源集，CI 也只跑 `assembleDebug`，
 * 于是它从来没被编译过、更没跑过：清单里 FLUX.1 dev 带了两份同名的 llm.gguf、转换器声明的成品大小
 * 和清单对不上，都没人发现。现在它进了 `app/src/test`，`gradle testDebugUnitTest` 每次构建都会跑。
 */
class CoreTest {
    @Test
    fun core() {
        // 8 Gen 3 能跑 SDXL，SD1.5 选 8gen2 包
        val g3 = Chips.describe("SM8650", "Qualcomm")
        check(Catalog.byId("sdxl_base")!!.buildFor(g3) != null)
        check(Catalog.byId("anythingv5")!!.buildFor(g3)!!.file.endsWith("_8gen2.zip"))
        // 8 Gen 1 退到 8gen1 包，且跑不了 SDXL
        val g1 = Chips.describe("SM8450", "QTI")
        check(Catalog.byId("anythingv5")!!.buildFor(g1)!!.file.endsWith("_8gen1.zip"))
        check(Catalog.byId("sdxl_base")!!.buildFor(g1) == null)
        // 未知骁龙走最低档；非骁龙没有 NPU 模型
        check(Catalog.byId("anythingv5")!!.buildFor(Chips.describe("SM6999", "QTI"))!!.file.endsWith("_min.zip"))
        check(Catalog.byId("anythingv5")!!.buildFor(Chips.describe("MT6989", "Mediatek")) == null)
        check(Catalog.all.map { it.id }.toSet().size == Catalog.all.size)

        // 导入识别
        val base = setOf("tokenizer.json", "token_emb.bin", "pos_emb.bin")
        check(Catalog.detectType(base + setOf("clip_v2.mnn", "unet.mnn", "vae_decoder.mnn")) == EngineType.SD15_CPU)
        check(Catalog.detectType(base + setOf("clip_v2.mnn", "unet.bin", "vae_decoder.bin")) == EngineType.SD15_NPU)
        check(Catalog.detectType(base + setOf("token_emb_2.bin", "clip.mnn", "clip_2.mnn", "unet.mnn", "vae_decoder.mnn")) == EngineType.SDXL_MNN)
        check(Catalog.detectType(setOf("model.safetensors")) == null)

        // 启动参数
        val cmd = launchCommand("/x/core.so", EngineType.SD15_CPU, "/m", null, 8081, false)
        check(cmd == listOf("/x/core.so", "--type", "sd15cpu", "--model_dir", "/m", "--port", "8081"))

        // SSE 解析
        val got = mutableListOf<Pair<String, String>>()
        val p = SseParser { e, d -> got += e to d }
        listOf("event: progress", "data: {\"step\":1}", "", "event: complete", "data: {}", "").forEach(p::line)
        check(got == listOf("progress" to "{\"step\":1}", "complete" to "{}"))
        // Anima 与 DiT
        check(Catalog.all.count { it.type == EngineType.ANIMA } == 9)
        check(DitCatalog.all.size == 22)
        // 需要转换的模型：转换后大小必须小于源文件，且源大小已填
        for (id in listOf("anima_turbo_1_1", "anima_turbo_1_2b", "anima_29b_preview", "iris_3b_turbo")) {
            val f = DitCatalog.byId(id)!!.builds.first().files.first { it.convert != null }
            check(f.sourceBytes > f.bytes && f.name == "dit.gguf")
        }
        check(DitCatalog.byId("iris_3b_turbo")!!.type == EngineType.IRIS)
        check(DitCatalog.byId("moss_image")!!.ownLora == "lora_latest.safetensors")
        check(DitCatalog.byId("flux1_dev")!!.builds.first().files.any { it.name == "clip_l.safetensors" })
        // 视频模型：类型是 WAN，视为 DiT，文件齐全，宽高选项都是 16 的倍数
    val wan = DitCatalog.byId("wan22_ti2v_turbo")!!
    check(wan.type == EngineType.WAN && wan.type.isDit)
    check(wan.builds.first().files.map { it.name }.toSet() == setOf("dit.gguf", "umt5.gguf", "tae.safetensors"))
    check(sizesFor(EngineType.WAN).all { (w, h) -> w % 16 == 0 && h % 16 == 0 })
    check(ditLaunch(wan, Chip("SM8650", 75, 8, true), 12L shl 30, 8L shl 30).args.none { it == "--no_img2img" })
    check(DitCatalog.all.map { it.id }.toSet().size == DitCatalog.all.size)
        val elite = Chips.describe("SM8750", "QTI")
        val klein = DitCatalog.byId("flux2_klein_4b")!!
        check(klein.buildFor(elite, 12L shl 30)!!.minArch == 79)
        check(klein.buildFor(g3, 12L shl 30)!!.minArch == 75)
        check(klein.buildFor(g1, 12L shl 30) == null)
        check(DitCatalog.byId("krea2_turbo")!!.buildFor(g3, 8L shl 30) == null)
        val old = ditLaunch(klein, g3, 12L shl 30, 6L shl 30)
        check(old.env["DIT_MAX_VRAM"] == "2.75" && "all=disk" in old.args)
        check("DIT_MAX_VRAM" !in ditLaunch(klein, elite, 16L shl 30, 12L shl 30).env)

        // ⚠ 同一个包里的文件名必须唯一：重名会互相覆盖，后下的那份把先下的删掉
        // （FLUX.1 dev 曾同时带 T5 编码器和 z-image 的 llm.gguf，T5 被覆盖，模型跑不起来）
        for (spec in DitCatalog.all) for (build in spec.builds) {
            val names = build.files.map { it.name }
            check(names.toSet().size == names.size) { "${spec.id} 有重名文件：$names" }
        }
        val flux1 = DitCatalog.byId("flux1_dev")!!.builds.first().files
        check(flux1.count { it.name == "llm.gguf" } == 1)
        check(flux1.first { it.name == "llm.gguf" }.url.contains("t5-v1_1-xxl-encoder"))

        // ⚠ 转换器和清单的大小契约：转换器自己声明的成品字节数必须等于清单里写的大小，
        // 否则每次下载转完都会在最后一步报"转换结果大小不对"。
        check(AnimaGguf.TURBO_11_BYTES == DitCatalog.byId("anima_turbo_1_1")!!.builds.first().files.first { it.convert == "anima" }.bytes)
        check(AnimaGguf.TURBO_11_BYTES == DitCatalog.byId("anima_turbo_1_2b")!!.builds.first().files.first { it.convert == "anima" }.bytes)
        check(AnimaGguf.ANIMA_29_PREVIEW_BYTES == DitCatalog.byId("anima_29b_preview")!!.builds.first().files.first { it.convert == "anima" }.bytes)
        check(IrisGguf.TURBO_BYTES == DitCatalog.byId("iris_3b_turbo")!!.builds.first().files.first { it.convert == "iris" }.bytes)
        // 清单里用到的每个转换器名字都必须认得，否则下载到一半才报"不认识的转换器"
        for (spec in DitCatalog.all) for (file in spec.builds.flatMap { it.files }) {
            file.convert?.let { check(converterFor(it) != null) { "${spec.id} 用了不存在的转换器：$it" } }
        }

        // 商店与运行库
        val all = storeEntries(g3, 12L shl 30)
        check(all.size == Catalog.all.size + DitCatalog.all.size)
        check(filterStore(all, "", Family.ANIMA, true, emptySet()).size == 9)
        check(filterStore(all, "klein", null, true, emptySet()).size == 3)
        check(filterStore(all, "", null, true, setOf("sdxl_base")).none { it.id == "sdxl_base" })
        check(filterStore(storeEntries(g1, 12L shl 30), "", Family.SDXL, true, emptySet()).isEmpty())
        check(QnnFiles.bytesFor(g3) == 4_158_224L + 4_125_232L + 13_432_060L + 12_997_844L + 802_632L)
        check(QnnFiles.bytesFor(Chips.describe("MT6989", "Mediatek")) == 0L)
        check(formatBytes(3_753_226_114L) == "3.8 GB" && formatBytes(23_000_000L) == "23 MB")

        // ---- 搬运自 Nightmare 1.6.430 ----
        // Anima Turbo 1.2b：和 1.1 同一张图，同样的编码器 / VAE / 步数
        val a11 = DitCatalog.byId("anima_turbo_1_1")!!
        val a12 = DitCatalog.byId("anima_turbo_1_2b")!!
        check(a12.family == "anima_dit" && a12.steps == 10 && a12.builds.first().minArch == 69)
        check(a12.builds.first().files.drop(1).map { it.url } == a11.builds.first().files.drop(1).map { it.url })
        check(a12.builds.first().files.first().sourceBytes == 4_182_230_656L)
        // TAEHV 先走 Hugging Face，再回退 GitHub，大小一致
        val tae = wan.builds.first().files.first { it.name == "tae.safetensors" }
        check(tae.url.startsWith("https://huggingface.co/") && tae.fallbackUrl!!.startsWith("https://raw.githubusercontent.com/") && tae.bytes == 22_848_048L)

        // 8s Gen 4 / 8s Gen 3：v73、无 fp16；SM8845 是 v81；8s Gen 3 只有 4 MB VTCM
        val s4 = Chips.describe("SM8735", "QTI")
        val s3 = Chips.describe("SM8635", "QTI")
        check(Chips.noFp16(s4) && Chips.noFp16(s3) && !Chips.noFp16(g3))
        check(Chips.describe("SM8845", "QTI").arch == 81 && s3.vtcmMb == 4 && s4.vtcmMb == 8)
        // MOSS 只在 8s 系放宽到 v73，普通 8 Gen 2 仍然不行；Iris 在 8s 系被拒；v69 仍不开放
        val g2 = Chips.describe("SM8550", "QTI")
        for (id in listOf("moss_image", "moss_image_4step", "moss_image_base", "moss_image_turbo")) {
            val m = DitCatalog.byId(id)!!
            check(m.buildFor(s4, 12L shl 30) != null && m.buildFor(s3, 12L shl 30) != null && m.buildFor(g2, 12L shl 30) == null) { id }
        }
        check(DitCatalog.byId("iris_3b_turbo")!!.buildFor(s4, 12L shl 30) == null && DitCatalog.byId("iris_3b_turbo")!!.buildFor(g2, 12L shl 30) != null)
        check(klein.buildFor(s4, 12L shl 30)!!.minArch == 73)
        check(klein.buildFor(g1, 12L shl 30) == null)
        // 8s 系：INT8 矩阵单元 + 只留 INT8；MOSS 的解码留在 NPU，其它家族解码放 CPU
        val moss = DitCatalog.byId("moss_image_turbo")!!
        val m8 = ditLaunch(moss, s4, 12L shl 30, 12L shl 30)
        check(m8.env["GGML_HEXAGON_W8A8"] == "1" && m8.env["GGML_HEXAGON_HMX_I8ONLY"] == "1" && "NM_DIT_BACKEND" !in m8.env)
        check(m8.env["GGML_HEXAGON_OPFILTER"] == "CONCAT|SWIGLU" && m8.env["GGML_HEXAGON_ARCH"] == "73")
        val k8 = ditLaunch(klein, s4, 12L shl 30, 12L shl 30)
        check("NM_DIT_BACKEND" !in k8.env && k8.env["GGML_HEXAGON_HMX_I8ONLY"] == "1")
        // 其它家族（这里用 Anima）解码放 CPU
        val n8 = ditLaunch(DitCatalog.byId("anima_turbo_1_1")!!, s4, 12L shl 30, 12L shl 30)
        check(n8.env["NM_DIT_BACKEND"] == BACKEND_CPU_VAE)
        // 关掉 INT8 矩阵单元：退回关闭矩阵单元的老路线
        val off = ditLaunch(klein, s4, 12L shl 30, 12L shl 30, int8Hmx = false)
        check(off.env["GGML_HEXAGON_NHMX"] == "0" && "GGML_HEXAGON_W8A8" !in off.env)
        // 运行方式：8 Gen 3（v75，有 fp16）上自动 = INT8；选 16 位不开；强制 INT8；CPU 覆盖后端
        val a = DitCatalog.byId("anima_turbo_1_1")!!
        check(ditLaunch(moss, g3, 12L shl 30, 12L shl 30).env["GGML_HEXAGON_W8A8"] == "1")
        check("GGML_HEXAGON_W8A8" !in ditLaunch(moss, g3, 12L shl 30, 12L shl 30, RunOn.NPU).env)
        check(ditLaunch(a, g3, 12L shl 30, 12L shl 30, RunOn.NPU_INT8).env["GGML_HEXAGON_W8A8"] == "1")
        check(ditLaunch(a, g3, 12L shl 30, 12L shl 30, RunOn.CPU).env["NM_DIT_BACKEND"] == BACKEND_CPU_ALL)
        // 没验收过 INT8 的家族（Qwen 2.1）自动模式不开；不支持 INT8 的权重（int8Helps=false）也不开
        check("GGML_HEXAGON_W8A8" !in ditLaunch(DitCatalog.byId("qwen_image_2_1")!!, elite, 16L shl 30, 12L shl 30).env)
        check("GGML_HEXAGON_W8A8" !in ditLaunch(moss, g3, 12L shl 30, 12L shl 30, int8Helps = false).env)
        check(RunOn.fromName("NPU_INT8") == RunOn.NPU_INT8 && RunOn.fromName("乱写") == RunOn.AUTO)
        // 视频限 4 个 HVX 线程
        check(ditLaunch(wan, elite, 12L shl 30, 8L shl 30).env["GGML_HEXAGON_NHVX"] == "4")
        // Krea 2 内存：12GB 机型整个加载要 7.7 + 1.5 GB 空闲，5 GiB 档要 5.4 + 1.5；16GB 机型 7.4 + 2.0 / 4.6 + 2.0
        val krea = DitCatalog.byId("krea2_turbo")!!
        check("DIT_MAX_VRAM" !in ditLaunch(krea, elite, 12L shl 30, 9_300_000_000L).env)
        check(ditLaunch(krea, elite, 12L shl 30, 9_100_000_000L).env["DIT_MAX_VRAM"] == "5")
        check(ditLaunch(krea, elite, 12L shl 30, 6_800_000_000L).env["DIT_MAX_VRAM"] == "4")
        check(ditLaunch(krea, elite, 16L shl 30, 6_700_000_000L).env["DIT_MAX_VRAM"] == "5")
        // Klein 4B：空闲内存放不下整个模型就分段（2.75 GiB）；te=disk 总是开
        val kl = ditLaunch(klein, elite, 12L shl 30, 7_000_000_000L)
        check(kl.env["DIT_MAX_VRAM"] == "2.75" && "--lowram" in kl.args && "all=disk" in kl.args)
        check(kleinWholeBytes(1024, 1024) in 5_800_000_000L..5_900_000_000L)
        // MOSS 的 DiT 空闲内存够就留住
        check("NM_KEEP_DIT" !in m8.env)   // v79 以下不保留
        check(ditLaunch(moss, elite, 16L shl 30, 12L shl 30).env["NM_KEEP_DIT"] == "1")
        check("NM_KEEP_DIT" !in ditLaunch(moss, elite, 12L shl 30, 7_000_000_000L).env)   // 分段加载时不保留
        check(lowArchOpFilter(73) == "CONV_2D_UPSCALE|CONCAT|SWIGLU|SITU" && lowArchOpFilter(75) == "CONV_2D_UPSCALE|CONCAT")

        // Chroma 导入检查点：带 distilled_guidance_layer. 的拒绝
        check(DitImport.isChroma("{\"distilled_guidance_layer.in_proj.weight\":{}}") && DitImport.chromaProblem("{\"double_blocks.0\":{}}") == null)
        // fp8：Krea 2 文本融合的逐层权重转 F16（精确），其余 fp8 规则不变
        check(io.inkrealm.app.convert.Fp8Widen.batchedInput("txtfusion.layerwise_blocks.0.attn.q.weight"))
        check(io.inkrealm.app.convert.Fp8Widen.actOf("txtfusion.layerwise_blocks.0.w", "F8_E4M3", listOf(2560L, 2560L)) == io.inkrealm.app.convert.Fp8Widen.Act.F16)
        check(io.inkrealm.app.convert.Fp8Widen.actOf("blocks.0.w", "F8_E4M3", listOf(2560L, 2560L)) == null)
        val half = io.inkrealm.app.convert.Fp8Widen.toF16(byteArrayOf(0x38, 0x7E.toByte(), 0xB8.toByte(), 0x01))   // E4M3: 1.0, 448, -1.0, 2^-9
        check(half.size == 8 && half[0] == 0.toByte() && half[1] == 0x3C.toByte() && half[3] == 0x5F.toByte() && half[5] == 0xBC.toByte() && half[6] == 0.toByte() && half[7] == 0x18.toByte())
        check(io.inkrealm.app.convert.Fp8Widen.grows("{\"txtfusion.layerwise_blocks.0.w\":{\"dtype\":\"F8_E4M3\",\"shape\":[64,64],\"data_offsets\":[0,4096]}}") == 4096L)
    }
}
