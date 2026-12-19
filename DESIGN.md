# FindMyDevices 架构与设计基线
| 项目 | 内容 |
|---|---|
| 文档版本 | v1.1（精炼单一真相源） |
| 当前状态 | 设计基线（pre-M0，待构建工程骨架与实机校准） |
| 目标平台 | Android 11+（`minSdk = 30`, `compileSdk = 35`, `targetSdk = 35`，Android 12+ 与 Google Pixel 优先） |
| 工具链基线 | Kotlin + Jetpack Compose (Material 3) + Coroutines/StateFlow + Preferences DataStore；JDK 17（兼容 JBR 21）；Gradle `8.13+`（Version Catalog） |
| 详细参考 | 完整背景公式与参考代码片段见 [docs/specs/design-and-development.md](docs/specs/design-and-development.md)（冲突时以本文档为准） |

### 相对 v1.0 详设的架构演进

1. **轻量双模块拆分**：由单 `:app` 模块演进为 `:core:finder`（纯 JVM Kotlin，编译器强制隔离 `android.*`）+ `:app`（Android 硬件与 Compose UI），实现算法秒级单测与 AI 编码边界隔离。
2. **手动 DI + 硬件接口抽象**：采用 `AppContainer` + AndroidX `ViewModel` + 纯 Kotlin 硬件端口接口，避免 Hilt/KSP 编译开销，便于以 Fake 驱动全链路测试。
3. **通用命名 + `DeviceProfile`**：UI、持久化与核心引擎采用通用命名（`TrackerHostScreen`、`DeviceRadarScreen`、`DeviceFinderPrefs`），将服务 UUID 与名称关键词收敛到 `DeviceProfile`（首版内置 `DeviceProfiles.Fitbit` 预设）。
4. **忘记设备不自动重锁**：明确 P2 系统历史自动锁定**仅在冷启动生效**；用户触发 `forgetSavedDevice()` 后在当前会话置 `suppressAutoLock = true` 并保持设备选择器打开。

---

## 1. 背景、目标与约束

### 1.1 问题与产品目标

面向无屏幕、无 GPS、未接入 Google Find Hub 网络的近场 BLE 设备（首版针对 Fitbit Air），解决室内寻物三大痛点：**无法地图定位、单向全向天线无方向感、走动时无法持续盯屏**。

核心目标：
- **多模态近场引导**：通过实时变调/变速蜂鸣 + 12 扇区雷达方向指针 + 0.5 m 近场震动引导接近目标；
- **姿态融合定向**：结合手机旋转矢量传感器与人体遮挡造成的前后向信号差（典型 6–12 dB），估计目标相对手机朝向的方位；
- **自动识别与记忆**：通过三级预锁定漏斗自动锁定已记忆或系统已配对目标，支持切换、忘记设备与独立静音；
- **纯离线运行**：不依赖云端服务、账号体系或后台常驻定位。

### 1.2 非目标（Non-goals）

- 不做远程地图定位、历史轨迹、后台长期常驻扫描（首版限定前台寻物页）；
- 不做物理级 AoA 测向或厘米级精确测距（距离仅作趋势参考，UI 需标明“约”）；
- 不修改/破解设备固件或调用未公开厂商协议；
- 不保证隔墙、跨楼层或目标设备关机/无广播时仍可检出。

### 1.3 平台与物理约束

- **扫描节流限制**：Android 对同一应用 30 秒内 `startScan()` 启停次数有限制（约 5 次）。页面进入时只启动一次全量扫描，在内存层按 MAC 与 `DeviceProfile` 过滤，切换目标不重启底层扫描。
- **硬件依赖**：需要 BLE 扫描、`Sensor.TYPE_ROTATION_VECTOR` 传感器、线性马达（`VibratorManager`）。

---

## 2. 双模块分层架构与接口契约

依赖方向严格单向：`:app -> :core:finder`。`:core:finder` 使用 `kotlin("jvm")` 插件，禁止任何 `android.*` 或 `androidx.*` 导入。

