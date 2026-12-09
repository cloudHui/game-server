# RustDesk 服务端部署指南（GCP 免费服务器 / Linux）

本文档说明如何在自有 Linux 服务器（以 Google Cloud `e2-micro` 为例）部署 **RustDesk** 自建信令与中继服务器（`hbbs` + `hbbr`）。

> **安全提示**：切勿将服务器公网 IP、私钥文件 `data/id_ed25519` 或账号密码提交到 Git 仓库。

---

## 一、Google Cloud（GCP）控制台前置配置

### 1. 确认网络服务层级（避免高额出站流量费）
GCP 默认创建的虚拟机使用 **Premium Tier**（仅 1 GB/月免费出站，且**不包含中国大陆和澳大利亚**，发往中国大陆按约 `$0.23/GiB` 计费）。

建议将网络层级切换为 **Standard Tier**（每个区域每月 **200 GiB 免费出站**，不区分目的地）：
1. 登录 GCP 控制台 -> **Compute Engine -> 虚拟机实例**。
2. 点击你的实例名称 -> 顶部点 **修改（Edit）**。
3. 找到 **网络接口** -> 展开 **外部 IPv4 地址**。
4. 将 **网络服务层级（Network service tier）** 从 `Premium` 改为 **`Standard`** 并保存。
5. 记下修改后的 **外部 IP**（后文统称 `<你的服务器公网IP>`）。

> **费用兜底建议**：进入 GCP 控制台 **结算 -> 预算和提醒**，创建一个 `$1` 或 `$5` 的月度预算告警。

### 2. 放行 VPC 防火墙端口
1. 进入 GCP 控制台 -> **VPC 网络 -> 防火墙 -> 创建防火墙规则**。
2. 按以下参数填写：
   * **名称**：`allow-rustdesk`
   * **流量方向**：`入站（Ingress）`
   * **对匹配项执行的操作**：`允许`
   * **目标**：`网络中的所有实例`（或仅绑定目标网络标签）
   * **来源 IPv4 范围**：`0.0.0.0/0`
   * **协议和端口**：选择 `指定的协议和端口`：
     * **TCP**：`21115, 21116, 21117, 21118, 21119`
     * **UDP**：`21116`（**P2P 打洞与心跳注册核心端口，必须放行**）
3. 点击 **创建**。

*(如果服务器系统内额外开启了 `ufw` 或 `firewalld`，也需放行上述端口。)*

---

## 二、服务器端部署步骤

通过 GCP 控制台网页 **SSH** 按钮或本地终端登录服务器。

### 方式 A：使用本目录脚本一键部署
将本目录下的 `docker-compose.yml` 和 `deploy.sh` 上传到服务器同一目录（例如 `~/rustdesk`），然后执行：

```bash
cd ~/rustdesk
chmod +x deploy.sh
./deploy.sh
```

脚本会自动完成：
1. 安装 Docker 与 Docker Compose；
2. 拉取 `rustdesk/rustdesk-server:latest` 并启动 `hbbs`（ID/打洞服务器）和 `hbbr`（中继服务器）；
3. 启用 `-k _` 强制加密与 Key 校验（防止他人扫描 IP 白嫖流量）；
4. 打印 `./data/id_ed25519.pub` 公钥内容（即客户端需要填写的 **Key**）。

### 方式 B：手动命令部署（无需上传文件）
直接在服务器终端执行：

```bash
sudo apt-get update && sudo apt-get install -y docker.io docker-compose-v2
sudo systemctl enable --now docker

mkdir -p ~/rustdesk && cd ~/rustdesk
cat << 'EOF' > docker-compose.yml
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

sudo docker compose up -d
sleep 3
cat ~/rustdesk/data/id_ed25519.pub
```

---

## 三、验证与日常维护命令

### 1. 检查运行状态
```bash
# 确认 hbbs 和 hbbr 状态均为 Up
sudo docker ps

# 查看端口监听（确认 21115-21119 TCP 与 21116 UDP 已监听）
sudo ss -tulnp | grep -E '2111[5-9]'
```

### 2. 查看运行日志
```bash
sudo docker logs -f --tail 50 hbbs
sudo docker logs -f --tail 50 hbbr
```

### 3. 再次查看公钥 Key
```bash
cat ~/rustdesk/data/id_ed25519.pub
```

### 4. 更新服务端镜像
```bash
cd ~/rustdesk
sudo docker compose pull
sudo docker compose up -d
```

### 5. 备份密钥（迁移服务器时使用）
`~/rustdesk/data/` 目录下保存了 `id_ed25519`（私钥）和 `id_ed25519.pub`（公钥）。更换服务器时只要保留这两个文件，所有客户端无需重新修改 Key。
