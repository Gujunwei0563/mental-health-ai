# -*- coding: utf-8 -*-
"""
心晴项目 Skill（工具调用）可行性 PoC
目标：验证 deepseek-ai/DeepSeek-V3 经硅基流动代理是否支持 OpenAI 兼容的 function calling。
仅做只读验证，不修改任何业务代码。
"""
import json
import os
import ssl
import time
import urllib.request

BASE = "https://api.siliconflow.cn/v1/chat/completions"
MODEL = "deepseek-ai/DeepSeek-V3"
KEY = os.environ["AI_API_KEY"]

CTX = ssl.create_default_context()
CTX.check_hostname = False
CTX.verify_mode = ssl.CERT_NONE

TOOLS = [
    {
        "type": "function",
        "function": {
            "name": "search_articles",
            "description": "按关键词检索站内心理健康科普文章，返回标题、摘要和文章ID。"
                           "当用户询问某类心理问题的知识、科普或文章时使用。",
            "parameters": {
                "type": "object",
                "properties": {
                    "keyword": {"type": "string", "description": "检索关键词，如焦虑、失眠"},
                    "limit": {"type": "integer", "description": "返回条数，最大5"},
                },
                "required": ["keyword"],
            },
        },
    },
    {
        "type": "function",
        "function": {
            "name": "get_emotion_trend",
            "description": "查询当前用户最近N天的情绪打卡趋势和平均分。仅当用户询问自己的情绪状况时使用。",
            "parameters": {
                "type": "object",
                "properties": {"days": {"type": "integer", "description": "查询天数，最大30"}},
                "required": ["days"],
            },
        },
    },
]

SYS = "你是一位专业、温暖的AI心理健康助手，为大学生提供心理支持。"


def post(payload, stream=False):
    data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(
        BASE, data=data,
        headers={"Content-Type": "application/json", "Authorization": "Bearer " + KEY},
    )
    t0 = time.time()
    with urllib.request.urlopen(req, timeout=90, context=CTX) as r:
        raw = r.read()
    cost = time.time() - t0
    if stream:
        return raw.decode("utf-8", "replace"), cost
    return json.loads(raw.decode("utf-8")), cost


def show(title, d, cost):
    print("\n" + "=" * 70)
    print(title)
    print("耗时 %.2fs" % cost)
    ch = d["choices"][0]
    msg = ch["message"]
    print("finish_reason:", ch.get("finish_reason"))
    if msg.get("tool_calls"):
        for tc in msg["tool_calls"]:
            print("  tool_call ->", tc["function"]["name"], tc["function"]["arguments"])
    else:
        print("  content:", (msg.get("content") or "")[:180].replace("\n", " "))
    print("  usage:", d.get("usage", {}).get("total_tokens"), "tokens")


# T1 正样本：非流式，应触发工具
d, c = post({
    "model": MODEL, "stream": False, "tool_choice": "auto",
    "messages": [{"role": "system", "content": SYS},
                 {"role": "user", "content": "我最近总是失眠，有没有相关的科普文章？"}],
    "tools": TOOLS,
})
show("T1 正样本（非流式）：应调用 search_articles", d, c)
t1_calls = len(d["choices"][0]["message"].get("tool_calls") or [])

# T2 负样本：纯倾诉，不应触发工具
d, c = post({
    "model": MODEL, "stream": False, "tool_choice": "auto",
    "messages": [{"role": "system", "content": SYS},
                 {"role": "user", "content": "今天心情很低落，什么都不想做，只想找人说说话。"}],
    "tools": TOOLS,
})
show("T2 负样本（纯倾诉）：不应调用工具", d, c)
t2_calls = len(d["choices"][0]["message"].get("tool_calls") or [])

# T3 强制不调用：tool_choice=none
d, c = post({
    "model": MODEL, "stream": False, "tool_choice": "none",
    "messages": [{"role": "system", "content": SYS},
                 {"role": "user", "content": "我最近总是失眠，有没有相关的科普文章？"}],
    "tools": TOOLS,
})
show("T3 tool_choice=none：应不调用工具", d, c)
t3_calls = len(d["choices"][0]["message"].get("tool_calls") or [])

# T4 并行调用：一句话需要两个工具
d, c = post({
    "model": MODEL, "stream": False, "tool_choice": "auto",
    "messages": [{"role": "system", "content": SYS},
                 {"role": "user", "content": "我最近情绪怎么样？另外有没有关于焦虑的科普文章？"}],
    "tools": TOOLS,
})
show("T4 并行调用：一轮两个工具", d, c)
t4_calls = len(d["choices"][0]["message"].get("tool_calls") or [])

