#!/bin/bash
# 端到端功能测试 - 心晴心理健康 AI 助手
# 用法: bash e2e-test.sh [URL]
# 默认使用线上域名，可传本地地址

URL="${1:-https://mentor-recruiting-drinks-inventory.trycloudflare.com}"
URL="${URL%/}"
PASS=0
FAIL=0
FAILED_CASES=""

ok()   { PASS=$((PASS+1)); printf "  ✅ %s\n" "$1"; }
bad()  { FAIL=$((FAIL+1)); FAILED_CASES="$FAILED_CASES\n  - $1"; printf "  ❌ %s\n" "$1"; }

# 通用请求：判断 HTTP 状态码是否等于期望
check_status() {
  local name="$1" expected="$2"; shift 2
  local code
  code=$(curl -s -o /tmp/e2e_body -w "%{http_code}" --max-time 25 "$@")
  if [ "$code" = "$expected" ]; then ok "$name (HTTP $code)"; return 0
  else bad "$name (期望 $expected 实得 $code: $(head -c 120 /tmp/e2e_body))"; return 1; fi
}

# 判断响应体含指定串
check_body() {
  local name="$1" needle="$2"
  if grep -q "$needle" /tmp/e2e_body 2>/dev/null; then ok "$name"; else bad "$name (未找到 '$needle': $(head -c 150 /tmp/e2e_body))"; fi
}

echo "========================================"
echo " 端到端功能测试"
echo " 目标: $URL"
echo " 时间: $(date '+%F %T')"
echo "========================================"

TS=$(date +%s)
UN="e2e_$TS"
PW="Test123456"

echo ""
echo "【1】公开接口（游客可访问）"
echo "----------------------------------------"
check_status "首页" 200 "$URL/"
check_status "量表分类" 200 "$URL/api/assessments/categories"
check_status "量表列表" 200 "$URL/api/assessments"
check_status "量表详情" 200 "$URL/api/assessments/1"
check_status "情绪字典" 200 "$URL/api/emotions/meta"
check_status "科普分类" 200 "$URL/api/knowledge/categories"
check_status "科普热词" 200 "$URL/api/knowledge/hot-keywords"
check_status "文章列表" 200 "$URL/api/knowledge/articles"
check_status "危机资源" 200 "$URL/api/crisis/resources"
check_status "热门问题" 200 "$URL/api/psychological-chat/hot-questions"
check_status "话题列表" 200 "$URL/api/psychological-chat/topics"

echo ""
echo "【2】游客限流接口"
echo "----------------------------------------"
GID="e2eguest_$TS"
check_status "游客额度查询" 200 "$URL/api/guest/quota?guestId=$GID"
GQ=$(curl -s --max-time 20 "$URL/api/guest/quota?guestId=$GID")
echo "  额度详情: $GQ"
curl -s --max-time 40 -N -X POST "$URL/api/guest/stream" \
  -H "Content-Type: application/json" \
  -d "{\"guestId\":\"$GID\",\"userMessage\":\"测试一下\",\"mode\":\"supportive\"}" > /tmp/e2e_guest_stream 2>&1
if grep -q "event:message" /tmp/e2e_guest_stream && grep -q "event:done" /tmp/e2e_guest_stream; then
  ok "游客AI对话(m+done)"
else
  bad "游客AI对话: $(head -c 200 /tmp/e2e_guest_stream)"
fi

echo ""
echo "【3】注册与登录"
echo "----------------------------------------"
REG=$(curl -s --max-time 25 -X POST "$URL/api/user/add" -H "Content-Type: application/json" \
  -d "{\"username\":\"$UN\",\"email\":\"$UN@e2e.com\",\"nickname\":\"E2E测试\",\"password\":\"$PW\",\"confirmPassword\":\"$PW\"}")
echo "$REG" > /tmp/e2e_body
check_body "注册成功" '"code":"200"'

LOGIN=$(curl -s --max-time 25 -X POST "$URL/api/user/login" -H "Content-Type: application/json" \
  -d "{\"username\":\"$UN\",\"password\":\"$PW\"}")
