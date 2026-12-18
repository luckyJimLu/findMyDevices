# AGENTS.md — FindMyDevices AI 编码代理规范

## 1. 项目简介与当前阶段

**FindMyDevices** 是一个基于 Android 11+（Android 12+ 与 Google Pixel 优先）的纯离线近场 BLE 寻物应用，结合 BLE RSSI 卡尔曼滤波、手机旋转矢量姿态融合、12 扇区空间热度定向与实时 PCM 蜂鸣/近场震动，帮助用户定位无屏幕、无 GPS 的近场 BLE 设备（首版针对 Fitbit Air）。

> **当前阶段：M0–M4 核心功能与雷达 UI 已完成（下一阶段：M5 真机实测与参数标定）**  
> 已完成 `:core:finder`（纯 JVM 算法、设备匹配与 `TrackerEngine`）、`:app`（BLE/传感器/AudioTrack/DataStore 适配器）与 Jetpack Compose 雷达交互界面。下一步请基于 Pixel 与目标 BLE 设备开展 M5 真机实测与参数标定，并将结果记录到 `docs/calibration/`。

---

## 2. 上下文按需加载地图

不要一次性通读长篇参考文档，按当前任务按需加载：

| 文档 | 何时读取 | 优先级与说明 |
|---|---|---|
| [DESIGN.md](DESIGN.md) | 每次开发前必读 | **单一真相源**（架构、接口、公式、状态机、阈值） |
| [docs/specs/design-and-development.md](docs/specs/design-and-development.md) | 需要底层参考代码片段或算法推导细节时 | 历史 v1.0 详设参考；与 `DESIGN.md` 冲突时以 `DESIGN.md` 为准 |
| [docs/plans/README.md](docs/plans/README.md) | 开始 `M0`–`M5` 某阶段开发前 | 查阅或落盘分步实施计划 |
| [docs/adr/README.md](docs/adr/README.md) | 修改模块划分、DI 方案、扫描策略等架构决策时 | 查阅已有决策或补录新 ADR |
| [docs/calibration/README.md](docs/calibration/README.md) | 调整 RSSI 滤波、距离指数或近场阈值时 | 查阅实机测量数据并记录标定结果 |

---

## 3. 推荐项目结构与架构铁律

采用**轻量双模块结构**，依赖方向严格单向：`:app -> :core:finder`。

```text
findMyDevices/
├── AGENTS.md                         # 本文件：AI 编码规范与门禁
├── DESIGN.md                         # 精炼设计基线（单一真相源）
├── README.md                         # 项目说明、推荐结构与环境指引
├── docs/
│   ├── specs/                        # 完整详细设计（历史参考）
│   ├── plans/                        # M0~M5 实施计划
│   ├── adr/                          # 架构决策记录
│   └── calibration/                  # Pixel 实机校准记录
├── gradle/
│   └── libs.versions.toml            # 唯一依赖版本源，禁止在模块脚本散写版本号
├── scripts/
│   └── verify.sh                     # M0 起提供的统一验证脚本
├── core/finder/                      # 纯 JVM Kotlin 模块（kotlin("jvm")）
│   └── src/
│       ├── main/kotlin/com/findmydevices/core/
│       │   ├── model/                # DeviceProfile, FinderConfig, FinderResult, FinderState 等
│       │   ├── profile/              # DeviceMatcher, DeviceProfiles（含 Fitbit 预设）
│       │   ├── algorithm/            # BleDirectionFinder（Kalman + 12 扇区 + 距离）
│       │   ├── state/                # TrackerEngine（三级预锁定、缓存排序、状态协调）
│       │   └── port/                 # Clock, BleScanner, YawSource, FeedbackEngine, DeviceStorage 等接口
│       └── test/kotlin/...           # 秒级 JVM 单元测试（Fake Ports + 虚拟时钟）
└── app/                              # Android + Jetpack Compose 应用模块
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   └── java/com/findmydevices/
        │       ├── MainActivity.kt
        │       ├── di/               # AppContainer（手动依赖装配）
        │       ├── bluetooth/        # AndroidBleScanner, SystemBluetoothHistoryHelper
        │       ├── sensor/           # SensorYawProvider
        │       ├── feedback/         # ProximityBeeper (AudioTrack + Vibrator)
        │       ├── data/             # DataStoreDeviceStorage
        │       └── ui/               # TrackerViewModel, TrackerHostScreen, DeviceRadarScreen, DeviceSelectionDialog
        ├── test/                     # :app JVM 单元测试（ViewModel / 权限状态）
        └── androidTest/              # Compose UI / DataStore 仪器测试
```

### 架构硬约束