```text
+------------------------------------------------------------------------+
| :app  表现层（Jetpack Compose + ViewModel + AppContainer）             |
|  - TrackerHostScreen / DeviceRadarScreen / DevicesScreen / CalibrationScreen |
|  - TrackerViewModel（持有生命周期，订阅 TrackerEngine StateFlow）      |
|  - AppContainer（手动装配核心引擎与 Android 硬件适配器）               |
+-----------------------------------^------------------------------------+
                                    | StateFlow<FinderUiState> / Actions
+-----------------------------------+------------------------------------+
| :core:finder  纯 JVM 领域与算法层（Zero Android Dependencies）         |
|  - TrackerEngine（三级预锁定、扫描缓存排序、状态流转与协调）           |
|  - BleDirectionFinder（1D Kalman + 12 扇区高斯空间投影与方向估计）     |
|  - DeviceMatcher / DeviceProfiles（Fitbit 预设：0xFD62 + 关键词）      |
|  - Ports：BleScanner / KnownDeviceHistoryProvider / YawSource /        |
|           FeedbackEngine / DeviceStorage / Clock                       |
+-----------------------------------^------------------------------------+
                                    | 端口实现（Adapter）
+-----------------------------------+------------------------------------+
| :app  硬件外设与持久化适配层                                           |
|  - AndroidBleScanner / SystemBluetoothHistoryHelper                    |
|  - SensorYawProvider (TYPE_ROTATION_VECTOR)                            |
|  - ProximityBeeper (AudioTrack PCM + VibratorManager)                  |
|  - DataStoreDeviceStorage (Preferences DataStore: DeviceFinderPrefs)   |
+------------------------------------------------------------------------+
```

### 2.1 `:core:finder` 核心端口与职责

| 接口 / 类 | 职责 | 关键契约 |
|---|---|---|
| `Clock` | 提供单调毫秒时间戳 | `elapsedRealtimeMs(): Long`（测试可注入虚拟时钟） |
| `BleScanner` | 抽象底层 BLE 全量扫描 | 发射 `BleAdvertisingPacket(mac, name, rssi, serviceUuids, timestampMs)` |
| `KnownDeviceHistoryProvider` | 读取系统已配对/后台 GATT 已连接/已连接 A2DP 音频设备 | `getKnownDevices(profile: DeviceProfile): List<HistoricalBleDevice>`（含 `isBleCapable` 与 `isConnectedAudioOutput` 标识） |
| `ConnectedRssiPoller` | 连接态不广播 BLE 设备的 GATT 兜底轮询 | `pollRssi(mac, intervalMs)` 通过 `readRemoteRssi()` 周期采样，取消即释放 GATT |
| `AudioDeviceRinger` | 已连接经典音频设备（A2DP）的定向寻物音播放 | `ringingMacAddress: StateFlow<String?>`, `startRinging(mac): Boolean`, `stopRinging()`（目标断连即停、绝不回退外放） |
| `YawSource` | 提供手机偏航角（0–360°）与传感器精度状态 | 暴露 `currentYawDeg: Float` 与精度不可靠提示状态 |
| `FeedbackEngine` | 多模态输出控制 | `start()`, `stop()`, `updateSignal(result)`, `toggleMute()`, `isMuted: StateFlow<Boolean>` |
| `DeviceStorage` | 持久化当前锁定目标 | `savedTargetFlow: Flow<SavedTargetDevice?>`, `save(...)`, `clear()` |
| `DeviceMatcher` | 按 `DeviceProfile` 判定设备匹配度 | 综合 Service UUID 与名称关键词标记 `matchesActiveProfile` |
| `TrackerEngine` | 协调初始化、预锁定漏斗、缓存清理、算法驱动 | 暴露 `isInitializing`, `scannedDevices`, `lockedDevice`, `finderResult`, `finderState` |

### 2.2 核心数据模型（`:core:finder/model`）

- `DeviceProfile(id, displayName, serviceUuids, nameKeywords)`：内置 `DeviceProfiles.Fitbit`（UUID `0000fd62-0000-1000-8000-00805f9b34fb`，关键词 `Fitbit`, `Air`, `Charge`, `Inspire`，忽略大小写）。
- `FinderConfig`：集中管理 Kalman（`x0`, `p0`, `q`, `r`）、扇区（`sectorCount = 12`, `sigmaDeg = 25.0`, `tauMs = 8000.0`, `minSpatialWeight = 0.15`, `maxEmaAlpha = 0.40`, `maxSectorWeight = 4.0`, `peakSwitchHysteresisDb = 2.0`, `azimuthSmoothingAlpha = 0.25`）、距离模型（家庭默认 `refRssiAt1m = -68.0`, `pathLossExponent = 2.7`）、状态阈值、扫描 TTL（`12_000L`）与设备页下拉刷新最短展示时长（`deviceRefreshMinDurationMs = 500L`）。
- `CalibrationPresets` / `CalibrationSettings`：提供通用家庭（`-68 / 2.7`）、手环防丢器（`-72 / 2.8`）、蓝牙耳机（`-66 / 2.6`）、手机音箱（`-62 / 2.5`）四套预设及 1 米实测基准覆盖。
- `HistoricalBleDevice(macAddress, name, sourceLabel, matchesActiveProfile, isBleCapable, isConnectedAudioOutput)`
- `ScannedBleDevice(macAddress, displayName, rssi?, matchesActiveProfile, isSystemPairedHistory, historySourceLabel, lastSeenMs, hasKnownName, isBleCapable, isConnectedAudioOutput)`
- `SavedTargetDevice(macAddress, deviceName)`
- `FinderState`：`SEARCHING` / `CALIBRATING_DIR` / `TRACKING` / `PROXIMITY_ALERT`
- `FinderResult(filteredRssi, estimatedDistance, targetAbsoluteAzimuth, pointerRelativeAngle, directionConfidence, isNearField, sectorHeatList)`

