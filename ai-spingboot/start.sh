#!/usr/bin/env bash
# 本地启动：从 .env 加载密钥到环境变量，再启动 Spring Boot。
# 用法：在 Git Bash 中执行 ./start.sh
set -a
source "$(dirname "$0")/.env"
set +a
exec ./mvnw.cmd spring-boot:run
