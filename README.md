<p align="center">
  <img
    src="docs/assets/banner.jpg"
    alt="FindMyDevices 精密仪器风 BLE 雷达寻物封面图"
    width="1024"
    height="439"
    fetchpriority="high"
  />
</p>

<h1 align="center">FindMyDevices</h1>

<p align="center">
  基于 <strong>BLE RSSI 卡尔曼滤波</strong>、<strong>姿态传感器融合</strong> 与 <strong>定向响铃</strong> 的离线 Android 近场寻物工具
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android-11%2B-0F9D58?style=flat-square&logo=android&logoColor=white" alt="Android 11+" />
  <img src="https://img.shields.io/badge/Kotlin-JVM%20%2B%20Compose-1C5CFF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Status-M4%20Complete%20%7C%20M5%20Calibration-5B6573?style=flat-square" alt="M4 Complete, M5 Calibration" />
  <img src="https://img.shields.io/badge/Privacy-100%25%20Offline-0F9D58?style=flat-square" alt="100% Offline" />
</p>

<p align="center">
  <a href="#工作流程">工作流程</a> ·
  <a href="#核心特性">核心特性</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#架构与文档">架构与文档</a>
</p>

---

## 工作流程

<p align="center">
  <img
    src="docs/assets/workflow.jpg"
    alt="三步寻物流程：扫描锁定目标设备、12 扇区雷达定向、声振与定向响铃近场引导"
    width="1344"
    height="756"
    loading="lazy"
  />
</p>

| ① 发现与锁定 | ② 12 扇区定向 | ③ 声振与响铃查找 |
| --- | --- | --- |
| 记忆设备 → 唯一命中已配对/连接设备 → 实时列表置顶 | 融合 `TYPE_ROTATION_VECTOR`（~50 Hz）与 2.4 GHz 人体遮挡衰减估计方位 | 手机端 44.1 kHz PCM 蜂鸣 + ~0.5 m 震动（支持独立静音）；已连接 A2DP 设备支持**定向响铃** |

---

## 核心特性

- **按声音定向查找**：通过 `AudioTrack.setPreferredDevice()` 仅向目标已连接蓝牙 A2DP 设备（耳机/音箱等）输出响铃，未连接时绝不回退手机外放。
- **零定位权限、全流程离线**：仅使用蓝牙与姿态传感器，Manifest 声明 `neverForLocation`，无云端与账号依赖。
- **纯 JVM 核心引擎**：算法与状态机隔离在 `:core:finder`，编译器阻断 `android.*` 侵入，支持秒级单元测试。
- **可扩展设备画像**：通过 `DeviceProfile` 抽象匹配规则，首版内置 Fitbit 预设（可扩展任意 BLE 设备）。
- **精密仪器风 UI**：Jetpack Compose 6 层雷达画布、独立静音开关与校准视图。

---

## 快速开始

环境要求：<strong>JDK 17</strong>（兼容 JBR 21）· <strong>Android SDK 35</strong>（<code>minSdk = 30</code>）· <strong>Android 11+ 真机</strong>

```bash
# 1. 运行纯 JVM 核心算法单元测试
./gradlew :core:finder:test

# 2. 运行完整验证门禁（单测 + Lint + Debug APK）
./scripts/verify.sh

# 3. 安装到真机
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## 架构与文档

- **已完成**：M0 工程骨架 · M1 发现与持久化 · M2 核心算法与姿态 · M3 声振与响铃反馈 · M4 雷达 UI
- **进行中**：M5 真机实测与参数标定（Pixel + BLE 设备室内 0.25–5 m）

<details>
  <summary>模块结构</summary>

| 模块 / 路径 | 职责 |
| --- | --- |
| `:core:finder` | 纯 JVM 核心模块：Kalman 滤波、12 扇区定向、距离估计、三级预锁定状态机与端口接口 |
| `:app` | Android + Compose 应用：`AppContainer` 手动 DI、BLE/GATT 扫描、姿态传感器、PCM/震动/A2DP 响铃、DataStore 与雷达 UI |
| `scripts/verify.sh` | 单命令验证门禁（核心单测 + App 单测 + Lint + Debug 构建） |
| `docs/` | 详细设计、阶段计划、ADR 与真机实测标定报告 |

</details>

<details>
  <summary>文档索引</summary>

| 文档 | 说明 |
| --- | --- |
| [DESIGN.md](DESIGN.md) | 架构与设计基线 |
| [AGENTS.md](AGENTS.md) | 开发约束与验证门禁 |
| [docs/specs/design-and-development.md](docs/specs/design-and-development.md) | 详细设计与参考实现 |
| [docs/calibration/README.md](docs/calibration/README.md) | 真机实测与标定规范 |
| [docs/adr/README.md](docs/adr/README.md) | 架构决策记录（ADR） |
| [docs/plans/README.md](docs/plans/README.md) | 里程碑实施计划 |

</details>
