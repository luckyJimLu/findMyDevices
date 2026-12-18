# M1/M2 `:core:finder` 纯 JVM 核心算法与状态机实施计划

- 日期：2026-12-18
- 状态：已完成
- 关联设计：`DESIGN.md` 第 2–5 节 & `AGENTS.md` 第 3–4、6 节

## 1. 目标与范围
在纯 JVM 模块 `:core:finder` 中，以 TDD 方式实现设备模型、`DeviceMatcher`、`FinderMath`、`BleDirectionFinder`、`FeedbackCalculator`、硬件端口接口（Ports）、`ScannedDeviceCache`、`InitialLockDecider` 与 `TrackerEngine`；不包含 `:app` Android 硬件适配与 Compose UI。

## 2. 涉及模块与文件
- `:core:finder` 生产代码：
  - `model/DeviceModels.kt`、`model/FinderModels.kt`
  - `profile/DeviceMatcher.kt`
  - `algorithm/FinderMath.kt`、`algorithm/BleDirectionFinder.kt`、`algorithm/FeedbackCalculator.kt`
  - `port/Clock.kt`、`port/BleScanner.kt`、`port/KnownDeviceHistoryProvider.kt`、`port/YawSource.kt`、`port/FeedbackEngine.kt`、`port/DeviceStorage.kt`
  - `state/ScannedDeviceCache.kt`、`state/InitialLockDecider.kt`、`state/TrackerEngine.kt`
- `:core:finder` 单元测试：
  - `profile/DeviceMatcherTest.kt`
  - `algorithm/FinderMathTest.kt`、`algorithm/BleDirectionFinderTest.kt`、`algorithm/FeedbackCalculatorTest.kt`
  - `state/ScannedDeviceCacheTest.kt`、`state/InitialLockDeciderTest.kt`、`state/FakePorts.kt`、`state/TrackerEngineTest.kt`

## 3. TDD 实施步骤
1. 先写 `DeviceMatcherTest` 与 `FinderMathTest`（红）→ 实现 `DeviceModels`、`FinderModels`、`DeviceMatcher`、`FinderMath`（绿）。
2. 先写 `BleDirectionFinderTest` 与 `FeedbackCalculatorTest`（红）→ 实现 `BleDirectionFinder` 与 `FeedbackCalculator`（绿）。
3. 先写 `ScannedDeviceCacheTest` 与 `InitialLockDeciderTest`（红）→ 定义 `port/*` 接口并实现 `ScannedDeviceCache` 与 `InitialLockDecider`（绿）。
4. 先写 `FakePorts` 与 `TrackerEngineTest`（红）→ 实现 `TrackerEngine`（绿）。
5. 运行 `./scripts/verify.sh` 与纯 JVM 隔离检查。

## 4. 验证命令
```bash
./gradlew :core:finder:test --rerun-tasks
./scripts/verify.sh
```

## 5. 验收标准
- [x] `:core:finder` 零 `android.*` / `androidx.*` 导入
- [x] `DeviceMatcher`、`FinderMath`、`BleDirectionFinder`、`FeedbackCalculator` 单元测试全绿
- [x] `ScannedDeviceCache`、`InitialLockDecider`、`TrackerEngine`（含冷启动 P1/P2/P3、忘记不自动重锁、单次全量扫描、静音隔离、session 启停）单元测试全绿
- [x] `./scripts/verify.sh` 全部通过（无编译警告与 Lint Error）
