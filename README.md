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

## 上手

1. 从 Releases 下载 `PixelDream-v*.apk` 安装，附带的 `.sha256` 用于校验。
2. 首次启动依次选择界面风格、语言、下载源与线程数，骁龙机型可顺带下载高通运行库。
3. 在底部「商店」下载一个模型，回到首页写提示词，点「生成」。

## 界面

| 区域 | 内容 |
|---|---|
| 顶部 | 模型切换、图库、工具、更多（新画布、导入、保存、分享） |
| 画布 | 生成结果与局部重绘涂抹 |
| 参数面板 | 正反向提示词、步数、CFG、尺寸、采样器、种子、重绘强度 |
| 底栏 | 模型、商店、设置（出图、外观、高级） |

## 模型

| 类型 | 运行方式 | 说明 |
|---|---|---|
| SD 1.5 | NPU / CPU | 支持图生图与局部重绘 |
| SDXL | NPU / MNN | 1024 画布 |
| Anima | NPU | 二次元风格，低步数 |
| FLUX.2 Klein、Z-Image、Krea 2、Qwen Image 等 | DiT 引擎 | 支持 LoRA |
| Wan 2.2 Turbo | DiT 引擎 | 文生视频、图生视频 |

### 导入已有模型

- 本地 zip：Local Dream / Nightmare 打包格式。
- 从其他应用导入：扫描模型目录并自动识别是否支持。读取其他应用的 `Android/data` 需要 Shizuku。公共目录可选择直接使用或复制。

## Shizuku

部分功能需要 ADB 级权限，通过 [Shizuku](https://github.com/RikkaApps/Shizuku) 授予，仅在点击对应功能时使用：

- 读取其他应用私有目录中的模型与 LoRA
- 将本应用加入后台白名单
- 开启系统游戏模式（效果取决于厂商实现）

## 局域网接口

在 设置 → 高级 → 后端接口 开启，端口 3737，默认关闭，监听时显示通知。请求须带 `Authorization: Bearer <令牌>`。

```
GET  /v1/status
GET  /v1/models
POST /v1/generate   {"prompt": "...", "negative": "...", "steps": 8, "cfg": 1.0, "seed": 1, "model": "..."}
```

`/v1/generate` 返回 PNG。接口为明文 HTTP，仅在可信网络中开启。

## 排查问题

生成失败时，在弹窗点「分享日志」，或到 设置 → 高级 导出日志。日志含机型、芯片、生成参数与引擎输出，分享前请自行检查。

## 隐私

推理在本机完成。联网只用于下载模型与运行库。「所有文件访问」权限仅在从其他应用导入模型时申请。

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
- 字体：[Google Sans Flex](https://github.com/googlefonts/googlesans-flex)（SIL OFL 1.1）
- 图标：[Material Symbols](https://github.com/google/material-design-icons)（Apache-2.0）
- 字体：[缝合像素字体](https://github.com/TakWolf/fusion-pixel-font)、[思源宋体](https://github.com/adobe-fonts/source-han-serif)（SIL OFL 1.1，见 licenses/）

## 许可证

[CC BY-NC 4.0](LICENSE)，禁止商用。
