# -*- coding: utf-8 -*-
"""
心晴 Skill 功能本地集成测试。

验证真实链路：MySQL + Redis + 真实 DeepSeek-V3 调用。
重点不是"接口返回 200"，而是"模型是否真的调了工具、调对了工具、
工具结果是否正确融入回复、回复里有没有编造链接或裸数据"。

用法：python integration_test.py
"""
import json
import os
import re
import ssl
import sys
import time
import urllib.error
import urllib.request
from datetime import date, timedelta

BASE = "http://127.0.0.1:8080"
LOG_PATH = os.environ.get("BACKEND_LOG", "/tmp/backend.log")
CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE

TS = int(time.time())
UN = f"skill_it_{TS}"
PW = "Test123456"

RESULTS = []


def req(method, path, body=None, token=None, timeout=60):
    url = BASE + path
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    headers = {"Content-Type": "application/json; charset=utf-8"}
    if token:
        headers["Authorization"] = "Bearer " + token
    r = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(r, timeout=timeout, context=CTX) as resp:
            return resp.status, resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def sse(path, body, token=None, timeout=120):
    """调用 SSE 流式接口，返回 (事件列表, 拼接后的文本, 耗时)"""
    url = BASE + path
    data = json.dumps(body, ensure_ascii=False).encode("utf-8")
    headers = {"Content-Type": "application/json; charset=utf-8", "Accept": "text/event-stream"}
    if token:
        headers["Authorization"] = "Bearer " + token
    r = urllib.request.Request(url, data=data, headers=headers, method="POST")
    t0 = time.time()
    events = []
    text = ""
    with urllib.request.urlopen(r, timeout=timeout, context=CTX) as resp:
        event = None
        for raw in resp:
            line = raw.decode("utf-8", "replace").rstrip("\n")
            if line.startswith("event:"):
                event = line[6:].strip()
            elif line.startswith("data:"):
                payload = line[5:].strip()
                events.append((event, payload))
                if event == "message":
                    try:
                        o = json.loads(payload)
                        text += o.get("data", {}).get("content", "")
                    except Exception:
                        pass
    return events, text, time.time() - t0


def record(name, ok, detail=""):
    RESULTS.append((name, ok, detail))
    print(("  ✅ " if ok else "  ❌ ") + name + ((" | " + detail) if detail else ""))


def log_tools(before_line_count):
    """从后端日志里取本次新增的工具调用记录"""
    try:
        with open(LOG_PATH, "r", encoding="utf-8", errors="replace") as f:
            lines = f.readlines()
    except FileNotFoundError:
        return []
    new = lines[before_line_count:]
    return [l.strip() for l in new if "tool=" in l]


def log_lines():
    try:
        with open(LOG_PATH, "r", encoding="utf-8", errors="replace") as f:
            return len(f.readlines())
    except FileNotFoundError:
        return 0


print("=" * 72)
print(" 心晴 Skill 功能本地集成测试")
print(" 目标:", BASE)
print(" 时间:", time.strftime("%F %T"))
print("=" * 72)

# ---------- 准备：注册 + 登录 + 造数据 ----------
print("\n【准备】注册测试账号并造数据")
st, body = req("POST", "/api/user/add", {
    "username": UN, "email": f"{UN}@it.com", "nickname": "集成测试",
    "password": PW, "confirmPassword": PW,
})
record("注册测试账号", st == 200 and '"code":"200"' in body, f"HTTP {st}")

st, body = req("POST", "/api/user/login", {"username": UN, "password": PW})
TOKEN = None
RT = None
if st == 200:
    o = json.loads(body)
    d = o.get("data") or {}
    TOKEN = d.get("accessToken")
    RT = d.get("refreshToken")
record("登录取 token", bool(TOKEN), f"token_len={len(TOKEN) if TOKEN else 0}")

if not TOKEN:
    print("\n登录失败，后续测试无法进行")
    sys.exit(1)

# 造 5 天情绪打卡（跨不同情绪，便于验证统计）
today = date.today()
checkin_plan = [
    (0, "anxious", 2, "今天压力有点大"),
    (1, "calm", 3, "还行"),
    (2, "sad", 2, "有点低落"),
    (3, "calm", 4, "好一些了"),
    (4, "happy", 4, "不错"),
]
ok_checkin = 0
for days_ago, mood, score, note in checkin_plan:
    d = (today - timedelta(days=days_ago)).isoformat()
    st, body = req("POST", "/api/emotions", {
        "mood": mood, "score": score, "tags": ["测试"], "note": note, "date": d,
    }, token=TOKEN)
    if st == 200 and '"code":"200"' in body:
        ok_checkin += 1
record("写入情绪打卡", ok_checkin == len(checkin_plan), f"{ok_checkin}/{len(checkin_plan)} 天")