### 2.3 UDF 核心数据流

1. `SensorYawProvider` 以 `SENSOR_DELAY_GAME`（~50 Hz）更新当前手机偏航角 `θ_yaw`。
2. 初始化、前台恢复（`startSession()`）、切换至“设备” Tab 与设备页下拉刷新（`TrackerEngine.refreshDevices()`）均会增量同步系统已配对、后台 GATT 已连接与已连接 A2DP 音频输出设备：保留已发现 BLE 设备的实时 RSSI；BLE 设备（`isBleCapable = true`）预置为 `rssi = null`（待测），纯经典蓝牙（`[BR/EDR]`，`isBleCapable = false`）保留在已配对分区但不参与 P2 自动锁定、BLE 雷达选中或 GATT 轮询；前台恢复、切页与下拉刷新时立即清理超过 `12_000 ms` 未见的普通未知设备（已配对历史设备保留在顶部并回退为 `rssi = null`）；前台恢复与下拉刷新仅在扫描协程未处于活跃态时安全拉起 `SCAN_MODE_LOW_LATENCY` 全量扫描（扫描活跃时绝不停止重启）。
3. 列表保留已知名称/画像的粘性元数据，按 `isSystemPairedHistory` 降序 → `isBleCapable` 降序 → `isConnectedAudioOutput` 降序 → `matchesActiveProfile` 降序 → `hasKnownName` 降序 → 首次发现顺序稳定排列（不随实时 RSSI 跳动）发射至 UI；设备页默认隐藏无名信号并支持一键展开。
4. 若广播包 MAC 命中 `lockedDevice`，`TrackerEngine` 读取当前偏航角并调用 `BleDirectionFinder.update(rssi, yawDeg, nowMs)`，产出 `FinderResult` 与 `FinderState` 同步驱动 Compose 雷达与 `ProximityBeeper`；若锁定的 BLE 设备已连接且停止发广播（静默超过 `2_000 ms` 或历史设备冷启动无广播），自动切换 `ConnectedRssiPoller` 通过 `BluetoothGatt.readRemoteRssi()` 轮询并驱动算法与蜂鸣，一旦被动广播恢复或退出页面立即释放 GATT。对已连接 A2DP 音频的纯经典蓝牙设备，用户点击“播放寻物音”时由 `AndroidAudioDeviceRinger` 经 `AudioTrack.setPreferredDevice()` 定向输出 2200→3600 Hz 双脉冲渐强线性扫频音（6 个周期从 15% 升至 100%，60 秒自动停止，断连/切后台/锁定目标即停，期间抑制 BLE 蜂鸣避免混音）。

---

## 3. 设备发现、三级预锁定与持久化

### 3.1 三级预锁定漏斗（冷启动）

| 优先级 | 数据来源 | 匹配规则 | 行为 |
|---|---|---|---|
| **P1** | Preferences DataStore（`DeviceFinderPrefs`） | 存在 `saved_target_mac` | 跳过选择弹窗，直接锁定并启动追踪 |
| **P2** | `BluetoothAdapter.bondedDevices` + `BluetoothManager.getConnectedDevices(GATT)` | 名称命中激活的 `DeviceProfile.nameKeywords` | **仅在冷启动且 `!suppressAutoLock` 时**：唯一命中自动锁定并写入 DataStore；命中 `>= 2` 台则弹出选择器并置顶 |
| **P3** | 实时 BLE 广播 | 携带 `DeviceProfile.serviceUuids`（如 `0xFD62`）或名称匹配关键词 | 弹出选择器，标记匹配标签并排在普通未知设备之前 |

