<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**On-device AI image generation for Android with Snapdragon NPU acceleration**

*CPU / GPU inference is also supported. Prompts and images stay on your device.*

<a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.md"><img src="https://img.shields.io/badge/English-4b5aa0?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

[Download latest APK](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [Changelog](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## About

Open source, free and non-commercial. Models run on the phone; the network is only used to download models and runtimes.

Pixel Dream is an Android app for generating images and video with diffusion models directly on your phone. There is no account, no queue and no server: after a model is downloaded it works offline, and your prompts and pictures stay on the device.

It builds on the Local Dream engine for NPU inference and on Nightmare for DiT models, and adds its own interface, model store, on-device conversion and LoRA tooling.

## Features

- Text to image, image to image, inpainting, outpainting, upscaling, video
- SD 1.5, SDXL, Anima and several DiT models, with DiT LoRA
- Built-in model store and a Hugging Face open store limited to supported models
- Covers, pinning, notes, presets and fixed prompts for models and LoRAs
- Material 3 Expressive and liquid glass themes
- 简体中文, 繁體中文, English, 日本語, 한국어, Русский

## Highlights

### Creating and editing

Inpainting, outpainting, image-to-image strength, hi-res fix and 4x upscaling. Steps, CFG, size, sampler, scheduler, seed and variation seed are adjustable, with batch generation.

### Open store

Search Hugging Face directly, via the mirror or the origin. Results are locked to safetensors models this device supports, headers are checked before download, and model page images are shown when present. DiT LoRAs can be searched too.

### LoRA presets

Group LoRAs like a phone folder: fixed weights, a name, a cover and a fixed prompt, applied with one tap. Pin favourites and add notes.

### Gallery

Browse by date, inspect every parameter, copy the parameters as text, continue from a result, save it or share it.

## Models

| Type | Runs on | Notes |
|---|---|---|
| SD 1.5 | NPU / CPU | Image-to-image and inpainting |
| SDXL | NPU / MNN | 1024 canvas |
| Anima, Iris | DiT engine | Converted on device from the open store |
| FLUX, Z-Image, Krea 2, Qwen Image, MOSS and more | DiT engine | From the built-in store; availability depends on chip and RAM |

## Why Material 3 Expressive

The app has many controls that matter (model, prompt, steps, CFG, sampler, LoRA) on a small screen. We chose Material 3 Expressive (M3E) for these reasons:

- **Hierarchy through shape and colour, not lines.** Filled tonal surfaces and pill shapes separate controls without boxes and borders, so the artwork stays the focus.
- **Touch first.** Large targets and clear selected states make dense settings usable with one thumb.
- **Motion that explains.** Spring animations show where a panel, sheet or image came from.
- **Follows your device.** Dynamic colour adapts the whole app to the wallpaper, in light and dark.
- **Native and maintainable.** It is the current design language of Android and ships with Jetpack Compose, which keeps accessibility behaviour intact.

If you prefer translucency, switch to the liquid glass theme in Appearance.

## How it works

1. **Get a model** from the built-in store, the open store, a zip file or another app. DiT models from the open store are converted on the device.
2. **The engine runs it** on the Qualcomm NPU where supported, otherwise on CPU / GPU through MNN for imported models. DiT models use a separate engine package that is downloaded once.
3. **Every result is recorded** with its prompt, seed, sampler, size and LoRA weights. Copy them from the image viewer or continue creating from that picture.

## Quality and memory options

Both are in Settings → Advanced and affect DiT models only.

| Option | How it works | Side effects |
|---|---|---|
| Fastest mode | INT8, step skipping (Anima, MOSS), 8 CPU threads | Softer images, more heat |
| Quality first mode | 16-bit math instead of INT8, step skipping off | Slower, more heat. Cannot restore Q4 / Q8 weight quantization; 8s Gen 3 / 8s Gen 4 still use INT8 |
| Memory-mapped loading (experimental) | Weights are read from storage on demand | May be slower; saves little for weights held by the NPU |

## Requirements

- Android 12+, arm64
- NPU: Snapdragon 888+ for SD 1.5, 8 Gen 3+ for SDXL
- Other chips can import CPU / GPU (MNN) models

## Getting started

1. Download the APK from Releases and install it
2. Choose a language and download source
3. Get a model from the store, type a prompt and generate

## FAQ

### Generation failed

Share the log from the dialog, or export it in Settings → Advanced. Check it before sharing.

### Downloads are slow

In mainland China use the hf-mirror.com mirror and adjust the thread count.

### Can I import models

Local Dream / Nightmare zips are supported, as is scanning other apps. Private folders need Shizuku.

## Privacy

All inference is local; prompts and images are never uploaded. The network is used to download models and runtimes and to browse the open store. All-files access is only requested when importing from another app.

## LAN API

Enable it in Settings → Advanced. Port 3737, off by default. Requests need `Authorization: Bearer <token>`. Plain HTTP: trusted networks only.

## Building

Pushing to `main` makes GitHub Actions build, test and publish a signed APK. Signing keys live in repository Secrets.

## Credits

- Project engine from [Local Dream](https://github.com/xororz/local-dream)
- DiT model support from [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile)
- UI components and assets: [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Material Symbols](https://github.com/google/material-design-icons), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif)

## License

[CC BY-NC 4.0, no commercial use. See NOTICE.](LICENSE)
