# 部署清单（已在 openEuler 24.03 虚拟机验证通过）

实际部署环境：VirtualBox 虚拟机 `yolo`，openEuler 24.03 LTS-SP3，4G 内存 / 2 核 / 桥接网卡，
静态 IP `192.168.1.50`。2026-11-28 完成部署并端到端验收通过。

## 0. 架构

```
用户浏览器 → Nginx(:80) ─┬→ /api/ 反向代理 → 后端 jar(:8080) → MySQL / Redis
                         └→ dist 静态文件
```

密钥只放在 `/etc/mental-health/app.env`（权限 600，仅 root 可读），由 systemd 的
`EnvironmentFile=` 注入后端进程。密钥不进 Git、不进前端、不下发到浏览器。

## 1. 密钥文件

```bash
install -d -m 700 /etc/mental-health
cat > /etc/mental-health/app.env <<'EOF'
AI_API_KEY=sk-你的密钥
JWT_SECRET=随机64位十六进制
DB_PASSWORD=数据库密码
DB_URL=jdbc:mysql://localhost:3306/mental_health_assistant?useSSL=false&serverTimezone=UTC
DB_USERNAME=root
REDIS_HOST=localhost
REDIS_PORT=6379
EOF
chmod 600 /etc/mental-health/app.env
```

本地开发用 `ai-spingboot/.env`（已 gitignore）+ `start.sh`。

## 2. 网络（openEuler 装包前必须先修）

`/etc/resolv.conf` 若只有 `223.5.5.5`，该 DNS 在部分校园网/家庭网会被拦，导致
`dnf` 报 `Couldn't resolve host: repo.openeuler.org`。用网关 DNS 兜底：

```bash
CONN=$(nmcli -t -f NAME connection show | head -1)
nmcli connection modify "$CONN" ipv4.dns "192.168.1.1 223.5.5.5" ipv4.ignore-auto-dns yes
nmcli connection up "$CONN"
getent hosts repo.openeuler.org   # 应返回 IP
```

若 `update` 源报 checksum 不匹配，安装时绕开它：

```bash
dnf --disablerepo=update --disablerepo=update-source \
    --disablerepo=debuginfo --disablerepo=source \
    install -y java-17-openjdk-headless mysql-server redis nginx
```

## 3. 数据库

```bash
cp deploy/mysql-small.cnf /etc/my.cnf.d/mental-health.cnf
systemctl enable --now mysqld

set -a; source /etc/mental-health/app.env; set +a
mysql -u root -e "ALTER USER 'root'@'localhost' IDENTIFIED WITH mysql_native_password BY '$DB_PASSWORD';"
mysql -u root -p"$DB_PASSWORD" -e "CREATE DATABASE IF NOT EXISTS mental_health_assistant CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -u root -p"$DB_PASSWORD" mental_health_assistant < mental_health_assistant.sql
# 验证：应返回 17
mysql -u root -p"$DB_PASSWORD" -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='mental_health_assistant';"
```

注意：MySQL 8 已移除 `query_cache_size`，配置里不能写该项，否则 mysqld 启动失败并反复重启。

## 4. Redis / Nginx / 后端服务

```bash
# Redis：openEuler 主配置是 /etc/redis.conf，不是 /etc/redis/redis.conf
printf "\nmaxmemory 32mb\nmaxmemory-policy allkeys-lru\n" >> /etc/redis.conf
systemctl enable --now redis && redis-cli ping

# Nginx：把 mental_health_vue/deploy/nginx.conf 放到 conf.d
cp ../../mental_health_vue/deploy/nginx.conf /etc/nginx/conf.d/mental-health.conf
nginx -t && systemctl enable --now nginx
firewall-cmd --permanent --add-service=http && firewall-cmd --reload

# 后端：systemd 服务文件
cp deploy/mental-health.service /etc/systemd/system/
cp ai-spingboot-0.0.1-SNAPSHOT.jar /opt/app/
cp -r ../../mental_health_vue/dist/* /opt/mental-health/frontend/
systemctl daemon-reload && systemctl enable --now mental-health
```

`nginx.conf` 由主配置的 `http{}` 引入，只能含 server 级指令，不能写
`worker_processes` / `events`（属 main 上下文）。

## 5. 验收

```bash
curl http://服务器IP/            # 200，标题「心晴 · 心理健康教育 AI 助手」
curl http://服务器IP/api/test      # 200，走 Nginx 代理转发到 8080
systemctl is-active mysqld redis nginx mental-health   # 全部 active
```

## 6. 公网访问（Cloudflare Quick Tunnel）

虚拟机只有内网 IP `192.168.1.50`，无公网 IP、无法做路由器端口映射。用 cloudflared
由内向外建立隧道，公网用户通过 HTTPS 域名访问，流量最终落到本机 Nginx(:80)。

```bash
# 二进制从宿主机经镜像下载后 scp 到虚拟机 /usr/local/bin/cloudflared
cp deploy/cloudflared.service /etc/systemd/system/
systemctl daemon-reload && systemctl enable --now cloudflared
# 从日志取当前公网域名
grep -oE 'https://[a-z-]+\.trycloudflare\.com' /var/log/cloudflared.log | tail -1
```

关键点：
- 校园网 DNS 不返回 SRV 记录（`_v2-origintunneld._tcp.argotunnel.com`），必须加
  `--region us` 绕过边缘发现，否则隧道报 530 / "Could not lookup srv records"。
- `--protocol http2` 走 7844/443 出站端口，兼容性最好；边缘 IP 需能直连。
- **Quick Tunnel 域名每次重启会变化**，属于免费方案限制；要固定域名需 Cloudflare 账号 +
  自有域名（named tunnel）或改用自己的公网服务器做 frp。
- 被客户端中断的 SSE 流可能悬挂占用连接，导致后续流式请求无响应；重启
  `mental-health` 服务即可恢复，长期方案是给流式端点加超时与取消传播。

## 7. 打包说明

本地用 JDK 26 也能打包：maven-compiler-plugin 配置了 `release 17`，
实测 class major version = 61，服务器 JDK 17 可直接运行，无需换 JDK 重新打包。

## 8. 其他环境的低内存调优（可选）

若部署到 1核1G 的机器，使用 `start-server.sh`（`-Xmx192m` + SerialGC）、
`mysql-small.cnf`、`redis-small.conf`，并务必创建 1-2G Swap。
4G 内存的虚拟机不需要这些压缩参数，systemd 服务里已用 `-Xmx512m`。
