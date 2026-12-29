#!/usr/bin/env bash
# 桌面 work 目录强加密打包 / 校验 / 解密还原入口（WVLT v1 = ZIP + AES-256-GCM + PBKDF2-HMAC-SHA256）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CLASSES="$ROOT/servertool/target/classes"
DEFAULT_SRC="${HOME}/Desktop/work"
DEFAULT_VAULT="$ROOT/servertool/work-vault/work.vault"

if [[ ! -f "$CLASSES/com/gamer/data/file/vault/WorkVault.class" ]]; then
  echo "[WorkVault] 正在编译 servertool..."
  (cd "$ROOT" && mvn -pl servertool test-compile -q)
fi

ACTION="${1:-}"
case "$ACTION" in
  pack)
    java -Dfile.encoding=UTF-8 -cp "$CLASSES" com.gamer.data.file.vault.WorkVault \
      pack "${2:-$DEFAULT_SRC}" "${3:-$DEFAULT_VAULT}"
    ;;
  unpack)
    java -Dfile.encoding=UTF-8 -cp "$CLASSES" com.gamer.data.file.vault.WorkVault \
      unpack "${2:-$DEFAULT_VAULT}" "${3:-$DEFAULT_SRC}"
    ;;
  verify)
    java -Dfile.encoding=UTF-8 -cp "$CLASSES" com.gamer.data.file.vault.WorkVault \
      verify "${2:-$DEFAULT_VAULT}"
    ;;
  *)
    echo "用法: $0 <pack|verify|unpack> [路径参数]"
    echo "说明: 口令通过终端隐藏输入或环境变量 WORK_VAULT_PASS 提供，绝不写入仓库。"
    exit 1
    ;;
esac
