package io.inkrealm.app.core

// 本文件由脚本从 Nightmare 的 ModelCatalog.kt 提取生成，文件大小用于校验下载完整性。

/** convert 非空表示下载的是 safetensors 源文件（sourceBytes 大小），要在本机转成 bytes 大小的 GGUF。 */
data class RemoteFile(val url: String, val name: String, val bytes: Long, val sourceBytes: Long = 0L, val convert: String? = null,
                      /** 主地址失败（非取消）时再试的备用地址；同样的字节，同样的大小校验。 */
                      val fallbackUrl: String? = null)

/** DiT 模型针对不同芯片/内存的一套文件。 */
/**
 * noFp16MinArch：没有 NPU fp16 的芯片（8s Gen 3 / 8s Gen 4）可用的更低架构门槛，0 表示不开放。
 * 上游 Build.noFp16MinArch，目前只有 MOSS 用（走 INT8 矩阵单元路线）。
 */
data class DitBuild(val minArch: Int, val minRamBytes: Long, val files: List<RemoteFile>, val noFp16MinArch: Int = 0)

data class DitSpec(
    val id: String,
    val label: String,
    val type: EngineType,
    val family: String,
    val steps: Int,
    val cfg: Float,
    val builds: List<DitBuild>,
    val ownLora: String? = null,   // 模型自带的蒸馏 LoRA，每次出图都挂上
)

