# FindMyDevices

基于 **BLE RSSI 卡尔曼滤波**、**手机姿态传感器融合（12 扇区空间热度定向）** 与 **实时音频/触觉反馈** 的 Android 近场定向寻物应用（Android 11+，Android 12+ 与 Google Pixel 优先）。

> **当前仓库状态：M0–M4 核心功能与雷达 UI 已完成（下一阶段：M5 真机实测与参数标定）**  
> 已完成 `:core:finder` 算法与状态机、`:app` 硬件适配器、多模态 PCM/震动反馈引擎及 Jetpack Compose 雷达 UI，待真机实测与阈值校准。

---

## 核心能力

- **三级智能预锁定漏斗**：优先恢复 DataStore 记忆设备（P1）；冷启动时若系统已配对或后台 GATT 已连接设备仅唯一命中目标特征，则自动锁定（P2）；否则弹出按系统历史与设备特征置顶的实时扫描列表（P3）。
- **12 扇区近场定向**：利用 `Sensor.TYPE_ROTATION_VECTOR`（~50 Hz）配合人体遮挡形成的 2.4 GHz 方向性衰减差异，通过高斯核投影与时间衰减 EMA 估计目标相对方位。
- **盲操声学与近场震动引导**：`AudioTrack` 实时合成 44.1 kHz PCM 蜂鸣（音调、节奏随接近度变化，对准目标叠加三次谐波）；进入约 0.5 m 触发线性马达震动。
- **独立静音**：静音仅关闭音频输出，雷达方向指针与近场震动继续保留。
- **可扩展设备画像**：通过 `DeviceProfile` 抽象设备匹配规则，首版内置 `Fitbit` 预设（`0000fd62-0000-1000-8000-00805f9b34fb` 与关键词），不将单一品牌耦合进核心引擎。
- **全流程离线**：无需云端、账号或定位服务（Manifest 声明 `neverForLocation`）。

---

## 面向 AI Coding 的推荐 Android 项目结构

本仓库采用 **轻量双模块（`:core:finder` + `:app`）+ 文档上下文分层** 的工程结构：

```text
findMyDevices/
├── AGENTS.md                         # AI 编码代理规范（常驻上下文：约束、红线、验证门禁）
├── DESIGN.md                         # 精炼架构与设计基线（单一真相源）
├── README.md                         # 项目概览、推荐结构与开发指引
├── docs/
│   ├── specs/
│   │   └── design-and-development.md # 完整详细设计与底层参考代码
│   ├── plans/                        # M0~M5 阶段性实施计划（按需读取）
│   ├── adr/                          # 架构决策记录（ADR）
│   └── calibration/                  # Pixel 真机实测与参数标定报告
├── gradle/
│   └── libs.versions.toml            # Version Catalog 集中管理版本，防依赖冲突
├── scripts/
│   └── verify.sh                     # 单命令验证入口（环境探测 + 单测 + lint + 构建）
├── settings.gradle.kts               # 包含 :app 与 :core:finder
├── build.gradle.kts
├── core/
│   └── finder/                       # 纯 JVM Kotlin 模块（kotlin("jvm")）
│       └── src/
│           ├── main/kotlin/com/findmydevices/core/
│           │   ├── model/            # 数据模型与 FinderConfig 参数中心
│           │   ├── profile/          # DeviceProfile / DeviceMatcher / Fitbit 预设
│           │   ├── algorithm/        # BleDirectionFinder（Kalman + 12 扇区 + 距离）
│           │   ├── state/            # TrackerEngine（三级预锁定与状态机协调）
│           │   └── port/             # BleScanner / YawSource / FeedbackEngine / DeviceStorage 等接口
│           └── test/kotlin/          # 纯 JVM 秒级单元测试（Fake Ports + 虚拟时钟）
└── app/                              # Android + Jetpack Compose 应用模块
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   └── java/com/findmydevices/
        │       ├── MainActivity.kt
        │       ├── di/               # AppContainer（手动依赖装配）
        │       ├── bluetooth/        # AndroidBleScanner / SystemBluetoothHistoryHelper
        │       ├── sensor/           # SensorYawProvider
        │       ├── feedback/         # ProximityBeeper (AudioTrack + VibratorManager)
        │       ├── data/             # DataStoreDeviceStorage
        │       └── ui/               # TrackerViewModel / 雷达画布 / 宿主页 / 设备弹窗
        ├── test/                     # :app 单元测试（ViewModel / 权限状态）
        └── androidTest/              # Compose UI 与 DataStore 仪器测试
```

