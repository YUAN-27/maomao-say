# Android 版验收记录

Windows 11、JDK 21.0.8、SDK Build Tools 36.1.0、Android 14 AOSP x86_64 模拟器，屏幕 720×1520。手机主线的样片均由 Android 端导出。没有用实物手机测试。

## 验证结果

| 验证项 | 实测结果 |
|---|---|
| `android/build.ps1` 和 apksigner | 退出码 0，v3 验签成功，APK 12,714,843 字节 |
| APK 安装和冷启动 | adb install 成功，am start -W 返回 Status: ok，冷启动 1,083 ms。启动后一次采样 TOTAL PSS 45,798 KB。未测峰值 |
| JVM 测试 | PASS。逐字前一采样点和当前采样点、换段、三声变调、自定义台词、气泡切换、长句分页 |
| Android instrumentation | PASS。加载猫图声库，播放头前进，改台词，添加、移动、删除气泡，两次写入系统相册 |
| [原句样片](../samples/kitten.mp4) | 720×720 H.264，30 FPS，203 帧，6.766667 秒。24 kHz AAC，6.741333 秒。原视频 576×576、203 帧 |
| [自定义样片](../samples/custom.mp4) | 两气泡、三段话，148 帧，4.933333 秒。AAC 4.906667 秒 |
| [界面截图](../samples/editor.png) | 编辑界面和抽帧画面已检查。视频无编辑控件 |

测试中曾测得 Android 软件 AAC 编码器引入 2,048 个采样点前导延迟。补偿后用 FFmpeg 解码 WAV，以预览 PCM 在四个段首附近各取 6,000 个采样点，与 AAC 解码结果做互相关。四个窗口的峰值延迟均为 0 个采样点。逐字画面按 30 FPS 取样，显示受约 33 毫秒帧间隔约束。这项结果只代表测试设备，其他系统编码器可能有差异。

另一次调整新增气泡默认位置后，旧测试错误地比较固定坐标，已改成比较实际拖动位移并重跑通过。该轮 adb 命令退出码 0，原始 instrumentation 结果如下。

```text
adb -s emulator-5584 shell am instrument -w cc.puff.kitten/.AppCheck
INSTRUMENTATION_RESULT: error=java.lang.AssertionError: drag
    at cc.puff.kitten.AppCheck.check(AppCheck.java:13)
    at cc.puff.kitten.AppCheck.onStart(AppCheck.java:46)
    at android.app.Instrumentation$InstrumentationThread.run(Instrumentation.java:2402)
INSTRUMENTATION_CODE: 0
```

## 复现

在工程根目录使用 PowerShell，先按 README 设置 JDK、SDK 环境变量。

```powershell
New-Item -ItemType Directory -Force .test-output/jvm | Out-Null
& "$env:JAVA_HOME/bin/javac.exe" -encoding UTF-8 --release 11 -d .test-output/jvm android/src/cc/puff/kitten/Speech.java android/test/SpeechTest.java
& "$env:JAVA_HOME/bin/java.exe" '-Dstdout.encoding=UTF-8' -cp .test-output/jvm cc.puff.kitten.SpeechTest
./android/build.ps1
```

如需复现设备测试，在单独的空白 Android 模拟器中运行。测试版使用相同包名，**会替换该模拟器中的草稿，并生成两个 MP4**。不要在日常使用的设备上运行测试版。

```powershell
./android/build.ps1 -Smoke
$adb = "$env:ANDROID_HOME/platform-tools/adb.exe"
& $adb -e install -r android/build/smoke/smoke.apk
& $adb -e shell am instrument -w cc.puff.kitten/.AppCheck
```

成功标志为 `INSTRUMENTATION_RESULT: status=PASS` 和 `INSTRUMENTATION_CODE: -1`。正式 APK 不含 AppCheck。