### 3.2 状态约束与 RPA 处理

- **防冷启动闪屏**：`isInitializing` 初始为 `true`，等待系统历史读取与 DataStore 首次发射完成后再置 `false`；冷启动完成后若无锁定目标，直接落到“设备” Tab，不再弹出遮挡空雷达的弹窗。
- **忘记设备行为**：`forgetSavedDevice()` 必须先置会话级 `suppressAutoLock = true`，再清空算法状态、置空 `lockedDevice`、清除 DataStore 并切换至“设备” Tab，防止 DataStore 发射 `null` 后触发 P2 立即自动重锁同一台唯一历史设备。
- **私有随机地址（RPA）**：系统级配对交换 IRK 后，Android 协议栈会将解析后的固定身份地址提供给 `bondedDevices`，可稳定按 MAC 命中；未系统配对且发生 MAC 轮换时，引导用户通过顶部目标胶囊重新选择并覆盖保存。

---

## 4. 核心算法与状态机

所有参数集中于 `FinderConfig`，默认值需在真机校准后微调并记录至 `docs/calibration/`。

### 4.1 姿态解算与 1D 卡尔曼滤波

- **姿态角**：优先使用无磁力计的 `Sensor.TYPE_GAME_ROTATION_VECTOR`（不可用时降级回退 `Sensor.TYPE_ROTATION_VECTOR`），通过 `World_Up × X_dev`（`atan2(-R[3], R[0])`）计算水平航向 `θ_yaw ∈ [0°, 360°)`（侧放时退化回退 `+Y_dev` 或上次有效值），避免俯仰竖握接近 90° 时万向节锁翻转；`MainActivity` 锁定竖屏以保持设备坐标系稳定。仅在回退至 `TYPE_ROTATION_VECTOR` 且 `onAccuracyChanged` 报 `SENSOR_STATUS_UNRELIABLE` 时提示磁干扰校准。
- **Kalman 预测与更新**（`A = 1, H = 1`, `x̂₀ = -75.0 dBm`, `P₀ = 1.0`, `Q = 0.05`, `R = 4.0`）：
  - `P_{k|k-1} = P_{k-1|k-1} + Q`
  - `K_k = P_{k|k-1} / (P_{k|k-1} + R)`
  - `x̂_k = x̂_{k-1} + K_k · (z_k - x̂_{k-1})`, `P_k = (1 - K_k) · P_{k|k-1}`

### 4.2 12 扇区空间热度与方位估计

将水平面划分为 `M = 12` 个扇区（中心角 `φ_i = i × 30°`, `i = 0..11`）：
1. **高斯核投影**：`w_{i,k} = exp(-angularDiff(θ_yaw, φ_i)^2 / (2σ^2))`（`σ = 25°`），仅 `w_{i,k} > 0.15` 时更新对应扇区。为避免卡尔曼滤波滞后造成旋转拖尾，扇区直接吸收限幅后的原始 RSSI（`[-110, -20] dBm`），1D Kalman 仅用于距离趋势与蜂鸣平滑。
2. **衰减证据权重均值**：首次访问记 `S_i = r_k, W_i = w_{i,k}`；后续先衰减 `W_decay = min(W_i · exp(-Δt / 8000), maxSectorWeight)`（`maxSectorWeight = 4.0`），取 `α_k = min(w_{i,k} / (W_decay + w_{i,k}), effectiveMaxAlpha)`（已积累 `W_i >= 1.0` 时上限为 `maxEmaAlpha = 0.40`），更新 `S_i = (1 - α_k)S_i + α_k r_k` 与 `W_i = min(W_decay + w_{i,k}, maxSectorWeight)`。
3. **滞回矢量合成与圆周平滑**：取最强扇区 `bestIdx`，当其与当前激活主峰的圆周扇区距离 `>= 2`（约 `>= 60°`）时，仅在超出 `peakSwitchHysteresisDb = 2.0 dB` 时切换主峰（邻近扇区直接跟随较强者）。围绕主峰及左右各 1 个已访问邻域按线性功率 `P_j = 10^(S_j / 10)` 合成得 `θ_raw`，再按最短弧圆周指数平滑（`azimuthSmoothingAlpha = 0.25`）输出 `θ_target`，相对手机偏转角 `Δψ = (θ_target - θ_yaw + 540°) mod 360° - 180° ∈ [-180°, 180°]`。
4. **方向置信度**：`coverage = 已访问扇区数 / 12`，`spreadScore = clamp((S_max - S_min) / 8.0, 0, 1)`，`confidence = clamp(coverage × 0.4 + spreadScore × 0.6, 0, 1)`。
5. **扇区热度（UI）**：未访问返回 `-1f`，已访问 `clamp((S_i + 95.0) / 50.0, 0, 1)`。

