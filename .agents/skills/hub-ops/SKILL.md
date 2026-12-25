---
name: hub-ops
description: >-
  一体化 Hub 核心服务的编译、打包、部署与启停运维技能。
  当用户提出“编译项目”、“打包”、“启动服务”、“重启”、“检查 Hub 运行状态”时调用。
---

# Hub-Ops 服务构建与运维技能

## 何时使用
- 业务代码修改完毕，需要编译并启动 Hub 服务进行自测；
- 服务器发布上线，需要打包构建最终 jar；
- 排查 8081 端口占用、查看 Spring Boot 启动报错与运行日志。

## 构建与运维命令

### 1. Maven 多模块构建
在工程根目录下执行：
```bash
# 仅编译，跳过测试
mvn clean compile -DskipTests

# 运行主线全量单测 (utils/proto/tool/hub/servertool)
mvn clean test

# 主线打包 (产物位于 build/hub/hub.jar)
mvn clean package -DskipTests

# 含 legacy 旧分布式集群全量验证与打包
mvn -Plegacy test
mvn -Plegacy package -DskipTests
```

### 2. 本地/测试服启停 (Windows)
- **启动 Hub 主服务**（先执行 `mvn clean package -DskipTests`）：
  ```cmd
  java -Dfile.encoding=UTF-8 -jar build\hub\hub.jar
  ```
- **配置覆盖**：可通过 JVM 参数或环境变量覆盖配置，例如指定端口：
  ```cmd
  java -Dserver.port=18081 -jar build\hub\hub.jar
  ```
- **启动旧分布式 5 服务（归档模式）**：运行 `legacy\scripts\deploy.bat`

### 3. Linux 服务器启停 (`scripts/hub.sh`)
```bash
# 打包并启动
./scripts/hub.sh deploy

# 启动 (已有 hub.jar 时)
./scripts/hub.sh start

# 检查运行状态 (PID, 端口, 资源占用)
./scripts/hub.sh status

# 停止服务
./scripts/hub.sh stop

# 重启服务
./scripts/hub.sh restart

# 一键更新与重启 (停止 -> git pull -> 静默打包同屏耗时 -> 启动)
./scripts/hub.sh pull-restart

# 专有一键版本回退 (停止 -> git reset --hard [版本] -> 打包 -> 启动)
./scripts/hub.sh rollback             # 默认回退到上次更新前记录的版本或 HEAD~1
./scripts/hub.sh rollback <commit>    # 回退到指定 commit
```

## 运行状态与健康确认
1. **进程检查**：确认 Java 进程是否监听默认的 `8081` 端口；
2. **Web 访问验证**：
   - 访问地址：`http://127.0.0.1:8081/<scripts/web-path.txt 里的访问唯一码>/`；
   - 默认管理员账号：`admin` / `admin12345`；
3. **日志排查**：
   - 检查控制台或根目录 `logs/` 中的日志，确认服务端口与本地网关处理器注册完成，无 `Address already in use` 异常。