object DitCatalog {
    val all: List<DitSpec> = listOf(
        DitSpec("flux2_klein_4b", "FLUX.2 Klein 4B", EngineType.KLEIN, "flux2", 4, 1.0f, listOf(
            DitBuild(79, 0L, listOf(
                RemoteFile("https://huggingface.co/black-forest-labs/FLUX.2-klein-4b-fp8/resolve/main/flux-2-klein-4b-fp8.safetensors", "dit.safetensors", 4070624520L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-4B/resolve/main/tokenizer.json", "tokenizer.json", 11422654L),
            )),
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/FLUX.2-klein-4B-GGUF/resolve/main/flux-2-klein-4b-Q8_0.gguf", "dit.gguf", 4300629440L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-4B/resolve/main/tokenizer.json", "tokenizer.json", 11422654L),
            )),
            DitBuild(73, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/FLUX.2-klein-4B-GGUF/resolve/main/flux-2-klein-4b-Q4_0.gguf", "dit.gguf", 2460378560L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-4B/resolve/main/tokenizer.json", "tokenizer.json", 11422654L),
            )),
        )),
        DitSpec("flux2_klein_9b", "FLUX.2 Klein 9B", EngineType.KLEIN, "flux2", 4, 1.0f, listOf(
            DitBuild(73, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/FLUX.2-klein-9B-GGUF/resolve/main/flux-2-klein-9b-Q4_0.gguf", "dit.gguf", 5616208032L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-8B-GGUF/resolve/main/Qwen_Qwen3-8B-Q4_0.gguf", "llm.gguf", 4787332640L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-8B/resolve/main/tokenizer.json", "tokenizer.json", 11422654L),
            )),
        )),
        DitSpec("z_image_turbo", "Z-Image Turbo", EngineType.ZIMAGE, "zimage", 8, 1.0f, listOf(
            DitBuild(79, 0L, listOf(
                RemoteFile("https://huggingface.co/Kijai/Z-Image_comfy_fp8_scaled/resolve/main/z-image-turbo_fp8_scaled_e4m3fn_KJ.safetensors", "dit.safetensors", 6158115074L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/vae.safetensors", "vae.safetensors", 335304388L),
                RemoteFile("https://huggingface.co/Tongyi-MAI/Z-Image-Turbo/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 11422654L),
            )),
            DitBuild(73, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/Z-Image-Turbo-GGUF/resolve/main/z_image_turbo-Q4_0.gguf", "dit.gguf", 3683370944L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/vae.safetensors", "vae.safetensors", 335304388L),
                RemoteFile("https://huggingface.co/Tongyi-MAI/Z-Image-Turbo/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 11422654L),
            )),
        )),
        DitSpec("nitrofusion2", "NitroFusion 2", EngineType.KREA2, "zimage", 1, 1.0f, listOf(
            DitBuild(79, 0L, listOf(
                RemoteFile("https://huggingface.co/ChenDY/NitroFusion2/resolve/main/nf2-Q8_0.gguf", "dit.gguf", 7222556736L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/vae.safetensors", "vae.safetensors", 335304388L),
                RemoteFile("https://huggingface.co/Tongyi-MAI/Z-Image-Turbo/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 11422654L),
            )),
            DitBuild(73, 0L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-nitrofusion2/resolve/main/nf2-Q4_0.gguf", "dit.gguf", 3506423872L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/llm.gguf", "llm.gguf", 2262670048L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/vae.safetensors", "vae.safetensors", 335304388L),
                RemoteFile("https://huggingface.co/Tongyi-MAI/Z-Image-Turbo/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 11422654L),
            )),
        )),
        DitSpec("krea2_turbo", "Krea 2 Turbo", EngineType.KREA2, "krea2", 8, 1.0f, listOf(
            DitBuild(75, 10737418240L, listOf(
                RemoteFile("https://huggingface.co/gguf-org/krea-2-gguf/resolve/main/krea2_turbo-mxfp4_moe.gguf", "dit.gguf", 6837146720L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/Comfy-Org/Wan_2.1_ComfyUI_repackaged/resolve/main/split_files/vae/wan_2.1_vae.safetensors", "vae.safetensors", 253815318L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        )),
        DitSpec("flux3_klein", "FLUX.3 Image Klein", EngineType.KREA2, "flux3", 16, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/flux-3-image-klein-GGUF/resolve/main/flux3-image-klein-Q4_0.gguf", "dit.gguf", 3514023104L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        )),
        DitSpec("moss_image_turbo", "MOSS-Image Turbo", EngineType.KREA2, "moss", 8, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-moss-image/resolve/main/moss-image-turbo-q4_0-molbal.gguf", "dit.gguf", 3328170880L),
                RemoteFile("https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf", "llm.gguf", 5379417312L),
                RemoteFile("https://huggingface.co/realrebelai/MOSS-Image_GGUFs/resolve/main/MOSS-VAE.safetensors", "vae.safetensors", 249521372L),
                RemoteFile("https://huggingface.co/OpenMOSS-Team/MOSS-Image-Base/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 19989325L),
            ), noFp16MinArch = 73),
        )),
        DitSpec("fibo2_dev", "Fibo 2.0 Dev", EngineType.KREA2, "fibo2", 30, 5.0f, listOf(
            DitBuild(75, 10737418240L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/fibo2-dev-q4_0-gguf/resolve/main/fibo2_dev-q4_0.gguf", "dit.gguf", 4870390432L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/mmproj-Qwen_Qwen3-VL-4B-Instruct-f16.gguf", "llm_vision.gguf", 836180256L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        )),
        DitSpec("qwen_image_2_1", "Qwen Image 2.1", EngineType.QWEN21, "qwen21", 20, 1.0f, listOf(
            DitBuild(79, 13958643712L, listOf(
                RemoteFile("https://huggingface.co/unsloth/Qwen-Image-2.1-FP8/resolve/main/Qwen-Image-2.1-FP8.safetensors", "dit.safetensors", 7122877560L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-8B-Instruct-Q4_0.gguf", "llm.gguf", 4787333600L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/mmproj-Qwen_Qwen3-VL-8B-Instruct-f16.gguf", "llm_vision.gguf", 1159029920L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-8B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
                RemoteFile("https://huggingface.co/Comfy-Org/Qwen-Image-2.1/resolve/main/vae/qwen_image_2.1_vae_bf16.safetensors", "vae.safetensors", 675509688L),
            )),
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/leejet/Qwen-Image-2.1-GGUF/resolve/main/qwen_image_2.1-Q4_0.gguf", "dit.gguf", 4197494816L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-8B-Instruct-Q4_0.gguf", "llm.gguf", 4787333600L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/mmproj-Qwen_Qwen3-VL-8B-Instruct-f16.gguf", "llm_vision.gguf", 1159029920L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-8B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
                RemoteFile("https://huggingface.co/Comfy-Org/Qwen-Image-2.1/resolve/main/vae/qwen_image_2.1_vae_bf16.safetensors", "vae.safetensors", 675509688L),
            )),
        )),
        DitSpec("qwen_image_2_1_turbo", "Qwen Image 2.1 Turbo", EngineType.QWEN21, "qwen21", 8, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/molbal/Qwen-Image-2.1-Turbo-GGUF/resolve/main/qwen_image_2.1_turbo_Q4_0.gguf", "dit.gguf", 4197519520L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-8B-Instruct-Q4_0.gguf", "llm.gguf", 4787333600L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/mmproj-Qwen_Qwen3-VL-8B-Instruct-f16.gguf", "llm_vision.gguf", 1159029920L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-8B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
                RemoteFile("https://huggingface.co/Comfy-Org/Qwen-Image-2.1/resolve/main/vae/qwen_image_2.1_vae_bf16.safetensors", "vae.safetensors", 675509688L),
            )),
        )),
    ) + listOf(
        DitSpec("flux1_dev", "FLUX.1 dev", EngineType.KREA2, "flux1", 20, 1.0f, listOf(
            DitBuild(79, 12L shl 30, listOf(
                RemoteFile("https://huggingface.co/city96/FLUX.1-dev-gguf/resolve/main/flux1-dev-Q4_0.gguf", "dit.gguf", 6791167136L),
                // FLUX.1 的两个文本编码器是 T5-XXL（llm.gguf）和 CLIP-L（clip_l.safetensors）。
                // 这里原来还多带了一份 z_image_turbo_adreno 的 llm.gguf，同名互相覆盖，T5 编码器被删掉、模型跑不起来。
                RemoteFile("https://huggingface.co/city96/t5-v1_1-xxl-encoder-gguf/resolve/main/t5-v1_1-xxl-encoder-Q5_K_M.gguf", "llm.gguf", 3386856640L),
                RemoteFile("https://huggingface.co/comfyanonymous/flux_text_encoders/resolve/main/clip_l.safetensors", "clip_l.safetensors", 246144152L),
                RemoteFile("https://huggingface.co/zhiyuanasad/z_image_turbo_adreno/resolve/main/vae.safetensors", "vae.safetensors", 335304388L),
                RemoteFile("https://huggingface.co/Tongyi-MAI/Z-Image-Turbo/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 11422654L),
            )),
        ), ownLora = null),
        DitSpec("anima_turbo_1_1", "Anima Turbo 1.1", EngineType.KREA2, "anima_dit", 10, 1.0f, listOf(
            DitBuild(69, 0L, listOf(
                RemoteFile("https://huggingface.co/circlestone-labs/Anima/resolve/main/split_files/diffusion_models/anima-turbo-v1.1.safetensors", "dit.gguf", 2276712576L, sourceBytes = 4182230656L, convert = "anima"),
                RemoteFile("https://huggingface.co/mradermacher/Qwen3-0.6B-Base-GGUF/resolve/main/Qwen3-0.6B-Base.Q8_0.gguf", "llm.gguf", 639447232L),
                RemoteFile("https://huggingface.co/circlestone-labs/Anima/resolve/main/split_files/vae/qwen_image_vae.safetensors", "vae.safetensors", 253806246L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-0.6B-Base/resolve/main/tokenizer.json", "tokenizer.json", 7031645L),
            )),
        ), ownLora = null),
        DitSpec("anima_turbo_1_2b", "Anima Turbo 1.2b", EngineType.KREA2, "anima_dit", 10, 1.0f, listOf(
            DitBuild(69, 0L, listOf(
                RemoteFile("https://huggingface.co/circlestone-labs/Anima/resolve/main/split_files/diffusion_models/anima-turbo-v1.2b.safetensors", "dit.gguf", 2276712576L, sourceBytes = 4182230656L, convert = "anima"),
                RemoteFile("https://huggingface.co/mradermacher/Qwen3-0.6B-Base-GGUF/resolve/main/Qwen3-0.6B-Base.Q8_0.gguf", "llm.gguf", 639447232L),
                RemoteFile("https://huggingface.co/circlestone-labs/Anima/resolve/main/split_files/vae/qwen_image_vae.safetensors", "vae.safetensors", 253806246L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-0.6B-Base/resolve/main/tokenizer.json", "tokenizer.json", 7031645L),
            )),
        ), ownLora = null),
        DitSpec("anima_29b_preview", "Anima 2.9B (preview)", EngineType.KREA2, "anima_dit", 8, 1.0f, listOf(
            DitBuild(69, 0L, listOf(
                RemoteFile("https://huggingface.co/Gazingstars123/Anima-2.9B/resolve/main/Anima-2.9B-preview-v1.safetensors", "dit.gguf", 3159131808L, sourceBytes = 5843204206L, convert = "anima"),
                RemoteFile("https://huggingface.co/mradermacher/Qwen3-0.6B-Base-GGUF/resolve/main/Qwen3-0.6B-Base.Q8_0.gguf", "llm.gguf", 639447232L),
                RemoteFile("https://huggingface.co/circlestone-labs/Anima/resolve/main/split_files/vae/qwen_image_vae.safetensors", "vae.safetensors", 253806246L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-0.6B-Base/resolve/main/tokenizer.json", "tokenizer.json", 7031645L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-anima-turbo-lora/resolve/main/anima29_turbo_remapped.safetensors", "anima29_turbo.safetensors", 148911854L),
            )),
        ), ownLora = "anima29_turbo.safetensors"),
        DitSpec("iris_3b_turbo", "Iris 3B Turbo", EngineType.IRIS, "iris", 4, 1.0f, listOf(
            DitBuild(73, 0L, listOf(
                RemoteFile("https://huggingface.co/speridlabs/iris-3b/resolve/main/turbo/model.safetensors", "dit.gguf", 3442564640L, sourceBytes = 5975089200L, convert = "iris"),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        ), ownLora = null),
        DitSpec("moss_image", "MOSS-Image SFT (8 steps)", EngineType.KREA2, "moss", 8, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-moss-image/resolve/main/moss-image-sft-q4_0.gguf", "dit.gguf", 3217359072L),
                RemoteFile("https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf", "llm.gguf", 5379417312L),
                RemoteFile("https://huggingface.co/realrebelai/MOSS-Image_GGUFs/resolve/main/MOSS-VAE.safetensors", "vae.safetensors", 249521372L),
                RemoteFile("https://huggingface.co/OpenMOSS-Team/MOSS-Image-Base/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 19989325L),
                RemoteFile("https://huggingface.co/lodestones/MOSS-Image-SFT-8-steps-dmd/resolve/f95df83b5e90ae91ea412434b3f9b7f1c8c6314f/lora_latest.safetensors", "lora_latest.safetensors", 1189176800L),
            ), noFp16MinArch = 73),
        ), ownLora = "lora_latest.safetensors"),
        DitSpec("moss_image_4step", "MOSS-Image SFT (4 steps)", EngineType.KREA2, "moss", 4, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-moss-image/resolve/main/moss-image-sft-q4_0.gguf", "dit.gguf", 3217359072L),
                RemoteFile("https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf", "llm.gguf", 5379417312L),
                RemoteFile("https://huggingface.co/realrebelai/MOSS-Image_GGUFs/resolve/main/MOSS-VAE.safetensors", "vae.safetensors", 249521372L),
                RemoteFile("https://huggingface.co/OpenMOSS-Team/MOSS-Image-Base/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 19989325L),
                RemoteFile("https://huggingface.co/akhaliq/MOSS-Image-SFT-4-steps/resolve/main/moss_image_sft_4step_v2.0.safetensors", "dmd8.safetensors", 1189176752L),
            ), noFp16MinArch = 73),
        ), ownLora = "dmd8.safetensors"),
        DitSpec("moss_image_base", "MOSS-Image Base (8 steps)", EngineType.KREA2, "moss", 8, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-moss-image/resolve/main/moss-image-base-q4_0.gguf", "dit.gguf", 3217359072L),
                RemoteFile("https://huggingface.co/unsloth/Qwen3.5-9B-GGUF/resolve/main/Qwen3.5-9B-Q4_0.gguf", "llm.gguf", 5379417312L),
                RemoteFile("https://huggingface.co/realrebelai/MOSS-Image_GGUFs/resolve/main/MOSS-VAE.safetensors", "vae.safetensors", 249521372L),
                RemoteFile("https://huggingface.co/OpenMOSS-Team/MOSS-Image-Base/resolve/main/tokenizer/tokenizer.json", "tokenizer.json", 19989325L),
                RemoteFile("https://huggingface.co/lodestones/MOSS-Image-Base-8-steps-dmd/resolve/main/lora.safetensors", "dmd8.safetensors", 1189176800L),
            ), noFp16MinArch = 73),
        ), ownLora = "dmd8.safetensors"),
        DitSpec("fibo2_edit_turbo", "Fibo 2.0 Edit Turbo", EngineType.KREA2, "fibo2", 4, 1.0f, listOf(
            DitBuild(75, 12L shl 30, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/fibo2-edit-turbo-q4_0-gguf/resolve/main/fibo2_edit_turbo-q4_0.gguf", "dit.gguf", 4870390432L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/mmproj-Qwen_Qwen3-VL-4B-Instruct-f16.gguf", "llm_vision.gguf", 836180256L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        ), ownLora = null),
        DitSpec("ideogram_4_turbo", "Ideogram 4 (8 steps)", EngineType.KREA2, "ideogram", 8, 1.0f, listOf(
            DitBuild(79, 12L shl 30, listOf(
                RemoteFile("https://huggingface.co/leejet/ideogram-4-GGUF/resolve/main/ideogram4-Q4_0.gguf", "dit.gguf", 5643820832L),
                RemoteFile("https://huggingface.co/unsloth/Qwen3-VL-8B-Instruct-GGUF/resolve/main/Qwen3-VL-8B-Instruct-Q4_0.gguf", "llm.gguf", 4787333984L),
                RemoteFile("https://huggingface.co/zhiyuanasad/flux2_klein_adreno/resolve/main/vae.safetensors", "vae.safetensors", 336213556L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-8B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
                RemoteFile("https://huggingface.co/ostris/ideogram_4_turbotime_lora/resolve/main/ideogram_4_turbotime_v1.safetensors", "turbotime.safetensors", 846778576L),
            )),
        ), ownLora = "turbotime.safetensors"),
    ) + listOf(
        // Wan 2.2 TI2V 5B Turbo：文生视频 / 图生视频，自带 umT5 和 TAEHV，不借别的模型的零件
        DitSpec("wan22_ti2v_turbo", "Wan 2.2 Turbo（视频）", EngineType.WAN, "wan", 4, 1.0f, listOf(
            DitBuild(75, 0L, listOf(
                RemoteFile("https://huggingface.co/hum-ma/Wan2.2-TI2V-5B-Turbo-GGUF/resolve/main/Wan2_2-TI2V-5B-Turbo-Q4_0.gguf", "dit.gguf", 3033897696L),
                RemoteFile("https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", "umt5.gguf", 3655145312L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-dit-engine/resolve/main/taehv/taew2_2.safetensors", "tae.safetensors", 22848048L, fallbackUrl = "https://raw.githubusercontent.com/madebyollin/taehv/fa579a9a726b0a55951998d73e309bfdf0abd342/safetensors/taew2_2.safetensors"),
            )),
        )),
        DitSpec("wan22_i2v_a14b", "Wan 2.2 14B I2V", EngineType.WAN, "wan", 4, 1.0f, listOf(
            DitBuild(75, 10L shl 30, listOf(
                RemoteFile("https://huggingface.co/jayn7/WAN2.2-I2V_A14B-DISTILL-LIGHTX2V-4STEP-GGUF/resolve/main/low_noise/wan2.2_i2v_A14b_low_noise_lightx2v_4step-Q4_0.gguf", "dit.gguf", 8567937664L),
                RemoteFile("https://huggingface.co/jayn7/WAN2.2-I2V_A14B-DISTILL-LIGHTX2V-4STEP-GGUF/resolve/main/high_noise_1030/wan2.2_i2v_A14b_high_noise_lightx2v_4step_1030-Q4_0.gguf", "dit_high.gguf", 8567937664L),
                RemoteFile("https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", "umt5.gguf", 3655145312L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-dit-engine/resolve/main/taehv/taew2_1.safetensors", "tae.safetensors", 22642902L, fallbackUrl = "https://raw.githubusercontent.com/madebyollin/taehv/fa579a9a726b0a55951998d73e309bfdf0abd342/safetensors/taew2_1.safetensors"),
            )),
        )),
        DitSpec("wan22_t2v_a14b", "Wan 2.2 14B T2V", EngineType.WAN, "wan", 4, 1.0f, listOf(
            DitBuild(79, 10L shl 30, listOf(
                RemoteFile("https://huggingface.co/QuantStack/Wan2.2-T2V-A14B-GGUF/resolve/main/LowNoise/Wan2.2-T2V-A14B-LowNoise-Q4_0.gguf", "dit.gguf", 8556458496L),
                RemoteFile("https://huggingface.co/QuantStack/Wan2.2-T2V-A14B-GGUF/resolve/main/HighNoise/Wan2.2-T2V-A14B-HighNoise-Q4_0.gguf", "dit_high.gguf", 8556458496L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-wan22-a14b-lightning/resolve/main/wan22_t2v_a14b_lightning_high_fp16.safetensors", "lightning_high.safetensors", 613558320L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-wan22-a14b-lightning/resolve/main/wan22_t2v_a14b_lightning_low_fp16.safetensors", "lightning_low.safetensors", 613558320L),
                RemoteFile("https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", "umt5.gguf", 3655145312L),
                RemoteFile("https://huggingface.co/AbrahamPJ/nightmare-dit-engine/resolve/main/taehv/taew2_1.safetensors", "tae.safetensors", 22642902L, fallbackUrl = "https://raw.githubusercontent.com/madebyollin/taehv/fa579a9a726b0a55951998d73e309bfdf0abd342/safetensors/taew2_1.safetensors"),
            )),
        )),
        // v79 及以上（8 Elite / 8 Gen 5）用不了 ConvRot 加速版，提供 Q4_0 普通版
        DitSpec("minimax_h3_image", "MiniMax H3 Image", EngineType.KREA2, "h3image", 6, 1.0f, listOf(
            DitBuild(79, 10L shl 30, listOf(
                RemoteFile("https://huggingface.co/AbrahamPJ/minimax-h3-image-q4_0-gguf/resolve/main/minimax_h3_image_q4_0.gguf", "dit.gguf", 11573102144L),
                RemoteFile("https://huggingface.co/Comfy-Org/MiniMax-H3-Image/resolve/main/vae/minimax_h3_image_vae_fp16.safetensors", "vae.safetensors", 1168505312L),
                RemoteFile("https://huggingface.co/NicoLab28/ClipProj-MiniMax-H3/resolve/main/mmh3-4b-ClipProj-v3.1.safetensors", "clipproj.safetensors", 26256128L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-4B-Instruct-Q4_0.gguf", "llm.gguf", 2375774112L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        )),
        // 加速引擎来自 yukkuri-Dev/local-dream，INT4 ConvRot 权重只用于 v73 / v75
        DitSpec("minimax_h3_fast", "MiniMax H3 Image Fast", EngineType.KREA2, "h3fast", 6, 1.0f, listOf(
            DitBuild(73, 10L shl 30, listOf(
                RemoteFile("https://huggingface.co/toxicdog/MiniMax-H3-Image-INT4-ConvRot/resolve/main/diffusion_models/minimax_h3_image_pruned_int4_convrot.safetensors", "dit.safetensors", 11345543170L),
                RemoteFile("https://huggingface.co/bartowski/Qwen_Qwen3-VL-8B-Instruct-GGUF/resolve/main/Qwen_Qwen3-VL-8B-Instruct-Q4_0.gguf", "llm.gguf", 4787333600L),
                RemoteFile("https://huggingface.co/NicoLab28/ClipProj-MiniMax-H3/resolve/main/mmh3-8b-ClipProj-v3.1.safetensors", "connectors.safetensors", 41990896L),
                RemoteFile("https://huggingface.co/Comfy-Org/MiniMax-H3-Image/resolve/main/vae/minimax_h3_image_vae_fp16.safetensors", "vae.safetensors", 1168505312L),
                RemoteFile("https://huggingface.co/Qwen/Qwen3-VL-8B-Instruct/resolve/main/tokenizer.json", "tokenizer.json", 7032403L),
            )),
        )),
    )

    fun byId(id: String): DitSpec? = all.firstOrNull { it.id == id }
}