### 4.3 距离趋势估算与状态机

- **对数路径损耗模型**：`d = 10^((A - x̂) / (10 × n))`，家庭通用默认 `A = -68.0 dBm`、`n = 2.7`（支持预设切换与 1 米一键实测覆盖 `A` 并联动近场阈值）。

| `FinderState` | 触发条件 | UI 与反馈策略 |
|---|---|---|
| `SEARCHING` | 尚未收到锁定目标广播 | 脉冲波纹扩散，无声音输出，提示“正在搜寻目标信号…” |
| `CALIBRATING_DIR` | 已收到目标广播，但 `confidence < 0.45` | 弱化/隐藏方向箭头，逐格点亮扇区热度，提示“请原地缓慢旋转一圈” |
| `TRACKING` | `confidence >= 0.45` 且非近场 | 显示弹簧动画指向箭头与遥测卡，持续实时蜂鸣引导 |
| `PROXIMITY_ALERT` | `d <= 0.5 m` 或 `filteredRssi >= -54 dBm`（`isNearField = true`） | 提示“目标就在眼前！”，触发近场高频蜂鸣与触觉震动 |

> 触觉触发规则：`d <= 0.5 m` 或 `filteredRssi >= -58 dBm` 启动近场震动；当 `d <= 0.25 m` 或 `filteredRssi >= -54 dBm` 时升级为 `EFFECT_HEAVY_CLICK`，否则使用 `EFFECT_DOUBLE_CLICK`（最小触发间隔 `>= 120 ms`）。

---

## 5. 多模态反馈、UI 与生命周期

### 5.1 `ProximityBeeper` 声学映射与 PCM 合成

将滤波 RSSI 从 `[-98, -42] dBm` 归一化为接近度 `p = clamp((x̂ + 98.0) / 56.0, 0, 1)`：
- **载波频率**：`f(p) = 440 × 2^(2.5p) Hz`（440 Hz → ~2489 Hz）
- **脉冲间隔**：`T_interval(p) = 900 - 780p ms`（~1 声/秒 → ~8 声/秒）
- **脉冲时长**：`T_beep(p) = 90 - 40p ms`
- **对齐谐波**：当 `confidence >= 0.5` 且 `|Δψ| <= 25°` 时，叠加 20% 三次谐波 `3f`（`0.8 * sin(2πft) + 0.2 * sin(6πft)`）。
- **合成规范**：`AudioTrack` 44100 Hz、单声道、16-bit PCM、`MODE_STREAM`、`USAGE_MEDIA` + `CONTENT_TYPE_SONIFICATION`（走媒体音量通道 `STREAM_MUSIC`，避免震动模式下被 `STREAM_SYSTEM` 静音）、缓冲 `minBuf`（短脉冲末尾补零至 `minBufferShorts` 并使用 `WRITE_BLOCKING` 确保首帧立即出声）；脉冲首尾各 5 ms 半正弦包络淡入淡出，幅值上限 `Short.MAX_VALUE * 0.85` 防止爆音与削波。
- **静音隔离**：`isMuted == true` 时仅跳过 `audioTrack.write()`（周期延迟 `>= 80 ms`），**雷达动画与近场震动必须保留**。

### 5.2 Compose 三 Tab 子功能架构与配色

