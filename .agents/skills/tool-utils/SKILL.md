---
name: tool-utils
description: >-
  查询和复用项目 utils/、tool/ 与 hub/common/ 模块已有的通用工具类与共享规则。
  在编写业务逻辑需要日期、随机数、加解密、字符串处理、反射扫描、网络包编解码或双端共享玩法规则时调用。严禁重复造轮子。
---

# Tool-Utils 项目工具类复用技能

## 何时使用
- 业务编写中需要用到工具函数（如生成随机序列、计算牌型、格式化时间、MD5/SHA256、JSON 转换）；
- 编写可同时被 `hub` 与 `legacy` 复用的纯业务规则/算法；
- 避免在不同模块中各自手写相同的工具方法。

## 工具类与共享核心分布

### 1. `utils` 模块常用工具
- **反射与扫描**：`utils.registry.ClassScanner`、`utils.registry.HandlerRegistry`（消息与处理器自动装配）
- **网络与消息路由**：`net.client.Sender`、`net.handler.Handler`、`net.message.TCPMessage`
- **并发与缓存**：`utils.concurrent.*`（线程池、ActorMailbox、ObjectPool）、`utils.cache.LocalExpiringCache`、`utils.match.MatchmakingQueue`
- **加密与摘要**：`utils.crypto.MD5Utils`、`utils.crypto.RSAEncrypt`、`utils.crypto.SignUtils`
- **JSON 序列化**：统一使用 Jackson (`com.fasterxml.jackson.databind.ObjectMapper`)

### 2. `tool` 模块双端共享核心（`hub` 与 `legacy` 共用，零重依赖）
- `tool.config.TableConfigManager` & `model.tablemodel.*`：房间模板配置加载与内置机器人模板
- `game.arena.*`：`ArenaRules`、`ArenaBattleEngine`、`CraftingRules`、`JourneyRules`
- `game.minigame.*`：`GomokuBoard`、`GomokuAi`、`ChessBoard`、`ChessAi`
- `tool.util.IntegerAllocator`：整数均值分配算法

### 3. `hub` 公共与存储基础层
- `com.cloud.hub.common.core.domain.AjaxResult` / `TableDataInfo`：统一 Web 响应体
- `com.cloud.hub.storage.DataPathResolver`：自适应数据目录解析器
- `com.cloud.hub.storage.HubSqlitePool`：统一 SQLite HikariCP 连接池（`open` 核心库 / `openStandalone` 独立业务库）

## 研发准则
1. **使用顺序**：优先复用 `utils` / `tool` 现有类 ➔ 其次使用 JDK 8 标准库 ➔ 严禁随手在业务包新建散装 `*Util`。
2. **双端沉淀原则**：无 Spring/Netty 依赖的纯玩法规则、AI 或算法统一沉淀到 `tool/` 并补充单元测试，让 `hub` 与 `legacy` 直接共用同一份源码。
