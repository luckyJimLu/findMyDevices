# Pixel 2 真机基线验证与参数标定记录

- 日期：2026-12-18
- 状态：安装与冷启动冒烟已通过（待佩戴目标 BLE 设备现场实测填数）
- 关联配置：`FinderConfig`（`core/finder/src/main/kotlin/com/findmydevices/core/model/FinderConfig.kt`）

## 1. 真机硬件与系统基线

| 项目 | 实测信息 |
|---|---|
| 设备型号 | Google Pixel 2（`walleye`） |
| 序列号 | `FA81Z1A00173` |
| 系统版本 | Android 11（API 30，`arm64-v8a`） |
| 蓝牙与定位开关 | `bluetooth_on = 1`、`location_mode = 3` |
| BLE 硬件特性 | `android.hardware.bluetooth_le` |
| 姿态传感器 | `Rotation Vector`（Google ver 2，`android.sensor.rotation_vector`） |
| 安装与冷启动冒烟 | `adb install -r` 成功；`am start -W` 返回 `Status: ok`、`LaunchState: COLD`、`TotalTime: 2132 ms`；进程存活（PID `12972`）；`AndroidRuntime:E` 无崩溃日志 |

## 2. 室内距离与 RSSI 标定记录表（待现场填写）

默认基线参数：`A = -60.0 dBm`（1 m 参考 RSSI）、`n = 2.5`（路径损耗指数）、`nearFieldRssiDbm = -48.0 dBm`、`hapticTriggerRssiDbm = -52.0 dBm`、`nearFieldDistanceMeters = 0.5 m`、`veryCloseDistanceMeters = 0.25 m`。

| 距离 | 场景（空旷 / 沙发 / 木柜 / 隔墙） | 稳态滤波 RSSI（dBm） | App 估算距离 | 蜂鸣与震动体感 | 备注 |
|---|---|---|---|---|---|
| `0.25 m` | | | | | 预期触发重型短震 |
| `0.5 m` | | | | | 预期触发近场提示 |
| `1.0 m` | | | | | 用于拟合 `A` |
| `2.0 m` | | | | | 用于拟合 `n` |
| `3.0 m` | | | | | |
| `5.0 m` | | | | | |

## 3. 12 扇区旋转定向偏差记录（待现场填写）

| 测试位置与距离 | 真实目标方位角 | 旋转一圈后置信度 | 指针偏差（°） | 是否稳定收敛 |
|---|---|---|---|---|
| 空旷 2.0 m | | | | |
| 空旷 3.0 m | | | | |
| 遮挡（沙发/柜体）2.5 m | | | | |

## 4. 参数调优结论（实测后补录）

- 拟合 `A`（1 m）：待填写
- 拟合 `n`：待填写
- 方向误差中位数（目标 `<= 45°`）：待填写
- 近场阈值调整建议：待填写
