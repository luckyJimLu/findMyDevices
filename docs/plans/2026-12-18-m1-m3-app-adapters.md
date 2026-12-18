# M1/M3 `:app` 硬件外设适配器与多模态反馈引擎实施计划

- 日期：2026-12-18
- 状态：已完成
- 关联设计：`DESIGN.md` 第 2–5 节 & `AGENTS.md` 第 3–5 节

## 1. 目标与范围
在 `:app` 模块实现 `:core:finder` 端口接口的 Android 硬件/持久化适配器与 `ProximityBeeper` 多模态反馈引擎，并完成 `AppContainer` 手动 DI 装配与纯 JVM 单元测试；不包含 M4 的 `TrackerViewModel` 与 Compose 雷达界面。

## 2. 涉及文件
- 生产代码（`:app`）：
  - `data/AndroidClock.kt`、`data/DataStoreDeviceStorage.kt`
  - `bluetooth/SystemBluetoothHistoryHelper.kt`、`bluetooth/AndroidBleScanner.kt`
  - `sensor/OrientationMath.kt`、`sensor/SensorYawProvider.kt`
  - `feedback/FeedbackOutputs.kt`、`feedback/ProximityBeeper.kt`
  - `di/AppContainer.kt`、`MainActivity.kt`
- 单元测试（`:app/src/test`）：
  - `data/DataStoreDeviceStorageTest.kt`
  - `bluetooth/SystemBluetoothHistoryHelperTest.kt`
  - `sensor/OrientationMathTest.kt`
  - `feedback/ProximityBeeperTest.kt`

## 3. 验证命令
```bash
./scripts/verify.sh
```

## 4. 验收标准
- [x] `DataStoreDeviceStorage`（`device_finder_prefs`）读写、MAC 归一化与清除单测通过
- [x] `SystemBluetoothHistoryHelper` 权限门禁与历史候选合并排序单测通过
- [x] `AndroidBleScanner` 单次全量 `SCAN_MODE_LOW_LATENCY` 扫描与安全释放实现完成
- [x] `SensorYawProvider` 与 `OrientationMath` 跨 0°/360° 归一化单测通过
- [x] `ProximityBeeper` 静音保留震动、节流间隔、无信号静默、停止释放单测全绿
- [x] `AppContainer` 完成全端口装配，`./scripts/verify.sh` 全量门禁通过（零警告、无 Lint Error）
