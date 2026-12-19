# 系统已配对列表前台刷新、纯经典蓝牙展示与 A2DP 寻物响铃

- 日期：2026-12-19
- 状态：已完成
- 关联设计：`DESIGN.md` 第 2.1、2.2、2.3、5.2 节

## 1. 目标与范围

修复 Pixel 2 实测中 `Powerbeats Wireless`（`[BR/EDR]`）未出现在“系统已配对”列表的根因，并支持对已连接经典音频设备播放渐强寻物音：
1. **前台与切页自动刷新**：在冷启动 `init`、每次 `TrackerEngine.startSession()`（回到前台恢复会话）以及切换至“设备” Tab（`TrackerEngine.refreshKnownDevices()`）时，重新读取系统已配对、GATT 已连接及已连接 A2DP 音频输出设备。
2. **纯经典蓝牙可见且安全隔离**：保留 `isBleCapable = false` 的纯经典蓝牙 `[BR/EDR]` 已配对设备在“系统已配对”分区中，同时禁止其被锁定为 BLE 雷达目标、触发冷启动 P2 自动锁定或发起 GATT RSSI 轮询。
3. **已连接经典音频“播放寻物音”**：通过公开 `AudioManager.getDevices(GET_DEVICES_OUTPUTS)` 检测已连接蓝牙 A2DP 输出设备，允许用户点击“播放寻物音 / 停止响铃”，经 `AudioTrack.setPreferredDevice` 定向向目标耳机播放 2200 → 3600 Hz 双脉冲线性扫频音；幅值 6 个周期从 15% 渐强至 100%（首尾 5 ms 半正弦淡入淡出，峰值不超过 `Short.MAX_VALUE * 0.85`），支持 60 秒自动停止、耳机断开即停、切后台即停与锁定 BLE 目标时自动停止。

非目标：不调用非公开经典蓝牙 RSSI 接口，不修改系统媒体音量。

## 2. 涉及模块与文件

- `:core:finder`：
  - `core/finder/src/main/kotlin/com/findmydevices/core/model/DeviceModels.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/port/AudioDeviceRinger.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/algorithm/FeedbackCalculator.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/state/InitialLockDecider.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/state/ScannedDeviceCache.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/state/TrackerEngine.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/algorithm/FeedbackCalculatorTest.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/FakePorts.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/InitialLockDeciderTest.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/ScannedDeviceCacheTest.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/TrackerEngineTest.kt`
- `:app`：
  - `app/src/main/java/com/findmydevices/bluetooth/SystemBluetoothHistoryHelper.kt`
  - `app/src/main/java/com/findmydevices/feedback/AndroidAudioDeviceRinger.kt`
  - `app/src/main/java/com/findmydevices/di/AppContainer.kt`
  - `app/src/main/java/com/findmydevices/ui/TrackerViewModel.kt`
  - `app/src/main/java/com/findmydevices/ui/TrackerHostScreen.kt`
  - `app/src/main/java/com/findmydevices/ui/DevicesScreen.kt`
  - `app/src/test/java/com/findmydevices/bluetooth/SystemBluetoothHistoryHelperTest.kt`
  - `app/src/test/java/com/findmydevices/feedback/AndroidAudioDeviceRingerTest.kt`
  - `app/src/test/java/com/findmydevices/ui/DeviceSelectionFilterTest.kt`
  - `app/src/test/java/com/findmydevices/ui/TrackerViewModelTest.kt`
- 文档：
  - `DESIGN.md`

## 3. 实施步骤

1. 更新 `:core:finder` 模型与新增 `AudioDeviceRinger` 端口。
2. 按 TDD 先补充/更新 `:core:finder` 单元测试（红灯），再实现 `FeedbackCalculator` 扫频音与渐强函数、`InitialLockDecider`、`ScannedDeviceCache.syncHistoryDevices`、`TrackerEngine`（绿灯）。
3. 实现 `:app` 适配器：`SystemBluetoothHistoryHelper` 读取 A2DP 已连接音频输出；新增 `AndroidAudioDeviceRinger`（`setPreferredDevice` 定向播放、断连保护、超时停止）；在 `AppContainer` 装配。
4. 更新 `TrackerViewModel`、`TrackerHostScreen`、`DevicesScreen` 及 `:app` 单元测试。
5. 同步更新 `DESIGN.md`。
6. 运行 `./scripts/verify.sh`，如设备在线则覆盖安装 debug APK 并检查启动日志无崩溃。

## 4. 验证命令

```bash
./scripts/verify.sh
```

## 5. 验收标准

- [x] `:core:finder` 保持纯 JVM 边界（无 `android.*`/`androidx.*` 导入）。
- [x] 冷启动、前台恢复与切换至“设备” Tab 均同步系统已配对、GATT 与 A2DP 已连接音频状态，不破坏实时 BLE RSSI。
- [x] 纯经典蓝牙已配对设备显示在“系统已配对”列表，不可选为 BLE 雷达目标，不触发 P2 自动锁定或 GATT 轮询。
- [x] 已连接 A2DP 经典音频设备显示“播放寻物音 / 停止响铃”按钮，绝不在未连接或断连时回退手机外放；未连接音频的经典设备置灰并标注“未连接音频，暂不支持 BLE 寻物”。
- [x] `./scripts/verify.sh` 全部通过（`:core:finder:test`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`）。
- [x] 若 ADB 设备在线，安装并启动 `MainActivity` 无崩溃。
