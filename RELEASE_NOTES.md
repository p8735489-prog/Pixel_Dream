## 0.6.1：对齐 Local Dream 的 M3 设计取舍

- **形状**：改为 8 / 12 / 16 / 20 / 28（Expressive 整体抬高一档），按组件角色取用：卡片 20、输入与菜单 12、芯片 8、弹窗/大面板/主按钮 28。
- **字阶**：自定义 Typography——Display/Headline 用 Bold/SemiBold，Title/Body/Label 保持安静，只有 labelLarge 用 SemiBold；全部是 sp，跟随系统字体缩放。
- **页面骨架**：除绘画首页外，项目/工具/商店/设置/高级改用 `LargeTopAppBar`（下滑折叠）；卡片统一为 `ElevatedCard`；商店每个模型一张卡片，当前使用的用 secondaryContainer。
- **加载**：忙碌面板改用 Expressive 的 `LoadingIndicator`。
- **空状态**：相册空状态改为卡片（图标 + 标题 + 说明）。
- **外观设置**（高级页）：动态取色开关、深色模式（跟随系统/浅色/深色），手动切换时同步状态栏/导航栏图标明暗。

> 设计参考 Local Dream（CC BY-NC 4.0，https://github.com/xororz/localdream 的作者 xororz）。仅参考其设计取舍，代码为自行实现。

## 0.6.0：Material 3 Expressive 化

- **主题**：改用 `MaterialExpressiveTheme` + Expressive `MotionScheme`；回退配色补全所有颜色角色（含 surfaceContainer 五级），不再混入基线紫色；形状换回 M3 官方刻度 4/8/12/16/28，大小由组件角色决定，不再全部大圆角。Monet 动态取色保持。
- **层级**：卡片统一 surfaceContainer + large 圆角，嵌套控件用 surfaceContainerHigh；顶栏随滚动过渡到 surfaceContainer；导航栏/侧栏用默认容器色；画布边框、面板描边改用 outlineVariant。
- **文字**：标题 titleMedium 加重，辅助文字 bodyMedium + onSurfaceVariant，分组小标题 labelLarge + 主色。
- **按钮与点击区域**：生成按钮改为 56dp 的 Expressive 主操作按钮，按下圆角形变（28→12dp），颜色用 onPrimary / errorContainer（修复深色取色下白字配浅底）；图标按钮恢复 48dp 触控区域；固定高度改为最小高度，适配系统字体放大；开关行整行可点。
- **商店**：Expressive 分段列表（行距 2dp、两端大圆角、相邻小圆角）；当前使用的模型用 secondaryContainer；操作按钮分强弱（下载/使用=Tonal，暂停=Outlined，删除=error 文字）；下载进度用波浪进度条；运行库卡片需要操作时用 primaryContainer 强调。
- **动效**：按压、进场、页面切换、尺寸变化全部改用 MotionScheme 的空间弹簧（位置/大小）与效果弹簧（透明度，不回弹）。
- 重复的“新画布”按钮从提示词面板移除（顶栏左侧已有），功能不变。

## CI 签名与发布加固

- Secrets 改名为 `SIGNING_KEY`（keystore 的 base64）、`KEY_ALIAS`、`KEY_STORE_PASSWORD`、`KEY_PASSWORD`；旧的 `PD_*` 名字仍兼容。别名仍是 `Pixel_Dream_Shirakawa`，签名身份不变。
- 发布的是 **Release APK**，用 `apksigner verify` 校验，若发现是 debug 证书则拒绝发布；证书 SHA-256 写入构建摘要。
- 缺 Secrets 时发布流程直接失败，不再悄悄退回 debug 签名。
- PR 与非 main 分支只编译测试：不读取 Secrets、不签名、不发布；密钥库文件用完即删，日志不输出密钥/密码/base64。

## 0.5.2：改用 Now in Android 的排版

- **自适应导航**：手机底部 NavigationBar（绘画 / 项目 / 工具 / 商店 / 设置，选中换实心图标），平板左侧 NavigationRail；不再用 0.5.1 的胶囊底栏和折叠顶栏。
- **透明居中顶栏**：绘画页标题是当前模型（点开去商店），左侧新画布，右侧导入图片和溢出菜单（保存 / 分享 / 高级）；「高级」成为独立页面。
- **渐变只给绘画页**，其余页面纯色底，和 NiA 的 For You 一致。
- **平板绘画页**：画布 + 右侧常驻设置面板（类似 NiA 的列表-详情）。
- 0.5.1 加入的动画（波浪进度条、按压回弹、逐项上浮等）全部保留。

