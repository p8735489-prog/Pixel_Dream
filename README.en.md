<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**On-device AI image generation for Android with Snapdragon NPU acceleration**

*CPU / GPU inference is also supported. Prompts and images stay on your device.*

<a href="README.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-9aa3c7?style=for-the-badge" alt="简体中文"></a> <a href="README.en.md"><img src="https://img.shields.io/badge/English-4b5aa0?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

[Download latest APK](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [Changelog](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## About

Open source, free and non-commercial. Models run on the phone; the network is only used to download models and runtimes.

## Features

- Text to image, image to image, inpainting, outpainting, upscaling, video
- SD 1.5, SDXL, Anima and several DiT models, with DiT LoRA
- Built-in model store and a Hugging Face open store limited to supported models
- Covers, pinning, notes, presets and fixed prompts for models and LoRAs
- Material 3 Expressive and liquid glass themes
- 简体中文, 繁體中文, English, 日本語, 한국어, Русский

## Requirements

- Android 12+, arm64
- NPU: Snapdragon 888+ for SD 1.5, 8 Gen 3+ for SDXL
- Other chips can import CPU / GPU (MNN) models

## Getting started

1. Download the APK from Releases and install it
2. Choose a language and download source
3. Get a model from the store, type a prompt and generate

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
