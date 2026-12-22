# MCP 与日志工具

## 启动

- 仍只使用原来的 `McpServer.bat`，它启动同目录的 `McpServer.jar`，不需要 `-Dmcp.portable=true`。
- MCP 地址仍是 `http://127.0.0.1:18765/mcp`，无需修改项目 `.cursor/mcp.json`。库连接读 `DbConfig`，工具为 `local_sql_query`、Redis、Git 和文件。
- `McpServer.jar` 与启动脚本放在同一目录。
- 文件根默认包含 WorkSpace、当前用户 `Desktop/log` 及存在的同级 DataLog。

## 测服拉日志 / WindowsTools

远端命令由 `ShCmds` 按界面选项现场组合（find / rg|grep / awk / tar），经本机 OpenSSH `ssh … sh -s` 把脚本送进 stdin，**不必再上传脚本到测服**。检索优先 `rg`，没有再用 `grep`。

- 源只可选 game/world/common/login/resin；包可多勾，全部或不勾=全包，resin 忽略包。
- 按文件名中的 `yyyy-MM-dd` 选日期，起止都包含；空则昨天到今天。无日期文件仅当范围含今天。
- 条件空格分词、同一行都要命中；空条件整文件拷贝。纯数字按完整数字匹配。
- 压缩输出远端 `gameserver/log/log.tar.gz`；不压缩则落到带日期的结果目录。再 scp 回 `Desktop/log`。压缩包解到各服目录，成功后删除压缩包。可用暂停/结束；结束保留压缩包和旧目录。
- 下载失败的 `.download-*` 暂存供人工检查。

这里不自动 SSH 部署测服脚本。
