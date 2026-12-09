#!/usr/bin/env bash
set -euo pipefail

# RustDesk 自建服务端一键部署脚本（适用于 Ubuntu / Debian）
# 用法：在服务器同目录下执行 bash deploy.sh

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

echo "[1/4] 检查并安装 Docker..."
if ! command -v docker >/dev/null 2>&1; then
  sudo apt-get update
  sudo apt-get install -y docker.io
fi

if ! docker compose version >/dev/null 2>&1 && ! command -v docker-compose >/dev/null 2>&1; then
  sudo apt-get update
  sudo apt-get install -y docker-compose-v2 || sudo apt-get install -y docker-compose
fi

sudo systemctl enable --now docker

if [ ! -f "./docker-compose.yml" ]; then
  echo "[1.5/4] 未检测到 docker-compose.yml，自动生成..."
  cat << 'EOF' > ./docker-compose.yml
services:
  hbbs:
    container_name: hbbs
    image: rustdesk/rustdesk-server:latest
    command: hbbs -k _
    volumes:
      - ./data:/root
    network_mode: "host"
    restart: unless-stopped

  hbbr:
    container_name: hbbr
    image: rustdesk/rustdesk-server:latest
    command: hbbr -k _
    volumes:
      - ./data:/root
    network_mode: "host"
    restart: unless-stopped
EOF
fi

echo "[2/4] 启动 RustDesk 服务端 (hbbs + hbbr)..."
if docker compose version >/dev/null 2>&1; then
  sudo docker compose up -d
else
  sudo docker-compose up -d
fi

echo "[3/4] 等待密钥生成..."
for _ in $(seq 1 15); do
  if [ -f "./data/id_ed25519.pub" ]; then
    break
  fi
  sleep 1
done

echo "[4/4] 部署完成，当前容器状态："
sudo docker ps --filter "name=hbb"

echo ""
if [ -f "./data/id_ed25519.pub" ]; then
  echo "====== 请复制以下公钥 Key 填入客户端 ======"
  cat ./data/id_ed25519.pub
  echo ""
  echo "============================================"
else
  echo "未检测到 ./data/id_ed25519.pub，请执行 'sudo docker logs hbbs' 排查。"
fi
