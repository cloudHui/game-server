# legacy/ — 归档模块与备用脚本

本目录收纳非日常主线但保留可用的历史模块与备用工具。默认 `mvn package` 不构建本目录，避免拖慢主线打包；需要时随时可通过 Maven profile 或本目录下脚本直接编译与启停。

## 目录说明

| 路径 | 说明 | 构建方式 |
|------|------|----------|
| `cluster-common/` | 旧版分布式专用集群注册/心跳/转发管理层（原 `tool/tools/*`） | `mvn -Plegacy clean package -DskipTests` |
| `center/` `gate/` `lobby/` `game/` `web/` | 旧版分布式多进程 5 服务（核心玩法、剑气除魔 v2、小游戏 AI、ARPU 轮询与前端页面已与 `hub` 同步对齐；跨进程牌桌透视/麻将换牌仅单机 `hub` 支持） | `mvn -Plegacy clean package -DskipTests` |
| `scripts/` | 旧版分布式专用启停/打包脚本（`ops.sh` / `ops.bat` / `deploy.bat`） | 见下方用法 |
| `manager/` | 旧版分布式桌面管理端（需 JDK 17+） | `mvn -Pmanager-jdk17 package -DskipTests` |
| `tool-extras/` | 从 `tool` 拆出的独立备用工具（`music`、`nginx`、`MobaXtermKeygen`、`DnsheDdnsService`、`db`、`event`、`monitor`、`ding`、`gen` 等） | `mvn -Plegacy -pl legacy/tool-extras -am package -DskipTests` |

## 启动旧版分布式服务

在仓库根目录执行：

```bash
# Linux：编译并启动全部 5 个服务
./legacy/scripts/ops.sh build all
./legacy/scripts/ops.sh start all

# Linux：仅启 web 或补齐其余服务
./legacy/scripts/ops.sh start web
./legacy/scripts/ops.sh start-remaining
./legacy/scripts/ops.sh stop all
```

Windows 直接运行：

```bat
legacy\scripts\deploy.bat
```
