# 方向指向稳定性修复计划（2026-12-19）

## 背景与根因

旋转手机时方向指针发生剧烈跳变，由以下 4 个根因叠加导致：

1. **蓝牙包间隙箭头冻结**：`DeviceRadarScreen` 与 `ProximityBeeper` 直接读取仅在收到 BLE 广播/GATT 样本时才更新的 `result.pointerRelativeAngle`，未跟随 50 Hz 的 `phoneYawDeg` 实时转动。
2. **姿态解算立握万向节锁与室内磁力计跳变**：`SensorYawProvider` 使用 `TYPE_ROTATION_VECTOR` + `SensorManager.getOrientation()`，在俯仰角接近 60°–90° 时易触发万向节锁并出现 90°–180° 翻转，且室内磁干扰会导致偏航角阶跃。
3. **全局慢速卡尔曼滤波造成扇区相位拖尾**：`BleDirectionFinder` 先经慢速 1D Kalman（`Q=0.05, R=4.0`）再写入当前角度扇区，且旧的 `timeAlpha` 在长间隔后可达 `0.8`，单条噪声即可覆写历史扇区。
4. **`argmax` 无滞回与无角平滑**：多径双峰波动 ±0.1–0.2 dB 即会导致 `maxIdx` 瞬间翻转 180°，缺乏远峰切换滞回与圆周指数平滑。

## 修改范围

| 模块 / 文件 | 变更内容 |
|---|---|
| `core/finder/.../FinderConfig.kt` | `maxEmaAlpha = 0.40`，新增 `maxSectorWeight = 4.0`、`peakSwitchHysteresisDb = 2.0`、`azimuthSmoothingAlpha = 0.25` |
| `core/finder/.../BleDirectionFinder.kt` | 扇区吸收限幅后的原始 RSSI；改为带衰减证据权重的均值更新；增加远峰切换滞回（扇区距离 `>= 2` 需超出 `2.0 dB`）；对 `targetAbsoluteAzimuth` 做圆周指数平滑 |
| `core/finder/.../CoreBaselineTest.kt` | 同步新参数默认值断言 |
| `core/finder/.../BleDirectionFinderTest.kt` | 补充单圈旋转无滞后、远峰滞回防抖/切换、长停顿后抗单点毛刺、过 0° 最短弧平滑回归测试 |
| `app/.../OrientationMath.kt` | 新增 `rotationMatrixToYawDeg()`，采用 `Up × X_dev`（`atan2(-R[3], R[0])`）抗俯仰万向节锁并支持 `+Y_dev` 与旧值回退 |
| `app/.../SensorYawProvider.kt` | 优先使用 `TYPE_GAME_ROTATION_VECTOR`（降级回退 `TYPE_ROTATION_VECTOR`），调用 `rotationMatrixToYawDeg()` |
| `app/src/main/AndroidManifest.xml` | 锁定 `MainActivity` 为竖屏并抑制相应 lint 提示 |
| `app/.../OrientationMathTest.kt` | 补充平放、倾斜、90° 竖握、110° 过竖直、横滚与退化矩阵单测 |
| `app/.../DeviceRadarScreen.kt` | 对 `targetAbsoluteAzimuth` 做无过冲弹簧动画（`dampingRatio = 1.0f, stiffness = 180f`），实时减去 50 Hz `phoneYawDeg` |
| `app/.../ProximityBeeper.kt` & `AppContainer.kt` | 注入可选 `yawProvider`，发声前按实时 `yaw` 重算 `pointerRelativeAngle` 以准确触发对齐谐波 |
| `app/.../ProximityBeeperTest.kt` | 补充实时 `yaw` 驱动对齐谐波切换单测 |
| `DESIGN.md` | 同步姿态传感器、扇区更新、滞回/平滑及 50 Hz 相对角设计基线 |

## 验收标准

- `:core:finder` 保持纯 JVM（无 `android.*` / `androidx.*` 导入）。
- 所有新增与既有单测通过。
- `./scripts/verify.sh`（`:core:finder:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`）全部通过。
