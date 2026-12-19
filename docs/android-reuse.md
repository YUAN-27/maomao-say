# Android 复用清单

| 项目 | 来源与许可 | 用途和取舍 |
|---|---|---|
| [pinyin-pro 3.29.5](https://github.com/zh-lx/pinyin-pro) | [MIT 许可证](../android/assets/pinyin-pro.LICENSE)，npm 2026-10-10 | 构建期用词典和数字声调接口生成 25,017 行单字与词组，APK 不嵌入 JS 引擎。 |
| [audio-cmn](https://github.com/hugolpz/audio-cmn/tree/3b48e380c5eb5d23c1d3d815d52c182a812c81c8) | 2026-12-13 仓库推送，Chen Wang 的 syllabs v.2，README 标明 CC BY-SA，未注明版本 | 只取 64k/syllabs 中有声调的音节，不用 HSK 词包。处理后 1,660 个四声音节，另派生 415 个轻声短音，许可与原音节相同。 |
| [Praat / Parselmouth](https://github.com/YannickJadoul/Parselmouth) | praat-parselmouth 0.4.7，GPL；NumPy 2.5.5，BSD | 构建前在电脑上用 PSOLA 和重采样保留原始升降调，裁静音、调整时长、音量和音高，工具本身不进 APK。 |
| [Android SDK](https://developer.android.com/reference/android/media/MediaCodec) | 系统 API | 用原生控件、Canvas、StaticLayout、AudioTrack、MediaCodec、MediaMuxer 和 MediaStore，无服务器、WebView、FFmpeg 运行时或第三方 SDK。 |
| [bitmap2video](https://github.com/israel-fl/bitmap2video) | Apache-2.0，最后推送 2020-07-02 | 参考 FrameBuilder 的 Surface 编码流程。项目需和 PCM 精确对齐，直接向系统 EGL 提交时间戳，无 Kotlin 和 JitPack 依赖。 |

早期的随机音节方案不能提供与普通话字调相符的发音，故手机端改用带调录音。样片背景中的叠加声不用于新台词。

## 可选的数据再生成

仅修改语音资源时需要。以工作区根目录为起点，`android/tools/dict.mjs` 读取解包在 `.test-output/package` 的 pinyin-pro 3.29.5。运行 `node android/tools/dict.mjs` 重建词表。将上表 audio-cmn 指定版本的 64k/syllabs 放入 `.test-output/audio-cmn-master/64k/syllabs`。在已安装上述 Praat Python 绑定和 NumPy 的环境中运行 `python android/tools/bank.py`。构建 APK 时直接使用 `android/assets` 现有文件即可。