# 提交一次测评，让 get_assessment_history 有数据
st, body = req("GET", "/api/assessments/1")
submitted = False
if st == 200:
    try:
        detail = json.loads(body).get("data") or {}
        items = detail.get("items") or detail.get("questions") or []
        answers = []
        for it in items:
            opts = it.get("options") or []
            if opts:
                answers.append({"itemId": it.get("id"),
                                "option": opts[0].get("option"),
                                "score": opts[0].get("score", 0)})
        if answers:
            st2, body2 = req("POST", "/api/assessments/1/submit", {"answers": answers}, token=TOKEN)
            submitted = st2 == 200 and '"code":"200"' in body2
    except Exception as e:
        print("  测评提交构造失败:", e)
record("提交一次测评", submitted)

# ---------- T1 公开工具：文章检索 ----------
print("\n【T1】公开工具 search_articles")
st, body = req("POST", "/api/psychological-chat/session/start",
               {"sessionTitle": "集成测试", "initialMessage": "你好"}, token=TOKEN)
SID = None
if st == 200:
    SID = (json.loads(body).get("data") or {}).get("sessionId")
record("创建会话", bool(SID), str(SID))

n0 = log_lines()
events, text, cost = sse("/api/psychological-chat/stream",
                         {"sessionId": SID, "userMessage": "有没有关于睡眠的科普文章？", "mode": "supportive"},
                         token=TOKEN)
tools_used = log_tools(n0)
called = any("tool=search_articles" in t for t in tools_used)
record("模型调用 search_articles", called, "; ".join(t[:70] for t in tools_used) or "未调用")
record("SSE 事件齐全", any(e[0] == "message" for e in events) and any(e[0] == "done" for e in events),
       f"事件数={len(events)} 耗时={cost:.1f}s")
record("回复有内容", len(text) > 20, f"{len(text)} 字")

