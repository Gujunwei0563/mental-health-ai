#!/usr/bin/env bash
# 1核1G 服务器专用启动脚本
# 用法：把 jar、本脚本、.env 放到同一目录，执行 ./start-server.sh

set -a
source "$(dirname "$0")/.env"
set +a

# JVM 内存限制：堆最大 256M，元空间最大 128M
# SerialGC：单核 CPU 下比 G1 更省内存、更省 CPU
# -Xmx256m 已限死堆内存，无需 MaxRAM
JAVA_OPTS="-Xms96m -Xmx192m \
  -XX:MaxMetaspaceSize=96m \
  -XX:ReservedCodeCacheSize=48m \
  -XX:+UseSerialGC \
  -XX:+ExitOnOutOfMemoryError \
  -Dfile.encoding=UTF-8"

exec java $JAVA_OPTS -jar "$(dirname "$0")/ai-spingboot-0.0.1-SNAPSHOT.jar"
