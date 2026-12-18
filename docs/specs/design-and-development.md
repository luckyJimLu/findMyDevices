# FindMyDevices：基于 BLE RSSI 与手机姿态传感器的近场定向寻物——设计与开发文档

| 项目 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 日期 | 2026-12-18 |
| 状态 | 设计基线（待实现与实机校准） |
| 目标平台 | Android 12+（Google Pixel 优先） |
| 参考来源 | [Gemini 分享页面](https://gemini.google.com/share/3b177b87e3b5af554dc119b6328eca71?skid=3ad57625-a4fa-4bcd-97a0-54560816d6fc) 中关于 Pixel 查找 Fitbit Air 的讨论 |
| 代码仓库目录 | `/home/lujingjing/Project/findMyDevices` |

---

## 0. 文档说明

本文档把参考讨论中的产品诉求、算法方案、UI 交互和 Kotlin 实现整理为可执行的软件设计与开发基线，覆盖：

- Android 原生 App（Kotlin + Jetpack Compose）的整体架构与模块边界；
- BLE 扫描、设备识别、三级预锁定与 DataStore 持久化；
- RSSI 卡尔曼滤波、12 扇区空间热度定向、距离估算与状态机；
- 基于 `AudioTrack` 的实时蜂鸣合成与 0.5 m 近场震动反馈；
- 雷达可视化 UI、设备选择与静音快捷开关；
- 开发拆分、权限配置、测试验收计划、风险与后续演进。

> **前提说明**：参考页面指出 Fitbit Air 为无屏幕、无内置 GPS、未接入 Google Find Hub / Find My Device 网络的 BLE 手环。因此本项目不定位“远程地图位置”，只做**近距离蓝牙信号寻物**。实际设备的 Service UUID、广播行为、MAC 地址策略需要以真机扫描结果为准；本方案将 `0xFD62` 作为默认 Fitbit 特征，并保留名称与系统历史记录兜底。

---

## 1. 背景与目标

### 1.1 问题定义

用户使用 Pixel 手机寻找遗失在室内的 Fitbit Air 时面临三个问题：

1. **无法通过地图查找**：设备无 GPS，也不接入 Find Hub 网络。
2. **仅凭信号强弱无法判断方向**：手机蓝牙天线是全向的，RSSI 只能粗略反映距离，且室内多径反射让 RSSI 抖动明显。
3. **盲操效率低**：用户找东西时通常拿着手机在房间走动，不方便一直盯着屏幕读 RSSI 数值。

### 1.2 产品目标

- 靠近目标时，通过**实时蜂鸣音调/节奏 + 雷达方向指针 + 近场震动**引导用户接近并找到设备；
- 利用手机姿态传感器（旋转矢量/陀螺仪融合）与人体遮挡造成的方向性衰减，给出**相对手机朝向的目标方位估计**；
- 自动识别手机曾经配对/连接过的 Fitbit 设备并优先锁定，减少重复选择；
- 支持多设备切换、忘记设备、静音/恢复蜂鸣；
- 全流程离线运行，不依赖云端和定位服务。

### 1.3 非目标（Non-goals）

- 不做远程定位、历史轨迹、地图导航；
- 不做高精度测距或精确到厘米的方向测量（单天线 BLE 无 AoA 能力）；
- 不修改/破解 Fitbit 固件，不调用未公开的 Fitbit 服务；
- 不在后台长期常驻扫描（首版限定在前台寻物页面）；
- 不保证隔墙、多层楼或设备已关机/没电时仍可找到。

### 1.4 约束与前提

- **硬件**：Pixel 手机（Android 12+），支持 BLE 扫描、`Sensor.TYPE_ROTATION_VECTOR`、线性马达 `VibratorManager`。
- **权限**：Android 12+ 需要 `BLUETOOTH_SCAN`、`BLUETOOTH_CONNECT`；Android 11 及以下需要定位权限；震动需要 `VIBRATE`。
- **物理限制**：
  - 单点 RSSI 到距离的换算受发射功率、遮挡、姿态、多径影响，只能作为趋势提示；
  - 方向估计依赖“人体躯干/手持姿态对 2.4 GHz 信号的遮挡差异”，需要用户按引导缓慢旋转扫描；不同房间和握持方式会带来偏差。
- **扫描节流**：Android 7.0+ 对同一应用 30 秒内 `startScan()` 启停次数有限制（约 5 次）。应用进入页面时启动一次全量扫描，在内存中过滤目标，切换设备不重启底层扫描。

### 1.5 建议验收指标

以下指标作为首版验收基线，可在实机测试后调整：

| 类别 | 指标 |
|---|---|
| 冷启动 | 已保存目标 MAC 时，不闪现选择弹窗，直接进入追踪界面 |
| 设备识别 | 系统已配对/已连接且名称匹配的 Fitbit 设备可自动锁定（唯一命中时） |
| 交互响应 | 扫描结果到达后雷达与音频反馈延迟 < 150 ms |
| 音频 | 无明显爆音/咔哒声；静音后仅停声音，视觉与近场震动保留 |
| 方向提示 | 在 2–5 m 室内视距环境，按 UI 旋转校准后指针方向与真实方位偏差中位数 ≤ 45°（待实测校准） |
| 近场提示 | 进入约 0.5 m 范围时触发可感知震动与高频蜂鸣 |
| 稳定性 | 连续运行 10 分钟无崩溃、无内存/音频资源泄漏 |

---

## 2. 方案选型

### 2.1 候选方案对比

| 方案 | 说明 | 优点 | 缺点 | 结论 |
|---|---|---|---|---|
| A. Android 原生 App（Kotlin + Jetpack Compose + BluetoothLeScanner + SensorManager + AudioTrack） | 直接使用系统 BLE、传感器、音频与震动 API | 权限可控、传感器融合与实时音频最完整、UI 流畅、可离线、可长期演进 | 开发成本最高，需要 Android 工程能力 | **采用** |
| B. Termux + Python（bleak + 脚本） | 在手机上运行 Python 命令行扫描 RSSI 与姿态 | 原型快、灵活 | 后台扫描/权限限制多、无原生 UI、音频与震动体验差、依赖 Termux:API | 仅可作为算法验证原型 |
| C. Tasker + BLE 插件 | 低代码自动化，扫描到信号后触发提示音 | 零代码、上手快 | 依赖插件、实时性与 UI 不可控、难做 12 扇区滤波与雷达 | 不采用（可作为应急替代） |

### 2.2 选定方案

采用 **方案 A：原生 Android 应用**，以单 App 模块起步，使用：

- Kotlin + Coroutines/StateFlow（单向数据流 UDF）；
- Jetpack Compose + Canvas 绘制雷达；
- `BluetoothLeScanner` + `ScanCallback`；
- `SensorManager` 的 `TYPE_ROTATION_VECTOR`（九轴融合姿态）；
- `AudioTrack` 实时合成 PCM 蜂鸣；
- `VibratorManager` / `Vibrator` 实现近场触觉反馈；
- Jetpack Preferences DataStore 持久化目标设备。

该方案的核心理由：本产品同时依赖**高频 BLE 扫描、50 Hz 姿态传感器、音频实时合成、线性马达震动与自定义雷达绘制**，这些能力在原生 Android 上最可控，且与参考方案中的 Kotlin 代码完全一致。

---

## 3. 总体架构设计

### 3.1 设计原则

1. **单向数据流（UDF）**：硬件事件 → Controller/Engine → `StateFlow<UIState>` → Compose UI。
2. **算法与平台解耦**：`BleDirectionFinder` 为纯 Kotlin 算法类，不依赖 Android API，便于单元测试。
3. **前台单次扫描**：进入追踪界面启动一次扫描，暂停/退出停止扫描并释放音频与传感器监听。
4. **可解释与可调参**：滤波参数、扇区数、距离模型参数集中定义，便于实机校准。
5. **静音不等于停止反馈**：静音只关闭音频输出，雷达与近场震动保留，满足图书馆/办公室等场景。

### 3.2 分层架构

```text
+-------------------------------------------------------------------+
| 表现层（Jetpack Compose UI）                                       |
| - FitbitTrackerHostScreen：顶部静音开关 + 目标设备胶囊 + 弹窗      |
| - FitbitRadarScreen：12 扇区热度底图 + 指向箭头 + 距离环 + 遥测卡  |
| - DeviceSelectionDialog：扫描设备列表、历史标签、选中/忘记         |
+----------------------------------^--------------------------------+
                                   | StateFlow<FinderResult / List / LockedDevice>
+----------------------------------+--------------------------------+
| 控制与持久化层（Controller & Repository）                          |
| - BleTrackerController：扫描回调分发、MAC 锁定、状态重置           |
| - SystemBluetoothHistoryHelper：系统 bondedDevices + GATT 连接读取 |
| - DeviceStorageRepository：DataStore 持久化目标 MAC / 名称         |
+------------------+--------------------------------+---------------+
                   ^ BLE ScanResult                 ^ Yaw Angle (~50 Hz)
+------------------+----------------+  +------------+------------------+
| 算法与多模态反馈引擎层            |  | 硬件传感器与外设层              |
| - BleDirectionFinder              |  | - BluetoothLeScanner            |
|   Kalman + 12 扇区高斯投影        |  | - SensorManager（旋转矢量）     |
| - ProximityBeeper                 |  | - AudioTrack（16-bit PCM）      |
|   动态音调 + 近场震动             |  | - VibratorManager（线性马达）   |
+-----------------------------------+  +---------------------------------+
```

### 3.3 核心数据流

1. `SensorYawProvider` 监听 `TYPE_ROTATION_VECTOR`，把当前手机偏航角（0–360°）写入 `currentPhoneYawDeg`。
2. `BleTrackerController` 在进入页面时启动一次 `BluetoothLeScanner.startScan()`。
3. `onScanResult` 更新 `ConcurrentHashMap` 扫描缓存，清理 12 秒未更新的设备，生成排序后的 `scannedDevices`。
4. 冷启动时按三级漏斗决定是否锁定目标：
   - DataStore 已有 `saved_target_mac` → 直接锁定；
   - DataStore 为空 → 查系统 `bondedDevices` 与 GATT 已连接设备，唯一 Fitbit 命中则自动锁定并保存；
   - 多台或无法确定 → 展示设备选择弹窗（系统历史设备置顶，Fitbit 特征设备高亮）。
5. 当扫描结果 MAC 等于锁定 MAC 时，调用 `BleDirectionFinder.update(rssi, yawDeg, elapsedRealtime)` 计算：
   - 滤波后 RSSI、估算距离；
   - 12 扇区热度列表；
   - 目标绝对方位角、相对手机偏航角、方向置信度、是否近场。
6. `finderResult` 更新驱动 Compose 雷达 UI；同时 `ProximityBeeper.updateSignal()` 更新音调、节奏与近场震动。
7. 用户点击“静音/已静音”切换 `ProximityBeeper.isMuted`；点击目标胶囊可重新打开设备列表，选择新目标或“忘记当前设备”。

### 3.4 模块职责

| 模块 | 职责 | 主要输出 |
|---|---|---|
| `SensorYawProvider` | 注册/注销旋转矢量传感器，解算并暴露手机偏航角 | `StateFlow<Float>` / 回调 |
| `SystemBluetoothHistoryHelper` | 读取系统已配对设备与 GATT 已连接设备，筛选 Fitbit 候选 | `List<HistoricalBleDevice>` |
| `DeviceStorageRepository` | 持久化目标 MAC / 名称，提供 `Flow` 响应式读取 | `Flow<SavedTargetDevice?>` |
| `BleTrackerController` | 蓝牙扫描生命周期、设备缓存与排序、MAC 锁定、驱动算法与蜂鸣器 | `scannedDevices`、`lockedDevice`、`finderResult`、`isInitializing` |
| `BleDirectionFinder` | 1D 卡尔曼滤波、12 扇区热度更新、方向/距离/置信度计算 | `FinderResult` |
| `ProximityBeeper` | 实时 PCM 蜂鸣合成、静音开关、0.5 m 近场震动 | `isMuted` + 音频/触觉输出 |
| `FitbitTrackerScreens` | 雷达可视化、顶部控制、设备选择弹窗 | Compose UI |

---

## 4. 设备发现、识别与预锁定

### 4.1 BLE 扫描策略

- 使用 `BluetoothAdapter.bluetoothLeScanner`；
- `ScanSettings` 使用 `SCAN_MODE_LOW_LATENCY`，尽量获得高频回调；
- 扫描启动一次即可，使用 `startScan(null, settings, scanCallback)` 做全量扫描，在**内存层**过滤 Fitbit/目标 MAC，避免切换目标时反复 `startScan/stopScan` 触发系统节流；
- 扫描缓存保留最近 12 秒内出现过的设备；每次回调后：
  1. 更新/插入 `ScannedBleDevice`；
  2. 清理 `now - lastSeenMs > 12_000` 的条目；
  3. 按“系统历史配对/连接 > Fitbit 特征 > RSSI 强弱”排序并发射到 UI；
- 页面进入时启动扫描，`onPause()` / `ViewModel.onCleared()` 时停止扫描并释放资源。

### 4.2 三级智能筛选与预锁定漏斗

冷启动时按以下优先级处理：

| 优先级 | 数据来源 | 匹配条件 | 系统行为 |
|---|---|---|---|
| P1（最高） | DataStore 本地记忆 `saved_target_mac` | 存在用户上次选定并保存的 MAC | 跳过弹窗，直接自动锁定该 MAC 并启动追踪 |
| P2（次高） | 系统历史：`BluetoothAdapter.bondedDevices` + `BluetoothManager.getConnectedDevices(BluetoothProfile.GATT)` | 设备名称包含 `Fitbit` / `Air` / `Charge` / `Inspire`（忽略大小写） | 若唯一命中：自动锁定并写入 DataStore；若命中 ≥ 2 台：弹出设备列表，标记“系统已配对 / 后台已连接”并置顶 |
| P3（兜底） | 实时 BLE 广播 | 广播携带 `0000fd62-0000-1000-8000-00805f9b34fb` UUID，或设备名包含 Fitbit/型号关键词 | 弹出设备列表，标记“Fitbit 特征”并排在普通未知 BLE 设备之前 |

补充规则：

- 扫描列表排序：`isSystemPairedHistory` 降序 → `isLikelyFitbit` 降序 → `rssi` 降序。
- 首次冷启动需用 `isInitializing` 区分“DataStore 尚未读完”和“确定没有保存记录”，避免读取期间闪出选择弹窗。
- 多台历史设备或用户点击顶部目标胶囊时，显示 `DeviceSelectionDialog`；用户选中某台后立即锁定并持久化。
- “忘记当前设备”清除 DataStore 并重置算法状态，弹窗保持打开供重新选择。
- 若手环恢复出厂/重新配对导致 MAC 变化，用户可通过顶部胶囊重新选择，新 MAC 覆盖保存。

### 4.3 MAC 地址与私有随机地址（RPA）

- 如果设备使用固定公共地址或绑定后固定的静态随机地址，跨天重启仍能按 MAC 稳定命中。
- 若设备使用可解析私有地址（RPA）并且曾与手机完成系统级配对（交换 IRK），Android 蓝牙协议栈通常会将解析后的固定身份地址提供给 `bondedDevices`；因此代码对比 `device.address` 仍可命中。
- 若设备仅在 App 内连接、未完成系统级绑定，MAC 可能轮换；此时以“当前广播地址”重新选择并保存，或后续增加基于服务特征/名称的匹配策略（见风险与演进）。

### 4.4 数据模型

```kotlin
data class HistoricalBleDevice(
    val macAddress: String,
    val name: String,
    val sourceLabel: String // "系统已配对" / "后台已连接"
)

data class ScannedBleDevice(
    val macAddress: String,
    val displayName: String,
    val rssi: Int,
    val isLikelyFitbit: Boolean,
    val isSystemPairedHistory: Boolean,
    val historySourceLabel: String?,
    val lastSeenMs: Long
)

data class SavedTargetDevice(
    val macAddress: String,
    val deviceName: String
)

data class FinderResult(
    val filteredRssi: Double,
    val estimatedDistance: Double,
    val targetAbsoluteAzimuth: Double,
    val pointerRelativeAngle: Double,
    val directionConfidence: Double,
    val isNearField: Boolean,
    val sectorHeatList: List<Float>
)
```

---

## 5. 核心算法设计

### 5.1 原理与边界

手机配备的是全向 BLE 天线，单个 RSSI 读数**不含来波方向信息**。本方案的方向估计基于以下工程假设：

1. 用户将手机平端在胸前、顶部指向前方，用**人体躯干对手环 2.4 GHz 信号形成前后向遮挡差异**（参考讨论给出约 6–12 dB 的典型差异）；
2. 用户原地缓慢旋转手机一圈，每个扇区都会在不同时刻正对目标；正对时信号相对更强，背对时被人体衰减；
3. 用高斯核把每次采样分配到 12 个方向扇区，并做时间衰减，形成空间热度图；
4. 取最强扇区及左右相邻扇区做线性功率矢量合成，得到目标相对方位。

这是一个**启发式近场定向**方案，不是物理级 AoA 测向；文档中的调参需以实机校准为准。

### 5.2 姿态角解算与时间戳对齐

采用 Android 硬件融合后的旋转矢量传感器（融合了陀螺仪、加速度计、磁力计），避免纯陀螺仪积分漂移：

```kotlin
// 注册约 50 Hz：SensorManager.SENSOR_DELAY_GAME
sensorManager.registerListener(
    listener,
    sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR),
    SensorManager.SENSOR_DELAY_GAME
)
```

or 使用简化监听：

```kotlin
override fun onSensorChanged(event: SensorEvent) {
    val rotationMatrix = FloatArray(9)
    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
    val orientation = FloatArray(3)
    SensorManager.getOrientation(rotationMatrix, orientation)
    val yawDeg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
    currentPhoneYawDeg = yawDeg
}
```

- 公式：`θ_yaw = (toDegrees(orientationAngles[0]) + 360°) mod 360° ∈ [0°, 360°)`。
- 采样率 `SENSOR_DELAY_GAME`（约 50 Hz），BLE 回调到达时使用 `SystemClock.elapsedRealtime()` 对齐时间戳；如需更严格同步，可维护姿态环形缓冲区并按时间戳线性插值（首版直接读取 `@Volatile currentPhoneYawDeg` 即可）。
- 说明：如果手机不是平放而是竖持，默认 `getOrientation` 的坐标系可能需要 `SensorManager.remapCoordinateSystem()`；UI 引导按“平端胸前、顶部朝前”使用默认坐标系。
- 监听 `onAccuracyChanged`：若返回 `SENSOR_STATUS_UNRELIABLE`，UI 提示用户避开强磁干扰或做“8 字形”挥动校准。

### 5.3 RSSI 一维卡尔曼滤波

对原始测量值 `z_k = RSSI_raw`，短时间内假设位置变化缓慢，取 `A = 1, H = 1`：

**预测步**

```text
x̂_{k|k-1} = x̂_{k-1|k-1}
P_{k|k-1} = P_{k-1|k-1} + Q
```

**更新步**

```text
K_k = P_{k|k-1} / (P_{k|k-1} + R)
x̂_{k|k} = x̂_{k|k-1} + K_k * (z_k - x̂_{k|k-1})
P_{k|k} = (1 - K_k) * P_{k|k-1}
```

初始与调参基准：

| 参数 | 值 | 含义 |
|---|---|---|
| 初始估计 `x̂_0` | `-75.0 dBm` | 起始 RSSI 估计 |
| 初始协方差 `P_0` | `1.0` | 初始不确定度 |
| 过程噪声 `Q` | `0.05` | 允许 RSSI 随移动变化 |
| 测量噪声 `R` | `4.0` | 抑制环境多径抖动 |

### 5.4 12 扇区空间加权定向模型

将水平面划分为 `M = 12` 个扇区，每扇区 `30°`，扇区 `i` 的中心角为：

```text
φ_i = i × 30°,  i = 0, 1, ..., 11
```

#### 1）高斯空间核投影

对于时刻 `t_k` 的滤波后 RSSI `x̂_k` 与手机偏航角 `θ_k`：

```text
w_{i,k} = exp( - angularDiff(θ_k, φ_i)^2 / (2σ^2) ),  σ = 25°
angularDiff(a, b) = min(|a - b| mod 360, 360 - (|a - b| mod 360))
```

仅当 `w_{i,k} > 0.15` 时更新扇区 `i`，避免全向扩散导致所有扇区被平均化。

#### 2）时间衰减 EMA 更新

时间常数 `τ = 8000 ms`，适应室内走动导致的空间变化：

```text
α_k = clamp( (1 - exp(-Δt / τ)) × w_{i,k}, 0.05, 0.8 )
S_i^(k) = (1 - α_k) × S_i^(k-1) + α_k × x̂_k
```

- 首次访问某扇区：`S_i = x̂_k`，标记 `visited`；
- 未访问扇区在 UI 热度列表中返回 `-1`，雷达上以暗色弧段显示。

#### 3）最强扇区线性功率矢量合成

取当前最强扇区 `i* = argmax S_i` 及其左右相邻各 1 个扇区，转换为毫瓦线性功率：

```text
P_j = 10^(S_j / 10)
V_x = Σ P_j · cos(φ_j)
V_y = Σ P_j · sin(φ_j)
θ_target = atan2(V_y, V_x) 归一化到 [0°, 360°)
```

相对手机正前方的指针偏转角：

```text
Δψ = (θ_target - θ_yaw + 540°) mod 360° - 180° ∈ [-180°, 180°]
```

#### 4）方向置信度

```text
coverage   = 已访问扇区数 / 12
spreadScore = clamp((S_max - S_min) / 8.0, 0, 1)
confidence  = clamp(coverage × 0.4 + spreadScore × 0.6, 0, 1)
```

- 置信度低说明用户尚未完成旋转扫描，或处于近场全向强信号区；
- 当 `confidence < 0.45` 时 UI 提示“请原地缓慢旋转一圈”，隐藏/弱化指向箭头。

#### 5）扇区热度归一化（UI）

```text
heat_i = 未访问 ? -1 : clamp((S_i + 95) / 50, 0, 1)
```

### 5.5 对数距离路径损耗估算

```text
d = 10^((A - x̂) / (10 × n))
```

| 参数 | 默认值 | 说明 |
|---|---|---|
| `A` | `-60.0 dBm` | 1 米处参考 RSSI（需真机实测校准） |
| `n` | `2.5` | 室内路径损耗指数（空旷约 2.0，隔墙/衣物遮挡 2.7–3.2） |

由于 RSSI 波动和环境差异，`d` 仅用作趋势提示与近场判定，不作为精确测距展示。UI 可显示一位小数，但文案应强调“约”。

### 5.6 状态机与阈值

| 状态 | 触发条件 | 传感器 / BLE 策略 | UI / 反馈 |
|---|---|---|---|
| `SEARCHING` | 尚未收到锁定目标的广播包 | 持续低频延迟扫描 | 雷达波纹扩散，提示“正在搜寻目标信号…” |
| `CALIBRATING_DIR` | 收到目标广播，但 `confidence < 0.45`（覆盖率不足或扇区极差 < 3 dB） | 持续更新 12 扇区热度 | 提示“请原地缓慢旋转一圈”，逐格点亮扇区弧线 |
| `TRACKING` | `confidence ≥ 0.45` 且非近场 | 实时更新滤波 RSSI 与方位 | 显示指向箭头、遥测卡，音调随接近变高 |
| `PROXIMITY_ALERT` | `estimatedDistance ≤ 0.5 m` 或 `filteredRssi ≥ -48 dBm` | 提高刷新/反馈频率 | 提示“目标就在眼前/附近”，触发近场震动；`≤ 0.25 m` 或 `≥ -48 dBm` 升级重型短震 |

> 参考页面中不同轮次给出了 `-52 dBm`、`-48 dBm`、`-50 dBm`、`-45` 等阈值；本文档统一为上述基线：**距离 ≤ 0.5 m 或 RSSI ≥ -52 dBm 触发近场震动；RSSI ≥ -48 dBm 或距离 ≤ 0.5 m 标记 `isNearField`；距离 ≤ 0.25 m 使用 `EFFECT_HEAVY_CLICK`**。这些阈值在实机标定后集中调整。

### 5.7 走动趋势校验（可选增强）

室内金属反射可能形成错误方向峰。可在 `TYPE_STEP_DETECTOR` 检测到用户朝当前指向走 2–3 步后：

- 若滤波 RSSI 相比起点持续下降超过 `3 dB`，自动衰减当前指向扇区权重（如乘 `0.5`），并提示“信号变弱，请重新环顾扫描”；
- 若持续上升，则增强当前扇区置信度并保持方向。

该模块列为第二阶段增强，不影响首版核心链路。

### 5.8 计算复杂度与资源

- 12 扇区更新每次 BLE 回调 O(12)，可忽略；
- Kalman 每次 O(1)；
- 扫描回调与算法更新在回调线程执行，StateFlow 发射给主线程 UI；`ProximityBeeper` 音频生成运行在 `Dispatchers.Default`；
- 传感器监听在页面生命周期内注册，`onPause/onCleared` 注销。

---

## 6. 多模态反馈设计

### 6.1 声学参数映射（RSSI → 蜂鸣特征）

将滤波后 RSSI 从 `[-90, -42] dBm` 归一化为接近度 `p ∈ [0, 1]`：

```text
p = clamp((filteredRssi + 90.0) / 48.0, 0.0, 1.0)
```

| 声学维度 | 映射公式 | 听觉效果 |
|---|---|---|
| 载波频率（尖锐度） | `f(p) = 440 × 2^(2.5p) Hz` | 从低沉 440 Hz（A4）平滑升到约 2489 Hz |
| 脉冲间隔（急促度） | `T_interval(p) = 900 - 780p ms` | 约每秒 1 声 → 每秒约 8 声 |
| 单次蜂鸣时长 | `T_beep(p) = 90 - 40p ms` | 远距离较圆润，近距离短促清脆 |
| 方向对齐谐波 | 当 `confidence ≥ 0.5` 且 `|Δψ| ≤ 25°` 时叠加 20% 三次谐波 `3f` | 朝向正确时音色更清亮 |

### 6.2 `AudioTrack` 实时合成规范

- 采样率 44100 Hz，单声道，16-bit PCM；
- `AudioAttributes`: `USAGE_ASSISTANCE_SONIFICATION` + `CONTENT_TYPE_SONIFICATION`；
- 使用 `AudioTrack.Builder()`，`MODE_STREAM`，缓冲区为 `getMinBufferSize() * 2`；
- 每次脉冲用 `ShortArray` 生成正弦波，首尾各 5 ms 半正弦包络淡入淡出，消除启停咔哒声；
- 幅度取 `Short.MAX_VALUE * 0.85`，避免削波；
- 无信号（目标未扫描到）时进入短等待，不持续发声；
- 静音状态只跳过 `audioTrack.write()`，但保留循环与触觉逻辑；延迟至少 80 ms；
- 页面退出/暂停时 `pause()` + `flush()` + `release()`，取消协程 Job。

### 6.3 近场触觉反馈

- 使用 `VibratorManager.defaultVibrator`（Android 12+），低版本回退 `Vibrator`；
- 触发条件：`estimatedDistance ≤ 0.5 m` 或 `filteredRssi ≥ -52 dBm`；
- `≤ 0.25 m` 或 `filteredRssi ≥ -48 dBm` 使用 `EFFECT_HEAVY_CLICK`，否则使用 `EFFECT_DOUBLE_CLICK`（API 29+）；更低版本使用定时震动；
- 为避免连续震动耗电，每次蜂鸣循环触发一次，可增加最小间隔（如 ≥ 120 ms）；
- 静音时保留震动与视觉提示；
- Manifest 必须声明 `android.permission.VIBRATE`。

### 6.4 盲操与可访问性

- 用户无需盯着屏幕：音调越高、节奏越快 = 越接近；方向对齐时音色清亮；
- UI 顶部提供静音/恢复蜂鸣快捷开关；
- 状态提示文案明确当前应做的动作（搜寻 / 旋转校准 / 沿箭头前进 / 已到眼前）。

---

## 7. UI / UX 设计

### 7.1 主界面结构

`FitbitTrackerHostScreen` 作为宿主，包含：

1. **雷达画布** `FitbitRadarScreen`；
2. **顶部悬浮控制条**：
   - 左侧：`MuteToggleChip`（静音/蜂鸣中，图标 + 文案）；
   - 右侧：目标设备胶囊（显示设备名 + MAC 后 5 位，点击重新打开设备选择）；
3. **设备选择弹窗** `DeviceSelectionDialog`（初始化完成后且未锁定，或用户手动打开）；
4. **底部遥测卡**：估算距离、滤波信号强度、方向置信度。

### 7.2 雷达可视化图层（由底向上）

1. **12 扇区热度弧**：按 `-phoneYawDeg` 旋转使扇区与真实方向对齐；未访问扇区暗色，已访问扇区按热度着色（0.12–0.57 alpha）；
2. **同心距离刻度环**：三个虚线圆环（0.30 / 0.62 / 0.95 半径比例）；
3. **动态扩散脉冲波纹**：1.8 s 循环扩散，表示正在搜索；
4. **顶部固定朝向刻度**：白色小三角，表示手机正前方；
5. **目标方向箭头**：`confidence ≥ 0.45` 且非近场时显示，按 `pointerRelativeAngle` 做弹簧动画旋转；
6. **中心原点**：表示手机位置。

配色基线：

| 用途 | 颜色 |
|---|---|
| 深色背景 | `#0B111A` |
| 卡片/面板 | `#131C2B` / `#1E293B` |
| 强调青色（追踪） | `#00E5FF` |
| 近场绿色 | `#00E676` |
| 校准/静音琥珀 | `#FFB300` |
| 文字次级 | `#94A3B8` / `#64748B` |

### 7.3 状态文案

| 状态 | 标题 | 副标题 |
|---|---|---|
| 无结果 | 正在搜寻目标信号… | 请开启蓝牙并在房间内缓慢走动 |
| 近场 | 目标就在眼前！ | 已进入 0.5 米近场范围，手机正在震动提示 |
| 置信度低 | 请原地缓慢旋转一圈 | 将手机平端胸前，利用人体遮挡校准方向 |
| 追踪中 | 已锁定信号方向 | 沿箭头指向前进，音调越尖锐代表越接近 |

### 7.4 设备选择弹窗

- 标题“选择要追踪的蓝牙设备”，副标题显示“已优先置顶手机历史连接设备与 Fitbit 特征设备（共 N 个）”；
- 列表项显示：设备名、标签（“系统已配对 / 后台已连接”或“Fitbit 特征”）、MAC 地址、当前 RSSI（≥ -65 dBm 绿色）；
- 排序：系统历史 > Fitbit 特征 > 信号强度；
- 点击条目即选中并锁定；
- 底部按钮：“忘记当前设备”（红色）与“取消”（已有锁定目标时）；
- 无设备时显示加载指示 + “正在扫描周围 BLE 广播信号…”；
- 空列表时弹窗不可通过空白处误关闭（未锁定目标时）。

---

## 8. 数据持久化

使用 Jetpack Preferences DataStore（异步、Flow 响应式、无主线程 ANR 风险）：

```kotlin
private val Context.fitbitFinderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "fitbit_finder_prefs"
)

class DeviceStorageRepository(private val context: Context) {
    private object Keys {
        val SAVED_MAC = stringPreferencesKey("saved_target_mac")
        val SAVED_NAME = stringPreferencesKey("saved_target_name")
    }

    val savedTargetFlow: Flow<SavedTargetDevice?> = context.fitbitFinderDataStore.data
        .map { prefs ->
            val mac = prefs[Keys.SAVED_MAC]
            if (mac.isNullOrBlank()) null
            else SavedTargetDevice(mac, prefs[Keys.SAVED_NAME] ?: "Fitbit Air")
        }

    suspend fun saveTargetDevice(macAddress: String, deviceName: String) {
        context.fitbitFinderDataStore.edit { prefs ->
            prefs[Keys.SAVED_MAC] = macAddress.uppercase()
            prefs[Keys.SAVED_NAME] = deviceName
        }
    }

    suspend fun clearSavedDevice() {
        context.fitbitFinderDataStore.edit { prefs ->
            prefs.remove(Keys.SAVED_MAC)
            prefs.remove(Keys.SAVED_NAME)
        }
    }
}
```

行为约束：

- App 初始化期间 `isInitializing = true`，DataStore 首次发射后再置 `false`；
- 保存/清除后自动触发 `savedTargetFlow`，Controller 更新锁定状态并 reset 算法（切换目标时清空扇区历史、滤波状态与蜂鸣信号）；
- DataStore 只保存目标 MAC 与显示名，不保存敏感信息。

---

## 9. 开发实施

### 9.1 推荐工程结构

```text
app/src/main/java/com/findmydevices/
├── MainActivity.kt
├── data/
│   ├── DeviceStorageRepository.kt
│   └── SystemBluetoothHistoryHelper.kt
├── bluetooth/
│   ├── BleTrackerController.kt
│   └── ScannedBleDevice.kt
├── algorithm/
│   └── BleDirectionFinder.kt
├── sensor/
│   └── SensorYawProvider.kt
├── feedback/
│   └── ProximityBeeper.kt
└── ui/
    ├── FitbitTrackerHostScreen.kt
    ├── FitbitRadarScreen.kt
    └── DeviceSelectionDialog.kt
```

### 9.2 权限与 Manifest

```xml
<!-- Android 12+ 蓝牙扫描/连接（按需请求运行时权限） -->
<uses-permission
    android:name="android.permission.BLUETOOTH_SCAN"
    android:usesPermissionFlags="neverForLocation" />
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT" />

<!-- Android 11 及以下 BLE 扫描所需定位权限 -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />

<!-- 近场触觉反馈 -->
<uses-permission android:name="android.permission.VIBRATE" />
```

运行时权限流程：

- Android 12+：请求 `BLUETOOTH_SCAN` + `BLUETOOTH_CONNECT`；
- Android 6–11：请求 `ACCESS_FINE_LOCATION`，并检查系统定位开关是否开启（BLE 扫描依赖）；
- 未授权时展示引导说明，不启动扫描；权限变化后重新检查蓝牙开关与扫描器可用性；
- API 31+ 调用 `bondedDevices`、`getConnectedDevices()` 需要 `BLUETOOTH_CONNECT` 运行时权限，注意 `@SuppressLint("MissingPermission")` 仅用于已检查权限的路径。

### 9.3 Gradle 依赖

```kotlin
dependencies {
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.compose.material:material-icons-extended:1.7.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Compose BOM / Material3 / activity-compose 等基础模板依赖按项目现有版本添加
}
```

### 9.4 核心模块实现要点

#### 9.4.1 姿态角提供者

```kotlin
class SensorYawProvider(
    context: Context,
    private val onYawChanged: (Float) -> Unit
) : SensorEventListener {
    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    fun start() {
        rotationSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientation)
        val yaw = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0).toFloat()
        onYawChanged(yaw)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE 时可通知 UI 提示校准
    }
}
```

#### 9.4.2 `BleDirectionFinder`（核心算法）

```kotlin
class BleDirectionFinder {
    private var xEst = -75.0
    private var pEst = 1.0
    private val qNoise = 0.05
    private val rNoise = 4.0

    private val sectorCount = 12
    private val sectorStep = 360.0 / sectorCount
    private val sectorRssi = DoubleArray(sectorCount) { -100.0 }
    private val sectorLastUpdate = LongArray(sectorCount) { 0L }
    private val sectorVisited = BooleanArray(sectorCount) { false }

    fun reset() {
        xEst = -75.0
        pEst = 1.0
        sectorRssi.fill(-100.0)
        sectorLastUpdate.fill(0L)
        sectorVisited.fill(false)
    }

    fun update(rawRssi: Int, yawDeg: Float, timestampMs: Long): FinderResult {
        val filteredRssi = applyKalmanFilter(rawRssi.toDouble())
        updateSectors(filteredRssi, yawDeg.toDouble(), timestampMs)

        val (targetAzimuth, confidence) = computeTargetDirection()
        val relativeAngle = (targetAzimuth - yawDeg + 540.0) % 360.0 - 180.0
        val distanceMeters = 10.0.pow((-60.0 - filteredRssi) / (10.0 * 2.5))

        val heatList = (0 until sectorCount).map { i ->
            if (!sectorVisited[i]) -1f
            else ((sectorRssi[i] + 95.0) / 50.0).coerceIn(0.0, 1.0).toFloat()
        }

        return FinderResult(
            filteredRssi = filteredRssi,
            estimatedDistance = distanceMeters,
            targetAbsoluteAzimuth = targetAzimuth,
            pointerRelativeAngle = relativeAngle,
            directionConfidence = confidence,
            isNearField = filteredRssi >= -48.0 || distanceMeters <= 0.5,
            sectorHeatList = heatList
        )
    }

    private fun applyKalmanFilter(measurement: Double): Double {
        val pPred = pEst + qNoise
        val kGain = pPred / (pPred + rNoise)
        xEst += kGain * (measurement - xEst)
        pEst = (1.0 - kGain) * pPred
        return xEst
    }

    private fun updateSectors(rssi: Double, yaw: Double, nowMs: Long) {
        val sigma = 25.0
        val tauMs = 8000.0
        for (i in 0 until sectorCount) {
            val centerAngle = i * sectorStep
            val diff = angularDiff(yaw, centerAngle)
            val spatialWeight = exp(-(diff * diff) / (2.0 * sigma * sigma))
            if (spatialWeight > 0.15) {
                if (!sectorVisited[i]) {
                    sectorRssi[i] = rssi
                    sectorVisited[i] = true
                } else {
                    val dt = (nowMs - sectorLastUpdate[i]).coerceAtLeast(10L)
                    val timeAlpha = 1.0 - exp(-dt / tauMs)
                    val alpha = (timeAlpha * spatialWeight).coerceIn(0.05, 0.8)
                    sectorRssi[i] = (1.0 - alpha) * sectorRssi[i] + alpha * rssi
                }
                sectorLastUpdate[i] = nowMs
            }
        }
    }

    private fun computeTargetDirection(): Pair<Double, Double> {
        val visited = sectorVisited.indices.filter { sectorVisited[it] }
        if (visited.isEmpty()) return 0.0 to 0.0

        val maxIdx = visited.maxByOrNull { sectorRssi[it] } ?: 0
        val maxVal = sectorRssi[maxIdx]
        val minVal = visited.minOf { sectorRssi[it] }

        var vx = 0.0
        var vy = 0.0
        for (offset in -1..1) {
            val idx = (maxIdx + offset + sectorCount) % sectorCount
            if (sectorVisited[idx]) {
                val powerMw = 10.0.pow(sectorRssi[idx] / 10.0)
                val rad = Math.toRadians(idx * sectorStep)
                vx += powerMw * cos(rad)
                vy += powerMw * sin(rad)
            }
        }

        val targetDeg = (Math.toDegrees(atan2(vy, vx)) + 360.0) % 360.0
        val coverage = visited.size.toDouble() / sectorCount
        val spreadScore = ((maxVal - minVal) / 8.0).coerceIn(0.0, 1.0)
        return targetDeg to (coverage * 0.4 + spreadScore * 0.6).coerceIn(0.0, 1.0)
    }

    private fun angularDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }
}
```

#### 9.4.3 系统历史设备提取

```kotlin
object SystemBluetoothHistoryHelper {
    @SuppressLint("MissingPermission")
    fun getKnownFitbitDevices(context: Context): List<HistoricalBleDevice> {
        val bluetoothManager =
            context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: return emptyList()
        val adapter = bluetoothManager.adapter ?: return emptyList()
        val resultMap = LinkedHashMap<String, HistoricalBleDevice>()

        adapter.bondedDevices?.forEach { device ->
            if (isFitbitCandidate(device)) {
                resultMap[device.address.uppercase()] = HistoricalBleDevice(
                    macAddress = device.address.uppercase(),
                    name = device.name ?: "Fitbit 设备",
                    sourceLabel = "系统已配对"
                )
            }
        }

        val connectedGatt = bluetoothManager.getConnectedDevices(BluetoothProfile.GATT)
        connectedGatt.forEach { device ->
            val mac = device.address.uppercase()
            if (isFitbitCandidate(device) && !resultMap.containsKey(mac)) {
                resultMap[mac] = HistoricalBleDevice(
                    macAddress = mac,
                    name = device.name ?: "Fitbit 设备",
                    sourceLabel = "后台已连接"
                )
            }
        }
        return resultMap.values.toList()
    }

    @SuppressLint("MissingPermission")
    private fun isFitbitCandidate(device: BluetoothDevice): Boolean {
        val name = device.name ?: return false
        return name.contains("Fitbit", ignoreCase = true) ||
            name.contains("Air", ignoreCase = true) ||
            name.contains("Charge", ignoreCase = true) ||
            name.contains("Inspire", ignoreCase = true)
    }
}
```

#### 9.4.4 `BleTrackerController` 关键逻辑

```kotlin
class BleTrackerController(
    private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter?,
    private val directionFinder: BleDirectionFinder,
    private val beeper: ProximityBeeper,
    private val storageRepo: DeviceStorageRepository,
    private val scope: CoroutineScope
) {
    private val fitbitUuid = ParcelUuid.fromString("0000fd62-0000-1000-8000-00805f9b34fb")
    private val scanner: BluetoothLeScanner? get() = bluetoothAdapter?.bluetoothLeScanner

    private var isScanning = false
    private val discoveredMap = ConcurrentHashMap<String, ScannedBleDevice>()
    private var systemHistoryMap: Map<String, HistoricalBleDevice> = emptyMap()

    private val _scannedDevices = MutableStateFlow<List<ScannedBleDevice>>(emptyList())
    val scannedDevices: StateFlow<List<ScannedBleDevice>> = _scannedDevices.asStateFlow()

    private val _isInitializing = MutableStateFlow(true)
    val isInitializing: StateFlow<Boolean> = _isInitializing.asStateFlow()

    private val _lockedDevice = MutableStateFlow<SavedTargetDevice?>(null)
    val lockedDevice: StateFlow<SavedTargetDevice?> = _lockedDevice.asStateFlow()

    private val _finderResult = MutableStateFlow<BleDirectionFinder.FinderResult?>(null)
    val finderResult: StateFlow<BleDirectionFinder.FinderResult?> = _finderResult.asStateFlow()

    @Volatile
    var currentPhoneYawDeg: Float = 0f

    init {
        scope.launch {
            val historyList = SystemBluetoothHistoryHelper.getKnownFitbitDevices(context)
            systemHistoryMap = historyList.associateBy { it.macAddress }

            storageRepo.savedTargetFlow.collect { saved ->
                if (saved != null) {
                    if (_lockedDevice.value?.macAddress != saved.macAddress) {
                        directionFinder.reset()
                        _finderResult.value = null
                        _lockedDevice.value = saved
                    }
                } else if (_lockedDevice.value == null && historyList.size == 1) {
                    val auto = SavedTargetDevice(historyList.first().macAddress, historyList.first().name)
                    directionFinder.reset()
                    _finderResult.value = null
                    _lockedDevice.value = auto
                    storageRepo.saveTargetDevice(auto.macAddress, auto.deviceName)
                } else {
                    _lockedDevice.value = null
                }
                _isInitializing.value = false
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        @SuppressLint("MissingPermission")
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val nowMs = SystemClock.elapsedRealtime()
            val mac = result.device.address.uppercase()
            val historyInfo = systemHistoryMap[mac]
            val rawName = result.scanRecord?.deviceName
                ?: result.device.name
                ?: historyInfo?.name
                ?: "未知 BLE 设备"

            val hasFitbitUuid =
                result.scanRecord?.serviceUuids?.contains(fitbitUuid) == true
            val hasFitbitName =
                rawName.contains("Fitbit", ignoreCase = true) ||
                    rawName.contains("Air", ignoreCase = true)

            discoveredMap[mac] = ScannedBleDevice(
                macAddress = mac,
                displayName = rawName,
                rssi = result.rssi,
                isLikelyFitbit = hasFitbitUuid || hasFitbitName || historyInfo != null,
                isSystemPairedHistory = historyInfo != null,
                historySourceLabel = historyInfo?.sourceLabel,
                lastSeenMs = nowMs
            )
            discoveredMap.entries.removeIf { nowMs - it.value.lastSeenMs > 12_000L }

            _scannedDevices.value = discoveredMap.values.sortedWith(
                compareByDescending<ScannedBleDevice> { it.isSystemPairedHistory }
                    .thenByDescending { it.isLikelyFitbit }
                    .thenByDescending { it.rssi }
            )

            val targetMac = _lockedDevice.value?.macAddress
            if (targetMac != null && mac == targetMac) {
                val tracking = directionFinder.update(result.rssi, currentPhoneYawDeg, nowMs)
                _finderResult.value = tracking
                beeper.updateSignal(tracking)
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        if (isScanning) return
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanner?.startScan(null, settings, scanCallback)
        isScanning = true
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        if (!isScanning) return
        scanner?.stopScan(scanCallback)
        isScanning = false
    }

    fun lockAndSaveDevice(device: ScannedBleDevice) {
        val target = SavedTargetDevice(device.macAddress, device.displayName)
        if (_lockedDevice.value?.macAddress != target.macAddress) {
            directionFinder.reset()
            _finderResult.value = null
            _lockedDevice.value = target
            beeper.updateSignal(null)
        }
        scope.launch { storageRepo.saveTargetDevice(target.macAddress, target.deviceName) }
    }

    fun forgetSavedDevice() {
        directionFinder.reset()
        _finderResult.value = null
        _lockedDevice.value = null
        beeper.updateSignal(null)
        scope.launch { storageRepo.clearSavedDevice() }
    }
}
```

> 实现提示：`savedTargetFlow` 在清除后再次发射；上述 `collect` 中若当前无锁定设备且系统历史恰有 1 台，可能会在“忘记”后再次自动锁定那台历史设备。若产品希望“忘记后必须手动重选”，应在 `forgetSavedDevice()` 设置一个会话级 `suppressAutoLock` 标志或调整 P2 自动锁定仅在冷启动执行。

#### 9.4.5 音频与触觉引擎

```kotlin
class ProximityBeeper(context: Context) {
    private val sampleRate = 44100
    private var audioTrack: AudioTrack? = null
    private var feedbackJob: Job? = null

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    @Volatile private var currentRssi: Double = -95.0
    @Volatile private var estimatedDistance: Double = 99.0
    @Volatile private var isAlignedWithTarget: Boolean = false
    @Volatile private var hasSignal: Boolean = false

    fun toggleMute() { _isMuted.value = !_isMuted.value }

    fun updateSignal(result: BleDirectionFinder.FinderResult?) {
        if (result == null) {
            hasSignal = false
            return
        }
        hasSignal = true
        currentRssi = result.filteredRssi
        estimatedDistance = result.estimatedDistance
        isAlignedWithTarget =
            result.directionConfidence >= 0.5 && abs(result.pointerRelativeAngle) <= 25.0
    }

    fun start(scope: CoroutineScope) {
        if (feedbackJob?.isActive == true) return
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .apply { play() }

        feedbackJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                if (!hasSignal) {
                    delay(150L)
                    continue
                }
                val proximity = ((currentRssi + 90.0) / 48.0).coerceIn(0.0, 1.0)
                val frequencyHz = 440.0 * 2.0.pow(2.5 * proximity)
                val beepDurationMs = (90.0 - 40.0 * proximity).toInt()
                val intervalMs = (900.0 - 780.0 * proximity).toLong()

                if (estimatedDistance <= 0.5 || currentRssi >= -52.0) {
                    triggerNearFieldHaptic(isVeryClose = estimatedDistance <= 0.25)
                }
                if (!_isMuted.value) {
                    val pcm = generateToneBuffer(frequencyHz, beepDurationMs, isAlignedWithTarget)
                    audioTrack?.write(pcm, 0, pcm.size)
                    delay((intervalMs - beepDurationMs).coerceAtLeast(35L))
                } else {
                    delay(intervalMs.coerceAtLeast(80L))
                }
            }
        }
    }

    private fun triggerNearFieldHaptic(isVeryClose: Boolean) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val id = if (isVeryClose) VibrationEffect.EFFECT_HEAVY_CLICK
                     else VibrationEffect.EFFECT_DOUBLE_CLICK
            vib.vibrate(VibrationEffect.createPredefined(id))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(if (isVeryClose) 60L else 35L)
        }
    }

    private fun generateToneBuffer(
        freqHz: Double, durationMs: Int, addHarmonic: Boolean
    ): ShortArray {
        val numSamples = (sampleRate * durationMs) / 1000
        val buffer = ShortArray(numSamples)
        val fadeSamples = (sampleRate * 0.005).toInt().coerceAtMost(numSamples / 3)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            var sample = sin(2.0 * PI * freqHz * t)
            if (addHarmonic) {
                sample = 0.8 * sample + 0.2 * sin(2.0 * PI * (freqHz * 3.0) * t)
            }
            val env = when {
                i < fadeSamples -> 0.5 * (1.0 - cos(PI * i / fadeSamples))
                i > numSamples - fadeSamples ->
                    0.5 * (1.0 - cos(PI * (numSamples - i) / fadeSamples))
                else -> 1.0
            }
            buffer[i] = (sample * env * Short.MAX_VALUE * 0.85).toInt().toShort()
        }
        return buffer
    }

    fun stop() {
        feedbackJob?.cancel()
        feedbackJob = null
        vibrator?.cancel()
        audioTrack?.apply { pause(); flush(); release() }
        audioTrack = null
    }
}
```

#### 9.4.6 Compose UI 实现要点

- `FitbitTrackerHostScreen(controller, beeper, phoneYawDeg)`：
  - `collectAsState()` 订阅 `isInitializing`、`scannedDevices`、`lockedDevice`、`finderResult`、`isMuted`；
  - `var manualOpenPicker by remember { mutableStateOf(false) }`；
  - `showDevicePicker = !isInitializing && (lockedDevice == null || manualOpenPicker)`；
  - `FitbitRadarScreen(result, phoneYawDeg)` 绘制 Canvas；
  - 顶部 `Row` 放 `MuteToggleChip` 与目标设备胶囊；
  - 弹窗 `onSelectDevice = { controller.lockAndSaveDevice(it); manualOpenPicker = false }`，`onForgetDevice` 调用 `controller.forgetSavedDevice()`。
- `FitbitRadarScreen`：
  - 用 `animateFloatAsState` + `spring` 平滑指针角度；
  - `rememberInfiniteTransition` 驱动 1.8 s 脉冲波纹；
  - `Canvas` 中先按 `-phoneYawDeg` 旋转绘制 12 扇区弧，再按 `pointerRelativeAngle` 绘制箭头；
  - 底部遥测卡显示距离、滤波 RSSI、置信度。
- `DeviceSelectionDialog`：
  - `AlertDialog` + `LazyColumn`，按前述排序与标签展示；
  - 点击条目触发选择；支持“忘记当前设备”/“取消”。
- 生命周期：`DisposableEffect`/`LifecycleEventObserver` 在 `ON_RESUME` 启动扫描、传感器与蜂鸣器，在 `ON_PAUSE` 停止并释放；或由 `ViewModel.onCleared()` 兜底清理。

### 9.5 生命周期与资源清理清单

| 资源 | 启动时机 | 释放时机 | 释放动作 |
|---|---|---|---|
| `BluetoothLeScanner` | 进入追踪页 / `ON_RESUME` | `ON_PAUSE` / `onCleared` | `stopDiscovery()` |
| `SensorManager` 监听 | 页面开始 | `ON_PAUSE` / 销毁 | `unregisterListener` |
| `AudioTrack` + 协程 | 开始追踪 | `ON_PAUSE` / 销毁 | `feedbackJob.cancel()`、`pause/flush/release` |
| `Vibrator` | 近场触发时 | 销毁/停止 | `cancel()` |
| DataStore 收集协程 | Controller 初始化 | `viewModelScope` 取消 | 自动取消 |
| 设备列表缓存 | 扫描期间 | 退出页面 | 清空 `discoveredMap` 可选 |

---

## 10. 测试与验收计划

### 10.1 单元测试

- **卡尔曼滤波**：输入阶跃/噪声序列，验证输出收敛、边界与数值稳定；
- **扇区算法**：
  - `angularDiff` 跨 0°/360° 正确；
  - 单方向输入时最强扇区与相对角计算正确；
  - 顺时针/逆时针旋转扫描时方向估计跟随正确；
  - `reset()` 清空全部状态；
  - 置信度随覆盖扇区数与极差单调增加；
- **距离/反馈映射**：RSSI 为 -90 / -66 / -42 dBm 时 `p`、频率、间隔、时长、`isNearField` 符合公式；
- **音频缓冲**：长度、首尾淡入淡出采样归零、无越界；
- **持久化**：保存/读取/清除 Flow 发射正确（用测试 DataStore 或 fake Repository）。

### 10.2 仪器/集成测试

- 权限拒绝/允许、蓝牙关闭/开启时页面状态与提示；
- 冷启动：
  - 有保存 MAC → 不闪现弹窗，直接进入；
  - 无保存 + 仅 1 台系统历史 → 自动锁定；
  - 多台历史 → 弹窗中历史设备置顶；
- 多设备切换与“忘记设备”；
- 静音切换：音频停止但近场震动与雷达继续；
- 生命周期：切后台/旋转屏幕/退出后无扫描、无音频泄漏。

### 10.3 实机测试矩阵（Pixel + Fitbit Air / 同规格 BLE 信标）

| 维度 | 用例 |
|---|---|
| 距离 | 0.25 m、0.5 m、1 m、2 m、3 m、5 m |
| 环境 | 空旷桌面、布艺沙发/床、木质柜、隔墙、金属家具附近 |
| 姿态 | 手机平端胸前旋转 360°、不同握持方向、快速/慢速旋转 |
| 干扰 | 多台 BLE 设备、Wi-Fi/微波炉附近、有人走动 |
| 设备状态 | 未配对、已配对、后台 GATT 连接、MAC 轮换（如有） |

记录指标：指针方位误差、置信度变化、近场触发点、蜂鸣频率/节奏主观清晰度、震动体感、误报/漏报。

### 10.4 验收口径

- 所有单元测试通过；
- 关键路径（权限 → 扫描 → 自动/手动锁定 → 追踪 → 静音/忘记）无崩溃；
- 实机 2–5 m 室内环境可稳定引导用户靠近至 0.5 m 内；
- 在用户按提示旋转扫描后方向指针明显指向目标大致方向（具体误差门槛按首轮实测数据确定）；
- 无明显音频爆音，退出后无资源占用。

---

## 11. 开发里程碑（建议）

| 阶段 | 内容 | 交付物 |
|---|---|---|
| M0 工程骨架 | 创建 Android 项目、Compose、权限申请、基础导航/页面 | 可安装运行的空白版 |
| M1 设备发现与持久化 | `SystemBluetoothHistoryHelper`、DataStore、扫描与三级预锁定、设备列表弹窗 | 可发现/锁定/记忆设备 |
| M2 算法与传感器 | `SensorYawProvider`、`BleDirectionFinder`、单元测试 | 输出滤波 RSSI/方向/距离/热度 |
| M3 多模态反馈 | `ProximityBeeper` 音频合成、静音、近场震动 | 可盲操听声辨位 |
| M4 雷达 UI | `FitbitRadarScreen`、顶部控制条、遥测卡、设备弹窗完善 | 完整交互界面 |
| M5 实机校准与打磨 | 阈值/参数标定、性能与电量优化、异常处理、验收测试 | 可交付版本 |

---

## 12. 风险与应对

| 风险 | 影响 | 应对 |
|---|---|---|
| 人体遮挡差异不明显（握持方式/体型/环境） | 方向指针不稳定或反向 | 强化旋转校准引导；增加走动趋势校验；实机标定扇区数与高斯 σ；必要时提示用户调整握持姿态 |
| 室内多径与信号抖动 | RSSI 跳变、距离估算偏差大 | Kalman + 长时间窗口；距离仅作趋势；UI 不承诺精确距离 |
| 设备 MAC 轮换/RPA | 保存的 MAC 失效 | 系统配对解析 RPA；提示重新选择；后续支持按服务 UUID/名称+信号特征辅助匹配 |
| 权限被拒/蓝牙关闭 | 无法扫描 | 明确引导页与错误提示；权限恢复后自动重试 |
| Android 扫描节流 | 频繁切换导致扫描失效 | 单次启动全量扫描 + 内存过滤；切换目标不重启扫描 |
| 音频/震动耗电与打扰 | 电量消耗、公共场合不适 | 静音开关独立于震动；近场震动限频；页面暂停即释放 AudioTrack 与传感器 |
| 传感器不可靠（磁场干扰） | 偏航角漂移 | `onAccuracyChanged` 提示校准（8 字形）并提示避开磁吸配件 |

---

## 13. 后续演进

- 走动趋势与步频检测融合，自动识别错误方向峰；
- 自适应参数校准（按设备/环境估计 `A`、`n`、`σ`）；
- 记录匿名调试日志/CSV 导出，便于线下分析 RSSI 与方向曲线；
- 支持 Wear OS 手表端震动/方向提示，或蓝牙信标/UWB 辅助；
- 若 Fitbit 设备支持通过官方接口设置静音闹钟，可在无法找到时提供“最后一招”：短暂触发手环震动/闹钟（需设备与授权支持，非当前范围）。

---

## 附录 A：核心公式速查

```text
Yaw:          θ_yaw = (toDegrees(orientation[0]) + 360°) mod 360°

Kalman:       P⁻ = P + Q
              K = P⁻ / (P⁻ + R)
              x̂ += K(z - x̂)
              P = (1 - K)P⁻
              Q = 0.05, R = 4.0, x̂₀ = -75, P₀ = 1.0

Sector:       φ_i = i × 30°, i = 0..11
              w = exp(-angularDiff(θ_yaw, φ_i)² / (2 × 25²))
              α = clamp((1 - e^(-Δt/8000)) × w, 0.05, 0.8)
              S_i = (1 - α)S_i + α × x̂

Direction:    P_j = 10^(S_j/10)
              V = Σ P_j [cos φ_j, sin φ_j]  (j = i*-1, i*, i*+1)
              θ_target = atan2(V_y, V_x)
              Δψ = (θ_target - θ_yaw + 540°) mod 360° - 180°
              confidence = clamp(coverage × 0.4 + (S_max - S_min)/8 × 0.6, 0, 1)

Distance:     d = 10^((A - x̂) / (10n)), A = -60 dBm, n = 2.5

Audio:        p = clamp((x̂ + 90)/48, 0, 1)
              f = 440 × 2^(2.5p) Hz
              T_interval = 900 - 780p ms
              T_beep = 90 - 40p ms
              aligned: confidence ≥ 0.5 且 |Δψ| ≤ 25° → 叠加 20% 三次谐波
```

## 附录 B：参考来源

- Gemini 分享对话：[Pixel 查找 Fitbit Air（含算法与 UI 讨论）](https://gemini.google.com/share/3b177b87e3b5af554dc119b6328eca71?skid=3ad57625-a4fa-4bcd-97a0-54560816d6fc)
- Android 官方文档：Bluetooth LE scanning、SensorManager（`TYPE_ROTATION_VECTOR`）、AudioTrack、VibratorManager、Jetpack DataStore、Jetpack Compose Canvas。