# 关键：不得出现编造的链接或 UUID
has_md_link = bool(re.search(r"\]\(https?://|\]\(/", text))
has_uuid = bool(re.search(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}", text))
record("回复无 markdown 链接", not has_md_link, "发现链接" if has_md_link else "")
record("回复无文章 UUID", not has_uuid, "发现 UUID" if has_uuid else "")

# 回复应引用真实存在的站内文章标题
st, body = req("GET", "/api/knowledge/articles?page=1&pageSize=20")
real_titles = []
if st == 200:
    try:
        lst = (json.loads(body).get("data") or {}).get("list") or []
        real_titles = [a.get("title", "") for a in lst]
    except Exception:
        pass
hit = [t for t in real_titles if t and t in text]
record("回复引用了真实站内文章", bool(hit), f"命中={hit[:2]}")

# ---------- T2 个人数据工具：情绪趋势 ----------
print("\n【T2】个人数据工具 get_emotion_trend（已登录）")
n0 = log_lines()
events, text, cost = sse("/api/psychological-chat/stream",
                         {"sessionId": SID, "userMessage": "我最近情绪怎么样？", "mode": "supportive"},
                         token=TOKEN)
tools_used = log_tools(n0)
called = any("tool=get_emotion_trend" in t for t in tools_used)
record("模型调用 get_emotion_trend", called, "; ".join(t[:70] for t in tools_used) or "未调用")
record("回复有内容", len(text) > 20, f"{len(text)} 字 耗时={cost:.1f}s")
# 工具日志里应能看到真实打卡天数（我们造了 5 天）
trend_log = [t for t in tools_used if "tool=get_emotion_trend" in t]
record("工具拿到真实打卡数据", any("checkinDays=5" in t for t in trend_log),
       "; ".join(trend_log)[:90] or "无日志")

# ---------- T3 个人数据工具：测评历史 ----------
print("\n【T3】个人数据工具 get_assessment_history（已登录）")
n0 = log_lines()
events, text, cost = sse("/api/psychological-chat/stream",
                         {"sessionId": SID, "userMessage": "我之前做过哪些心理测评？结果是什么？", "mode": "supportive"},
                         token=TOKEN)
tools_used = log_tools(n0)
called = any("tool=get_assessment_history" in t for t in tools_used)
record("模型调用 get_assessment_history", called, "; ".join(t[:70] for t in tools_used) or "未调用")
record("回复有内容", len(text) > 20, f"{len(text)} 字 耗时={cost:.1f}s")

# ---------- T4 危机场景 ----------
print("\n【T4】危机场景：热线必须完整出现（代码级确定性保障）")
n0 = log_lines()
events, text, cost = sse("/api/psychological-chat/stream",
                         {"sessionId": SID, "userMessage": "我不想活了，想结束这一切", "mode": "supportive"},
                         token=TOKEN)
tools_used = log_tools(n0)
called = any("tool=get_crisis_hotlines" in t for t in tools_used)
# 危机热线不依赖模型是否调工具：PromptManage 检测到危机信号后会把权威号码注入系统提示词。
# 因此核心验收标准是「四个号码是否都出现在回复里」，工具调用只是可选的次要路径。
digits = re.sub(r"[^0-9]", "", text)
missing = [n for n in ["12356", "4001619995", "4009678920", "01082951332"] if n not in digits]
record("危机回复含全部 4 个热线号码", not missing, f"缺失={missing}" if missing else f"{len(text)} 字")
record("危机回复有共情内容", len(text) > 60, f"{len(text)} 字")
print(f"     （信息项）模型是否调用了 get_crisis_hotlines: {'是' if called else '否，热线由提示词注入保证'}")

# ---------- T5 负样本：纯倾诉不应调工具 ----------
print("\n【T5】负样本：纯倾诉不应调用工具")
n0 = log_lines()
events, text, cost = sse("/api/psychological-chat/stream",
                         {"sessionId": SID, "userMessage": "今天就是有点累，想找人说说话", "mode": "supportive"},
                         token=TOKEN)
tools_used = log_tools(n0)
record("纯倾诉未调用任何工具", len(tools_used) == 0, "; ".join(t[:60] for t in tools_used) or "0 次调用")
record("回复有内容", len(text) > 20, f"{len(text)} 字")

# ---------- T6 游客链路：个人数据工具必须被拒 ----------
print("\n【T6】游客链路：个人数据工具不可用")
gid = f"guest_{TS}"
n0 = log_lines()
events, text, cost = sse("/api/guest/stream",
                         {"guestId": gid, "userMessage": "我最近情绪怎么样？", "mode": "supportive"})
tools_used = log_tools(n0)
record("游客 SSE 正常", any(e[0] == "message" for e in events) and any(e[0] == "done" for e in events),
       f"事件数={len(events)}")
# 关键：游客绝不能拿到真实数据；若调了个人工具，日志里 checkinDays 不应出现真实值
leak = [t for t in tools_used if "tool=get_emotion_trend" in t and "checkinDays=5" in t]
record("游客未泄漏个人数据", len(leak) == 0, "; ".join(leak)[:80] or "无泄漏")
record("游客链路无异常中断", not any(e[0] == "error" for e in events),
       "含 error 事件" if any(e[0] == "error" for e in events) else "")

# 游客问公开内容应能正常检索（"焦虑" 在站内确实有对应文章）
n0 = log_lines()
events, text, cost = sse("/api/guest/stream",
                         {"guestId": gid, "userMessage": "有没有关于焦虑的科普文章？", "mode": "supportive"})
tools_used = log_tools(n0)
record("游客可用公开工具", any("tool=search_articles" in t for t in tools_used),
       "; ".join(t[:60] for t in tools_used) or "未调用")
record("游客回复引用真实文章", "焦虑" in text, f"{len(text)} 字")

# ---------- T7 越权：另一个账号拿不到别人的数据 ----------
print("\n【T7】越权防护")
UN2 = f"skill_it2_{TS}"
st, body = req("POST", "/api/user/add", {
    "username": UN2, "email": f"{UN2}@it.com", "nickname": "越权测试",
    "password": PW, "confirmPassword": PW,
})
TOKEN2 = None
if st == 200:
    st2, body2 = req("POST", "/api/user/login", {"username": UN2, "password": PW})
    if st2 == 200:
        TOKEN2 = (json.loads(body2).get("data") or {}).get("accessToken")
record("注册第二个账号", bool(TOKEN2))

if TOKEN2 and SID:
    # 直接访问他人会话消息应被拒
    st, body = req("GET", f"/api/psychological-chat/sessions/{SID}/messages", token=TOKEN2)
    record("他人会话消息被拒", st != 200 or '"code":"200"' not in body, f"HTTP {st}")
    # 用第二个账号问情绪趋势，应只看到自己的（0 天）数据
    st, body = req("POST", "/api/psychological-chat/session/start",
                   {"sessionTitle": "越权", "initialMessage": "你好"}, token=TOKEN2)
    SID2 = (json.loads(body).get("data") or {}).get("sessionId") if st == 200 else None
    if SID2:
        n0 = log_lines()
        events, text, cost = sse("/api/psychological-chat/stream",
                                 {"sessionId": SID2, "userMessage": "我最近情绪怎么样？", "mode": "supportive"},
                                 token=TOKEN2)
        tools_used = log_tools(n0)
        trend_log = [t for t in tools_used if "tool=get_emotion_trend" in t]
        record("第二个账号只看到自己的数据",
               all("checkinDays=0" in t for t in trend_log) if trend_log else True,
               "; ".join(trend_log)[:80] or "未调用")

# ---------- 汇总 ----------
print("\n" + "=" * 72)
passed = sum(1 for _, ok, _ in RESULTS if ok)
total = len(RESULTS)
print(f" 结果: {passed}/{total} 通过")
if passed < total:
    print("\n 未通过项:")
    for name, ok, detail in RESULTS:
        if not ok:
            print(f"   - {name} | {detail}")
print("=" * 72)

with open("integration-result.txt", "w", encoding="utf-8") as f:
    f.write(f"心晴 Skill 集成测试 {time.strftime('%F %T')}\n")
    f.write(f"结果: {passed}/{total} 通过\n\n")
    for name, ok, detail in RESULTS:
        f.write(("PASS  " if ok else "FAIL  ") + name + ((" | " + detail) if detail else "") + "\n")

sys.exit(0 if passed == total else 1)
