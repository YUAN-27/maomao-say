# 猫猫说 · Android 本地版

**手机安装 [Kitten.apk](android/Kitten.apk) 即可，Android 10 及以上。** 在文件管理器中点开 APK，按系统提示安装。无需 Node、电脑、联网、登录或额外下载语音包。

打开后点输入框，换成想说的话。回车换一段，点 **播放预览** 检查，再点 **导出视频**。成片保存在系统相册的 `Movies/猫猫说` 下。默认背景为模糊小猫，点右上角 **素材** 可分别上传 **小猫人物照片（支持本地离线抠图/透明 PNG）** 与 **背景图片**（自动按 EXIF 方向矫正），二者与气泡处于独立图层。如果把自带透明底的 PNG 放进 `android/assets/chars/`，会自动出现在「选择预设小猫」菜单中。

- 直接在预览窗按命中图层操作（优先级：气泡 → 小猫人物 → 背景），拖动移动、双指缩放大小（气泡 `0.65×–1.5×`、小猫 `0.3×–2.4×`、背景 `1×–3×`）。点 **翻转** 可将气泡尾巴左右镜像，在 **素材** 菜单中可翻转或清除小猫人物。长句子会自动缩小字号避免溢出。不同位置的台词可用「添加气泡」，选下面的编号编辑。按编号依次出现，同一时间显示一个气泡。删除后 5 秒内可点击提示撤销。
- 句号、问号、感叹号、分号和换行会换段。长段每 16 个字自动分页。每个气泡最多 240 个 UTF-16 单元，最多 12 个气泡，成片最长 60 秒。空段跳过。
- 支持导出两种格式与多画幅比例（`1:1`、`4:3`、`3:4`、`16:9`、`9:16`）：点击 **导出** 可选择 **MP4 视频**（30 FPS、H.264 + 单声道 AAC，保存至 `Movies/猫猫说`）或 **GIF 动图**（12 FPS、256 色自适应调色板、无限循环，保存至 `Pictures/猫猫说`）。导出后会自动生成本地模板记录，主界面向下滑动即可看到 **历史生成**，点击卡片丝滑回到编辑区继续修改，长按可删除记录。导出时保持应用在前台。
- 声音风格是含糊、软糯、短促可爱的小动物拟人声（类似动物森友会 Animalese）。参考 `moeru-ai/animalese-js`（MIT）的假名化音节简化思路，在保留中文四声、轻声和常见变调趋势的前提下，将拼音映射为 430 个简化开音节 CV 单元，弱化辅音起音与鼻音韵尾，并支持 `？` / `！` / `…` 句末语调变化、轻微自然抖动及 **软萌小猫 / 奶音更重 / 呆萌低音** 三档音色切换。未复用原视频音轨，也不提供真人声音克隆。
- 样片的空白气泡来自用户提供的视频首帧。底图是用内置 imagegen 补去白气泡后的画面，局部细节与原片有差异。见 [素材说明和提示词](docs/kitten-art.md)。
- 预设素材仅用于这次用户提供素材的项目。普通话声库由 Chen Wang 的 CC BY-SA 录音加工而来。公开分享成片或再分发前请核对原片素材权限和声库许可，保留署名及相同方式共享声明。详见 [素材和许可证](android/assets/CREDITS.txt)。

## Android 构建

工程入口是 `android/`，纯 Java 和 Android SDK。编译使用 JDK 21、Android SDK Platform 34、Build Tools 36.1.0、PowerShell 7.4+。预处理后的音节和拼音表已包含在源码里，可离线构建。

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:ANDROID_HOME = 'D:\MigratedFromC\AndroidSdk'
./android/build.ps1
```

按实际 SDK 路径设置环境变量。脚本依次调用 aapt2、javac、D8、zipalign 和 apksigner，生成 `android/Kitten.apk`。第一次运行在 `android/build` 内生成本地签名材料。保管好签名材料，勿提交或公开，覆盖更新时需要同一签名。源码包不含私钥。

## 实现与测试

- [Speech.java](android/src/cc/puff/kitten/Speech.java) 根据真实 PCM 长度设置每个字的开始采样点。预览读 AudioTrack 播放头，导出按帧号折算采样点，两者都走 [Picture.java](android/src/cc/puff/kitten/Picture.java) 的 Android Canvas 和 StaticLayout。
- [Exporter.java](android/src/cc/puff/kitten/Exporter.java) 在后台线程用 MediaCodec、EGL、MediaMuxer 离线编码。通过 MediaStore 发布成片，不需要读取相册或网络权限。
- [测试记录](docs/android-tests.md) 和 [Android 依赖清单](docs/android-reuse.md) 包含验证步骤和语音数据来源。

此前的 Vue 原型和 [初期调研](docs/research.md) 单独保留在工作区，不参与 APK 编译。Android 交付包只包含本地主线。
