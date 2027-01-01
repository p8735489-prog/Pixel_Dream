<div align="center">

<img src="docs/icon.png" width="128" alt="Pixel Dream">

# Pixel Dream

**Android 端侧 AI 绘画，支持高通骁龙 NPU 加速**

*也支持 CPU / GPU 推理。提示词与作品不离开设备。*

<a href="README.zh-CN.md"><img src="https://img.shields.io/badge/%E7%AE%80%E4%BD%93%E4%B8%AD%E6%96%87-4b5aa0?style=for-the-badge" alt="简体中文"></a> <a href="README.md"><img src="https://img.shields.io/badge/English-9aa3c7?style=for-the-badge" alt="English"></a> <a href="README.ja.md"><img src="https://img.shields.io/badge/%E6%97%A5%E6%9C%AC%E8%AA%9E-9aa3c7?style=for-the-badge" alt="日本語"></a> <a href="README.ru.md"><img src="https://img.shields.io/badge/%D0%A0%D1%83%D1%81%D1%81%D0%BA%D0%B8%D0%B9-9aa3c7?style=for-the-badge" alt="Русский"></a> <a href="README.ko.md"><img src="https://img.shields.io/badge/%ED%95%9C%EA%B5%AD%EC%96%B4-9aa3c7?style=for-the-badge" alt="한국어"></a>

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

## 特色详解

### 出图与编辑

支持局部重绘涂抹、向四周扩图、图生图强度调节、Hi-res 修复与 4 倍超分。步数、CFG、尺寸、采样器、调度器、种子与变化种子均可调整，并可批量生成。

### 开源商店

直接搜索抱抱脸仓库，可在镜像与源站之间切换。结果锁定为本机支持的 safetensors 模型，下载前读取文件头审核；仓库有图片时显示模型页图片。同时支持搜索与下载 DiT LoRA。

### LoRA 预设

像手机文件夹一样把多个 LoRA 打包：固定各自权重、设定名称与封面、附加固定提示词，点一下即可启用。常用 LoRA 可置顶并写备注。

### 图库

按日期浏览作品，查看完整生成参数，一键继续创作、保存到相册或分享。

## 模型支持

| 类型 | 运行方式 | 说明 |
|---|---|---|
| SD 1.5 | NPU / CPU | 支持图生图与局部重绘 |
| SDXL | NPU / MNN | 1024 画布 |
| Anima、Iris | DiT 引擎 | 开源商店下载后在本机转换 |
| FLUX、Z-Image、Krea 2、Qwen Image、MOSS 等 | DiT 引擎 | 官方商店下载，可用项随芯片与内存而定 |

## 为什么用 Material 3 Expressive

出图需要的控件很多（模型、提示词、步数、CFG、采样器、LoRA），手机屏幕很小。选择 M3E 是因为：

- **靠形状和颜色分层，而不是靠线框。** 填充色块和胶囊形控件不需要描边小框，画面始终是主角。
- **触控优先。** 大点击区域和清晰的选中状态，让密集的参数单手可用。
- **动画有指向性。** 弹性动画交代面板和图片从哪里来。
- **跟随系统。** 动态取色随壁纸变化，深浅色一致。
- **原生、易维护。** 它是 Android 当前的设计语言，随 Jetpack Compose 提供，无障碍行为完整。

喜欢通透效果可以在外观中切换 liquid glass 主题。

## 工作方式

1. **获取模型**：内置商店、开源商店、zip 文件或从其他应用导入。开源商店的 DiT 模型在手机上转换。
2. **引擎推理**：支持的高通芯片走 NPU，导入的 MNN 模型走 CPU / GPU；DiT 模型使用单独下载一次的引擎包。
3. **记录每张图**：提示词、种子、采样器、尺寸和 LoRA 权重都会保存，可在大图页一键复制，或在此基础上继续创作。

## 画质与内存选项

都在「设置 → 高级」，仅对 DiT 模型生效。

| 选项 | 做法 | 副作用 |
|---|---|---|
| 极速模式 | INT8、跳步加速（Anima、MOSS）、8 个 CPU 线程 | 画面略软、发热增加 |
| 画质优先模式 | 用 16 位运算代替 INT8，停用跳步加速 | 变慢、发热增加。无法补回 Q4 / Q8 权重量化；8s Gen 3 / 8s Gen 4 仍用 INT8 |
| 内存映射加载（实验） | 权重按需从存储读取 | 可能变慢；NPU 侧的权重省不了多少 |

## 设备要求

- Android 12 及以上，arm64
- NPU：SD 1.5 需骁龙 888 及以上，SDXL 需 8 Gen 3 及以上
- 其他芯片可导入 CPU / GPU（MNN）格式模型

## 上手

1. 在 Releases 下载 APK 并安装
2. 按引导选择语言与下载源
3. 在「商店」下载模型，返回首页输入提示词并生成

## 常见问题

### 生成失败怎么办

在弹窗中分享日志，或到 设置 → 高级 导出。分享前请自行检查内容。

### 下载很慢

中国大陆用户请使用 hf-mirror.com 镜像，并适当调整下载线程数。

### 能否导入已有模型

支持 Local Dream / Nightmare 格式的 zip，也可扫描其他应用的模型目录。读取私有目录需要 Shizuku。

## 隐私

推理全部在本机完成，不上传提示词与图片。联网用于下载模型、运行库以及浏览开源商店。「所有文件访问」权限仅在从其他应用导入模型时申请。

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
