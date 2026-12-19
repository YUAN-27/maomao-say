# 复用调查

2026-12-19。实际请求 [参考站](https://woai.chocho.cc/) 的公开页面，读取到上传、拖放、点选气泡样式、编辑台词、播放试听和保存流程，以及双气泡轮流说话的介绍。浏览器加载超时，未实际操作参考站的导出。仅借鉴交互，不使用站点代码或资源。GitHub、npm 检索 animalese、speech bubble、Konva editor 与对话视频编辑器。未找到可直接提供中文逐字语音、气泡变换及离线视频三者的完整工程。

表中日期为 GitHub pushed_at（包含非发布变更），体积是 npm 解包体积而非首屏传输量。抽查各仓库 README、示例或应用入口、实现及许可证。

| 候选 | 许可证 / 最近推送 | 复用结论和适配点 |
|---|---|---|
| [moeru-ai](https://github.com/moeru-ai/animalese-js) | MIT / 2026-10-07 | 试读 playground 的 speech.ts、core、planSpeech 与中文 manifest。支持拼音、音高语速、标记、WAV 和自制音库，但 npm 无 animalese 包，需接入 workspace。zh-nova 单个 WAV 5.38 MB，来自外部 TTS，未单独确认音库再分发权，不捆绑。 |
| [stefanlegg](https://github.com/stefanlegg/animalese-web) | MIT / 2026-03-24 | demo/main.ts 实时播放可逐字回调，text-processor 按 A–Z 索引。要增加中文映射及离线通路。 |
| [equalo](https://github.com/equalo-official/animalese-generator) | MIT / 2023-01-10 | animalese.py 用 pydub 拼接样本，可选 pitch 与文件输出，需 Python，无浏览器时间轴。 |
| [brsgr](https://github.com/brsgr/animalese-generator) | 无独立 LICENSE / 2025-10-10 | main.js 和 AnimalesePlayer 适合录制字母、自定义音色。README 只声明个人和教育用途，未取用。 |
| [gibberish-voice](https://github.com/nclmasiero/gibberish-voice) | MIT / npm 0.1.0，2026-11-10 | 采用。169 KB，无运行依赖。text.ts 对汉字按字符生成音节，plan 给出 charTimes、停顿与音高变化，synth 可用 OfflineAudioContext。统一全角标点，固定 seed。无采样音源接口。内部 plan 不是公开入口，锁版本并测试。 |
| [vue-fabric-editor](https://github.com/ikuaitu/vue-fabric-editor) | MIT / 2026-12-02 | 完整编辑器含图层、历史和素材管理。home 视图绑定 Fabric 5.3、素材与业务面板，重用仍需替换播放、对象与导出模式。 |
| [Fabric](https://github.com/fabricjs/fabric.js) | MIT / 2026-12-18 | croppingControls 示例可复用，7.4.0 解包约 22 MB，和上述编辑器不在同一主版本。 |
| [Konva](https://github.com/konvajs/konva) | MIT / 2026-12-09 | 采用。10.14.0 约 1.96 MB。直接用 Image、Text、Group、Transformer、图层与事件，按 Label/Tag 思路组合可更换外观。VueUse 提供历史。 |
| [Mediabunny](https://github.com/Vanilagy/mediabunny) | MPL-2.0 / 2026-12-16 | 采用。解包 12 MB，按需加载。参考 live-recording、media-source 和 writing media files，改为显式时间戳逐帧送入 WebCodecs，配离线 PCM。 |
| [ffmpeg.wasm](https://github.com/ffmpegwasm/ffmpeg.wasm) | 封装 MIT / 2026-12-19 | classes.ts 与 Angular 示例依赖另载 core，单线程 core 包约 64.7 MB，编码器授权须另核。暂不引入。 |

补充比较了 npm animalese-tts、Turnix Konva Editor（React 多幻灯片）、TurboWarp Bubble（Scratch 扩展），未见直接匹配此工作流的接口。MediaRecorder 需要实时流，不用作离线导出。UI 用原生表单、Vue、Lucide，特效按时间取值，避免第二套播放时钟。自行编写的部分限于项目模型、气泡造型和布局、参数面板、片段排列和预览/导出衔接。
