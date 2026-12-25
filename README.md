# Pixel Dream

安卓本地 AI 绘画 App：画布式界面 + Nightmare / Local Dream 推理引擎，全程在手机上运行。

## 怎么拿到安装包
- **直接下载**：仓库的 Releases 页面里有 `PixelDream-v*.apk`，装上即可（附 `.sha256` 校验值）
- **自动发布**：每次推送到 main 都会自动编译、测试、打包并发布 Release（版本号取自 `app/build.gradle.kts`，同版本已发过则加 `-build序号`）
- **自己构建**：推送 `v*` 标签（例如 `git tag v0.4.2 && git push origin v0.4.2`），
  Actions 会编译引擎、跑测试、打包 APK 并自动发布一个 Release；也可以在 Actions → build 里手动触发
  （填标签就发 Release，不填只打包）。首次构建要编译 C++ 引擎，比较久，之后走缓存

## 手机要求
- Android 12 以上，arm64
- NPU 模型需要骁龙：SD 1.5 要 888 及以上；SDXL 要 8 Gen 3 及以上
- 其他芯片只能导入 CPU/GPU（MNN）格式模型

## 0.5.0 视频（Wan 2.2 Turbo）
- 商店「视频」分类新增 **Wan 2.2 Turbo（5B）**：文生视频；开着“图生图”并有参考图时变成图生视频（参考图作第一帧）
- 走引擎的 `/video` 接口：帧写进 NMV1 临时文件，生成完用 MediaCodec 编码成 H.264 MP4，画布内循环播放，右上角可关
- 快捷栏多了「时长」（17/33/49/81 帧）和 fps（16/24）；尺寸 832×480、480×832、640×384、384×640
- 生成中可点「暂停（散热）」让手机降温，再继续
- 顶栏保存 / 分享在视频模型下保存 MP4 到 Movies/Pixel Dream、分享视频
- **视频 LoRA**：参数页 LoRA 区对视频模型同样显示，启用的 LoRA 随 `/video` 请求发给引擎
- 仍未做：Wan Fun Control、Wan 14B、NSFW Wan、MiniMax H3 视频（需要借用其它模型零件、双专家等）
- 仓库清理：移除误提交的 Termux 家目录文件，`.gitignore` 加了私钥类规则（历史里仍有，请务必更换密钥）

## 0.4.6 渐变顶部 + 镂空底部
- 顶部仿 TagAI：全页竖向渐变背景（底色混入 surfaceVariant → 纯底色）+ 右上角主色光晕；顶栏、整页顶栏、平板侧栏全部透明，直接浮在渐变上
- 绘画页底部仿噩梦的镂空：提示词面板去掉实心底，只留一圈描边，背景透出来

## 0.4.5 排版调整
- 绘画主页排版恢复为 Draw Things 式：手机是顶栏 + 画布 + 底部提示词面板，平板是左侧导航栏 + 常驻设置面板 + 画布
- 其余页面（参数 / 工具 / 模型 / 记录 / 高级）仿 Local Dream：手机上整页推入，顶部标题 + 返回键，沿用 M3 共享轴动画；入口在顶栏左侧菜单
- 配色仍是 M3 动态取色

## 0.4.4 相册放大 + LoRA
- **相册点击放大**（参考 Local Dream）：记录页点缩略图进全屏查看，捏合缩放、拖动、重置、上一张/下一张、缩放比例与序号；右上角可「用这张继续画」「分享」「删除」
- **LoRA（DiT 模型）**：参数页新增 LoRA 区，导入 `.safetensors`、勾选启用、滑块调强度（0–2），生成时随请求发给引擎
- LoRA 仅 DiT 家族可用；SD1.5 / SDXL / Anima 的 QNN 模型仍需要 Swap 转换，暂不支持
- 视频与视频 LoRA 尚未完成

