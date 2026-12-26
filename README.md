# Pixel Dream

开源的 Android 端侧 AI 绘画应用。模型在手机上推理，提示词与作品不离开设备。

[下载最新 APK](https://github.com/p8735489-prog/Pixel_Dream/releases/latest) · [更新记录](CHANGELOG.md)

## 引擎来源

| 部分 | 来自 |
|---|---|
| 项目引擎 | [Local Dream](https://github.com/xororz/local-dream) |
| DiT 模型支持 | [Nightmare](https://github.com/AbrahamPaulJ/nightmare-mobile) |

两者均为 CC BY-NC 4.0，完整声明见 [NOTICE](NOTICE)。

## 功能

- <img src="docs/icons/draw.svg" width="20" align="top" alt=""> 文生图、图生图、局部重绘、扩图、超分
- <img src="docs/icons/layers.svg" width="20" align="top" alt=""> SD 1.5、SDXL、Anima 与 DiT 模型，支持 DiT LoRA
- <img src="docs/icons/movie.svg" width="20" align="top" alt=""> Wan 2.2 Turbo 视频生成
- <img src="docs/icons/download.svg" width="20" align="top" alt=""> 内置模型商店，多线程下载与断点续传
- <img src="docs/icons/brush.svg" width="20" align="top" alt=""> Material 3 Expressive 与 liquid glass 两套界面
- <img src="docs/icons/translate.svg" width="20" align="top" alt=""> 简体中文、繁體中文、English、日本語、한국어

## 设备要求

- Android 12 及以上，arm64
- NPU 模型需要骁龙芯片：SD 1.5 需 888 及以上，SDXL 需 8 Gen 3 及以上
- 其他芯片可导入 CPU / GPU（MNN）格式模型

## 构建

推送到 `main` 后，GitHub Actions 编译引擎、运行测试并发布签名 APK。首次编译 C++ 引擎耗时较长。

签名密钥不入库，需在仓库 Secrets 中设置 `SIGNING_KEY`、`KEY_ALIAS`、`KEY_STORE_PASSWORD`、`KEY_PASSWORD`。

## 目录

| 路径 | 内容 |
|---|---|
| `app/.../core` | 模型清单、芯片判断、协议 |
| `app/.../engine` | 下载、模型管理、引擎进程 |
| `app/.../ui` | 界面 |
| `upstream.lock` | 引擎版本 |

## 致谢

- 界面组件：[AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Apache-2.0）
- 图标：[Material Symbols](https://github.com/google/material-design-icons)（Apache-2.0）
- 字体：[缝合像素字体](https://github.com/TakWolf/fusion-pixel-font)、[思源宋体](https://github.com/adobe-fonts/source-han-serif)（SIL OFL 1.1，见 licenses/）

## 许可证

[CC BY-NC 4.0](LICENSE)，禁止商用。