### 为什么这套结构最适合 AI Coding？

1. **上下文分层，不撑爆窗口**：根目录只放精炼的 `AGENTS.md` 和 `DESIGN.md`，长篇详设、实施计划和实测报告下沉到 `docs/` 按需加载。
2. **编译器强隔离，秒级验证闭环**：将算法与状态机放入纯 JVM 模块 `:core:finder`，编译器直接阻止 `android.*` 侵入；AI 每次修改可在数秒内跑完 `:core:finder:test`，无需启动模拟器或等待打包。
3. **手动 DI 零注解魔法**：使用 `AppContainer` + 接口抽象替代 Hilt/KSP，消除注解处理器报错与隐藏代码生成对 AI 推理的干扰，Fake 单测直观可靠。
4. **单入口版本与门禁**：`gradle/libs.versions.toml` 防止 AI 幻觉出不兼容版本号，`scripts/verify.sh` 将单测、Lint、Debug 构建收口为一条确定性命令。

---

## 开发路线图

| 阶段 | 内容 | 目标交付物 |
|---|---|---|
| **M0** | 工程骨架与门禁 | 双模块 Gradle、`libs.versions.toml`、`scripts/verify.sh`、权限申请空页 |
| **M1** | 发现与持久化 | DataStore 存储、系统蓝牙历史、单次全量扫描与三级预锁定 |
| **M2** | 算法与姿态 | `:core:finder` 全套算法与单测、`SensorYawProvider` |
| **M3** | 多模态反馈 | `ProximityBeeper`（44.1 kHz PCM 无爆音蜂鸣 + 近场震动 + 独立静音） |
| **M4** | 雷达 UI | `TrackerHostScreen`、`DeviceRadarScreen` 6 层雷达画布、设备选择弹窗 |
| **M5** | 实机校准 | Pixel + Fitbit Air 室内 0.25–5 m 实测、`docs/calibration/` 阈值调优 |

---

## 开发环境与快速开始

### 环境要求

- **目标设备**：Android 11+（`minSdk = 30`、`compileSdk = 35`、`targetSdk = 35`，Android 12+ 优先），推荐 Google Pixel 真机（含线性马达与稳定蓝牙栈）；
- **JDK**：JDK 17（兼容 JBR 21）；
- **Gradle**：`8.13+`（建议使用项目 Wrapper `./gradlew`）。

### Linux 环境变量配置参考

如果当前终端未配置 `JAVA_HOME` 或 `ANDROID_HOME`（且系统 `/usr/bin/adb` 版本较旧），建议在 `~/.bashrc` 或当前会话中导出：

```bash
export JAVA_HOME="$HOME/.jdks/jdk-17.0.12+7"   # 或替换为实际 JDK 17 / JBR 21 目录
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

> 不要将 `local.properties` 提交至 Git；ADB 调试请确保使用的是 `$ANDROID_HOME/platform-tools/adb`。

### 常用命令（M0 工程生成后可用）

```bash
# 仅运行纯 JVM 核心算法与状态机单元测试（秒级反馈）
./gradlew :core:finder:test

# 运行完整验证门禁（核心单测 + App 单测 + Lint + Debug 构建）
./scripts/verify.sh
# 或等效执行：
./gradlew :core:finder:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

# 安装到已连接的真机（BLE 与姿态传感器需真机实测）
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 文档索引

| 文档 | 说明 |
|---|---|
| [AGENTS.md](AGENTS.md) | AI 编码代理规范、架构红线、环境探测与验证门禁 |
| [DESIGN.md](DESIGN.md) | 精炼架构与设计基线（单一真相源） |
| [docs/specs/design-and-development.md](docs/specs/design-and-development.md) | 完整详细设计文档与 Kotlin 参考代码 |
| [docs/plans/README.md](docs/plans/README.md) | 里程碑与特性实施计划模板 |
| [docs/adr/README.md](docs/adr/README.md) | 架构决策记录（ADR）索引与模板 |
| [docs/calibration/README.md](docs/calibration/README.md) | 真机 RSSI/距离/方向实测与参数标定规范 |
