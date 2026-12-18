# M5 Pixel 2 兼容适配与真机标定实施计划

- 日期：2026-12-18
- 状态：已完成（待现场实测填数）
- 关联设计：`DESIGN.md` 第 1、5–6 节 & `AGENTS.md` 第 5 节

## 1. 目标与范围
基于当前已连接的真机 **Google Pixel 2（`walleye`、`FA81Z1A00173`、Android 11 / API 30、`arm64-v8a`）**，向下兼容至 `minSdk = 30`（同时保留 Android 12+ 零定位权限行为），通过全量验证门禁后安装到真机完成启动冒烟，并建立首份标定记录模板。

## 2. 涉及文件
- 权限策略与测试：`BlePermissionPolicy.kt`、`BlePermissionPolicyTest.kt`
- 构建与清单：`app/build.gradle.kts`、`app/src/main/AndroidManifest.xml`、`app/src/main/res/values/strings.xml`
- 硬件适配器兼容：`AndroidBleScanner.kt`、`SystemBluetoothHistoryHelper.kt`、`FeedbackOutputs.kt`
- 文档与标定：`DESIGN.md`、`AGENTS.md`、`README.md`、`docs/calibration/2026-12-18-pixel2-baseline.md`

## 3. 验证命令
```bash
./scripts/verify.sh --rerun-tasks
"$HOME/Android/Sdk/platform-tools/adb" -s FA81Z1A00173 install -r app/build/outputs/apk/debug/app-debug.apk
```

## 4. 验收标准
- [x] `BlePermissionPolicyTest` 覆盖 API 30 与 API 31+ 双分支并全绿
- [x] `./scripts/verify.sh --rerun-tasks` 全部通过（零编译警告、无 Lint Error）
- [x] APK 成功安装到 Pixel 2（`FA81Z1A00173`）且 `MainActivity` 启动无崩溃
- [x] `docs/calibration/2026-12-18-pixel2-baseline.md` 已生成并记录真机基线信息