## 0.4.3 界面重做（Material 3）
- 放弃自绘的红色主题，改用纯 Material 3：Android 12+ 跟随壁纸取色（Monet），其余回退蓝色方案；圆角取 M3 推荐值
- 布局参考 Local Dream / TagAI：底部导航「生成 / 参数 / 工具 / 模型 / 记录」，平板换成侧边导航栏，设置收进右上角小按钮（高级设置页带返回键）
- 页签切换使用 M3 共享轴动画（沿用 TagAI 的 Motion 时长与缓动），生成中用 TagAI 的三点变形加载动画
- 平板的生成页右侧常驻参数面板；系统返回键依次关高级页、回首页
- 用户自导入 LoRA 仍未实现（见下方“相比 Nightmare 还缺”）：现有商店模型都不带 Swap 输入，引擎会直接拒绝

## 0.4.2 修复（都是 0.4.1 审出来的问题）
- **下载器续传会得到"全零的完整文件"（最严重）**：并发模式一开始就把 `.part` 撑到目标大小，中断后再按长度判断"下完了"，
  于是整个下载被跳过，把一个全零的壳改名成模型文件。现在进度只认每段的标记文件，全部对上了才算完成；
  没有哈希可对的模型文件额外做全零采样检查，老版本留下的坏档会被判为未完成并重下
- **下载器完成标记**：标记改用内容记录已写字节数（不再靠文件长度猜），`.part` 被重置时标记一起删，
  单线程模式有自己的标记，段请求被服务端忽略 Range（返回 200）时整文件单线程重来而不是按偏移乱写；
  成功后清理标记，不再在模型目录里留一堆 `xxx.part.<偏移>`
- **转换器编译缺口**：`tests/CoreTest.kt` 原来不在任何 Gradle 源集里，CI 也只跑 `assembleDebug`，从没被编译过。
  现在挪进 `app/src/test`，`gradle testDebugUnitTest` 每次构建都跑，并补上"转换器声明的成品大小 = 清单里的大小"、
  "清单里的转换器名字都认得"、"同一个包里文件名不许重复"三条断言
- **FLUX.1 重名文件**：清单里同时带了 T5 编码器和 z-image 的 `llm.gguf`，后下的把 T5 覆盖掉，模型跑不起来。
  已删掉多余那份，并在下载前加了重名检查
- **引擎进程强杀**：停引擎以前只有 `destroy()` + 无限期 `waitFor()`，引擎卡住时会把调用方（有时是主线程）拖死。
  现在先给 3 秒自己退出，超时就 `destroyForcibly()`；删除模型、切换内存模式、生成出错后的停引擎都挪到后台线程
- **前台服务崩溃**：`onStartCommand` 里的 `startForeground` 没有任何保护，被系统拒绝（后台启动、类型/渠道不认）时
  抛异常就是 App 崩溃。现在整段包起来，起不来就 `stopSelf()`，任务照常继续

## 0.4.1 新增（追平 Nightmare 的图像模型）
- 商店新增 10 个 DiT 模型：FLUX.1 dev、Ideogram 4 Turbo、MiniMax H3 Image、Iris 3B Turbo、Anima Turbo 1.1、Anima 2.9B、MOSS-Image SFT/4 步/Base、Fibo 2.0 Edit Turbo
- **本机转换器**：移植 Nightmare 的 safetensors→GGUF(Q8_0) 流式转换，Anima / Iris 下载源文件后在手机上转换，转完自动删源文件
- 模型自带蒸馏 LoRA（MOSS、Ideogram、Anima 2.9B）每次出图自动挂上
- FLUX.1 / H3 Image / MOSS 的专用环境变量与 Anima、Iris 的融合开关
- 尚未做：视频模型（Wan / H3 视频）、SD1.5/SDXL Swap、RMBG 抠图、ControlNet

## 0.4.0 新增
- **引擎进包**：`libstable_diffusion_core.so` 与 DiT 的 `ditlibs` 直接打进 APK，装上就能跑，不再依赖 GitHub Actions 现场编译
- **局部重绘**：画布上直接涂遮罩（笔刷大小、橡皮擦、反选、清空），生成时随图一起发给引擎
- **扩图**：四向外扩，新区域整片进遮罩，由模型补全
- **超分**：新增“工具”页，可下载 Anime 4x / Realistic 4x，或导入自己的 `.bin` / `.pth` / `.safetensors`；单独起一个只跑超分的引擎进程，不占生成内存
- **高清修复**：ultrafix 分块重绘
- **宽高比**：SDXL / Anima 可出 3:2、16:9 等非 1:1 的图
- **变体种子**：主种子 + 变体种子按强度混合
- **DiT 自定义导入**：选家族后导入自己的 DiT 包，不再直接报错
- **新模型**：AbsoluteReality Inpaint（9 通道 inpaint UNet，局部重绘效果最好）