1. **纯 JVM 边界隔离**：`:core:finder` 严禁引入任何 `android.*`、`androidx.*` 或平台相关库，确保所有算法与状态机可脱离 Android 环境秒级测试。
2. **手动 DI，拒绝过度抽象**：`:app` 使用 `AppContainer` + AndroidX `ViewModel` + 端口接口；未经 `docs/adr/` 批准，**禁止引入 Hilt、Dagger、Koin 或 KSP**。
3. **通用命名 + `DeviceProfile`**：核心引擎、UI 与 DataStore 名称（如 `TrackerHostScreen`、`DeviceRadarScreen`、`DeviceFinderPrefs`）保持设备无关；Fitbit 特征（`0000fd62-0000-1000-8000-00805f9b34fb` 与关键词）必须收敛在 `DeviceProfiles.Fitbit`，严禁硬编码扩散到通用类名或核心逻辑中。
4. **版本目录集中管理**：所有 Gradle 插件与依赖版本必须声明在 `gradle/libs.versions.toml`。

---

## 4. 领域与 Android 工程红线

- **单次全量 BLE 扫描**：进入追踪页仅启动一次 `SCAN_MODE_LOW_LATENCY` 全量扫描，在内存层按 MAC 与 `DeviceProfile` 过滤；**严禁在切换目标设备时停止并重启底层扫描**（避免触发 Android 30s 内约 5 次启停节流）。
- **忘记设备不自动重锁**：P2 系统历史唯一命中自动锁定**仅在冷启动生效**。用户触发 `forgetSavedDevice()` 时必须置会话级 `suppressAutoLock = true`，清空锁定与算法状态并保持设备选择器打开。
- **静音隔离**：静音开关（`isMuted`）只跳过音频输出（`audioTrack.write()`），**雷达可视化与近场震动必须继续工作**。
- **PCM 音频无爆音**：`AudioTrack` 每次脉冲必须在首尾各施加 5 ms 半正弦淡入淡出包络，采样幅值上限 `Short.MAX_VALUE * 0.85`。
- **生命周期彻底释放**：`ON_PAUSE` 与 `ViewModel.onCleared()` 必须停止 BLE 扫描、注销 `SensorManager`、`vibrator.cancel()`、取消音频协程，并执行 `AudioTrack.pause()` + `flush()` + `release()`。
- **权限安全**：`@SuppressLint("MissingPermission")` 仅允许标注在已显式完成运行时权限检查的调用路径上。
- **参数集中化**：Kalman `Q/R`、扇区数 `M`、高斯 `σ`、时间常数 `τ`、路径损耗 `A/n`、近场阈值等一律定义在 `FinderConfig`，禁止散落魔法数字。

---

## 5. 环境、工具链与验证命令

### 工具链基线

- **Android SDK**：`minSdk = 30`（Android 11+，Android 12+ 优先）、`compileSdk = 35`、`targetSdk = 35`
- **JDK**：JDK 17（兼容 JBR 21）；**Gradle**：`8.13+`

### 无环境变量 Shell 防踩坑规则

部分 Linux 终端或非交互式 Shell 可能未导出 `JAVA_HOME` 与 `ANDROID_HOME`：
1. 执行 Gradle 前先检查环境变量；若为空，按以下标准位置自动探测（不硬编码具体用户名路径）：
   ```bash
   export JAVA_HOME="${JAVA_HOME:-$(ls -d "$HOME"/.jdks/jdk-17* "$HOME"/.jdks/jbr-21* 2>/dev/null | head -n 1)}"
   export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
   export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
   ```
2. **禁止将 `local.properties` 提交到 Git**（在 `.gitignore` 中排除）。
3. **ADB 版本提醒**：系统 `/usr/bin/adb` 可能为旧版，连接真机务必优先使用 `$ANDROID_HOME/platform-tools/adb`。
4. M0 搭建工程时，必须把上述环境自动探测逻辑内置到 `scripts/verify.sh` 中。

### 标准验证命令（M0 工程建立后生效）

- **快速核心验证**（改 `:core:finder` 算法/状态机时秒级运行）：
  ```bash
  ./gradlew :core:finder:test
  ```
- **完整交付门禁**（每次完成功能或交付前必跑）：
  ```bash
  ./gradlew :core:finder:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
  ```
  M0 建立 `scripts/verify.sh` 后，统一执行：
  ```bash
  ./scripts/verify.sh
  ```

---

## 6. AI 协作工作流（实用主义门禁）

1. **算法与状态机优先 TDD**：修改 `BleDirectionFinder`、`DeviceMatcher`、`TrackerEngine` 时，先编写或更新 `:core:finder` 单元测试（红 → 绿 → 重构）。
2. **先落盘计划再大规模编码**：跨里程碑或涉及 3 个以上文件的新增/重构，先在 `docs/plans/` 写明步骤与验收标准再实施。
3. **实证交付，禁止口头宣称**：M0 起，声明任务完成前**必须实际执行验证门禁**并报告真实命令输出；暂不强制引入 `ktlint`/`detekt`，但新代码需遵循 Kotlin 官方风格与现有模块边界。
4. **文档同步**：调整架构边界或核心公式/阈值时，同步更新 `DESIGN.md`，重大架构变更补充 `docs/adr/`，真机实测数据记录于 `docs/calibration/`。
