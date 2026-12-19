# RTMP Streamer（Android）

把手机变成 RTMP 推流源：相机或屏幕作为画面，麦克风 / 系统声音作为音频，推到自建或第三方 RTMP 服务器（MediaMTX、SRS、B 站、抖音等）。

界面用 Jetpack Compose + Material 3 编写，支持深色 / 浅色 / 跟随系统主题。
界面支持中文 / English，默认中文；Android 13 及以上通过系统的应用语言设置切换。

## 功能

- **视频源**：后置相机 / 前置相机 / 屏幕录制，直播开始前选择（直播中锁定，避免编码器重配导致断流）
- **地址记忆**：用过的地址与密钥成对记住（最多 8 条），在地址框右侧下拉里一键回填、可单条删除；下拉最顶常驻一条 `rtmp://`，点它就能只输主机和路径
- **画面方向**：屏幕录制的分辨率同时提供竖屏档（如 960×2100）与横屏档（如 2100×960），按要推的内容选；编码画幅在整场直播内固定
- **音频源**：内置音频（系统声音）、麦克风，可同时开启并各自调音量（0–200%），直播中可切换
- **参数**：分辨率、帧率（15/24/25/30/50/60，按设备能力过滤）、视频码率（实时可调）、采样率 / 声道 / 音频码率，全部按本机编解码器能力探测
- **防闪烁**：自动 / 50 Hz / 60 Hz（50 Hz 电网地区用 50 Hz + 25/50 fps 可避免室内灯光横纹）
- **保活**：前台服务 + WakeLock，相机与麦克风在息屏后继续推流；断线自动重连
- **纯音频模式**：关闭视频后只推 AAC，适合播客 / 后台音乐
- **实时统计**：码率、时长、丢帧数

## 使用

1. 填入 RTMP 地址与串流密钥（例如地址 `rtmp://host:1935/live`、密钥 `streamkey`）
2. 选择视频源与音频源，按需调整分辨率 / 帧率 / 码率
3. 点「开始直播」；首次使用屏幕源或内置音频时会申请投屏授权
4. 直播中可调码率、音量、音源；改分辨率 / 帧率 / 视频源需先停止直播

> 侧载安装（非应用商店）时系统会提示「未知来源 / 未验证」，属于 Android 对自签名应用的安全提醒，允许安装即可。

## 环境要求

| 项 | 版本 |
|---|---|
| Android | 6.0（API 23）及以上；**内置音频需 Android 10（API 29）+** |
| 构建 | Android Studio（支持 AGP 9.5）/ JDK 25，Gradle 与 SDK 由 wrapper 自动处理 |

## 构建

```bash
# Debug
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Release（需签名，详见 [打包与签名指南](docs/notes/01-打包与签名.md)）
cp keystore.properties.example keystore.properties   # 填写路径、密码、alias
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
#       dist/RTMP-Streamer-v<versionName>.apk（固定名，可直接分发）

# 测试与静态检查
./gradlew testDebugUnitTest lintDebug
```

`keystore.properties` 与 `*.jks` 已在 `.gitignore` 中排除，不要提交。

## 项目结构

```
app/src/main/java/com/example/rtmp/
├─ MainActivity.kt          # 权限、投屏授权、服务绑定、生命周期编排
├─ StreamViewModel.kt       # 持有 Controller，配置变更不重建
├─ StreamController.kt      # UI 门面：配置 + 能力 + 引擎转发
├─ stream/                  # 推流内核：状态机、视频/音频 pipeline、能力探测
├─ service/StreamService.kt # 前台服务、通知、WakeLock、投屏
├─ data/                    # SharedPreferences 持久化
└─ ui/                      # Compose 界面（按卡片拆分）
```

## 已知限制

- 编码固定为 H.264 + AAC（H.265 需要 Enhanced RTMP，多数平台不支持）
- 内置音频依赖 AudioPlaybackCapture，Android 10 以下自动降级为麦克风
- 屏幕源在息屏后必然中断（无画面可捕获），需要息屏推流请用相机或纯音频
- 屏幕推流每次冷启动需重新授权一次
- 界面锁定竖屏；相机按 90° 旋转输出竖屏画面；屏幕录制的画幅由分辨率档位决定，直播中不切换（投影令牌与虚拟屏绑定，重建会导致断流）

## 第三方与致谢

- 推流内核：[RootEncoder](https://github.com/pedroSG94/RootEncoder)（Apache-2.0），基于 Android MediaCodec 硬编
- 应用图标：来自 [icons8](https://icons8.com/icon/vjV6WNgc4Xwq/youtube-live)，按其免费授权需保留出处