# T5 二次回灌：把工具结果塞回上下文，模型应生成自然语言最终回复
tool_result = json.dumps([
    {"id": "a1", "title": "失眠了怎么办：7 个可执行的睡眠卫生习惯", "summary": "固定起床时间、睡前1小时远离屏幕、避免午后咖啡因。"},
    {"id": "a2", "title": "认知行为疗法改善失眠（CBT-I）入门", "summary": "通过睡眠限制与刺激控制重建睡眠节律。"},
], ensure_ascii=False)
d, c = post({
    "model": MODEL, "stream": False, "tool_choice": "auto",
    "messages": [
        {"role": "system", "content": SYS},
        {"role": "user", "content": "我最近总是失眠，有没有相关的科普文章？"},
        {"role": "assistant", "content": "", "tool_calls": [{
            "id": "call_1", "type": "function",
            "function": {"name": "search_articles", "arguments": "{\"keyword\":\"失眠\",\"limit\":2}"}}]},
        {"role": "tool", "tool_call_id": "call_1", "name": "search_articles", "content": tool_result},
    ],
    "tools": TOOLS,
})
show("T5 二次回灌：应输出自然语言、不再调工具", d, c)
t5_calls = len(d["choices"][0]["message"].get("tool_calls") or [])
t5_content = d["choices"][0]["message"].get("content") or ""

# T6 流式 + tools：检查 delta.tool_calls 是否可解析
raw, c = post({
    "model": MODEL, "stream": True, "tool_choice": "auto",
    "messages": [{"role": "system", "content": SYS},
                 {"role": "user", "content": "我最近总是失眠，有没有相关的科普文章？"}],
    "tools": TOOLS,
}, stream=True)
print("\n" + "=" * 70)
print("T6 流式 + tools（首轮工具决策） 耗时 %.2fs" % c)
delta_names, arg_buf, content_buf = [], "", ""
for line in raw.splitlines():
    if not line.startswith("data: "):
        continue
    body = line[6:].strip()
    if body == "[DONE]":
        break
    try:
        o = json.loads(body)
    except Exception:
        continue
    delta = o["choices"][0].get("delta", {})
    for tc in delta.get("tool_calls") or []:
        fn = tc.get("function", {})
        if fn.get("name"):
            delta_names.append(fn["name"])
        arg_buf += fn.get("arguments") or ""
    content_buf += delta.get("content") or ""
print("  流式 delta 中出现的工具名:", delta_names)
print("  拼接后的 arguments:", arg_buf)
print("  流式文本内容长度:", len(content_buf))

# T7 流式二次回灌：工具结果回灌后的流式文本输出
payload = {
    "model": MODEL, "stream": True, "tool_choice": "auto",
    "messages": [
        {"role": "system", "content": SYS},
        {"role": "user", "content": "我最近总是失眠，有没有相关的科普文章？"},
        {"role": "assistant", "content": "", "tool_calls": [{
            "id": "call_1", "type": "function",
            "function": {"name": "search_articles", "arguments": "{\"keyword\":\"失眠\",\"limit\":2}"}}]},
        {"role": "tool", "tool_call_id": "call_1", "name": "search_articles", "content": tool_result},
    ],
    "tools": TOOLS,
}
raw, c = post(payload, stream=True)
print("\n" + "=" * 70)
print("T7 流式二次回灌（最终回复） 耗时 %.2fs" % c)
buf, first = "", None
for line in raw.splitlines():
    if not line.startswith("data: "):
        continue
    body = line[6:].strip()
    if body == "[DONE]":
        break
    try:
        o = json.loads(body)
    except Exception:
        continue
    piece = o["choices"][0].get("delta", {}).get("content") or ""
    if piece and first is None:
        first = time.time()
    buf += piece
print("  流式回复长度 %d 字，前 200 字：" % len(buf))
print("  ", buf[:200].replace("\n", " "))

print("\n" + "#" * 70)
print("PoC 汇总")
print("  T1 正样本触发工具      :", "通过" if t1_calls >= 1 else "失败", "(%d 个)" % t1_calls)
print("  T2 纯倾诉不触发工具    :", "通过" if t2_calls == 0 else "失败", "(%d 个)" % t2_calls)
print("  T3 tool_choice=none    :", "通过" if t3_calls == 0 else "失败", "(%d 个)" % t3_calls)
print("  T4 单轮并行多工具      :", "支持" if t4_calls >= 2 else "不支持/仅1个", "(%d 个)" % t4_calls)
print("  T5 二次回灌自然语言    :", "通过" if (t5_calls == 0 and len(t5_content) > 20) else "失败")
print("  T6 流式工具决策可解析  :", "通过" if delta_names else "失败", delta_names)
print("  T7 流式最终回复        :", "通过" if len(buf) > 20 else "失败")
