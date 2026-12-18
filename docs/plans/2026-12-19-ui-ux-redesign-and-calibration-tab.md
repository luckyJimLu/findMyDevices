# UI/UX 重构与独立校准功能计划（2026-12-19）

## 目标

告别暗黑霓虹单页 + 弹窗堆叠的模板感，重构为克制的 **日光冷矿灰精密仪器（Daylight Matte Precision Instrument）** 视觉风格，并按子功能拆分为 3 个平级底部 Tab 页面：

1. **寻物（Finder）**：聚焦当下寻物行动——目标标题（可点击切到设备页）、单个静音按钮、陶瓷白精密罗盘表盘（保留 50 Hz 实时相对角补偿）、大号等宽距离读数与一句清晰行动提示。
2. **设备（Devices）**：取代 `DeviceSelectionDialog` 的独立设备发现与管理页。冷启动未锁定目标时直接落在此页；按“当前追踪 / 系统已配对 / 附近蓝牙设备”分区，使用 1 dp 结构细线分隔，支持一键展开/隐藏无名设备。
3. **校准（Calibration）**：取代 `CalibrationDialog` 的独立校准工作台，聚合实时读数监视（信号、手机朝向角、测距通道）、1 米实测距离标定、**新增独立方向校准（清空 12 扇区空间方向图，保留目标与滤波 RSSI）**、以及设备类型预设单选。

## 色彩与排版令牌

- 画布 `#F3F4F6`（`InstrumentCanvas`），表面 `#FFFFFF`（`InstrumentSurface`），弱底 `#E9ECF1`（`InstrumentSurfaceSubtle`），结构细线 `#E2E6EC`（`InstrumentDivider`）
- 主文字 `#11161D`（`InkPrimary`），次文字 `#5B6573`（`InkSecondary`），弱文字 `#8C95A3`（`InkTertiary`）
- 追踪主色 `#1C5CFF`（`SignalCobalt`），近场 `#0F9D58`（`ProximityEmerald`），提示 `#C97A00`（`CautionAmber`），危险 `#C93434`（`DangerCrimson`）
- 距离、RSSI、朝向角、MAC 地址均启用等宽数字 `fontFeatureSettings = "tnum"`，消除动态跳动。

## 变更范围

- `:core:finder`：`BleDirectionFinder.resetDirection()`、`TrackerEngine.resetDirectionCalibration()` 及对应 JVM 单测。
- `:app`：
  - `TrackerViewModel.kt`（`AppTab` 状态与冷启动落页策略）
  - `RadarStatus.kt`（去术语化文案 + `formatHeadingDeg`）
  - `ui/theme/Theme.kt`、`res/values/themes.xml`（浅色精密仪主题与系统栏深色图标）
  - `PermissionGateScreen.kt`、`DeviceRadarScreen.kt`、`DevicesScreen.kt`、`CalibrationScreen.kt`、`TrackerHostScreen.kt`
  - 删除 `DeviceSelectionDialog.kt` 与 `CalibrationDialog.kt`
  - 同步更新 `RadarStatusTest.kt` 与 `TrackerViewModelTest.kt`（`DeviceSelectionFilterTest.kt` 保持兼容）
- `DESIGN.md`：同步 3-Tab 架构、独立校准重置能力与浅色精密仪色板。

## 验收标准

- `:core:finder` 严守纯 JVM 边界（无 `android.*` / `androidx.*` 导入）。
- 切换 Tab 不中断单次全量 BLE 扫描。
- 方向重置保留锁定目标与滤波 RSSI，仅清空 12 扇区热度并回到 `CALIBRATING_DIR`。
- `./scripts/verify.sh` 全部通过（`:core:finder:test`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`）。
