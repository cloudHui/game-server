# Desktop/work 加密备份保险箱（WVLT v1）

本目录用于存放桌面 `work`（运维脚本与 `tool/config/*.txt`）的**强加密压缩归档**（`work.vault`），不存放明文密码与 20MB 的 `WindowsTools.jar`。

## 约定的加密与解码协议（WVLT v1）

- **封装结构**：`4B Magic("WVLT") + 1B Version(0x01) + 16B 随机盐 + 12B 随机 Nonce + AES-256-GCM(UTF-8 ZIP) + 16B 认证标签`
- **密钥派生**：`PBKDF2WithHmacSHA256`，310,000 次迭代，256 位 AES 密钥
- **自动过滤**：自动跳过 `.jar` / `.log` / `.tmp` / `.zip` / `.class` 与 `.git` / `target` / `logs` 目录
- **安全边界**：口令仅由你本机输入（或通过临时环境变量 `WORK_VAULT_PASS` 传入），绝不写入脚本、配置或 Git 仓库；若本仓库为公开 GitHub 仓库，请务必使用 **16 位以上强随机口令**，且最佳实践仍是将仓库设为私有。

## 日常命令

```cmd
:: 1. 将桌面 C:\Users\<你>\Desktop\work 压缩加密生成 servertool\work-vault\work.vault
scripts\work-vault.bat pack

:: 2. 不落盘验证口令并列出密文内文件清单
scripts\work-vault.bat verify

:: 3. 换机器或重装后一键解密还原回桌面 work
scripts\work-vault.bat unpack
```