- **`TrackerHostScreen`**：宿主脚手架，底部固定三等分导航栏（`寻物` / `设备` / `校准`），切换 Tab 不中断单次全量 BLE 扫描。
- **`DeviceRadarScreen`（寻物）**：顶部仅保留目标设备标题（点击跳转设备页）与单个静音开关；中央为陶瓷白精密指南针表盘（36 格刻度、环形 12 扇区热度带按 `-phoneYawDeg` 旋转、内圈细参考环、仅 `SEARCHING` 态保留缓慢扩散波纹、顶部固定朝向标记、对 `targetAbsoluteAzimuth` 做无过冲弹簧 `dampingRatio = 1.0f, stiffness = 180f` 后实时减去 50 Hz `phoneYawDeg` 的指针与近场确认中心）；底部展示大号等宽距离读数（`tnum`）、简洁行动提示及细线分隔的信号/方向把握页脚。`ProximityBeeper` 同步读取实时 `yaw` 重算对齐谐波触发角。
- **`DevicesScreen`（设备）**：独立设备发现与管理页，支持原生下拉刷新（Material 3 `PullToRefreshBox`，白底 `#FFFFFF` + 钴蓝 `#1C5CFF` 指示器，最短停留 `500 ms` 后自动收起；刷新同步系统配对/GATT/A2DP 状态、清理超时残留并仅在扫描中断时恢复扫描，不打断追踪与仍连接的音频响铃）；按“当前追踪 / 系统已配对 / 附近蓝牙设备”分区，使用 `1 dp` 细线分隔列表；支持选择 BLE 设备锁定（自动切回寻物页）、忘记当前设备及展开/隐藏无名信号；纯经典蓝牙已配对设备禁止作为雷达目标选中，若已连接 A2DP 音频则提供“播放寻物音 / 停止响铃”按钮，未连接音频时置灰标注“未连接音频，暂不支持 BLE 寻物”。
- **`CalibrationScreen`（校准）**：独立校准工作台，聚合实时读数监视（当前信号、手机朝向角、测距通道）、1 米实测距离标定、**独立方向校准（`TrackerEngine.resetDirectionCalibration()` 清空 12 扇区方向图但保留目标与滤波 RSSI）**与设备类型预设单选。
- **配色基线（冷瓷蓝灰精密仪器）**：画布 `#EEF2F6`、表面 `#FFFFFF`、弱底 `#E3E9F0`、结构细线 `#DCE3EC`、主文字 `#11161D`、次文字 `#5B6573`、弱文字 `#8C95A3`、追踪钴蓝 `#1C5CFF`、近场绿 `#0F9D58`、提示琥珀 `#C97A00`、危险红 `#C93434`。

### 5.3 权限与资源清理清单

- **Manifest 权限**：Android 12+ 使用 `BLUETOOTH_SCAN`（声明 `android:usesPermissionFlags="neverForLocation"`）与 `BLUETOOTH_CONNECT`；Android 11（`maxSdkVersion="30"`）回退使用传统蓝牙及 `ACCESS_FINE_LOCATION`；震动声明 `VIBRATE`。未授权限或蓝牙关闭时展示引导状态，禁止在未校验权限时启动扫描。
- **生命周期清理**：`ON_RESUME` 启动扫描、传感器与 `ProximityBeeper`；`ON_PAUSE` 及 `ViewModel.onCleared()` 必须停止扫描、注销 `SensorManager`、`vibrator.cancel()`、取消音频协程并执行 `AudioTrack.pause()` + `flush()` + `release()`。

---

## 6. 里程碑、验收基线与风险

| 阶段 | 核心交付 | 验收要点 |
|---|---|---|
| **M0** 工程骨架 | 双模块 Gradle + `libs.versions.toml` + `scripts/verify.sh` + 权限申请空页 | 双模块构建、单测、lint 通过 |
| **M1** 发现与持久化 | `DataStoreDeviceStorage`、`SystemBluetoothHistoryHelper`、三级预锁定与弹窗 | 冷启动不闪屏；忘记不自动重锁 |
| **M2** 算法与姿态 | `:core:finder` 全套算法、`SensorYawProvider`、JVM 单元测试 | Kalman/扇区/状态机单测全绿 |
| **M3** 多模态反馈 | `ProximityBeeper` 实时 PCM + 静音 + 近场触觉 | 无爆音、静音保留震动、无资源泄漏 |
| **M4** 雷达 UI | `TrackerHostScreen`、`DeviceRadarScreen`、`DeviceSelectionDialog` | 端到端交互流畅，`< 150 ms` 响应 |
| **M5** 实机校准 | Pixel + Fitbit Air 实测、`docs/calibration/` 报告与阈值调优 | 2–5 m 引导至 0.5 m 内，连续运行 10 min 无崩溃 |

核心风险与应对：
- **室内多径与人体遮挡不均**：强化旋转引导，距离仅展示趋势；在 `docs/calibration/` 记录实测数据后调优 `σ`、`A`、`n`；第二阶段可接入 `TYPE_STEP_DETECTOR` 做走动趋势校验。
- **系统节流 / 磁场漂移**：严格单次扫描内存过滤；传感器精度降级时提示 8 字校准。
