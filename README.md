<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Android 端侧 AI 绘画，支持高通骁龙 NPU 加速**

*也支持 CPU / GPU 推理。提示词与作品不离开设备。*

<a href="README.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-4b5aa0?style=for-the-badge" alt="简体中文"></a> <a href="README.en.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

[下载最新 APK](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [更新记录](CHANGELOG.md)

<img src="docs/screenshots/models.png" width="260" alt=""> <img src="docs/screenshots/appearance.png" width="260" alt="">

</div>

## 关于本项目

开源、免费、非商用。模型在手机上运行，联网仅用于下载模型与运行库。

## 功能

- 文生图、图生图、局部重绘、扩图、超分、视频生成
- SD 1.5、SDXL、Anima 与多种 DiT 模型，支持 DiT LoRA
- 官方模型商店与抱抱脸开源商店（仅列出本机支持的模型）
- 模型与 LoRA 封面、置顶、备注、预设、固定提示词
- Material 3 Expressive 与 liquid glass 两套界面
- 简体中文、繁體中文、English、日本語、한국어、Русский

## 设备要求

- Android 12 及以上，arm64
- NPU：SD 1.5 需骁龙 888 及以上，SDXL 需 8 Gen 3 及以上
- 其他芯片可导入 CPU / GPU（MNN）格式模型

## 上手

1. 在 Releases 下载 APK 并安装
2. 按引导选择语言与下载源
3. 在「商店」下载模型，返回首页输入提示词并生成

## 局域网接口

在 设置 → 高级 中开启，端口 3737，默认关闭。请求须携带 `Authorization: Bearer <令牌>`，接口为明文 HTTP，仅限可信网络。

## 构建

推送到 `main` 后由 GitHub Actions 编译、测试并发布签名 APK。签名密钥保存在仓库 Secrets 中。

## 致谢

- 项目引擎来自 [Local Dream](https://github.com/xororz/local-dream)
- DiT 模型支持来自 [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile)
- 界面组件与资源: [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Google Sans Flex](https://github.com/googlefonts/googlesans-flex), [Material Symbols](https://github.com/google/material-design-icons), [Fusion Pixel Font](https://github.com/TakWolf/fusion-pixel-font), [Source Han Serif](https://github.com/adobe-fonts/source-han-serif)

## 许可证

[CC BY-NC 4.0，禁止商用。完整声明见 NOTICE。](LICENSE)
