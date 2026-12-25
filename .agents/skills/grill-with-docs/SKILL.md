---
name: grill-with-docs
description: >-
  结合项目已有设计文档（AGENTS.md、readme.md、legacy/README.md、.agents/rules/）进行方案对齐质询。
  在用户讨论方案时，主动挑战术语不一致与已有决策冲突，并在共识达成后同步更新文档。
---

# Grill-With-Docs 文档对齐与质询技能

## 何时使用
- 方案涉及 `hub` 与归档分布式集群（`legacy/center|gate|lobby|game|web`）的边界划分与双端同步；
- 方案涉及将纯规则/工具下沉至共享模块 `tool/`；
- 用户的术语与现有代码或规范产生歧义时。

## 执行流程
1. **现有文档自检**：
   - 查阅 `AGENTS.md`、`readme.md`、`legacy/README.md` 及 `.agents/rules/` 相关规则；
   - 提取领域统一语言（例如：区分“桌子 Table”与“房间 Room”、“用户 User”与“角色 Role”）。
2. **术语与决策挑战**：
   - 当用户使用的表述与系统既定术语冲突时，当场明确指出并澄清；
   - 当方案违背已有架构决策（例如破坏 `utils` 通信契约导致后续无法与 `legacy/` 同步，或在 `hub` 中绕过 `HubSqlitePool` 直连 SQLite）时，提出预警。
3. **单步逐问并记录决策**：
   - 参照 `grill-me` 模式，每次只抛出一个关键质询并带推荐；
4. **结晶沉淀回文档**：
   - 讨论结束后，主动提示用户并将确定的决策同步更新到 `AGENTS.md` 或相关说明文档中。
