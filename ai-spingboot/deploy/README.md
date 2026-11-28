# 1核1G 服务器部署清单

## 0. 先配 Swap（最重要，不做这步内存峰值时会 OOM 杀进程）

```bash
# 创建 2G swap 文件
fallocate -l 2G /swapfile
chmod 600 /swapfile
mkswap /swapfile
swapon /swapfile

# 开机自动挂载
echo '/swapfile none swap sw 0 0' >> /etc/fstab

# 降低 swappiness，让系统尽量用物理内存
sysctl vm.swappiness=10
echo 'vm.swappiness=10' >> /etc/sysctl.conf
```

## 1. 安装依赖

```bash
apt update
apt install -y nginx mysql-server redis-server openjdk-17-jdk-headless
```

注意：你本地是 Java 26 编译的，class 文件版本不兼容服务器上的 JDK 17。
**必须用 JDK 17 重新打包**（命令见第 2 步），否则服务器启动会报 ClassVersionError。
服务器装 JDK 17 即可（pom.xml 的 java.version=17）。

## 2. 打包（用 JDK 17）

在本地配置 JAVA_HOME 指向 JDK 17 后重新打包：

```bash
export JAVA_HOME="C:/Program Files/Java/jdk-17"   # 改成你的 JDK 17 路径
./mvnw.cmd clean package -DskipTests
```

## 3. MySQL 配置

```bash
cp deploy/mysql-small.cnf /etc/mysql/conf.d/mental-health.cnf
systemctl restart mysql

# 建库并导入数据
mysql -u root -p < mental_health_assistant.sql
```

## 4. Redis 配置

```bash
# 把 deploy/redis-small.conf 传到服务器，例如 /etc/redis/mental-health.conf
systemctl stop redis-server
redis-server /etc/redis/mental-health.conf --daemonize yes
```

## 5. 后端启动

```bash
# 把以下文件放同一目录：
#   ai-spingboot-0.0.1-SNAPSHOT.jar
#   deploy/start-server.sh
#   .env（填好真实密钥，权限设为 600）

chmod 600 .env
chmod +x start-server.sh
./start-server.sh
```

## 6. 前端部署

```bash
# dist 内容传到 /opt/mental-health/frontend/
# nginx.conf 放到 /etc/nginx/conf.d/mental-health.conf
# 改 server_name 为你的域名或 IP
nginx -t && systemctl restart nginx
```

## 7. 验证

```bash
free -h          # 看内存余量
curl http://localhost/api/test         # 前端代理是否通
curl http://localhost:8080/api/test    # 后端是否正常
```

## 内存占用参考

| 组件 | 配置 | 预估 |
|---|---|---|
注意：服务器已运行 x-ui/xray（约 120M），实际只剩约 600M 可用，因此参数已进一步压缩。

| 组件 | 配置 | 预估 |
|---|---|---|
| JVM | -Xmx192m + SerialGC | 260-320 MB |
| MySQL | buffer_pool 32M | 120-150 MB |
| Redis | maxmemory 32M | 20-30 MB |
| Nginx | 1 worker | 10-20 MB |
| **新增合计** | | **410-520 MB** |

加上现有 353M，总计约 763-873M，在 956M 内，靠 1G Swap 兜底可以跑。但余量很小，不要同时跑编译、Docker 等其他重任务。

## 限制与建议

- 1核1G 适合个人使用/小范围演示，不适合多人并发。
- 如果 AI 对话并发多，JVM 256M 堆可能不够，建议升到 2G 内存并把 -Xmx 调到 512m。
- 之前测出硅基流动账户余额不足，AI 功能需先充值才能用，这与服务器配置无关。