## 0.3.0
- 模型商店：搜索、按家族筛选、只看本机能跑的、已安装区、下载进度
- NPU 运行库状态卡：告诉你本机要不要这些文件、缺多少，可提前下载或删除
- 高级设置：内存模式、预览间隔、自动存相册、生成后释放内存、镜像、存储统计、引擎日志
- 排版：四个页签（项目/设置/商店/高级），点顶栏模型名直达商店，画布空状态提示

## 0.2.0 内容（全部待真机验证）
- 模型：SD 1.5 ×5、SDXL ×10、Anima ×9（NPU），DiT ×10（FLUX.2 Klein 4B/9B、Z-Image Turbo、NitroFusion 2、Krea 2、FLUX.3 Klein、MOSS-Image Turbo、Fibo 2.0 Dev、Qwen Image 2.1 / Turbo）
- DiT 仅支持文生图；需要芯片表内的骁龙（8 Gen 2 及以上，部分 8 Gen 3 起），8s Gen 3 / 8s Gen 4 暂不支持
- 小功能：参数快捷栏（步数/CFG 可手动输入）、按模型记忆参数、实时预览、沿用种子、点历史作品套回参数

## 相比 Nightmare 还缺
- 模型：FLUX.1 dev、Ideogram 4、Iris、Anima DiT 版、MOSS-Image 其它版本、MiniMax H3 Image、改图类模型、SD/SDXL Swap、全部视频模型
- 功能：LoRA、ControlNet、IP-Adapter、节点图
  - 这三项都依赖 npuforge 的 **Swap** 转换模型（模型目录里带 `lora_targets.json` / `swap_features.json` / `ip_targets.json`），
    现有商店里的 xororz sd-qnn / sdxl-qnn / anima 都没有这些输入，引擎会直接拒绝；
    LoRA 还需要把 `.safetensors` 按模板打包成 `<input>.raw`，IP-Adapter 另需 1.2GB 的 ONNX 图像编码器。

## 目录
- `app/.../core`  纯 Kotlin 逻辑（模型清单、芯片判断、协议），`app/src/test/.../CoreTest.kt` 覆盖（`gradle testDebugUnitTest`）
- `app/.../engine` 下载、模型管理、引擎进程、接口调用
- `app/.../ui`    界面
- `upstream.lock` 引擎版本

## 许可证
CC BY-NC 4.0，不可商用。见 LICENSE 与 NOTICE。

## 签名（Pixel_Dream_Shirakawa）
密钥库不放仓库。本机生成一次：
```
keytool -genkeypair -v -keystore pixel_dream.jks -alias Pixel_Dream_Shirakawa -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 pixel_dream.jks     # 把输出填进下面的 Secret
```
在仓库 Settings → Secrets and variables → Actions 添加：`PD_KEYSTORE_BASE64`、`PD_STORE_PASSWORD`、`PD_KEY_ALIAS`（填 `Pixel_Dream_Shirakawa`）、`PD_KEY_PASSWORD`。
没配置时 CI 退回 debug 签名并给出警告。**签名一旦发布就不要再换**，否则新版无法覆盖安装。

## 图标
经 [icons-d2](https://github.com/godwin159/icons-d2)：Pixelarticons © Gerrit Halfmann（MIT）、Solar © 480 Design（[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)，有改动）、withicons Sticker © Evergrow（MIT）。完整声明见 ICON_LICENSES.md。

## 字体
内置 [缝合像素字体](https://github.com/TakWolf/fusion-pixel-font) 和 [思源宋体](https://github.com/adobe-fonts/source-han-serif)，均为 SIL OFL 1.1，许可见 licenses/。
