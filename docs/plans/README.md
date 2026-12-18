# 实施计划目录（Plans）

本目录用于存放按里程碑（`M0`–`M5`）或独立特性拆分的实施计划，供 AI Coding Agent 与开发者分步执行和验收。

## 命名规范

`YYYY-MM-DD-<milestone-or-topic>.md`

示例：
- `2026-12-18-m0-project-scaffold.md`
- `2026-12-19-m1-ble-discovery-and-prefs.md`

## 计划模板

```markdown
# <标题：如 M0 工程骨架搭建>

- 日期：YYYY-MM-DD
- 状态：草稿 / 已批准 / 进行中 / 已完成
- 关联设计：`DESIGN.md` 第 X 节

## 1. 目标与范围
说明本次交付的边界与非目标。

## 2. 涉及模块与文件
- `:core:finder`：`...`
- `:app`：`...`

## 3. 实施步骤
1. ...
2. ...

## 4. 验证命令
```bash
./gradlew :core:finder:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## 5. 验收标准
- [ ] ...
```