echo "$LOGIN" > /tmp/e2e_body
check_body "登录成功" '"code":"200"'
TOKEN=$(echo "$LOGIN" | grep -oP '"accessToken"\s*:\s*"\K[^"]+' | head -1)
RT=$(echo "$LOGIN" | grep -oP '"refreshToken"\s*:\s*"\K[^"]+' | head -1)
if [ -n "$TOKEN" ]; then ok "获取token(长度${#TOKEN})"; else bad "获取token失败"; fi
if [ -n "$RT" ]; then ok "获取refreshToken(长度${#RT})"; else bad "获取refreshToken失败"; fi
AUTH="Authorization: Bearer $TOKEN"

echo ""
echo "【4】用户身份与个人数据"
echo "----------------------------------------"
check_status "当前用户" 200 -H "$AUTH" "$URL/api/user/current"
check_status "用户面板" 200 -H "$AUTH" "$URL/api/user/dashboard"
check_status "用户设置" 200 -H "$AUTH" "$URL/api/user/settings"
check_status "测评记录(空)" 200 -H "$AUTH" "$URL/api/assessments/records"
check_status "情绪趋势(空)" 200 -H "$AUTH" "$URL/api/emotions/trend"
check_status "情绪统计(空)" 200 -H "$AUTH" "$URL/api/emotions/stats"
check_status "收藏列表(空)" 200 -H "$AUTH" "$URL/api/knowledge/favorites"
check_status "浏览历史" 200 -H "$AUTH" "$URL/api/knowledge/history"

echo ""
echo "【5】情绪打卡"
echo "----------------------------------------"
CHECKIN=$(curl -s --max-time 25 -X POST "$URL/api/emotions" -H "$AUTH" -H "Content-Type: application/json" \
  -d "{\"mood\":\"happy\",\"score\":4,\"tags\":[\"测试\"],\"note\":\"e2e打卡\",\"date\":\"$(date +%F)\"}")
echo "$CHECKIN" > /tmp/e2e_body
check_body "情绪打卡" '"code":"200"'
check_status "打卡后列表" 200 -H "$AUTH" "$URL/api/emotions?month=$(date +%Y-%m)"
check_status "打卡后趋势" 200 -H "$AUTH" "$URL/api/emotions/trend?days=30"
check_status "打卡后统计" 200 -H "$AUTH" "$URL/api/emotions/stats"

