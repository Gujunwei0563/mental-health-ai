# 心晴 · 心理健康教育 AI 助手 — 部署说明书

> 版本：v1.2　|　编写日期：2026-11-28　|　状态：**已部署上线并验收通过**
>
> 本文档记录一次完整的前后端分离项目部署，从零环境的 VirtualBox 虚拟机到公网可访问。
> 所有命令与结论均来自实际执行结果，不是理论推演。密钥一律以占位符表示。
>
> **🔒 关于敏感信息**：本文档及仓库已做脱敏——密钥、数据库密码、凭据文件路径、设备 MAC
> 均以占位符表示；文中内网 IP（`192.168.x.x` / `10.0.2.x`）仅在你本机的 NAT/局域网内可达，
> 公网无法访问，保留是为了让部署步骤可直接照做。请勿把真实密码、AI 密钥写入任何文档或提交到 Git。
>
> **关于公网网址**：本文档里的 `*.trycloudflare.com` 地址是临时的，会随隧道重启变化。
> 任何写死在文档里的地址都只是「编写当时的快照」，实际访问前请按
> [9.1 节](#91-公网域名不固定新域名是什么) 的命令取当前生效地址。
>
> **⚠️ 网络模式已变更（2026-11-29）**：虚拟机网卡已从「桥接 WiFi」改为「NAT + 端口转发」，
> 以获得与宿主机网络无关的**固定 IP**。后文凡出现 `192.168.1.50` 的地方均为**改造前的历史记录**，
> 现状请以 [3.2 节](#32-虚拟机目标服务器) 和 [11 节](#11-网络模式变更nat--端口转发) 为准：
> - 虚拟机 IP：**`10.0.2.15/24`（NAT 固定，永不随 WiFi 变化）**
> - SSH 连接：**`ssh -p 2222 root@127.0.0.1`（宿主机执行）**

---

## 目录

1. [部署成果](#1-部署成果)
2. [架构与流量路径](#2-架构与流量路径)
3. [环境清单](#3-环境清单)
4. [密钥管理](#4-密钥管理)
5. [部署全流程](#5-部署全流程)
6. [排障实录](#6-排障实录)
7. [验收清单](#7-验收清单)
8. [运维手册](#8-运维手册)
9. [已知限制与风险](#9-已知限制与风险)
10. [附录：文件与端口](#10-附录文件与端口)
11. [网络模式变更：NAT + 端口转发](#11-网络模式变更nat--端口转发)

---

## 1. 部署成果

| 项目 | 结果 |
|---|---|
| 局域网访问 | `http://192.168.1.50/` |
| 公网访问 | **临时域名，会变**；编写时有效地址见 [9.1 节](#91-公网域名不固定新域名是什么) |
| 后端 | Spring Boot 3.5.15，JDK 17，systemd 托管，开机自启 |
| 前端 | Vue 3 构建产物 37 个静态文件，Nginx 托管 |
| 数据库 | MySQL 8.0.44，17 张表，数据已导入 |
| 缓存 | Redis 7.2.11 |
| AI 对话 | SSE 流式输出正常，公网链路实测 25 个片段 + done 事件 + 0 错误 |
| 代码仓库 | https://github.com/Gujunwei0563/mental-health-ai |

验收当天五个服务全部 `active`：`mysqld`、`redis`、`nginx`、`mental-health`、`cloudflared`。

---

## 2. 架构与流量路径

```
                    ┌─────────────────────────────────────────┐
   用户浏览器        │  虚拟机 192.168.1.50 (openEuler 24.03)    │
      │             │                                         │
      │  HTTPS      │   Nginx :80                             │
      ├────────────►│     ├─ /         → dist 静态文件          │
      │             │     └─ /api/     → 反向代理 :8080        │
      │             │                        │                │
      │             │        后端 jar (Spring Boot)           │
      │             │          ├─ MySQL :3306                │
      │             │          ├─ Redis :6379                │
      │             │          └─ 硅基流动 AI API（带密钥）     │
      │             │                                         │
      │             │   cloudflared 主动外连 Cloudflare 边缘   │
      └─────────────┴─────────────────────────────────────────┘
```

**为什么前端和 API 同一个域名**：Nginx 把 `/api/` 转发给后端，浏览器只与 80 端口通信，
因此不需要 CORS 配置；后端 8080 不对外暴露，防火墙只放行 http(80)。

**公网怎么进来的**：虚拟机没有公网 IP，无法做路由器端口映射。cloudflared 由内向外
建立一条到 Cloudflare 边缘的隧道，公网用户访问 `*.trycloudflare.com`，流量沿隧道
回到本机 Nginx。整个过程不需要开放任何入站端口。

---

## 3. 环境清单

### 3.1 宿主机

| 项 | 值 |
|---|---|
| 系统 | Windows 11 家庭版 |
| 上网网卡 | Realtek 8852CE WiFi 6E |
| 局域网 IP | `192.168.1.101/24` |
| 网关 | `192.168.1.1` |
| 虚拟化 | VirtualBox 7.2.22 |
| 本地代理 | `127.0.0.1:7897`（仅本机监听，虚拟机无法使用） |

### 3.2 虚拟机（目标服务器）

| 项 | 值 |
|---|---|
| 虚拟机名称 | `yolo` |
| 系统 | **openEuler 24.03 LTS-SP3** x86_64 |
| 资源 | 4 GB 内存 / 2 核 / 21 GB 根分区 |
| 网卡 | 82540EM，**NAT 模式**（2026-11-29 由桥接改为 NAT，见 [11 节](#11-网络模式变更nat--端口转发)） |
| 网卡名 / MAC | `enp0s3` / `08:00:27:xx:xx:xx`（MAC 已脱敏） |
| IP | **`10.0.2.15/24`**（NAT 内置 DHCP，固定，与宿主机 WiFi 无关） |
| DNS | `223.5.5.5`、`119.29.29.29`（公共 DNS） |
| SSH | root / 22 端口；宿主机经端口转发 `127.0.0.1:2222` → `10.0.2.15:22` |
| 防火墙 | firewalld，仅放行 `http`、`ssh` 等 |

### 3.3 部署后的软件版本

| 软件 | 版本 |
|---|---|
| JDK | OpenJDK 17.0.17 |
| MySQL | 8.0.44 |
| Redis | 7.2.11 |
| Nginx | 1.24.0 |
| cloudflared | 2026.11.2 |

### 3.4 构建产物（本地生成）

| 产物 | 路径 | 大小 |
|---|---|---|
| 后端 jar | `ai-spingboot/target/ai-spingboot-0.0.1-SNAPSHOT.jar` | 55 MB |
| 前端 dist | `mental_health_vue/dist/` | 37 个文件 |
| 数据库脚本 | `ai-spingboot/src/main/resources/static/mental_health_assistant.sql` | 77 KB |

打包命令：

```bash
cd ai-spingboot && ./mvnw.cmd clean package -DskipTests
cd ../mental_health_vue && npm run build
```

> **JDK 版本说明**：本地用 JDK 26 打包也没问题。`maven-compiler-plugin` 配置了
> `release 17`，实测 class major version = 61，服务器 JDK 17 可直接运行，
> 无需换 JDK 重新打包。

---

## 4. 密钥管理

这是整个部署里最容易出错、也最需要理解的部分。

### 4.1 密钥存在三个地方，用途不同

| 场景 | 存放位置 | 谁读取 |
|---|---|---|
| 本地开发 | `ai-spingboot/.env`（已 gitignore） | `start.sh` 用 `source` 加载 |
| 服务器运行 | `/etc/mental-health/app.env`（权限 600） | systemd `EnvironmentFile=` 注入 Java 进程 |
| 团队协作模板 | `.env.example`（**只有占位值**，可提交） | 人看，用于复制填写 |

### 4.2 服务器密钥文件

```bash
install -d -m 700 /etc/mental-health
cat > /etc/mental-health/app.env <<'EOF'
AI_API_KEY=sk-你的密钥
JWT_SECRET=随机64位十六进制字符串
DB_PASSWORD=数据库密码
DB_URL=jdbc:mysql://localhost:3306/mental_health_assistant?useSSL=false&serverTimezone=UTC
DB_USERNAME=root
REDIS_HOST=localhost
REDIS_PORT=6379
EOF
chmod 600 /etc/mental-health/app.env
chown root:root /etc/mental-health/app.env
```

实际部署时该文件 303 字节、7 个变量、权限 `-rw-------`，只有 root 可读。

### 4.3 环境变量的注入链路

```
app.env 文件  →  systemd 读取 EnvironmentFile=  →  注入 Java 进程环境变量
              →  Spring Boot 解析 application.yml 里的 ${AI_API_KEY} 占位符
              →  后端拿密钥调用 AI 服务商
```

`application.yml` 里**只有占位符，没有默认值**（fail-fast）：

```yaml
spring:
  ai:
    openai:
      api-key: ${AI_API_KEY}
jwt:
  secret: ${JWT_SECRET}
  datasource:
    password: ${DB_PASSWORD}
```

不设环境变量时应用启动直接失败，不会带着空密钥悄悄运行。

### 4.4 三条安全底线

1. **不进 Git**：根 `.gitignore` 排除 `.env`、`.env.local`、`.idea`、`target`、`node_modules`、
   `dist`、`.workbuddy`。推送前扫描过 151 个文件，无真实密钥。
2. **不进 jar**：`.env` 在 `ai-spingboot/` 根目录，不在 `src/main/resources/` 里，
   Maven 不会打包它。用 `jar tf` 验证过，jar 内只有 `application.yml`。
3. **不进前端**：Vue 构建产物会被完整下载到用户浏览器，任何写进 `VITE_*` 变量或前端
   代码的密钥，用户按 F12 就能看到。用户浏览器全程只收到普通 HTML/JS 和 AI 生成的文字，
   密钥从未离开服务器。

### 4.5 用户使用 AI 时发生了什么

```
用户输入「我有点焦虑」
  → 浏览器发普通 HTTP 请求（不含密钥）
  → 你的服务器读取环境变量里的密钥
  → 你的服务器调用 AI 服务商
  → 生成结果沿原路返回，浏览器只看到文字
```

用户电脑既没有 `.env` 文件，也不需要"自动加载"它 —— 密钥压根没下发过去。

---

## 5. 部署全流程

以下命令均在**虚拟机内**执行（本地操作会单独标注）。

### 5.0 建立 SSH 通道（宿主机侧）

本机没有 sshpass / paramiko，用 OpenSSH 自带的 ASKPASS 机制从凭据文件读取密码，
随后安装公钥实现免密，后续所有 scp/ssh 都不再需要密码：

```bash
# askpass 脚本：从本机私密记录文件读取 root 密码，密码不出现在命令行
# 注意：下面的路径仅在本机使用，含凭据，切勿提交到 Git 或写进公开文档
cat > /tmp/askpass.sh <<'EOF'
#!/bin/sh
grep -m1 'root 密码' "$HOME/VM凭据记录.txt" | sed 's/.*密码：//' | sed 's/（.*//' | tr -d '\r\n'
EOF
chmod +x /tmp/askpass.sh

# 首次登录 + 安装公钥
PUB=$(cat ~/.ssh/id_ed25519.pub)
SSH_ASKPASS=/tmp/askpass.sh SSH_ASKPASS_REQUIRE=force DISPLAY=:0 \
  ssh -o StrictHostKeyChecking=no root@192.168.1.50 \
    "mkdir -p ~/.ssh; chmod 700 ~/.ssh; echo '$PUB' >> ~/.ssh/authorized_keys; chmod 600 ~/.ssh/authorized_keys" < /dev/null

# 验证免密
ssh -o BatchMode=yes root@192.168.1.50 'echo OK'
```

### 5.1 上传制品（宿主机侧）

```bash
cd /d/JavaProject/code/pro
ssh root@192.168.1.50 'mkdir -p /opt/app /opt/mental-health/frontend /etc/nginx/conf.d'

scp ai-spingboot/target/ai-spingboot-0.0.1-SNAPSHOT.jar root@192.168.1.50:/opt/app/
scp -r mental_health_vue/dist/* root@192.168.1.50:/opt/mental-health/frontend/
scp ai-spingboot/src/main/resources/static/mental_health_assistant.sql root@192.168.1.50:/opt/app/
scp mental_health_vue/deploy/nginx.conf root@192.168.1.50:/etc/nginx/conf.d/mental-health.conf
scp ai-spingboot/deploy/mysql-small.cnf root@192.168.1.50:/etc/my.cnf.d/mental-health.cnf
scp ai-spingboot/deploy/mental-health.service root@192.168.1.50:/etc/systemd/system/
scp ai-spingboot/deploy/cloudflared.service root@192.168.1.50:/etc/systemd/system/
```

### 5.2 写密钥文件

按 [4.2 节](#42-服务器密钥文件) 创建 `/etc/mental-health/app.env`。

### 5.3 修网络（**装包前必须先做**）

`/etc/resolv.conf` 初始只有 `223.5.5.5`，该 DNS 在当前网络被拦，
`dnf` 会报 `Couldn't resolve host: repo.openeuler.org`。加网关 DNS 兜底：

```bash
CONN=$(nmcli -t -f NAME connection show | head -1)   # 实际为 enp0s3
nmcli connection modify "$CONN" ipv4.dns "192.168.1.1 223.5.5.5" ipv4.ignore-auto-dns yes
nmcli connection up "$CONN"
getent hosts repo.openeuler.org       # 应返回 49.0.229.41
curl -s -o /dev/null -w "%{http_code}\n" \
  https://repo.openeuler.org/openEuler-24.03-LTS-SP3/OS/x86_64/repodata/repomd.xml   # 302
```

### 5.4 安装依赖

`update` 源元数据 checksum 不匹配，安装时绕开它：

```bash
dnf clean all
dnf --disablerepo=update --disablerepo=update-source \
    --disablerepo=debuginfo --disablerepo=source \
    install -y java-17-openjdk-headless mysql-server redis nginx
```

预期：`Complete!`，得到 JDK 17 / MySQL 8.0.44 / Redis 7.2.11 / Nginx 1.24。

### 5.5 数据库

```bash
systemctl enable --now mysqld

set -a; source /etc/mental-health/app.env; set +a
mysql -u root -e "ALTER USER 'root'@'localhost' IDENTIFIED WITH mysql_native_password BY '$DB_PASSWORD'; FLUSH PRIVILEGES;"
mysql -u root -p"$DB_PASSWORD" -e "CREATE DATABASE IF NOT EXISTS mental_health_assistant CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -u root -p"$DB_PASSWORD" mental_health_assistant < /opt/app/mental_health_assistant.sql

# 验证：应返回 17
mysql -u root -p"$DB_PASSWORD" -N -e \
  "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='mental_health_assistant';"
```

> SQL 文件是 Navicat 导出的表结构+数据，不含 `CREATE DATABASE`，必须先手工建库。
> MySQL 8 已移除 `query_cache_size`，配置里若保留会启动失败，见 [6.2](#62-mysql-反复重启失败)。

### 5.6 Redis

openEuler 的主配置是 `/etc/redis.conf`（不是 `/etc/redis/redis.conf`），
默认已是 `appendonly no`，只需追加内存上限：

```bash
grep -q '^maxmemory 32mb' /etc/redis.conf || \
  printf "\nmaxmemory 32mb\nmaxmemory-policy allkeys-lru\n" >> /etc/redis.conf
systemctl enable --now redis
redis-cli ping        # PONG
```

### 5.7 Nginx + 前端

```bash
nginx -t                                   # 必须 syntax is ok / test is successful
systemctl enable --now nginx
firewall-cmd --permanent --add-service=http
firewall-cmd --reload
firewall-cmd --list-services               # 应含 http
```

配置要点（`/etc/nginx/conf.d/mental-health.conf`）：

| 指令 | 作用 |
|---|---|
| `root /opt/mental-health/frontend` | 静态文件目录 |
| `try_files $uri $uri/ /index.html` | Vue history 路由刷新不 404 |
| `location /api/ → proxy_pass 127.0.0.1:8080` | 前后端同域，免 CORS |
| `proxy_buffering off` + `proxy_read_timeout 300s` | SSE 流式输出必需 |

> 该文件由主配置 `http{}` 引入，**只能含 server 级指令**。
> `worker_processes` / `events` 属 main 上下文，写进去会报错，见 [6.3](#63-nginx-配置层级错误)。

### 5.8 后端 systemd 服务

`/etc/systemd/system/mental-health.service`：

```ini
[Unit]
Description=Xinqing Mental Health AI Assistant
After=network.target mysqld.service redis.service
Wants=mysqld.service redis.service

[Service]
Type=simple
EnvironmentFile=/etc/mental-health/app.env
ExecStart=/usr/bin/java -Xms128m -Xmx512m -XX:MaxMetaspaceSize=128m \
  -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8 \
  -jar /opt/app/ai-spingboot-0.0.1-SNAPSHOT.jar
WorkingDirectory=/opt/app
Restart=on-failure
RestartSec=10

[Install]
WantedBy=multi-user.target
```

```bash
systemctl daemon-reload
systemctl enable --now mental-health
journalctl -u mental-health -n 20 --no-pager
```

启动成功标志：`Started AiSpingbootApplication in 9.25 seconds`、
`Tomcat started on port 8080`、`HikariPool-1 - Start completed`。

### 5.9 公网隧道

二进制 39 MB 从宿主机下载（GitHub 直连/代理都很慢，用国内镜像 43 秒完成）：

```bash
# 宿主机
curl -s -L -o cloudflared \
  "https://ghfast.top/https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-linux-amd64"
scp cloudflared root@192.168.1.50:/usr/local/bin/cloudflared

# 虚拟机
chmod +x /usr/local/bin/cloudflared
cloudflared --version
systemctl daemon-reload && systemctl enable --now cloudflared
```

服务参数（`/etc/systemd/system/cloudflared.service`）：

```ini
ExecStart=/usr/local/bin/cloudflared tunnel \
  --url http://127.0.0.1:80 \
  --protocol http2 \
  --region us \
  --edge-ip-version 4 \
  --no-autoupdate \
  --loglevel info
```

`--region us` 是关键，用来绕过校园网 DNS 不返回 SRV 记录的问题，见 [6.5](#65-cloudflare-隧道-530)。

取当前公网域名：

```bash
grep -oE 'https://[a-z-]+\.trycloudflare\.com' /var/log/cloudflared.log | tail -1
```

> 这个命令的输出就是「当前生效的网址」。隧道每次重启都会换一个新地址，
> 旧地址随即作废并返回 530。概念与新旧域名对照见 [9.1 节](#91-公网域名不固定新域名是什么)。

连接成功标志：日志出现 `Registered tunnel connection ... protocol=http2`。
仅凭 `systemctl is-active cloudflared` 为 `active` **不能**判断隧道可用——
进程活着但连接已断时，公网仍会返回 530，必须确认日志里有上述注册记录。

---

## 6. 排障实录

### 6.1 dnf 装包失败：DNS 解析不了

- **现象**：`Errors during downloading metadata for repository 'OS': Curl error (6): Couldn't resolve host name for repo.openeuler.org`
- **诊断**：`ping 192.168.1.1`、`ping 223.5.5.5`、`ping 192.168.1.101` 全通（网络层没问题）；
  `nslookup repo.openeuler.org 192.168.1.1` 返回 `49.0.229.41`，但 `getent` 失败。
- **根因**：`/etc/resolv.conf` 只有 `223.5.5.5`，该 DNS 出站被网络拦截。
- **修复**：`nmcli` 加网关 DNS 并设 `ipv4.ignore-auto-dns yes`（永久生效，不被 NetworkManager 覆盖）。
- **附带问题**：`update` 源 `repomd.xml` checksum 不匹配，用 `--disablerepo=update` 绕开。

### 6.2 MySQL 反复重启失败

- **现象**：`systemctl is-active mysqld` 一直是 `activating`，日志每 5 秒一次 `Aborting`。
- **根因**：日志明确 `unknown variable 'query_cache_size=0'` —— MySQL 8 已移除该参数，
  低内存调优模板里还留着。
- **修复**：删除该行；因为初始化被中断留下残数据，还需清空 `/var/lib/mysql/*`
  后重新 `systemctl start mysqld`（**仅适用于全新空库**）。
- **验证**：`mysql -u root -e "SELECT VERSION()"` 返回 `8.0.44`。

### 6.3 Nginx 配置层级错误

- **现象**：`nginx -t` 会报 `conflicting server name "_"` 或指令不允许在此处。
- **根因**：`conf.d/*.conf` 由主配置的 `http{}` 引入，只能写 `server` 级指令；
  最初把 `worker_processes` / `events`（main 上下文）写进了该文件。
- **修复**：移除这两项，`server_name` 改为 `_` 匹配所有域名（可直接用 IP 访问）。

### 6.4 Redis 配置路径不对

- **现象**：把调优文件上传到 `/etc/redis/redis.conf` 无效。
- **根因**：openEuler 的 Redis 主配置是 `/etc/redis.conf`。
- **修复**：直接在主配置追加 `maxmemory 32mb` / `allkeys-lru`，保留其余默认项。

### 6.5 Cloudflare 隧道 530

- **现象**：拿到 `*.trycloudflare.com` 域名，但公网访问一律 `HTTP 530`。
- **根因**：日志 `Could not lookup srv records on _v2-origintunneld._tcp.argotunnel.com`。
  cloudflared 靠 SRV 记录发现边缘节点，而当前网络所有 DNS（网关、223.5.5.5、
  1.1.1.1、8.8.8.8）都不返回 SRV。
- **排查佐证**：边缘 IP `198.41.192.77` 的 7844/443 端口直连均通，说明不是网络阻断，
  纯粹是服务发现失败。
- **修复**：加 `--region us` + `--protocol http2` + `--edge-ip-version 4` 绕过 SRV 发现，
  随后出现 `Registered tunnel connection`。
- **附带坑**：测试时用 `pkill -f "cloudflared tunnel"` 会匹配到 ssh 自身的命令行，
  把会话一起杀掉；改用 `pkill -x cloudflared`。

### 6.6 二进制下载过慢

- **现象**：GitHub releases 经本地代理下载 10 分钟仅 348 KB。
- **修复**：改用国内镜像 `https://ghfast.top/https://github.com/...`，43 秒拿到 39 MB。

### 6.7 SSE 流式请求无响应（充值后仍不能用 AI 的根因）

- **现象**：页面、登录、普通 API、上游 Key 直连全部正常（充值后 `api.siliconflow.cn` 返回 200），
  但 AI 对话请求首字节 0、超时无响应；公网和内网直连 `127.0.0.1:8080` **都复现**，
  说明与余额、Nginx、隧道都无关。
- **日志**：cloudflared 出现 `Incoming request ended abruptly: context canceled`；
  后端反而**没有任何异常日志**（请求在等连接，还没进入业务逻辑）。
- **应急修复**：`systemctl restart mental-health` 后立即恢复。
- **根治方案**：见 [6.8](#68-sse-连接泄漏根治代码修复)。

### 6.8 SSE 连接泄漏（代码级根治）

**根因**：`AiService/PsychologicalSupportService.java` 的 `streamPsychologicalChat()`
用 `Flux.create(sink -> ...)` 包装，内部手动 `chatClient.stream().content().subscribe()`
启动上游流，却**没有注册取消传播**。客户端断开（关页面、隧道中断、切会话）时，
外层 Flux 被取消，内部订阅仍在跑并占住底层 HTTP 连接；累积几次后连接池耗尽，
后续所有流式请求排队等连接 → 首字节 0、无超时、无日志。这解释了"重启就好，用几次又坏"。

**修复**（4 点，均在 `PsychologicalSupportService.java`）：

| 改动 | 作用 |
|---|---|
| `Disposable subscription = ...subscribe()` 持有句柄 | 拿到可取消的订阅 |
| `sink.onCancel(subscription::dispose)` + `onDispose` | **关键**：客户端断开时释放上游连接 |
| `.timeout(Duration.ofSeconds(90))` | 上游长时间无响应时主动结束，不无限等待 |
| `FluxSink.OverflowStrategy.BUFFER` + `sink.isCancelled()` 判断 | 取消后不再写入已关闭的 sink |

**验证**（修复后压测）：

| 场景 | 结果 |
|---|---|
| 内网连续 3 次对话 | 200，93 / 127 / 148 个片段，各 1 个 done，0 error |
| 模拟 3 次客户端中途断开 | 无异常堆积 |
| 中断后再次对话 | 200，166 个片段，首字节 2.4 秒，0 error |
| 公网连续 2 次对话 | 200，191 / 383 个片段，各 1 个 done，0 error |

**部署注意**：更新 jar 必须先 `systemctl stop mental-health`，再 scp 覆盖，最后 start。
直接 scp 覆盖正在运行的 jar 会让旧 JVM 类加载失败（`NoClassDefFoundError`），
这不是代码 bug，是部署顺序问题，见第 8 节更新流程。

---

## 7. 验收清单

### 7.1 服务状态

```bash
for s in mysqld redis nginx mental-health cloudflared; do
  printf "%-16s %s\n" "$s" "$(systemctl is-active $s)"
done
# 五个全部 active
```

### 7.2 局域网（`http://192.168.1.50`）

| 检查 | 结果 |
|---|---|
| 页面 | 200，标题「心晴 · 心理健康教育 AI 助手」 |
| `/api/test` 代理 | 200，`{"code":"200","msg":"操作成功","data":"hello world"}` |
| 注册（传 `userType=2` 尝试提权） | 200，返回用户类型被降为 `1` |
| 登录 | 200，返回 token / accessToken / refreshToken |
| 带令牌访问会话列表 | 200 |
| 公开话题接口 | 200 |
| 无令牌访问 | 401 `A0301` |
| refresh 续期 | 200，返回新 accessToken |
| AI SSE 对话 | 131 个 message + 1 个 done + 0 error |

### 7.3 公网（Cloudflare 临时域名）

> 下表是**当时的验收快照**。公网地址会随隧道重启变化，复测前先按
> [9.1 节](#91-公网域名不固定新域名是什么) 取当前生效地址。

| 检查 | 结果 |
|---|---|
| 页面 | 200 |
| API 代理 | 200 |
| 注册 | 200 |
| 公开话题 | 200 |
| 无令牌访问 | 401 |
| AI SSE 对话 | 25 个 message + 1 个 done + 0 error |

---

## 8. 运维手册

### 常用命令

```bash
# 查看所有服务
systemctl status mysqld redis nginx mental-health cloudflared --no-pager

# 重启后端（更新 jar 后）
systemctl restart mental-health
journalctl -u mental-health -f --no-pager

# ===== 以下在宿主机执行（NAT 改造后，SSH 走固定地址 127.0.0.1:2222）=====

# 查看当前公网域名（最后一行才是生效的；虚拟机重启后一定变）
ssh -p 2222 -o BatchMode=yes root@127.0.0.1 \
  'grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1'

# 取域名 + 验证可用性（200 才算可用）
URL=$(ssh -p 2222 -o BatchMode=yes root@127.0.0.1 \
  'grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1')
curl -s -o /dev/null -w "%{http_code}\n" "$URL/"

# 隧道连接是否真的注册了（只看 is-active 不够，可能是 active 但已断）
ssh -p 2222 root@127.0.0.1 'grep -i "Registered tunnel connection" /var/log/cloudflared.log | tail -1'

# 隧道断连 / 虚拟机重启后：重启并重新取域名
ssh -p 2222 root@127.0.0.1 'systemctl restart cloudflared; sleep 18; \
  grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1'

# 隧道日志
ssh -p 2222 root@127.0.0.1 'tail -50 /var/log/cloudflared.log'
ssh -p 2222 root@127.0.0.1 'journalctl -u cloudflared -f --no-pager'

# Nginx 配置改动后
nginx -t && systemctl reload nginx

# 内存与磁盘
free -h && df -h /
```

### 更新部署流程

**必须先停服务再覆盖 jar**，否则旧 JVM 会从被替换的 jar 里加载类，抛出
`NoClassDefFoundError`（表现为接口 500，但重启后正常）。

```bash
# 1. 本地重新打包
cd ai-spingboot && ./mvnw.cmd clean package -DskipTests
cd ../mental_health_vue && npm run build

# 2. 先停后端
ssh root@192.168.1.50 'systemctl stop mental-health'

# 3. 上传
scp ai-spingboot/target/*.jar root@192.168.1.50:/opt/app/
scp -r mental_health_vue/dist/* root@192.168.1.50:/opt/mental-health/frontend/

# 4. 再启动并确认无异常
ssh root@192.168.1.50 'systemctl start mental-health; sleep 12; \
  systemctl is-active mental-health; \
  journalctl -u mental-health --no-pager --since "1 minute ago" | grep -c "未处理的异常"'
```

### 常见故障速查

| 症状 | 先查 | 处理 |
|---|---|---|
| 页面打不开 | `systemctl is-active nginx` | `systemctl restart nginx` |
| 页面开但接口 502 | `systemctl is-active mental-health` | 看 `journalctl -u mental-health`，多为后端没起来 |
| AI 对话卡住无响应 | 内网直连 8080 是否也卡 | `systemctl restart mental-health`（见 6.7） |
| 公网 530 / 旧链接打不开 | `Registered tunnel connection` 是否在日志里 | `systemctl restart cloudflared`，**重新取域名并通知访问者**（见 9.1） |
| 数据库连不上 | `systemctl is-active mysqld` | 看 `/var/log/mysql/mysqld.log` |

---

## 9. 已知限制与风险

### 9.1 公网域名不固定（「新域名」是什么）

#### 概念

你的网站有两个访问入口：

| 入口 | 地址 | 谁能访问 | 会不会变 |
|---|---|---|---|
| 局域网 | `http://192.168.1.50/` | 同一 WiFi 内 | ❌ 固定（静态 IP） |
| 公网 | `https://xxxx-yyyy-zzzz.trycloudflare.com` | 任何人、任何网络 | ✅ **会变** |

"**新域名**"指的是：Cloudflare Quick Tunnel 每次重新建立连接时，随机分配给你的
**新公网网址**。它不是你买了域名，也不是配置改了，而是免费临时隧道的机制。

#### 新旧域名对照（本次实测）

| | 地址 | 状态 |
|---|---|---|
| 旧域名（第 1 次启动） | `https://jean-partition-frozen-chose.trycloudflare.com` | ❌ 已失效，访问返回 **530**（Cloudflare Tunnel error） |
| 当前域名（2026-11-28 15:22 重启后） | `https://ever-template-operate-amendments.trycloudflare.com` | ✅ 实测页面 200、API 200、AI 对话 0 错误 |

日志里能看到两次分配记录：

```bash
grep -oE 'https://[a-z-]+\.trycloudflare\.com' /var/log/cloudflared.log
# https://jean-partition-frozen-chose.trycloudflare.com
# https://ever-template-operate-amendments.trycloudflare.com   ← 最后一行才是当前生效的
```

#### 为什么会变

Quick Tunnel 是 Cloudflare 提供的**免费临时隧道**：启动时由 Cloudflare 随机分配一个
`*.trycloudflare.com` 子域名，连接断开后该域名即作废。以下任一情况都会触发换域名：

- 虚拟机重启 / 关机再开机
- `systemctl restart cloudflared`（含隧道长时间空闲断连后的手动恢复）
- 网络切换导致隧道重连

**注意**：`systemctl is-active cloudflared` 显示 `active` 只说明进程还在，
不代表隧道连接还活着。连接断了但进程没退出时，公网访问一律 530，必须重启服务并重新取域名。

#### 每次怎么拿到最新地址

```bash
grep -oE 'https://[a-z-]+\.trycloudflare\.com' /var/log/cloudflared.log | tail -1
```

- 最后一行 = 当前生效地址
- 顺手验证：`curl -s -o /dev/null -w "%{http_code}\n" "$(上一条命令结果)/"`
  返回 200 才说明可用
- 之前收藏、发给别人的旧链接会失效，需要重新发送新地址

#### ⭐ 虚拟机重启后：一键取新域名（NAT 改造后专用）

虚拟机每次重启，cloudflared 会重新建隧道并分配**新域名**。开机后等约 15 秒，
在**宿主机**执行下面这条命令，直接输出当前生效的新地址并验证可用性：

```bash
ssh -p 2222 -o BatchMode=yes root@127.0.0.1 \
  'grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1'
```

输出形如 `https://mentor-recruiting-drinks-inventory.trycloudflare.com`，这就是新域名，
发给别人即可。若想连域名带验证一起做（输出末尾 `HTTP 200` 才算可用）：

```bash
URL=$(ssh -p 2222 -o BatchMode=yes root@127.0.0.1 \
  'grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1')
echo "新域名: $URL"
curl -s -o /dev/null -w "验证: HTTP %{http_code}\n" --max-time 15 "$URL/"
```

**若执行时取不到域名或验证不是 200**，说明隧道还没连上或连接已断，在宿主机执行：

```bash
# 重启隧道并等待 18 秒，再重新取域名
ssh -p 2222 root@127.0.0.1 'systemctl restart cloudflared; sleep 18; \
  grep -oE "https://[a-z0-9-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1'
```

> 说明：上面的 `-o BatchMode=yes` 用公钥免密连接（已配好，无需输入密码）；
> `127.0.0.1:2222` 是 NAT 端口转发后的固定 SSH 地址，与宿主机 WiFi 无关。
> 若公钥免密失效，去掉 `-o BatchMode=yes` 用密码登录即可。

#### 要一个永不变化的地址：两条路

1. **Cloudflare named tunnel（推荐）**：注册 Cloudflare 账号 + 准备一个自有域名，
   执行 `cloudflared tunnel login` 创建具名隧道，把域名 CNAME 到隧道。
   之后无论重启多少次，地址都是 `https://你的域名`。
2. **frp 反向代理**：用一台有公网 IP 的服务器做中转，虚拟机跑 `frpc` 连过去，
   外部访问 `http://公网IP:端口`。
   （本次探测过 `192.236.251.177`，其 22/80/7000 端口从当前网络不可达，
   且虚拟机也连不上它，故未采用。）

在这两条路落地之前，本文档及任何聊天记录里写死的 `*.trycloudflare.com` 地址
都只是**当时的快照**，请以实时命令结果为准。

### 9.2 游客体验每日限额（2026-11-29 新增）

未登录访客点「游客体验」后可直接与 AI 对话，**每人每天 5 次**（按浏览器 `guest-id` 计数）。

| 项 | 说明 |
|---|---|
| 限额 | 5 次/天，Redis key `guest:daily:{date}:{sha256(guestId)}`，TTL 到当天 23:59 自然重置 |
| 接口 | `GET /api/guest/quota?guestId=xxx`（查剩余）、`POST /api/guest/stream`（对话），均已加入 PUBLIC_PATHS |
| 隔离 | 前端生成 `xq-guest-id` 持久化在 localStorage；AI 记忆用 `conversation_guest_{guestId}` 隔离 |
| 数据 | 游客会话**不落库、不建 session**，内存记忆，服务重启即清空（临时体验定位） |
| 超限 | 返回 SSE `error` 事件 + code `6003`，前端消息气泡提示「登录后继续」 |
| 回归安全 | 登录用户仍走原 `/api/psychological-chat/*` 链路，不受游客限额影响（已实测 messageId 正常回填） |
| Redis 故障 | 降级放行（不阻断游客），限额在 Redis 恢复前失效 |

游客除 AI 外**还能浏览**以下内容（只读，无需登录）：

| 模块 | 游客可见 | 需登录 |
|---|---|---|
| AI 对话 | ✅（每日 5 次） | 无限次数 |
| 心理测评 | 量表列表、详情、作答 | 提交并保存结果、我的测评记录 |
| 知识科普 | 分类、关键词、文章列表、详情 | 收藏、历史 |
| 情绪打卡 | ❌（隐藏入口） | 全部 |
| 个人中心 | ❌（隐藏入口） | 全部 |
| 求助热线 | ✅ | — |

**实现要点**（2026-11-29 补充）：
- 后端 `SecurityConfig.isPublicPATH()` 统一判定公开接口，放行上述只读 GET，精确排除 `records/trend/stats/favorites/history` 等个人数据；`KnowledgeController` 用 `currentUserIdOrNull()` 容忍游客无 token。
- 前端 `request.js` 认证失败时**游客不再硬跳登录**（改温和提示），这是"点模块闪退回登录页"的根治；登录用户仍跳登录。
- `AppLayout` 对游客隐藏情绪打卡/个人中心入口，下拉改为"登录/注册"；`emotion/profile` 路由加 `auth`。

> 若想改额度，改 `GuestChat.java` 的 `DAILY_QUOTA` 常量，重新打包 jar 部署即可。

### 9.3 注册接口对公网开放

任何拿到链接的人都能注册账号并调用 AI，**API Key 额度会被他人消耗**。
学习演示阶段可接受；长期挂外网建议：

- 关闭注册接口，或加邀请码 / 访问密码
- 给 AI 调用加限流（当前已有登录限速，但无对话频次限制）
- 监控硅基流动账户余额

### 9.4 端到端测试与已知修复记录（2026-11-29）

项目新增 `e2e-test.sh`（仓库根目录），覆盖 47 项端到端检查：公开接口、游客限流、注册登录、
个人数据、情绪打卡、测评全流程、科普收藏、AI 对话（游客+登录）、token 刷新、越权防护、退出登录。
运行：`bash e2e-test.sh [URL]`（默认打线上域名）。最新结果：**47/47 通过**。

> `mvn test` 现在是纯逻辑单元测试（PromptManage 模式回退、extractSessionId），2/2 通过，
> 不依赖 DB/Redis/外部 API，任何环境可跑。原 `@SpringBootTest contextLoads` 因本地无数据库必失败，已替换。

本轮全量代码审查后修复的问题（均已部署验证）：

| 类别 | 问题 | 修复 |
|---|---|---|
| 后端 | 多轮对话 userMessageId 回填取到会话第一条消息 | 改为取最后一条，与 AI id 一致 |
| 后端 | startSession 用户不存在时 NPE→500 | createSession 返回 null 时抛 BusinessException |
| 后端 | 公开接口带无效/过期 token 抛 500 | currentUserIdOrNull 捕获 JWTVerificationException 返回 null |
| 后端 | 测评提交无事务、takeCount 丢失更新、答案不完整可提交 | 加 @Transactional + 原子自增 + 完整性校验 |
| 后端 | 游客额度 AI 失败不退还、换 guestId 绕过限额 | 失败退还 + 限流键绑定 IP + TTL 失败自愈 |
| 后端 | 情绪打卡并发双击唯一键冲突 500 | DuplicateKeyException 时改更新（幂等） |
| 前端 | 游客/失败消息 tmp id 传给点赞/删除接口 | 临时 id 不显示操作按钮，store 加校验 |
| 前端 | 乐观更新反馈失败不回滚 | try/catch 回滚 |
| 前端 | 游客从受保护页点游客体验死循环 | 目标为 auth 页时统一回 /chat |
| 前端 | 登录 Enter 重复提交 | 移除 keyup.enter + loading 重入保护 |
| 前端 | 停止生成后旧流回调干扰新流 | runId 机制隔离 |
| 前端 | 深度思考开关无效、默认风格不同步、TOC 锚点错位、热线重复 key | 均已修复 |

### 9.5 网站打不开：虚拟机 DNS 故障排查与永久修复（2026-11-29 晚）

**现象**：trycloudflare 域名打不开；隧道服务 `active` 但日志反复 `failed to request quick Tunnel: context deadline exceeded`，
或预检查 `DNS Resolution FAIL ... udp 53 i/o timeout`、`SUMMARY: Environment has critical failures`。

**根因**：虚拟机的 **UDP 53 出站被宿主机 NAT 阻断**（ICMP ping 与 TCP 443 都正常，唯独 DNS 查询超时）。
表现为 `nslookup www.baidu.com 223.5.5.5` 超时、`curl` 报 `Resolving timed out`。
`/etc/hosts` 只能补 A 记录，无法补 cloudflared 需要的 **SRV 记录**（`_us-v2-origintunneld._tcp.argotunnel.com`），
所以硬编码 hosts 治标不治本。

**永久修复（已落地，开机自启）**：
1. 用 Python 标准库写了个轻量 DoH 转发器 `doh-forwarder.py`（UDP 53 → HTTPS 443 的 DoH），
   把 DNS 查询转成 `https://doh.pub/dns-query?dns=<base64url>` 请求，绕过被封的 UDP 53。
2. 注册为 systemd 服务 `doh-forwarder.service`（`Restart=always`，开机自启），监听 `127.0.0.1:53`。
3. `nmcli con mod enp0s3 ipv4.dns "127.0.0.1" ipv6.ignore-auto-dns yes` 让系统 DNS 指向本地转发器。
4. `/etc/hosts` 里补了 `doh.pub`/`cloudflare-dns.com`/`api.trycloudflare.com` 的 A 记录
   （转发器自身启动时要解析 DoH 域名，避免鸡生蛋）。
5. 重启 `cloudflared`，预检查从 `hard_fail=true` 变为 `hard_fail=false`，成功 `Registered tunnel connection`。

**以后再遇到域名打不开，按此顺序排查**：
```bash
# 1. 看隧道有没有拿到域名 / 是否 DNS 失败
tail -30 /var/log/cloudflared.log | grep -E "Registered|FAIL|deadline|SUMMARY"
# 2. 测 DNS（关键点）
nslookup www.baidu.com 223.5.5.5
# 3. 若 DNS 超时：确认 doh-forwarder 服务在跑
systemctl is-active doh-forwarder          # 必须 active
ss -tulnp | grep ':53'                      # 应有 python3 监听 127.0.0.1:53
cat /etc/resolv.conf | grep nameserver      # 应为 127.0.0.1
# 4. 服务挂了就重启，再重启隧道
systemctl restart doh-forwarder && systemctl restart cloudflared
```

> 注意：trycloudflare 是**临时域名，每次隧道重启都会变**，且无 SLA。给别人访问前要重新取最新域名
> （`grep -oP 'https://[a-z0-9-]+\.trycloudflare\.com' /var/log/cloudflared.log | tail -1`）。
> 若要稳定域名，需改用 Cloudflare 账户的 named tunnel。宿主机自身 DNS 也可能异常，
> 用浏览器访问时若打不开，先确认是"域名变了"还是"本机 DNS 问题"（后者可改用手机热点或 `doh.pub` 解析）。

### 9.6 其他

- 情绪分析、风险等级、追问建议等洞察字段目前是结构化默认值，未接真实分析模型。
- AI 服务依赖硅基流动账户余额。此前出现过 402 `account balance is insufficient`，
  欠费时接口会走 SSE error 事件给出友好提示；充值后自动恢复，无需改配置。
- SSE 连接泄漏已在代码层根治（取消传播 + 超时），见 [6.8](#68-sse-连接泄漏代码级根治)；
  但 Cloudflare 隧道本身仍可能因长时间空闲断连，需按第 8 节重启隧道并重新取域名。
- 8080 端口不对外暴露，MySQL 3306 / Redis 6379 仅监听本机，符合最小暴露原则。
- 数据库 root 密码强度较低，仅适用于内网学习环境；若正式对外务必更换强密码并
  创建专用应用账号。

---

## 10. 附录：文件与端口

### 10.1 服务器目录

| 路径 | 用途 |
|---|---|
| `/opt/app/ai-spingboot-0.0.1-SNAPSHOT.jar` | 后端可执行 jar |
| `/opt/app/mental_health_assistant.sql` | 数据库初始化脚本 |
| `/opt/mental-health/frontend/` | 前端静态文件（37 个） |
| `/etc/mental-health/app.env` | 密钥（600，root 只读） |
| `/etc/systemd/system/mental-health.service` | 后端服务 |
| `/etc/systemd/system/cloudflared.service` | 公网隧道服务 |
| `/etc/nginx/conf.d/mental-health.conf` | Nginx 站点配置 |
| `/etc/my.cnf.d/mental-health.cnf` | MySQL 调优 |
| `/etc/redis.conf` | Redis 主配置（已追加内存上限） |
| `/var/log/cloudflared.log` | 隧道日志（含公网域名） |

### 10.2 端口

| 端口 | 服务 | 对外 |
|---|---|---|
| 80 | Nginx | ✅ 防火墙放行，公网经隧道访问 |
| 8080 | Spring Boot | ❌ 仅本机，经 Nginx 代理 |
| 3306 | MySQL | ❌ 仅本机 |
| 6379 | Redis | ❌ 仅本机 |
| 22 | SSH | ✅ 局域网 |
| 7844 / 443 出站 | cloudflared → Cloudflare 边缘 | 主动外连，无需入站放行 |

### 10.3 仓库内相关文件

| 文件 | 说明 |
|---|---|
| `README.md` | 项目介绍、功能、亮点、技术栈 |
| `DEPLOYMENT-GUIDE.md` | 本文档 |
| `ai-spingboot/deploy/README.md` | 精简部署清单 |
| `ai-spingboot/deploy/mental-health.service` | 后端 systemd 单元 |
| `ai-spingboot/deploy/cloudflared.service` | 隧道 systemd 单元 |
| `ai-spingboot/deploy/mysql-small.cnf` | MySQL 低内存配置 |
| `ai-spingboot/deploy/redis-small.conf` | Redis 低内存配置（1G 机器用） |
| `ai-spingboot/deploy/start-server.sh` | 1G 机器 JVM 启动脚本 |
| `ai-spingboot/.env.example` | 环境变量模板（占位值） |
| `mental_health_vue/deploy/nginx.conf` | Nginx 站点配置 |
| `ai-spingboot/src/main/resources/application.yml` | 占位符配置，零密钥 |

---

## 11. 网络模式变更：NAT + 端口转发

> 变更日期：2026-11-29　|　原因：宿主机切换 WiFi 后，桥接模式下虚拟机 IP 会随新网段变化，
> 导致 SSH 断连、DNS 指向失效网关、公网隧道起不来。为彻底摆脱对宿主机网络的依赖，改为 NAT。

### 11.1 改造前后对比

| 项 | 改造前（桥接） | 改造后（NAT + 端口转发） |
|---|---|---|
| 网卡模式 | `bridged`（桥接 WiFi） | `nat` |
| 虚拟机 IP | `192.168.1.50`（静态，随 WiFi 变） | **`10.0.2.15/24`（VirtualBox 内置 DHCP，固定）** |
| 默认网关 | 宿主机 WiFi 网关 `192.168.1.1` | `10.0.2.2`（VirtualBox 内置） |
| DNS | 网关 DNS（换网后失效） | `223.5.5.5` + `119.29.29.29`（公共 DNS，与 WiFi 无关） |
| 宿主机 SSH | `ssh root@192.168.1.50` | **`ssh -p 2222 root@127.0.0.1`** |
| 宿主机换 WiFi | IP 变、需重配、隧道断 | **完全不受影响，地址永不变化** |
| 虚拟机上网 | 依赖 WiFi 网关 | NAT 转发，只要宿主机能上网虚拟机就能上 |

### 11.2 改造步骤（宿主机侧）

一次性的操作，改完永久生效：

```bash
VBOX="C:/Program Files/Oracle/VirtualBox/VBoxManage.exe"

# 1. 优雅关机（等虚拟机完全关闭再继续）
"$VBOX" controlvm yolo acpipowerbutton

# 2. 改为 NAT 模式
"$VBOX" modifyvm yolo --nic1 nat

# 3. 配置 SSH 端口转发：宿主机 127.0.0.1:2222 → 虚拟机 10.0.2.15:22
"$VBOX" modifyvm yolo --natpf1 "ssh,tcp,127.0.0.1,2222,,22"

# 4. 启动
"$VBOX" startvm yolo --type separate
```

> **坑**：关机后 VirtualBox 的 session 锁可能要几秒才释放，第 2/3 步若报
> `The machine is already locked for a session`，循环重试即可。

### 11.3 改造步骤（虚拟机内，一次性）

NAT 网段是 `10.0.2.x`，旧的静态 `192.168.1.50` 不在该网段，必须切回自动获取：

```bash
nmcli con mod enp0s3 ipv4.method auto
nmcli con up enp0s3
ip addr show enp0s3 | grep inet    # 应显示 inet 10.0.2.15/24
```

DNS 用公共 DNS（不依赖宿主机网关）：

```bash
nmcli con mod enp0s3 ipv4.dns "223.5.5.5 119.29.29.29" ipv4.ignore-auto-dns yes
```

> **坑**：`nmcli con mod ... ipv4.addresses""` 这类写法中间**必须有空格**，
> 否则 shell 会把 `ipv4.addressesipv4.gateway` 粘成一个参数报
> `value for 'ipv4.addressesipv4.gateway' is missing`。改 method 到 auto 即可，
> 不必手动清空 addresses（切 auto 后旧静态地址自动失效）。

### 11.4 日常连接（改造后）

```bash
# SSH / scp 一律走固定地址，与 WiFi 无关
ssh -p 2222 root@127.0.0.1 'echo OK'
scp -P 2222 本地文件 root@127.0.0.1:/opt/app/

# 本文档第 5、8 节里所有 scp/ssh 命令，把 root@192.168.1.50
# 替换为 -P 2222 root@127.0.0.1 即可（scp 用大写 -P，ssh 用小写 -p）
```

### 11.4.1 FinalShell 图形界面连接（NAT 改造后）

NAT 模式下**不能**用 `10.0.2.15:22` 直连（宿主机访问不到 NAT 内网地址），
必须连端口转发后的 `127.0.0.1:2222`。新建 SSH 连接填写：

| 字段 | 值 |
|---|---|
| 名称 | 任意，如 `yolo-虚拟机` |
| 主机 | **`127.0.0.1`**（不是 10.0.2.15） |
| 端口 | **`2222`**（不是 22） |
| 方法 | 密码 |
| 用户名 | `root` |
| 密码 | 见本机私密凭据记录文件（勿外传、勿提交 Git） |
| 智能加速 | 不勾（本地连接不需要） |
| 启用 Exec Channel | 保持默认勾选 |

> 旧连接（主机填 `192.168.1.50` 或 `10.0.2.15`、端口 22）全部作废，改成上表即可。
> 这样配置后，宿主机换任何 WiFi 都能用同一套参数连接。

### 11.5 改造后验收结果（2026-11-29）

| 检查 | 结果 |
|---|---|
| 虚拟机 IP | `10.0.2.15/24` |
| 外网 | baidu / cloudflare 均 301（正常跳转） |
| 五个服务 | mysqld / redis / nginx / mental-health / cloudflared 全部 active |
| 公网隧道 | active，新域名 `https://mentor-recruiting-drinks-inventory.trycloudflare.com` |
| 公网首页 | HTTP 200（1042 bytes） |
| 公网封面图 | HTTP 200（phq9 81KB，article1 176KB） |
| 公网 API | HTTP 401（需认证，属正常） |
| 封面图数据库 URL | 4 个量表 + 7 篇文章共 11 张，全部已更新为 `/covers/*.jpg` |
| 数据库备份 | `/opt/app/backup_20261129_1405.sql.gz`（26K） |

> **注意**：公网域名仍会随隧道重启变化（Quick Tunnel 机制），这一点改造前后不变。
> 固定的是虚拟机内网 IP 和 SSH 地址，不是公网域名。要固定公网域名见 [9.1 节](#91-公网域名不固定新域名是什么)。