## 0.5.1：搬运 TagAI 的动画与排版

- **动画系统**：波浪进度条（Motion.Progress 缓动）、按压回弹 `pressScale`（生成按钮、相册缩略图）、列表逐项上浮 `softEnter`（相册、商店）、卡片 `enterRise` + `animateContentSize` 弹性展开、内容顶部渐隐 `fadeTopEdge`、面板左右切换滑动。参数与 TagAI 一致。
- **排版**：手机端二级页面改为 TagAI 样式：MediumTopAppBar（下滑折叠）、卡片圆角 20、底部滑动胶囊导航（弹簧滑动、可横向拖动切换、图标弹跳）。绘画主页保持不变。
- **依赖**：Kotlin 2.1.20、Compose BOM 2025.10.00、material3 1.5.0-alpha10（波浪进度条需要），与 TagAI 同款。

Pixel Dream 第一个公开版本。

安卓本地 AI 绘画 App：画布式界面 + Nightmare / Local Dream 推理引擎，全程在手机上运行，不联网。

## 修复（相对 0.4.1 审出的六个问题）

- **下载器续传会得到「全零的完整文件」（最严重）**：并发模式一开始就把 `.part` 撑到目标大小，中断后再按长度判断「下完了」，于是整个下载被跳过，把一个全零的壳改名成模型文件，模型直接坏掉。现在进度只认每段的标记文件，全部对上了才算完成；没有哈希可对的模型文件额外做全零采样检查，老版本留下的坏档会被判为未完成并重下。
- **下载器完成标记**：标记改用内容记录已写字节数（不再靠文件长度猜），`.part` 被重置时标记一起删，单线程模式有自己的标记，段请求被服务端忽略 Range（返回 200）时整文件单线程重来而不是按偏移乱写，每段读满即停不越界，成功后清理标记。
- **转换器编译缺口**：转换器源码本身没问题，缺口在测试文件不属于任何 Gradle 源集、CI 也从不编译它。测试已挪进 `app/src/test`，CI 增加 `testDebugUnitTest`，并补上「转换器声明大小 == 清单大小」等断言。
- **FLUX.1 重名文件**：清单里两个 `llm.gguf`（T5 编码器 + 抄自 Z-Image 的 Qwen），后下的会把 T5 覆盖掉。已删掉多余那份，下载前加重名检查。
- **引擎进程强杀**：`destroy()` 后无限期 `waitFor()`，调用方又常在主线程，会卡死 / ANR。改为先给 3 秒，超时 `destroyForcibly()`；主线程上的停引擎全部挪到 IO 线程。
- **前台服务崩溃**：`onStartCommand` 里裸调 `startForeground`，被系统拒绝时抛异常即崩溃。整段加了保护，起不来就 `stopSelf()`，任务照常继续。

## 安装

下载 `PixelDream-v0.4.2.apk` 直接安装（arm64，Android 12 及以上）。校验值见同名 `.sha256` 文件。

## 手机要求

- Android 12 以上，arm64
- NPU 模型需要骁龙：SD 1.5 要 888 及以上；SDXL 要 8 Gen 3 及以上
- 其他芯片只能导入 CPU/GPU（MNN）格式模型

## 已知待确认

- FLUX.1 的 `tokenizer.json` 仍指向 Z-Image 的 Qwen 分词器（T5 换了但分词器没动），引擎的 flux1 路径读哪个分词器需要真机确认。
- `SafetensorsGguf.plan()`、`convertStream`、`Fp8Widen`、`AnimaGguf.converts` 目前都没有调用方——导入自己的 DiT 包时不会做转换，只是原样拷贝。

## 0.4.3
- 界面整体改为 Material 3（动态取色、底部导航、共享轴动画），见 README。

## 0.4.4
- 记录页点击放大；DiT 模型支持导入并启用 LoRA。

## 0.4.5
- 绘画主页排版恢复；其余页面改为 Local Dream 式整页。

## 0.4.6
- 顶部渐变背景（TagAI 风格）；绘画页底部面板镂空（噩梦风格）。

## 0.5.0
- 新增 Wan 2.2 Turbo 文生/图生视频，视频 LoRA，暂停散热。
