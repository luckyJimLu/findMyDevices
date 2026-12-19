# 设备页下拉自动刷新（方案 A）

- 日期：2026-12-19
- 状态：已完成
- 关联设计：`DESIGN.md` 第 2.2、2.3、5.2 节

## 1. 目标与范围

在“设备” Tab（`DevicesScreen`）支持原生下拉刷新（方案 A：保留在线附近设备不闪烁，清理超时残留并恢复异常中断的扫描）：
1. **同步系统状态**：重新读取系统已配对设备、后台 GATT 已连接设备与已连接 A2DP 音频输出状态（若当前正在响铃的耳机已断连，则自动停止响铃）。
2. **立即清理超时残留**：通过 `ScannedDeviceCache.pruneStale(nowMs)` 立刻剔除超过 `staleDeviceTimeoutMs`（12 秒）未见的普通附近设备，并将超时的已配对设备回退为 `rssi = null`。
3. **安全恢复扫描（不重启活跃扫描）**：仅在 `isSessionActive && scanJob?.isActive != true` 时重新拉起单次全量 BLE 扫描；扫描正常运行时绝不停止重启，避免触发 Android 30 秒内约 5 次启停节流。
4. **不打断追踪与响铃**：刷新过程中保留当前锁定目标、方向滤波状态、GATT 轮询与仍处于连接态的 A2DP 寻物音。
5. **自动收起与防重复触发**：刷新指示器使用 `PullToRefreshBox`（白底 `#FFFFFF` + 钴蓝 `#1C5CFF`），最短停留 `FinderConfig.deviceRefreshMinDurationMs`（500 ms）后自动收起；刷新中重复下拉不重复触发，切后台 `ON_PAUSE` 时取消未完成的刷新任务并重置指示器。

非目标：不清空在线附近设备列表、不在扫描活跃时强行重启底层扫描、不新增后台定时轮询。

## 2. 涉及模块与文件

- `:core:finder`：
  - `core/finder/src/main/kotlin/com/findmydevices/core/model/FinderConfig.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/state/ScannedDeviceCache.kt`
  - `core/finder/src/main/kotlin/com/findmydevices/core/state/TrackerEngine.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/model/CoreBaselineTest.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/ScannedDeviceCacheTest.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/FakePorts.kt`
  - `core/finder/src/test/kotlin/com/findmydevices/core/state/TrackerEngineTest.kt`
- `:app`：
  - `app/src/main/java/com/findmydevices/ui/TrackerViewModel.kt`
  - `app/src/main/java/com/findmydevices/ui/DevicesScreen.kt`
  - `app/src/main/java/com/findmydevices/ui/TrackerHostScreen.kt`
  - `app/src/test/java/com/findmydevices/ui/TrackerViewModelTest.kt`
- 文档：
  - `DESIGN.md`
  - `docs/plans/2026-12-19-devices-pull-to-refresh.md`

## 3. 实施步骤

1. 落盘本实施计划文档。
2. `:core:finder` 按 TDD 为 `FinderConfig` 新增 `deviceRefreshMinDurationMs = 500L`，为 `ScannedDeviceCache` 提取并暴露 `pruneStale(nowMs)`（移除超时非历史设备时同步清理 `orderByMac`）。
3. `:core:finder` 按 TDD 为 `TrackerEngine` 新增 `refreshDevices()` 与 `ensureScanRunningLocked()`，并在 `refreshSystemHistory(pruneStale)` 中支持原子清理超时设备。
4. `:app` 按 TDD 为 `TrackerViewModel` 新增 `isRefreshingDevices` 状态与 `refreshDevices()`（含防重入与 `ON_PAUSE` 取消重置）。
5. 更新 `DevicesScreen` 与 `TrackerHostScreen`，使用 Material 3 `PullToRefreshBox` 接入下拉刷新与主题色指示器。
6. 同步更新 `DESIGN.md` 并执行 `./scripts/verify.sh` 全量验证。

## 4. 验证命令

```bash
./scripts/verify.sh
```

## 5. 验收标准

- [x] `:core:finder` 保持纯 JVM 边界（无 `android.*` / `androidx.*` 导入）。
- [x] 设备页下拉刷新同步系统已配对/GATT/A2DP 状态，立刻清理超时残留，保留在线附近设备且不闪烁。
- [x] 扫描活跃时下拉不停止/重启底层扫描；会话活跃但扫描意外中断时下拉可安全恢复扫描；会话未启动时不启动扫描。
- [x] 刷新不打断当前锁定目标的追踪与滤波；仍连接的 A2DP 耳机继续响铃，已断连则自动停止。
- [x] 刷新指示器最短停留 500 ms 后自动收起，防重复触发，`ON_PAUSE` 时取消并复位。
- [x] `./scripts/verify.sh` 全部通过（`:core:finder:test`、`:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`）。
