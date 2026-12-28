// MiniMax H3 Image 加速引擎的常驻启动程序。
// 引擎来自 yukkuri-Dev/local-dream（CC BY-NC 4.0），这里只通过它公开的 DitEngine.h 接口调用。
//
// 用法：h3run <引擎.so> <模型目录>
// 标准输入每行一个请求：宽 高 步数 cfg 种子 输出路径(base64) 提示词(base64) 反向提示词(base64，空为 "-")
// 标准输出：READY / STEP i n / DONE 宽 高 通道 / ERR 原因 / 其他为日志
#include <dlfcn.h>
#include <cstdio>
#include <iostream>
#include <sstream>
#include <string>
#include "DitEngine.h"

static std::string decode(const std::string &in) {
  std::string out;
  unsigned value = 0;
  int bits = 0;
  for (char c : in) {
    int d;
    if (c >= 'A' && c <= 'Z') d = c - 'A';
    else if (c >= 'a' && c <= 'z') d = c - 'a' + 26;
    else if (c >= '0' && c <= '9') d = c - '0' + 52;
    else if (c == '+') d = 62;
    else if (c == '/') d = 63;
    else continue;  // '=' 和占位符 '-'
    value = (value << 6) | d;
    bits += 6;
    if (bits >= 8) {
      bits -= 8;
      out.push_back(static_cast<char>((value >> bits) & 0xFF));
    }
  }
  return out;
}

static void on_log(int, const char *text, void *) {
  std::printf("%s\n", text);
  std::fflush(stdout);
}

static bool on_progress(int step, int total, float, void *) {
  if (total > 0) {
    std::printf("STEP %d %d\n", step, total);
    std::fflush(stdout);
  }
  return true;
}

static int fail(const std::string &why) {
  std::printf("ERR %s\n", why.c_str());
  std::fflush(stdout);
  return 1;
}

int main(int argc, char **argv) {
  if (argc != 3) return fail("usage: h3run <engine.so> <model dir>");
  void *handle = dlopen(argv[1], RTLD_NOW | RTLD_LOCAL);
  if (!handle) return fail(dlerror());
  auto entry = reinterpret_cast<dit_engine_get_api_fn>(dlsym(handle, DIT_ENGINE_ENTRY_SYMBOL));
  const dit_engine_api *api = entry ? entry(DIT_ENGINE_ABI_VERSION) : nullptr;
  if (!api) return fail("engine ABI mismatch");
  api->set_log_callback(on_log, nullptr);

  const std::string dir = argv[2];
  const std::string dit = dir + "/dit.safetensors", llm = dir + "/llm.gguf",
                    vae = dir + "/vae.safetensors", connectors = dir + "/connectors.safetensors";
  dit_ctx_params params{};
  params.kind = DIT_MODEL_MINIMAX_H3_IMAGE;
  params.diffusion_model_path = dit.c_str();
  params.llm_path = llm.c_str();
  params.vae_path = vae.c_str();
  params.connectors_path = connectors.c_str();
  params.backend = "diffusion=HTP0,te=HTP0,vae=HTP0";
  // 8 Gen 3 在 1024 尺寸下装不下常驻的 DiT，逐段从磁盘读取
  params.params_backend = "all=disk";
  params.n_threads = 4;
  params.flash_attn = true;
  params.vae_conv_direct = true;
  dit_ctx *ctx = api->create(&params);
  if (!ctx) return fail(api->last_error(nullptr));
  std::printf("READY\n");
  std::fflush(stdout);

  std::string line;
  while (std::getline(std::cin, line)) {
    std::istringstream in(line);
    int width = 0, height = 0, steps = 0;
    float cfg = 1.0f;
    long long seed = 0;
    std::string out, prompt, negative;
    if (!(in >> width >> height >> steps >> cfg >> seed >> out >> prompt >> negative)) return fail("bad request");
    out = decode(out);
    prompt = decode(prompt);
    negative = decode(negative);

    dit_gen_params gen{};
    gen.prompt = prompt.c_str();
    gen.negative_prompt = negative.c_str();
    gen.width = width;
    gen.height = height;
    gen.steps = steps;
    gen.cfg_scale = cfg;
    gen.guidance = 3.5f;
    gen.seed = seed;
    gen.sample_method = "euler";
    gen.denoise_strength = 1.0f;
    if (static_cast<long>(width) * height > 1536L * 1536L) {
      gen.vae_tile_size = 64;
      gen.vae_tile_overlap = 0.25f;
    }
    uint8_t *pixels = nullptr;
    int w = 0, h = 0, channels = 0;
    if (!api->generate(ctx, &gen, on_progress, nullptr, nullptr, &pixels, &w, &h, &channels))
      return fail(api->last_error(ctx));
    FILE *file = std::fopen(out.c_str(), "wb");
    const size_t size = static_cast<size_t>(w) * h * channels;
    const bool written = file && std::fwrite(pixels, 1, size, file) == size;
    if (file) std::fclose(file);
    api->free_image(pixels);
    if (!written) return fail("cannot write output");
    std::printf("DONE %d %d %d\n", w, h, channels);
    std::fflush(stdout);
  }
  api->destroy(ctx);
  return 0;
}
