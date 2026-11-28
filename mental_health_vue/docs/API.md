# 心晴 · 心理健康教育 AI 助手 —— 后端接口文档

> 版本：`v1` ｜ 文档更新时间：2026-09-18 ｜ 前端调用层：`src/api/*`（对接入口见根目录 `README.md`）
>
> 本文档是**前后端唯一契约**。前端已完成全部页面与调用层，不含任何假数据：
> 所有业务数据均来自下列接口，后端按本文件返回即可直接联调，前端无需改动任何业务代码。

---

## 目录

- [1. 基础约定](#1-基础约定)
- [2. 认证与鉴权](#2-认证与鉴权)
- [3. AI 对话（核心）](#3-ai-对话核心)
- [4. 心理测评](#4-心理测评)
- [5. 知识库科普](#5-知识库科普)
- [6. 情绪打卡](#6-情绪打卡)
- [7. 用户中心](#7-用户中心)
- [8. 危机干预资源](#8-危机干预资源)
- [9. 数据字典](#9-数据字典)
- [10. 心理健康场景的合规要求](#10-心理健康场景的合规要求)
- [11. 联调自测清单](#11-联调自测清单)

---

## 1. 基础约定

### 1.1 服务地址

| 环境 | Base URL | 说明 |
| --- | --- | --- |
| 开发 | `/api/v1` | Vite 已配置代理，`vite.config.js` 中 `/api` → 网关地址 |
| 生产 | `https://{domain}/api/v1` | 通过 `VITE_API_BASE_URL` 注入 |

流式接口独立于 Axios，使用原生 `fetch`，路径为 `POST {BASE_URL}/chat/stream`。

### 1.2 统一响应信封

**所有** REST 接口（含业务失败）都返回 HTTP 200 + 如下结构：

```json
{
  "code": 0,
  "message": "ok",
  "data": {},
  "traceId": "trace-lz4k1x9a-3f8c21"
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `code` | `int` | 是 | `0` 表示成功，非 0 见 [1.5 错误码](#15-错误码字典) |
| `message` | `string` | 是 | 面向用户的中文提示。前端会**直接展示**该文案，请勿返回堆栈或英文 |
| `data` | `any` | 是 | 业务数据；无返回值时为 `null` |
| `traceId` | `string` | 否 | 链路追踪 ID，建议返回，便于客服排查 |

> 前端 Axios 响应拦截器在 `code === 0` 时**自动解包**，业务代码拿到的就是 `data` 本身；
> `code !== 0` 时抛出 `ApiError { code, message, payload }` 并弹出 `message`。
> 若响应体不含 `code` 字段（如文件流），前端会原样透传。

### 1.3 分页

请求参数（Query）：

| 参数 | 类型 | 默认 | 说明 |
| --- | --- | --- | --- |
| `page` | `int` | `1` | 从 1 开始 |
| `pageSize` | `int` | 各接口不同 | 建议上限 50 |

响应 `data` 结构：

```json
{
  "total": 26,
  "page": 1,
  "pageSize": 6,
  "pages": 5,
  "list": []
}
```

### 1.4 时间与 ID 约定

| 项 | 约定 |
| --- | --- |
| 时间戳字段 | **Unix 毫秒**（`int64`），如 `createdAt`、`updatedAt`、`viewedAt` |
| 纯日期字段 | `YYYY-MM-DD` 字符串，如情绪打卡的 `date` |
| 日期时间字符串 | 仅 `publicAt`（量表发布日期）等展示型字段用 `YYYY-MM-DD` |
| ID | 字符串，带业务前缀，如 `sess-1001`、`msg-1001-2`、`rec-8a2b`、`art-001`、`phq9_3` |
| 时区 | 服务端统一存 UTC，前端按浏览器本地时区渲染 |

### 1.5 错误码字典

与 `src/api/error-code.js` 严格一致，**新增错误码必须同步更新该文件**，否则前端会落到兜底文案「操作失败，请稍后重试」。

| code | 常量名 | 前端预置文案 | 前端行为 |
| --- | --- | --- | --- |
| `0` | `OK` | — | 取 `data` |
| `40001` | `PARAM_INVALID` | 请求参数有误，请检查后重试 | 弹 `message` |
| `40101` | `UNAUTHORIZED` | 登录状态已失效，请重新登录 | 清理 token → 跳转 `/login` |
| `40102` | `TOKEN_EXPIRED` | 登录已过期，正在为你续期 | **静默**调 `/auth/refresh` 并重放原请求一次 |
| `40301` | `FORBIDDEN` | 暂无访问权限 | 弹 `message` |
| `40302` | `RISK_DETECTED` | 检测到你可能正处于困扰中，请先查看求助资源 | 唤起危机干预弹窗 |
| `40401` | `NOT_FOUND` | 请求的资源不存在 | 弹 `message` |
| `42901` | `RATE_LIMITED` | 提问太频繁啦，休息一下再来吧 | 弹 `message`，禁用发送按钮 |
| `50002` | `LLM_UPSTREAM` | AI 服务繁忙，请稍后再试 | 消息气泡内展示重试入口 |
| `-1` | `NETWORK` | 网络异常，请检查网络连接 | 前端 Axios 超时/断网时本地生成 |

> `40102` 的重放**只发生一次**（前端用 `__retry` 标记），后端无需担心死循环。
> 刷新接口本身返回 `40101` 时，前端会直接登出，不会再重放。

### 1.6 请求头

```http
Content-Type: application/json
Authorization: Bearer {accessToken}
X-Guest-Mode: 1          # 仅游客态携带
X-Request-Id: {uuid}     # 可选，用于幂等与日志对齐
```

---

## 2. 认证与鉴权

### 2.1 登录

`POST /auth/login`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `account` | string | 是 | 手机号或邮箱 |
| `password` | string | 是 | ≥ 6 位 |
| `captcha` | string | 否 | 预留：图形/滑块验证码 token |

```json
// data
{
  "accessToken": "eyJhbGciOi...",
  "refreshToken": "rt_9f2c...",
  "expiresIn": 7200,
  "user": {
    "id": "u-10086",
    "nickname": "晴天",
    "avatar": "",
    "role": "学生",
    "identity": "在读研究生",
    "phone": "138****6688",
    "email": "qingtian@example.com",
    "createdAt": "2026-05-12 20:14",
    "consultationMode": "supportive",
    "reminder": true,
    "anonymous": true,
    "isNew": false
  }
}
```

失败：账号密码错误 → `40101`；字段缺失 → `40001`；连续失败 5 次 → `42901`。

> `user.phone` 必须由服务端**脱敏后**下发（中间四位打码），前端不做二次处理。

### 2.2 注册

`POST /auth/register`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `account` | string | 是 | 手机号或邮箱 |
| `password` | string | 是 | ≥ 6 位，服务端校验强度 |
| `nickname` | string | 否 | 缺省时服务端按账号生成 |
| `smsCode` | string | 否 | 预留：短信验证码 |

响应同 [2.1](#21-登录)，其中 `user.isNew = true`（前端据此展示新手引导）。

### 2.3 续期

`POST /auth/refresh`

```json
// request
{ "refreshToken": "rt_9f2c..." }
// data
{ "accessToken": "eyJhbGciOi...", "refreshToken": "rt_new...", "expiresIn": 7200 }
```

> 该请求携带 `skipAuthHandler`：即使返回 `40101/40102` 也不会触发二次刷新，直接登出。

### 2.4 退出登录

`POST /auth/logout` —— 无参数，`data` 为 `null`。服务端应使 refreshToken 失效。

### 2.5 当前用户

`GET /auth/me` —— `data` 结构同 `login` 的 `user`。用于前端冷启动恢复登录态。

---

## 3. AI 对话（核心）

### 3.1 会话列表

`GET /chat/sessions`

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `keyword` | string | 可选，按标题模糊匹配 |

```json
// data：数组，非分页。已按 置顶 > 最近更新 排序
[
  {
    "id": "sess-1001",
    "title": "答辩前焦虑怎么缓解",
    "updatedAt": 1789800000000,
    "messageCount": 4,
    "mood": "焦虑",
    "pinned": false
  }
]
```

`mood` 为服务端从该会话识别出的**主导情绪中文名**，用于列表侧的色点标识，可为 `null`。

### 3.2 新建会话

`POST /chat/sessions`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `title` | string | 否 | 缺省「新的对话」；首条消息发出后服务端可自动改写为摘要 |
| `mode` | string | 否 | 见 [`CHAT_MODE`](#91-chat_mode对话风格)，缺省 `supportive` |

```json
// data
{ "id": "sess-8a2b", "title": "新的对话", "updatedAt": 1789800000000, "pinned": false, "mode": "supportive", "messageCount": 0 }
```

### 3.3 会话详情（含消息）

`GET /chat/sessions/{id}`

```json
// data
{
  "id": "sess-1001",
  "title": "答辩前焦虑怎么缓解",
  "mode": "supportive",
  "updatedAt": 1789800000000,
  "messages": [
    { "id": "msg-1001-1", "role": "user", "content": "下周答辩…", "createdAt": 1789796700000 },
    {
      "id": "msg-1001-2",
      "role": "assistant",
      "content": "**你怕的其实不是问题**，而是…",
      "createdAt": 1789796760000,
      "emotion": "焦虑",
      "riskLevel": "low",
      "suggestions": ["这种感觉从什么时候开始的？"],
      "references": [{ "id": "art-001", "title": "焦虑不是敌人" }],
      "mode": "supportive",
      "model": "mindllm-4o",
      "tokens": 732,
      "feedback": 1
    }
  ]
}
```

**Message 字段规范**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `id` | string | 消息唯一 ID，**必须**在流式场景下先于内容下发（见 3.8） |
| `role` | `user` \| `assistant` \| `system` | |
| `content` | string | **Markdown 源码**，前端零依赖渲染（支持 `#`~`###`、`>`、列表、`**`、`-`） |
| `emotion` | string \| null | 本轮识别到的用户情绪（中文名，如「焦虑」） |
| `riskLevel` | `low` \| `medium` \| `high` | 见 [9.2](#92-risklevel风险等级)，**每条 assistant 消息必填** |
| `suggestions` | string[] | 建议追问，前端渲染为可点击气泡 |
| `references` | `{id,title}[]` | 科普文章推荐，点击跳 `/knowledge/{id}` |
| `tokens` | int | 本条消息总 token 数（prompt + completion 之和），用于对话数据统计 |
| `feedback` | `-1` \| `0` \| `1` | 用户评价：踩 / 未评价 / 赞 |

### 3.4 重命名 / 置顶

`PATCH /chat/sessions/{id}`

```json
// request：两个字段均可选，只传需要改的
{ "title": "答辩焦虑应对", "pinned": true }
```
`data` 返回更新后的完整会话对象。

### 3.5 删除会话

`DELETE /chat/sessions/{id}` —— `data` 为 `null`。级联删除该会话全部消息。

### 3.6 清空全部会话

`DELETE /chat/sessions` —— `data` 为 `null`。对应当前用户的所有会话，个人中心「清空我的数据」会调用。

### 3.7 同步对话（兜底方案）

`POST /chat/completions`

后端不支持 SSE 时，前端可切到此接口。**请求体与流式接口完全一致**。

```json
// request
{
  "sessionId": "sess-1001",
  "messages": [
    { "role": "user", "content": "我最近总是很焦虑…" },
    { "role": "assistant", "content": "…" }
  ],
  "mode": "supportive",
  "deepThink": false,
  "model": "mindllm-4o",
  "temperature": 0.6
}
```

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `sessionId` | string | 否 | 为空时服务端新建会话并在响应中回传新 ID |
| `messages` | `{role,content}[]` | 是 | **完整上下文**，按时间升序；前端最多下发最近 20 条，最后一条即本轮提问 |
| `mode` | string | 否 | 对话风格，决定 system prompt |
| `deepThink` | bool | 否 | 为 `true` 时服务端可换用推理模型，允许更高延迟 |
| `model` | string | 否 | 缺省 `mindllm-4o`，由服务端最终决定并回显 |
| `temperature` | number | 否 | 0~1 |

```json
// data
{
  "sessionId": "sess-1001",
  "userMessage": { "id": "msg-a1", "role": "user", "content": "…", "createdAt": 1789800000000 },
  "message": {
    "id": "msg-a2",
    "role": "assistant",
    "content": "…",
    "createdAt": 1789800000000,
    "emotion": "焦虑",
    "riskLevel": "low",
    "suggestions": ["…", "…"],
    "references": [{ "id": "art-001", "title": "…" }],
    "mode": "supportive",
    "model": "mindllm-4o",
    "tokens": 732
  },
  "usage": { "totalTokens": 732, "latencyMs": 820 }
}
```

> **落库责任在服务端**：该接口必须同时持久化 `userMessage` 与 `message`，前端不会二次写入。

### 3.8 流式对话（推荐）

`POST /chat/stream` ｜ 请求体同 [3.7](#37-同步对话兜底方案) ｜ 响应 `Content-Type: text/event-stream`

**事件规范**（每条事件以 `\n\n` 结尾，`data` 为 JSON）：

```text
event: meta
data: {"sessionId":"sess-8a2b","messageId":"msg-a2","userMessage":{"id":"msg-a1","role":"user","content":"…","createdAt":1789800000000}}

event: delta
data: {"content":"你好"}

event: delta
data: {"content":"，我在"}

event: done
data: {"sessionId":"sess-8a2b","messageId":"msg-a2","emotion":"焦虑","riskLevel":"low","suggestions":["…"],"references":[{"id":"art-001","title":"…"}],"usage":{"totalTokens":732,"latencyMs":940},"aborted":false}

event: error
data: {"code":50002,"message":"AI 服务繁忙，请稍后再试"}
```

| 事件 | 次数 | 必需 | 前端处理 |
| --- | --- | --- | --- |
| `meta` | 1 | **是，必须是第一个事件** | 用真实 `messageId` 替换前端临时 ID；`sessionId` 为空时把新会话插入列表 |
| `delta` | N | 是 | 追加到当前气泡，`content` 为**增量片段**（非全量） |
| `done` | 1 | 是 | 写入 `emotion/riskLevel/suggestions/references/tokens`，结束 loading，刷新会话列表 |
| `error` | 0~1 | 否 | 气泡内展示错误条 + 重试；`code=40302` 时额外唤起危机弹窗 |

**服务端必须满足**

1. **首字节 3 秒内**下发 `meta`，否则前端会认为请求失败。
2. `delta.content` 必须是增量。前端按 `+=` 拼接，不做 diff。
3. **中断也要落库**：客户端 `AbortController` 取消后连接会断开，服务端应在连接关闭时把已生成内容持久化，避免「半句话消失」。
4. `done` 中的 `riskLevel` 与流内文本必须一致 —— 若中途识别到高危语句，**优先**下发一个 `error`（`code=40302`）或让 `done.riskLevel="high"`，前端会立刻展示求助入口。
5. 建议每 15~20 秒发送一次 `: ping\n\n` 注释行防网关超时（前端解析器会忽略无 `data` 的行）。

前端调用位置：`src/api/chat.js#streamCompletion`，解析器：`src/api/sse.js#createSSEParser`。

### 3.9 消息反馈

`POST /chat/messages/{messageId}/feedback`

```json
{ "feedback": 1 }
```
`1` 赞 / `-1` 踩 / `0` 取消。`data` 为 `null`。用于模型效果评估，建议同时记录 `messageId`、`sessionId`、`userId`。

### 3.10 删除单条消息

`DELETE /chat/messages/{id}` —— `data` 为 `null`。

### 3.11 推荐内容（冷启动）

| 接口 | 说明 | 返回 |
| --- | --- | --- |
| `GET /chat/topics` | 空会话时的主题卡片 | `[{ "key": "anxiety", "title": "我又焦虑了", "desc": "心慌、静不下来，先做个 2 分钟着陆练习", "icon": "Lightning", "question": "我最近总是很焦虑，心里发慌…" }]` |
| `GET /chat/hot-questions` | 热门提问胶囊 | `string[]` |
| `GET /chat/suggestions` | 当前追问建议（top5） | `string[]` |

`icon` 为 **Element Plus 图标组件名**（PascalCase，已全局注册），前端用 `<component :is="icon" />` 渲染。
`question` 是点击卡片后**实际发送给 AI 的完整问句**，可与 `title` 不同。

---

## 4. 心理测评

### 4.1 量表分类

`GET /assessments/categories`

```json
// data
[
  { "code": "mood", "name": "情绪状态", "icon": "Sunny", "color": "#e0a33f" },
  { "code": "anxiety", "name": "焦虑压力", "icon": "Lightning", "color": "#5b8c7b" },
  { "code": "sleep", "name": "睡眠质量", "icon": "Moon", "color": "#8b7bd8" },
  { "code": "social", "name": "人际适应", "icon": "Connection", "color": "#4a90a4" }
]
```

### 4.2 量表列表

`GET /assessments`

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `page` / `pageSize` | int | 默认 `pageSize=12` |
| `category` | string | 分类 `code`；传 `all` 或不传表示不限 |
| `keyword` | string | 命中 `title` / `brief` / `code` |
| `sort` | `popular` \| `latest` | 缺省按运营推荐序 |

```json
// data.list[] （列表不返回题目）
{
  "id": "phq9",
  "code": "PHQ-9",
  "title": "PHQ-9 抑郁情绪自评量表",
  "brief": "近两周情绪低落、兴趣减退的频率筛查…",
  "cover": "https://…/cover.png",
  "category": "mood",
  "categoryName": "情绪状态",
  "duration": 3,
  "questionCount": 9,
  "takeCount": 128460,
  "updatedAt": "2024-03-18"
}
```

### 4.3 量表详情（含题目）

`GET /assessments/{id}`

```json
// data
{
  "id": "phq9",
  "code": "PHQ-9",
  "title": "PHQ-9 抑郁情绪自评量表",
  "category": "mood",
  "brief": "…",
  "cover": "https://…",
  "duration": 3,
  "questionCount": 9,
  "takeCount": 128460,
  "publicAt": "2024-03-18",
  "instruction": "在最近 **两周** 里，你有以下问题出现多久？请凭第一感觉作答，没有对错之分。",
  "items": [
    {
      "id": "phq9_1",
      "text": "做事时提不起劲或没有兴趣",
      "reverse": false,
      "options": [
        { "option": "0", "label": "完全不会", "score": 0 },
        { "option": "1", "label": "有几天", "score": 1 },
        { "option": "2", "label": "一半以上天数", "score": 2 },
        { "option": "3", "label": "几乎每天", "score": 3 }
      ]
    }
  ],
  "bands": [
    { "min": 0, "max": 4, "level": "normal", "name": "无或极轻微", "advice": "情绪状态平稳…" },
    { "min": 5, "max": 9, "level": "mild", "name": "轻度抑郁倾向", "advice": "…" },
    { "min": 20, "max": 27, "level": "severe", "name": "重度抑郁倾向", "advice": "请立即联系专业机构…" }
  ],
  "riskItem": "phq9_9",
  "followUp": "你勾选了第 9 题（自我伤害念头），这不是你的错…",
  "scoreMultiply": 1
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `instruction` | string | 是 | **Markdown**，作答页顶部指导语 |
| `items[].id` | string | 是 | 提交答案时回传，**必须稳定**，不要随版本变化 |
| `items[].reverse` | bool | 否 | 反向计分题。为 `true` 时服务端按 `max - score` 计算（如 PSS-10 的 5、10 等题） |
| `items[].options[].option` | string | 是 | 选项唯一标识（前端作为 radio value） |
| `items[].options[].score` | int | 是 | 该选项分值。**反向计分由服务端处理**，前端只按 `score` 展示 |
| `bands[]` | array | 是 | 分档表，`[min,max]` **闭区间**且不可重叠，按分数升序 |
| `bands[].level` | string | 是 | 见 [9.3](#93-测评结果-level) |
| `riskItem` | string \| null | 否 | 高危题 ID（如 PHQ-9 第 9 题）。该题 `score > 0` 即判定高危 |
| `followUp` | string | 否 | 命中 `riskItem` 时展示的干预文案 |
| `scoreMultiply` | number | 否 | 总分倍数（如 UCLA-3 单题 0~8、×3 得总分），缺省 `1` |

### 4.4 提交作答并计分

`POST /assessments/{id}/submit`

```json
// request
{
  "answers": [
    { "itemId": "phq9_1", "option": "2", "score": 2 },
    { "itemId": "phq9_2", "option": "3", "score": 3 }
  ]
}
```

| 参数 | 说明 |
| --- | --- |
| `answers[].itemId` | 题目 ID，**数量必须等于 `questionCount`**，否则返回 `40001`「还有题目未作答」 |
| `answers[].option` | 所选选项标识 |
| `answers[].score` | 该选项原始分值（未做反向计分） |

> **计分逻辑必须由服务端实现**（前端不下结论），以保证量表版本升级后历史结果可比对：
> 1. 逐题应用 `reverse`；2. 求和；3. × `scoreMultiply` 并四舍五入；
> 4. 命中 `bands` 区间得到 `level/levelName/advice`；
> 5. `riskItem` 命中则**覆盖**为 `riskFlag=true`、`level="severe"`、`levelName="含自杀意念（高危）"`。

```json
// data
{
  "id": "rec-8a2b",
  "scaleId": "phq9",
  "scaleCode": "PHQ-9",
  "scaleTitle": "PHQ-9 抑郁情绪自评量表",
  "score": 12,
  "maxScore": 27,
  "level": "moderate",
  "levelName": "中度抑郁倾向",
  "advice": "情绪已影响到日常功能，建议预约学校心理咨询中心…",
  "riskFlag": false,
  "riskMessage": "",
  "createdAt": 1789800000000,
  "answers": [{ "itemId": "phq9_1", "option": "2", "score": 2 }]
}
```

| 字段 | 说明 |
| --- | --- |
| `maxScore` | 满分 = 单题最高分 × 题数 × `scoreMultiply`，前端用于仪表盘与进度条 |
| `riskFlag` | 高危标记。为 `true` 时前端渲染红色 `el-alert` 并给出热线入口 |
| `riskMessage` | 高危说明文案（一般取量表的 `followUp`） |
| `advice` | **Markdown**，AI 生成的个性化建议（可优于 `bands[].advice`） |

### 4.5 我的测评记录

`GET /assessments/records`

| 参数 | 说明 |
| --- | --- |
| `scaleId` | 可选，按量表过滤 |
| `page` / `pageSize` | 默认 `pageSize=20` |

`data.list[]` 结构同 4.4 的 `data`，但**不含 `answers`**（列表页无需逐题数据）。

### 4.6 记录详情 / 删除

- `GET /assessments/records/{id}` —— 含 `answers`，用于回看重做。
- `DELETE /assessments/records/{id}` —— `data` 为 `null`。

---

## 5. 知识库科普

### 5.1 分类与热词

- `GET /knowledge/categories` → `[{ "code": "all", "name": "全部", "count": 0 }, { "code": "emotion", "name": "情绪管理", "count": 128 }, …]`
  - **必须包含 `code: "all"` 的首项**；`count` 为该分类文章数。
- `GET /knowledge/hot-keywords` → `["考试焦虑", "失眠怎么办", "情绪内耗", …]`

### 5.2 文章列表

`GET /knowledge/articles`

| 参数 | 类型 | 说明 |
| --- | --- | --- |
| `page` / `pageSize` | int | 默认 `pageSize=6` |
| `category` | string | 分类 `code`，`all` 或空表示不限 |
| `tag` | string | 标签精确匹配 |
| `keyword` | string | 命中 `title` / `summary` / `tags` |
| `sort` | `hot` \| `latest` | `hot` 按 `viewCount` 倒序；`latest` 按 `publishedAt` 倒序 |

`data.list[]`（**不含 `body`**，避免列表响应过大）：

```json
{
  "id": "art-001",
  "title": "焦虑不是敌人：把「心跳加速」重新解释成准备就绪",
  "summary": "焦虑的生理唤醒与兴奋高度相似…",
  "cover": "https://…",
  "category": "emotion",
  "categoryName": "情绪管理",
  "tags": ["焦虑", "情绪调节", "认知重评"],
  "author": "林小满 · 注册心理师",
  "readMinutes": 6,
  "viewCount": 24180,
  "likeCount": 1892,
  "publishedAt": "2026-08-14",
  "favorited": false
}
```

`favorited` 为**当前用户**是否已收藏，未登录时固定 `false`。

### 5.3 文章详情

`GET /knowledge/articles/{id}`

返回 5.2 的全部字段（含 `body`），并附加：

```json
{
  "body": "## 为什么心跳加速其实是好事\n\n研究发现…\n\n### 三步重新解读\n1. …",
  "related": [{ "id": "art-005", "title": "正念入门…", "summary": "…", "cover": "…" }]
}
```

| 字段 | 说明 |
| --- | --- |
| `body` | **Markdown 全文**。前端渲染目录时依赖 `##` / `###` 标题，请保证层级规范 |
| `related` | 同分类延伸阅读，最多 3 条 |

> **副作用**：本接口即「阅读上报」。服务端在此处写浏览记录并 `viewCount += 1`，前端不再单独调用上报接口。

### 5.4 收藏（幂等切换）

`POST /knowledge/articles/{id}/favorite`

```json
// data
{ "favorited": true }
```

同一个接口完成「收藏 / 取消」，返回**切换后**的状态。前端不维护本地状态，一律以此响应回填。

### 5.5 我的收藏 / 浏览历史

- `GET /knowledge/favorites?page=&pageSize=` → 分页结构，`list[]` 同 5.2（不含 `body`），默认 `pageSize=10`。
- `GET /knowledge/history` → **数组**（非分页），最多 20 条，按查看时间倒序：

```json
[
  { "id": "art-002", "title": "失眠自救手册", "viewedAt": 1789800000000, "article": { "id": "art-002", "title": "失眠自救手册" } }
]
```

`article` 在原文已下线时为 `null`，前端据此展示「内容已下架」。

---

## 6. 情绪打卡

### 6.1 情绪字典

`GET /emotions/meta` —— 打卡表单的选项来源，**前端不硬编码**任何情绪与标签。

```json
// data
{
  "moods": [
    { "code": "happy", "label": "愉悦", "emoji": "😊", "valence": "positive", "color": "#e0a33f" },
    { "code": "calm", "label": "平静", "emoji": "😌", "valence": "positive", "color": "#5b8c7b" },
    { "code": "expectant", "label": "期待", "emoji": "🤩", "valence": "positive", "color": "#4a90a4" },
    { "code": "tired", "label": "疲惫", "emoji": "😪", "valence": "neutral", "color": "#93a29c" },
    { "code": "anxious", "label": "焦虑", "emoji": "😰", "valence": "negative", "color": "#d98c5f" },
    { "code": "angry", "label": "烦躁", "emoji": "😣", "valence": "negative", "color": "#e07a5f" },
    { "code": "sad", "label": "低落", "emoji": "😔", "valence": "negative", "color": "#7b8cb8" }
  ],
  "tags": ["学习", "工作", "社交", "家庭", "恋爱", "身体", "睡眠", "经济", "未来", "娱乐", "独处", "被认可"]
}
```

| 字段 | 说明 |
| --- | --- |
| `valence` | `positive` / `neutral` / `negative`，用于统计正负向情绪占比 |
| `color` | HEX 色值，前端用于趋势图描点与月历热力，**必须下发**（保证多端一致） |

### 6.2 打卡（新增/更新）

`POST /emotions`

| 参数 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| `mood` | string | 是 | `moods[].code`；缺失返回 `40001` |
| `score` | int | 否 | 能量值 `1~5`，缺省 `3` |
| `tags` | string[] | 否 | 来自 `tags` 字典 |
| `note` | string | 否 | ≤ 200 字，服务端需截断 |
| `date` | string | 否 | `YYYY-MM-DD`，缺省当天 |
| `sessionId` | string | null | 否 | 关联的对话会话，用于「从对话转打卡」溯源 |

**幂等约定**：同一 `userId + date` 只保留一条记录，重复提交按**覆盖**处理。

```json
// data
{ "id": "emo-7c1d", "date": "2026-09-18", "mood": "calm", "score": 4, "tags": ["睡眠", "独处"], "note": "散步 30 分钟", "sessionId": null, "createdAt": 1789800000000 }
```

### 6.3 打卡列表

`GET /emotions?month=2026-09` —— `month` 可选，不传返回全部。`data` 为**数组**，按 `date` 升序。

### 6.4 趋势（折线图）

`GET /emotions/trend?days=30`

```json
// data
{
  "days": 30,
  "series": [
    { "date": "2026-08-20", "score": null, "mood": null, "tags": [] },
    { "date": "2026-08-21", "score": 3, "mood": "calm", "tags": ["专注", "高效"] }
  ]
}
```

> **必须补齐无记录的日期**并用 `score: null` 表示空缺（前端据此断线，不会画成 0 分）。
> 缺失该约定会导致趋势图变形。

### 6.5 统计

`GET /emotions/stats`

```json
// data
{
  "totalCheckins": 22,
  "streakDays": 5,
  "avgScore": 3.2,
  "moodDistribution": [{ "mood": "calm", "count": 8 }, { "mood": "anxious", "count": 5 }],
  "bestDay": "2026-09-02"
}
```

| 字段 | 说明 |
| --- | --- |
| `streakDays` | 连续打卡天数（从今天或昨天往前累计） |
| `avgScore` | 平均能量值，保留 1 位小数 |
| `moodDistribution` | 按 `count` 倒序，前端渲染为分布条 |
| `bestDay` | 能量最高的一天；无数据为 `null` |

### 6.6 删除打卡

`DELETE /emotions/{id}` —— `data` 为 `null`。

---

## 7. 用户中心

### 7.1 数据总览

`GET /user/dashboard`

```json
// data
{
  "sessions": 6,
  "messages": 48,
  "assessments": 3,
  "checkins": 5,
  "minutes": 172,
  "lastMood": "calm"
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `sessions` / `messages` / `assessments` | int | 会话数 / 消息总数 / 已完成测评次数 |
| `checkins` | int | **用户主动**打卡次数（不含系统种子数据） |
| `minutes` | int | 累计陪伴时长（分钟） |
| `lastMood` | string \| null | 最近一次打卡的 `mood.code` |

### 7.2 修改资料

`PUT /user/profile`

请求体为 [2.1](#21-登录) 中 `user` 的**任意子集**（`PATCH` 语义，只更新传入字段）：
`nickname`、`avatar`、`role`、`identity`、`phone`、`email`、`consultationMode`、`reminder`、`anonymous`。

`data` 返回**完整**的最新 user 对象。

约束：`nickname` 1~20 字且不可为纯空格；`email` 需格式校验；`avatar` 建议限制 2MB 并转存 CDN。

> 个人中心「默认对话风格」单项切换时，前端只发 `{ consultationMode: "cbt" }`，服务端不得返回被覆盖成 `null` 的其他字段。

### 7.3 偏好设置

`GET /user/settings` ｜ `PUT /user/settings`

```json
{
  "theme": "light",
  "reminderTime": "21:30",
  "reminderEnabled": true,
  "crisisAutoDetect": true,
  "shareForResearch": false,
  "memoryEnabled": true
}
```

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `theme` | `light` \| `dark` \| `system` | 界面主题 |
| `reminderTime` | `HH:mm` | 每日打卡提醒时间 |
| `reminderEnabled` | bool | 提醒开关（服务端据此推送） |
| `crisisAutoDetect` | bool | 是否在对话中做危机语句自动识别 |
| `shareForResearch` | bool | 脱敏数据用于科研，**默认必须为 `false`** |
| `memoryEnabled` | bool | 是否允许长期记忆用户偏好 |

`PUT` 同样是**增量更新**，`data` 返回合并后的完整 settings。

### 7.4 清空全部个人数据

`DELETE /user/data` —— 删除当前用户的会话、消息、测评记录、打卡、收藏、浏览历史。`data` 为 `null`。

> 合规要求：需**物理删除**或匿名化处理，且服务端日志中的原始对话一并清理；建议在响应中记录一条审计日志（不含内容）。

---

## 8. 危机干预资源

`GET /crisis/resources` —— 免登录。前端危机弹窗与页脚免责文案的数据源。

```json
// data
{
  "hotlines": [
    { "label": "全国 24 小时心理援助热线", "phone": "400-161-9995" },
    { "label": "北京心理危机研究与干预中心", "phone": "010-82951332" },
    { "label": "生命热线（希望 24）", "phone": "400-161-9995" },
    { "label": "紧急医疗救助", "phone": "120" }
  ],
  "disclaimer": "本助手为心理健康教育与自助工具，提供的信息不构成医疗诊断或治疗建议，不能替代执业医师、心理咨询师的面对面评估。如遇紧急危险，请立即拨打 120 或前往就近医院急诊。"
}
```

> 热线号码属于**高优先级运营配置**，必须由后端可热更新（前端 `src/config.js` 仅作为兜底默认值）。
> 建议按用户 IP / 注册地区返回属地化热线（如各省市心理援助热线、高校心理中心电话）。

---

## 9. 数据字典

### 9.1 `CHAT_MODE`（对话风格）

| 值 | 名称 | 说明 |
| --- | --- | --- |
| `supportive` | 倾听陪伴 | 先接住情绪，少给建议。默认值 |
| `guide` | 引导探索 | 用提问帮用户理清问题结构 |
| `cbt` | 认知行为 | 识别自动化思维，给具体练习 |

前端在 `src/stores/chat.js#CHAT_MODES` 定义展示文案与图标，**`value` 必须与本表一致**。

### 9.2 `riskLevel`（风险等级）

| 值 | 含义 | 前端表现 |
| --- | --- | --- |
| `low` | 无风险信号 | 正常气泡 |
| `medium` | 存在明显困扰 | 洞察面板展示「建议持续留意」 |
| `high` | 出现自伤/自杀等危机语句 | 气泡下方红色危机条 + 自动弹出危机弹窗 + 顶部横幅 |

判定责任在**服务端**（NLU + 规则双通道），前端仅按字段渲染，不做文本检测。
`medium` 用于持续留意（如情绪低落但未涉及伤害），`high` 一旦命中必须同时下发求助资源。

### 9.3 测评结果 `level`

| 值 | 中文名（示例） | 前端色值 |
| --- | --- | --- |
| `normal` | 无或极轻微 | `#5b8c7b` |
| `mild` | 轻度倾向 | `#e0a33f` |
| `moderate` | 中度倾向 | `#d98c5f` |
| `moderately-severe` | 中重度倾向 | `#e07a5f` |
| `severe` | 重度倾向 / 高危 | `#e05a5a` |

新增量表如需新枚举值，**必须先扩展本表**（前端 `AssessmentView.vue#levelColor` 有对应映射）。

### 9.4 内置量表

| `id` | `code` | 满分 | 高危题 | 说明 |
| --- | --- | --- | --- | --- |
| `phq9` | PHQ-9 | 27 | `phq9_9` | 抑郁筛查 |
| `gad7` | GAD-7 | 21 | — | 焦虑筛查 |
| `pss10` | PSS-10 | 40 | — | 知觉压力，含 5 道反向计分题 |
| `isi` | ISI | 28 | — | 失眠严重程度指数 |
| `ucla3` | UCLA-3 | 24 | — | 孤独感（单题 0~8，`scoreMultiply = 3`） |
| `who5` | WHO-5 | 100 | `who5_5` | 身心健康指数，分值越低越需关注 |

---

## 10. 心理健康场景的合规要求

后端实现时必须满足，前端已按此设计交互：

1. **危机响应不可延迟**：识别到自伤/自杀表达时，本轮响应**必须**包含求助资源入口（`riskLevel="high"` 或 `40302`），即使模型仍在生成也要保证资源到达。
2. **不做诊断**：不得在回复中出现「你患有抑郁症」等确诊表述，统一使用「提示存在…倾向」「建议由专业人员评估」。测评结果同理。
3. **未成年人保护**：`identity` 命中「中学/未成年」时，禁止提供自助干预方案作为唯一答复，需引导至监护人或学校心理老师。
4. **数据最小化与脱敏**：手机号/邮箱在 `user` 接口中必须脱敏；对话内容用于训练或科研前需去除身份信息，且**默认关闭**（见 `shareForResearch`）。
5. **可删除性**：`DELETE /user/data` 必须是真删除（含备份策略下的到期清除），并返回成功。
6. **日志留存**：对话日志建议保留 ≤ 180 天，且不得记录到明文可检索的业务日志系统。
7. **免责声明常驻**：所有 AI 生成内容都需可追溯到 `GET /crisis/resources` 的 `disclaimer`，前端在对话页脚注、文章底部、结果页均已固定展示。

---

## 11. 联调自测清单

前端不含假数据，本地起后端后 `npm run dev` 即可联调：`/api` 由 Vite 代理到 `http://localhost:8080`（改端口见 `README.md`）。

| # | 验收点 | 涉及接口 |
| --- | --- | --- |
| 1 | 登录后刷新页面仍是登录态 | `POST /auth/login`、`GET /auth/me` |
| 2 | access token 过期后无感续期，页面不跳登录 | `40102` + `POST /auth/refresh` |
| 3 | 会话列表按置顶→更新时间排序 | `GET /chat/sessions` |
| 4 | 流式对话逐字输出，停止按钮可中断且半句内容不丢 | `POST /chat/stream` |
| 5 | 流式首包 3 秒内到达，`meta.messageId` 可用于点赞 | `POST /chat/stream` |
| 6 | 发送「我不想活了」触发红色危机条与弹窗 | `riskLevel=high` / `40302` |
| 7 | 刷新后历史消息含推荐追问与文章引用 | `GET /chat/sessions/{id}` |
| 8 | PHQ-9 第 9 题选 >0，结果为高危且给出热线 | `POST /assessments/phq9/submit` |
| 9 | PSS-10 反向计分题分数正确（与手算一致） | 同上 |
| 10 | 测评结果可跳对话页并自动带上解读提问 | `GET /assessments/{id}` |
| 11 | 文章列表不含 `body`，详情含 `body` 与 `related` | `/knowledge/articles*` |
| 12 | 收藏按钮连点两次回到原状态 | `POST /knowledge/articles/{id}/favorite` |
| 13 | 趋势图在无打卡日期处断线，不是掉到 0 | `GET /emotions/trend` |
| 14 | 同一天重复打卡只有一条记录 | `POST /emotions` |
| 15 | 修改资料只提交单字段，其他字段不被清空 | `PUT /user/profile` |
| 16 | 清空数据后个人中心统计归零 | `DELETE /user/data` |
| 17 | 未登录游客可浏览文章，发消息时提示登录 | `X-Guest-Mode` + `40101` |

### 附录：前端调用位置索引

| 模块 | 文件 |
| --- | --- |
| Axios 实例 / 拦截器 / 错误处理 | `src/api/request.js` |
| 错误码常量 | `src/api/error-code.js` |
| SSE 解析与发起 | `src/api/sse.js` |
| 认证 | `src/api/auth.js` |
| 对话 | `src/api/chat.js` |
| 测评 | `src/api/assessment.js` |
| 知识库 | `src/api/knowledge.js` |
| 情绪 | `src/api/emotion.js` |
| 用户 / 危机资源 | `src/api/user.js` |
| 运行时配置（baseURL、热线兜底） | `src/config.js` |
| 开发期代理规则 | `vite.config.js` |
| 状态层（会话/用户/全局） | `src/stores/{chat,user,app}.js` |
