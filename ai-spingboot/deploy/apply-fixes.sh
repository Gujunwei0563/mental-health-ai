#!/bin/bash
# 一次性部署 2026-11-29 的全部修复到虚拟机
# 用法：在 WiFi 恢复、能 ping 通 192.168.1.50 后执行
#   bash ai-spingboot/deploy/apply-fixes.sh
set -e

HOST=root@192.168.1.50
PKG=/tmp/deploy_pkg
REMOTE=/tmp/deploy_pkg

echo "=== 0. 前置检查 ==="
ping -c 2 -W 2 192.168.1.50 >/dev/null || { echo "❌ 192.168.1.50 不通，请确认宿主机 WiFi 已连回原网络"; exit 1; }
ssh -o BatchMode=yes -o ConnectTimeout=8 $HOST 'echo "SSH OK"' >/dev/null

echo "=== 1. 上传部署包 ==="
ssh $HOST "mkdir -p $REMOTE"
scp -o BatchMode=yes -q $PKG/ai-spingboot-0.0.1-SNAPSHOT.jar $HOST:$REMOTE/
ssh $HOST "rm -rf $REMOTE/dist && mkdir -p $REMOTE/dist"
scp -o BatchMode=yes -q -r $PKG/dist/. $HOST:$REMOTE/dist/

echo "=== 2. 停止后端并替换 jar ==="
ssh $HOST 'systemctl stop mental-health'
ssh $HOST "cp $REMOTE/ai-spingboot-0.0.1-SNAPSHOT.jar /opt/app/ai-spingboot-0.0.1-SNAPSHOT.jar"

echo "=== 3. 替换前端 dist ==="
ssh $HOST "rm -rf /opt/mental-health/frontend/* && cp -r $REMOTE/dist/* /opt/mental-health/frontend/"

echo "=== 4. 更新线上数据库封面 URL ==="
ssh $HOST 'set -a; source /etc/mental-health/app.env; set +a
MYSQL="mysql -u root -p$DB_PASSWORD mental_health_assistant"
for pair in "PHQ-9:/covers/phq9.jpg" "GAD-7:/covers/gad7.jpg" "ISI:/covers/isi.jpg" "WHO-5:/covers/who5.jpg"; do
  code="${pair%%:*}"; path="${pair#*:}"
  $MYSQL -e "UPDATE assessment_scale SET cover=\"$path\" WHERE code=\"$code\";"
done
for i in 1 2 3 4 5 6 7; do
  $MYSQL -e "UPDATE knowledge_article SET cover_image=\"/covers/article$i.jpg\" WHERE id=\"550e8400-e29b-41d4-a716-44665544000$i\";"
done
echo "数据库更新完成"
$MYSQL -N -e "SELECT code,cover FROM assessment_scale ORDER BY id;"'

echo "=== 5. 启动后端 ==="
ssh $HOST 'systemctl start mental-health; sleep 14; systemctl is-active mental-health'

echo "=== 6. 重启隧道取新域名 ==="
ssh $HOST 'systemctl restart cloudflared; sleep 14; grep -oE "https://[a-z-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1'

echo "=== 7. 验收 ==="
DOMAIN=$(ssh $HOST 'grep -oE "https://[a-z-]+\.trycloudflare\.com" /var/log/cloudflared.log | tail -1')
echo "公网地址: $DOMAIN"
curl -s --max-time 25 -o /dev/null -w "页面        HTTP:%{http_code}\n" "$DOMAIN/"
curl -s --max-time 25 -o /dev/null -w "API         HTTP:%{http_code}\n" "$DOMAIN/api/test"
curl -s --max-time 25 -o /dev/null -w "封面图      HTTP:%{http_code} 耗时:%{time_total}s\n" "$DOMAIN/covers/phq9.jpg"
curl -s --max-time 25 -o /dev/null -w "文章配图    HTTP:%{http_code} 耗时:%{time_total}s\n" "$DOMAIN/covers/article1.jpg"
ssh $HOST 'for s in mysqld redis nginx mental-health cloudflared; do printf "%-16s %s\n" "$s" "$(systemctl is-active $s)"; done'
echo "✅ 部署完成"
