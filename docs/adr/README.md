# 架构决策记录（ADR）

本目录记录影响项目结构、模块边界、核心算法或技术选型的重大架构决策。

## 命名规范

`NNN-<short-title>.md`（三位递增序号 + 英文短横线标题）

## 规划中的基础 ADR 索引

| 编号 | 主题 | 状态 |
|---|---|---|
| `001-two-module-jvm-core.md` | 采用 `:core:finder`（纯 JVM）+ `:app` 双模块结构 | 待补录 |
| `002-manual-di-over-hilt.md` | 采用手动 DI（`AppContainer`）+ 硬件抽象接口 | 待补录 |
| `003-single-ble-scan-memory-filter.md` | 前台单次全量 BLE 扫描 + 内存过滤（防 30s 节流） | 待补录 |

## ADR 模板

```markdown
# NNN. <决策标题>

- 日期：YYYY-MM-DD
- 状态：提议 / 已采纳 / 已废弃 / 已被 NNN 替代

## 背景
需要解决的问题与约束。

## 备选方案
1. 方案 A（优缺点）
2. 方案 B（优缺点）

## 决策
选定的方案及核心理由。

## 影响与权衡
对代码结构、测试、后续演进的影响。
```
