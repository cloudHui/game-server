# game-server — 休闲小游戏 + 家庭学习

Java 8 · Maven · 浏览器统一入口。学习与娱乐同一进程；外网走 Nginx，路径为访问唯一码。

```text
https://域名/访问唯一码/
```

默认管理员：`admin` / `admin12345`（账号库为空时首次启动创建；旧库默认密码会自动升级）。

## 能做什么

| 能力 | 说明 |
|------|------|
| 账号 | `data/lobby.db`；邀请码注册；会话绑定内置 Gateway |
| 学习 | 识字、算术、错题、统计、开放资源库；数据在 `data/learning/` |
| 娱乐 | 麻将、斗地主、跑得快、拖拉机、牛牛、机器人局、五子棋/象棋（含人机 AI）、剑气除魔 v2（灵田/渡劫/虚空秘境/3v3 仿真） |
| 相册 | `data/photos/`；EXIF 校正、缩略图、分卷 ZIP 归档与按需解压缓存 |
| 管理 | 邀请、玩家启停、牌桌透视与麻将换牌（Hub）、战绩、回放、ARPU 轮询、序列计算器、图片管理、Shell |

## 目录

```text
hub/            一体化服务（主线推荐，Spring Boot + WebSocket + 统一 HubSqlitePool）
proto/          Protobuf 协议与消息路由
utils/          底层通信与通用工具库
tool/           双端共享核心（房间模板、剑气除魔规则、五子棋/象棋棋盘与 AI、整数分配器）
servertool/     统一本地工具与 MCP 服务 (18765)
scripts/        主线运维脚本（hub.sh / mcp / nginx / learning / claude-deepseek）
install.sh      应用一键安装
server-deploy/  整机部署（Xray/Nginx/Fail2ban/RustDesk）
legacy/         归档模块（旧分布式 5 服务、cluster-common、manager、tool-extras 及对应脚本，已与 hub 对齐玩法和前端）
```

## 安装

空机器：

```bash
curl -fsSL https://raw.githubusercontent.com/cloudHui/game-server/main/install.sh -o /tmp/gs-install.sh
sudo bash /tmp/gs-install.sh install
```

问：Git 用户、是否部署（hub 或分布式模式）、是否配 Nginx。含 Xray 的整机用 `server-deploy/install.sh`。

本仓库已有代码时不要重装，直接用下面命令。

## 怎么用

**推荐（hub，一个进程，默认 8081）：**

```bash
cd /opt/Server   # 或本仓库根目录
./scripts/hub.sh deploy       # 打包 + 启动
./scripts/hub.sh pull-restart # 停止 -> git pull -> 打包 -> 启动
./scripts/hub.sh rollback     # 一键版本回退 (停止 -> git reset -> 打包 -> 启动)
./scripts/hub.sh status
./scripts/hub.sh stop
./scripts/hub.sh start        # 已有 hub.jar 时
sudo ./scripts/hub.sh nginx-apply 你的域名
```

本机：`http://127.0.0.1:8081/<scripts/web-path.txt 里的唯一码>/`  
换端口：`WEB_PORT=18081 ./scripts/hub.sh start`

**分布式多进程模式（归档于 `legacy/`，详见 [legacy/README.md](legacy/README.md)）：**

```bash
./legacy/scripts/ops.sh build all
./legacy/scripts/ops.sh start all
./legacy/scripts/ops.sh start web
./legacy/scripts/ops.sh start-remaining
./legacy/scripts/ops.sh stop all
```

配置在 `hub/src/main/resources/application.yml`，可用环境变量覆盖。数据在仓库下 `data/`。
