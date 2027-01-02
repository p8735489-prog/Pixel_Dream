<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream logo">

# Pixel Dream

**On-device AI image generation for Android with Snapdragon NPU acceleration**

CPU / GPU inference is also supported. Image generation runs on your phone.

[![Latest release](https://img.shields.io/github/v/release/p8735489-prog/Pixel_Dream?style=flat-square&color=4b5aa0&label=release)](https://github.com/p8735489-prog/Pixel_Dream/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/p8735489-prog/Pixel_Dream/total?style=flat-square&color=4b5aa0)](https://github.com/p8735489-prog/Pixel_Dream/releases)
![Android 12+](https://img.shields.io/badge/Android-12%2B%20arm64-4b5aa0?style=flat-square)
[![License](https://img.shields.io/badge/license-CC%20BY--NC%204.0-4b5aa0?style=flat-square)](LICENSE)

**English** · [简体中文](README.zh-CN.md) · [日本語](README.ja.md) · [Русский](README.ru.md) · [한국어](README.ko.md)

[**Download APK**](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [Features](#features) · [Models](#models) · [Getting started](#getting-started) · [Changelog](CHANGELOG.md)

</div>

> Open source, free and non-commercial. There is no account, no queue and no server: after a model is downloaded, image generation works offline.

It builds on the [Local Dream](https://github.com/xororz/local-dream) engine for NPU inference and on [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile) for DiT models, and adds its own interface, model store, on-device conversion and LoRA tooling.

---

## Screenshots

<div align="center">
<table>
<tr>
<td align="center" width="50%"><img src="docs/screenshots/models.png" width="260" alt="Model sheet"></td>
<td align="center" width="50%"><img src="docs/screenshots/appearance.png" width="260" alt="Appearance settings"></td>
</tr>
<tr>
<td align="center"><sub>Model switching</sub></td>
<td align="center"><sub>Appearance settings</sub></td>
</tr>
</table>
</div>

---

## Features

<table>
<tr>
<td width="50%" valign="top">
<img src="docs/icons/brush.svg" width="28" alt=""><br>
<b>Create and edit</b><br>
Text to image, image to image, inpainting, outpainting, hi-res fix, 4x upscaling and video.
</td>
<td width="50%" valign="top">
<img src="docs/icons/draw.svg" width="28" alt=""><br>
<b>Fine control</b><br>
Steps, CFG, size, sampler, scheduler, seed, variation seed and batch generation.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/icons/download.svg" width="28" alt=""><br>
<b>Models</b><br>
Built-in store, Hugging Face open store, and one-tap import of safetensors, GGUF or zip.
</td>
<td valign="top">
<img src="docs/icons/layers.svg" width="28" alt=""><br>
<b>LoRA</b><br>
Group LoRAs with fixed weights, a cover and a fixed prompt. Pin favourites and add notes.
</td>
</tr>
<tr>
<td valign="top">
<img src="docs/icons/movie.svg" width="28" alt=""><br>
<b>Gallery</b><br>
Browse by date, inspect and copy parameters, continue from a result, save or share.
</td>
<td valign="top">
<img src="docs/icons/translate.svg" width="28" alt=""><br>
<b>Six languages</b><br>
简体中文, 繁體中文, English, 日本語, 한국어, Русский.
</td>
</tr>
</table>

### Chat assistant

Chat with a local GGUF model (llama.cpp) or an API you configure. It can pick models and LoRAs, generate images and search the web.

### Open store

Search Hugging Face directly, via the mirror or the origin. Results are limited to safetensors models this device supports, and headers are checked before download.

---

## Models

| Type | Runs on | Notes |
|:--|:--|:--|
| SD 1.5 | NPU / CPU | Image to image and inpainting |
| SDXL | NPU / MNN | 1024 canvas |
| Anima, Iris | DiT engine | Converted on device from the open store |
| FLUX, Z-Image, Krea 2, Qwen Image, MOSS and more | DiT engine | Built-in store; availability depends on chip and RAM |

**Importing.** The model family is detected from the file header and missing companion files are downloaded. 16-bit safetensors are converted to Q8; on Snapdragon 8 Gen 3 and newer you can keep the original precision instead.

### Quality and memory options

Found in Settings → Advanced. These affect DiT models only.

| Option | How it works | Trade-off |
|:--|:--|:--|
| Fastest mode | INT8, step skipping (Anima, MOSS), 8 CPU threads | Softer images, more heat |
| Quality first | 16-bit math instead of INT8, step skipping off | Slower, more heat. Cannot restore Q4 / Q8 quantization; 8s Gen 3 / 8s Gen 4 still use INT8 |
| Memory-mapped loading (experimental) | Weights are read from storage on demand | May be slower; saves little for weights held by the NPU |

---

## Design

Two interface styles: **Material 3 Expressive** (default) and **liquid glass**.

| Why Material 3 Expressive | |
|:--|:--|
| Hierarchy | Tonal surfaces and shapes separate controls, so the artwork stays the focus |
| Touch | Large targets and clear selected states work with one thumb |
| Motion | Spring animations show where a panel, sheet or image came from |
| Colour | Dynamic colour follows your wallpaper, in light and dark |
| Native | Built with Jetpack Compose, keeping accessibility behaviour intact |

---

## Getting started

| Requirement | |
|:--|:--|
| System | Android 12+, arm64 |
| NPU | Snapdragon 888+ for SD 1.5, 8 Gen 3+ for SDXL |
| Other chips | Import CPU / GPU (MNN) models |

1. Download the APK from [Releases](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) and install it.
2. Choose a language and download source.
3. Get a model from the store, type a prompt and generate.

## FAQ

<details>
<summary><b>Generation failed</b></summary>

Share the log from the dialog, or export it in Settings → Advanced. Check it before sharing.
</details>

<details>
<summary><b>Downloads are slow</b></summary>

In mainland China use the hf-mirror.com mirror and adjust the thread count.
</details>

<details>
<summary><b>Which models can I import?</b></summary>

DiT models as safetensors, GGUF or zip, and Local Dream / Nightmare zips. You can also scan other apps; private folders need Shizuku.
</details>

---

## Privacy

- Image generation is local. Prompts and pictures used for generation are not uploaded.
- The network is used to download models and runtimes and to browse the open store.
- The chat assistant sends your messages and attachments to the API you configure, if you use one. Web and image search send queries online.
- All-files access is only requested when importing from another app.

## LAN API

Enable it in Settings → Advanced. Port `3737`, off by default. Requests need `Authorization: Bearer <token>`. Plain HTTP: use trusted networks only.

## Building

Pushing to `main` makes GitHub Actions build, test and publish a signed APK. Signing keys live in repository Secrets.

---

## Credits

| Project | Used for |
|:--|:--|
| [Local Dream](https://github.com/xororz/local-dream) | Project engine |
| [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile) | DiT model support |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | Local chat models |
| [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Liquid glass components |
| [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif) | Fonts |
| [Material Symbols](https://github.com/google/material-design-icons) | Icons |

## License

[CC BY-NC 4.0](LICENSE). Commercial use is not allowed. Third-party components are listed in [NOTICE](NOTICE).
