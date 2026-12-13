# RTMP 推流（Android）

把手机变成 RTMP 推流源：相机或屏幕作为画面，麦克风 / 系统声音作为音频，推到自建或第三方 RTMP 服务器（MediaMTX、SRS、B 站、抖音等）。

界面用 Jetpack Compose + Material 3 编写，支持深色 / 浅色 / 跟随系统主题。

<p align="center">
  <img src="docs/icon-final.png" width="220" alt="应用图标" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/splash-preview.png" width="220" alt="启动画面" />
</p>

## 功能

- **视频源**：后置相机 / 前置相机 / 屏幕录制，直播中可热切换
- **音频源**：内置音频（系统声音）、麦克风，可同时开启并各自调音量（0–200%）
- **参数**：分辨率、帧率（15/24/25/30/50/60，按设备能力过滤）、视频码率（实时可调）、采样率 / 声道 / 音频码率，全部按本机编解码器能力探测
- **防闪烁**：自动 / 50 Hz / 60 Hz（50 Hz 电网地区用 50 Hz + 25/50 fps 可避免室内灯光横纹）
- **保活**：前台服务 + WakeLock，息屏继续推流；断线自动重连
- **纯音频模式**：关闭视频后只推 AAC，适合播客 / 后台音乐
- **实时统计**：码率、时长、丢帧数，服务端可直接用 HLS 预览

## 环境要求

| 项 | 版本 |
|---|---|
| Android | 6.0（API 23）及以上；**内置音频需 Android 10（API 29）+** |
| JDK | 25（Gradle toolchain 会按 `gradle/gradle-daemon-jvm.properties` 自动下载） |
| Gradle | 9.6.0（wrapper 自带） |
| AGP / Kotlin | 9.5.0 / 2.2.10 |
| compileSdk / targetSdk | 37 |

## 构建

### 1. Debug 包（直接跑）

```bash
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### 2. Release 包（需要签名，详见 [打包与签名指南](docs/notes/01-打包与签名.md)）

```bash
cp keystore.properties.example keystore.properties   # 填入路径、密码、alias
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
#       dist/RTMP-v<versionName>.apk（固定名，可直接发给别人）
```

`keystore.properties` 与 `*.jks` 已在 `.gitignore` 中排除，**不要提交**。

### 3. 测试

```bash
./gradlew testDebugUnitTest   # 单元测试
./gradlew lintDebug           # Android Lint
```

## 项目结构

```
app/src/main/java/com/example/rtmp/
├─ MainActivity.kt          # 权限、投屏授权、服务绑定、生命周期编排
├─ StreamViewModel.kt       # 持有 Controller，配置变更不重建
├─ StreamController.kt      # UI 门面：配置 + 能力 + 引擎转发
├─ stream/
│  ├─ RtmpEngine.kt         # 推流状态机 + 重连 + 统计
│  ├─ VideoPipeline.kt      # 相机/屏幕 + H.264 + AAC
│  ├─ AudioOnlyPipeline.kt  # 纯音频推流
│  ├─ AudioRouter.kt        # 音频源组合与音量
│  ├─ StreamConfig.kt       # 配置模型 + 校验 + 码率推荐
│  ├─ StreamOptions.kt      # 设备能力 → UI 可选项
│  └─ DeviceCapabilities.kt # 相机/编码器能力探测
├─ service/StreamService.kt # 前台服务、通知、WakeLock、投屏
├─ data/                    # SharedPreferences 持久化
└─ ui/                      # Compose 界面（按卡片拆分）
```

## 技术栈

- Kotlin + Jetpack Compose（Material 3）、Coroutines / StateFlow
- [RootEncoder](https://github.com/pedroSG94/RootEncoder) 2.8.2（Apache-2.0）：编码与 RTMP 推流
- Android MediaCodec 硬编（H.264 + AAC，固定编码格式以兼容 RTMP）

## 已知限制

- 编码固定为 H.264 + AAC（H.265 需要 Enhanced RTMP，多数平台不支持）
- 内置音频依赖 AudioPlaybackCapture，Android 10 以下自动降级为麦克风
- 屏幕推流需要每次冷启动申请一次投屏授权
- 应用锁定竖屏，编码器按 90° 旋转输出

## 第三方与致谢

- 推流内核：[RootEncoder](https://github.com/pedroSG94/RootEncoder)（Apache-2.0）
- 应用图标：来自 [icons8](https://icons8.com/icon/vjV6WNgc4Xwq/youtube-live)，按其免费授权需保留出处

## License

应用代码版权归项目作者所有。第三方组件的许可见上节。