echo ""
echo "【6】心理测评全流程"
echo "----------------------------------------"
# 取量表详情拿题目 id
DETAIL=$(curl -s --max-time 25 "$URL/api/assessments/1")
echo "$DETAIL" > /tmp/e2e_body
check_body "量表详情含题目" '"items"'
# 提取 itemId（兼容常见字段名）
ITEM_IDS=$(echo "$DETAIL" | grep -oP '"id"\s*:\s*\K[0-9]+' | head -5 | tr '\n' ',' )
echo "  题目ID样本: $ITEM_IDS"
if [ -n "$ITEM_IDS" ]; then
  # 构造答案：每个 item 选第一个选项（score=1）
  ANSWERS=$(echo "$DETAIL" | python3 -c "
import sys,json
try:
    d=json.load(sys.stdin)
    data=d.get('data',d)
    items=data.get('items') or data.get('questions') or []
    arr=[]
    for it in items:
        iid=it.get('id')
        opts=it.get('options') or []
        opt=opts[0].get('option') if opts and isinstance(opts[0],dict) else None
        sc=opts[0].get('score',0) if opts and isinstance(opts[0],dict) else 0
        arr.append({'itemId':iid,'option':opt if opt is not None else 0,'score':sc if sc is not None else 0})
    print(json.dumps({'answers':arr},ensure_ascii=False))
except Exception as e:
    print('{\"answers\":[]}')
" 2>/dev/null)
  echo "  提交答案: ${ANSWERS:0:200}"
  SUB=$(curl -s --max-time 25 -X POST "$URL/api/assessments/1/submit" -H "$AUTH" -H "Content-Type: application/json" -d "$ANSWERS")
  echo "$SUB" > /tmp/e2e_body
  check_body "测评提交出结果" '"code":"200"'
  check_status "测评记录(提交后)" 200 -H "$AUTH" "$URL/api/assessments/records"
else
  bad "无法提取题目ID，跳过测评提交"
fi

echo ""
echo "【7】知识科普 + 收藏"
echo "----------------------------------------"
ART_ID=$(curl -s --max-time 20 "$URL/api/knowledge/articles" | grep -oP '"id"\s*:\s*"\K[0-9a-f\-]{36}' | head -1)
echo "  文章ID: $ART_ID"
if [ -n "$ART_ID" ]; then
  check_status "文章详情" 200 "$URL/api/knowledge/articles/$ART_ID"
  curl -s --max-time 25 -X POST -H "$AUTH" "$URL/api/knowledge/articles/$ART_ID/favorite" > /tmp/e2e_body
  check_body "收藏文章" '"favorited":true'
  check_status "收藏列表(有数据)" 200 -H "$AUTH" "$URL/api/knowledge/favorites"
  curl -s --max-time 25 -X POST -H "$AUTH" "$URL/api/knowledge/articles/$ART_ID/favorite" > /tmp/e2e_body
  check_body "取消收藏" '"favorited":false'
else
  bad "无法提取文章ID"
fi

echo ""
echo "【8】登录用户 AI 对话（SSE）"
echo "----------------------------------------"
SID=$(curl -s --max-time 25 -X POST "$URL/api/psychological-chat/session/start" -H "$AUTH" -H "Content-Type: application/json" \
  -d '{"sessionTitle":"E2E测试会话","initialMessage":"你好"}' | grep -oP '"sessionId"\s*:\s*"\K[^"]+' | head -1)
echo "  会话ID: $SID"
if [ -n "$SID" ]; then
  curl -s --max-time 45 -N -X POST "$URL/api/psychological-chat/stream" -H "$AUTH" -H "Content-Type: application/json" \
    -d "{\"sessionId\":\"$SID\",\"userMessage\":\"我有点焦虑\",\"mode\":\"supportive\"}" > /tmp/e2e_chat 2>&1
  grep -q "event:message" /tmp/e2e_chat && ok "AI流有message事件" || bad "AI流无message: $(head -c 200 /tmp/e2e_chat)"
  grep -q "event:done" /tmp/e2e_chat && ok "AI流有done事件" || bad "AI流无done"
  grep -q '"messageId"' /tmp/e2e_chat && ok "done含messageId" || bad "done缺messageId"
  grep -qi "error" /tmp/e2e_chat && bad "AI流含error事件" || ok "AI流无error"
  check_status "会话列表" 200 -H "$AUTH" "$URL/api/psychological-chat/sessions"
  check_status "会话消息" 200 -H "$AUTH" "$URL/api/psychological-chat/session/$SID/messages"
else
  bad "创建会话失败"
fi

echo ""
echo "【9】Token 刷新"
echo "----------------------------------------"
if [ -n "$RT" ]; then
  REFRESH=$(curl -s --max-time 25 -X POST "$URL/api/auth/refresh" -H "Content-Type: application/json" -d "{\"refreshToken\":\"$RT\"}")
  echo "$REFRESH" > /tmp/e2e_body
  check_body "刷新token成功" '"accessToken"'
else
  bad "无refreshToken可测"
fi

echo ""
echo "【10】越权防护（安全）"
echo "----------------------------------------"
# 无token访问个人数据应 401
C=$(curl -s -o /dev/null -w "%{http_code}" --max-time 20 "$URL/api/user/dashboard")
[ "$C" = "401" ] && ok "无token访问个人数据被拒(401)" || bad "无token访问个人数据未拒($C)"
# 游客访问受保护接口应 401
C=$(curl -s -o /dev/null -w "%{http_code}" --max-time 20 "$URL/api/assessments/records")
[ "$C" = "401" ] && ok "游客访问测评记录被拒(401)" || bad "游客访问测评记录未拒($C)"

echo ""
echo "【11】退出登录"
echo "----------------------------------------"
curl -s --max-time 25 -X POST "$URL/api/user/logout" -H "$AUTH" -H "Content-Type: application/json" -d "{\"refreshToken\":\"$RT\"}" > /tmp/e2e_body
check_body "退出登录" '"code":"200"'
C=$(curl -s -o /dev/null -w "%{http_code}" --max-time 20 -H "$AUTH" "$URL/api/user/current")
[ "$C" = "401" ] && ok "退出后token失效(401)" || bad "退出后token仍有效($C)"

echo ""
echo "========================================"
echo " 测试汇总: 通过 $PASS, 失败 $FAIL"
if [ "$FAIL" -gt 0 ]; then
  echo " 失败项:$FAILED_CASES"
else
  echo " 🎉 全部通过"
fi
echo "========================================"
exit $FAIL
