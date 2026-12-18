# M0 工程骨架与验证门禁实施计划

- 日期：2026-12-18
- 状态：已完成
- 关联设计：`DESIGN.md` 第 2、6 节 & `AGENTS.md` 第 3、5 节

## 1. 目标与范围
搭建 FindMyDevices 的双模块 Gradle 工程骨架（`:core:finder` 纯 JVM + `:app` Android/Compose）、依赖版本目录、统一验证脚本 `scripts/verify.sh` 及最小权限引导页；不包含 M1–M5 的 BLE 扫描、算法、音频合成或雷达画布实现。

## 2. 涉及模块与文件
- 根工程：`.gitignore`、`gradle.properties`、`settings.gradle.kts`、`build.gradle.kts`、`gradle/libs.versions.toml`、`scripts/verify.sh`、Gradle Wrapper
- `:core:finder`：`core/finder/build.gradle.kts`、`FinderConfig.kt`、`DeviceProfile.kt`、`CoreBaselineTest.kt`
- `:app`：`app/build.gradle.kts`、`AndroidManifest.xml`、`strings.xml`、`themes.xml`、`AppContainer.kt`、`BlePermissionPolicy.kt`、`Theme.kt`、`PermissionGateScreen.kt`、`MainActivity.kt`、`BlePermissionPolicyTest.kt`

## 3. 实施步骤
1. 清理旧计划并配置 `.gitignore`、Gradle 根配置与 `gradle/libs.versions.toml`。
2. 建立 `:core:finder` 纯 JVM 模块与 `FinderConfig`/`DeviceProfile` 基线及冒烟单测。
3. 建立 `:app` Android/Compose 模块、手动 DI `AppContainer`、权限策略与 `PermissionGateScreen`。
4. 生成 Gradle Wrapper（`8.14.3`）并创建带环境探测逻辑的 `scripts/verify.sh`。
5. 执行 `./scripts/verify.sh` 与 `:core:finder:test`，通过后同步更新 `AGENTS.md`、`README.md` 与本计划状态。

## 4. 验证命令
```bash
./scripts/verify.sh
./gradlew :core:finder:test
```

## 5. 验收标准
- [x] `:core:finder` 不含任何 `android.*` / `androidx.*` 引用，`:core:finder:test` 秒级通过
- [x] `:app:testDebugUnitTest` 全部通过
- [x] `:app:lintDebug` 无 Error
- [x] `:app:assembleDebug` 成功生成 `app/build/outputs/apk/debug/app-debug.apk`
- [x] `local.properties` 未产生或未被纳入版本控制
