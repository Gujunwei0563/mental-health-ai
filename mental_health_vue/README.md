# 心晴 · 心理健康教育 AI 助手（前端）

Vue 3 + Vite + Element Plus 实现的心理健康 AI 助手前端。

**本仓库只包含前端代码，不含任何假数据/Mock。** 页面所需的全部业务数据均来自 HTTP 接口，
接口契约见 [docs/API.md](docs/API.md)，后端按该文档实现即可联调。

---

## 1. 技术栈

| 依赖 | 版本 | 用途 |
| --- | --- | --- |
| vue | ^3.5.41 | 视图层（`<script setup>`） |
| vue-router | ^4.6.4 | 路由（history 模式 + 懒加载） |
| pinia | ^4.0.3 | 状态管理（`stores/{chat,user,app}.js`） |
| element-plus | ^2.14.5 | UI 组件（全量引入 + zhCn locale） |
| @element-plus/icons-vue | ^2.3.2 | 图标（全局注册） |
| axios | ^1.20.0 | 统一请求层（`src/api/request.js`） |
| sass | ^1.97.2 | 样式预处理 |

## 2. 快速开始

```bash
npm install
npm run dev      # http://localhost:5173
npm run build    # 产物输出到 dist/
```

后端没启动时，页面会提示「网络异常，请检查网络连接」，列表区显示空态——这是预期行为，
不是前端缺数据。

## 3. 目录结构

```
src/
├── api/              # ← 后端对接的唯一入口，一个文件对应一个业务域
│   ├── request.js    #   axios 实例、拦截器、令牌续期、错误码处理
│   ├── sse.js        #   流式（SSE）解析与发起
│   ├── error-code.js #   错误码常量与文案映射
│   └── {auth,chat,assessment,knowledge,emotion,user}.js
├── stores/           # Pinia：会话状态、用户状态、全局 UI
├── views/            # 8 个页面（对话/测评/知识库/情绪/个人中心/登录/404）
├── components/       # 布局、对话子组件、危机弹窗
├── config.js         # baseURL、危机热线兜底、存储前缀
└── styles/           # 设计变量与全局样式
```

页面组件只 `import` `@/api/*`，不直接触碰 axios，也不内置任何业务数据。

## 4. 后端对接

### 4.1 请求链路

前端所有请求以 `BASE_URL = /api/v1` 开头（[src/config.js](src/config.js)）。

开发期由 Vite 代理转发（[vite.config.js](vite.config.js)）：

```
浏览器 ──/api/v1/**──▶ Vite Dev Server(5173) ──proxy──▶ 后端(http://localhost:8080)/api/v1/**
```

- 后端端口不是 8080：改 `vite.config.js` 的 `proxy['/api'].target`
- 后端不带 `/api` 前缀：打开 `rewrite: (path) => path.replace(/^\/api/, '')`
- 生产环境：构建前设 `VITE_API_BASE_URL=https://{domain}/api/v1`（或留空走同源 `/api/v1`）

### 4.2 响应信封（强约束）

除流式接口外，所有接口必须返回 **HTTP 200 + 统一信封**，业务成败由 `code` 表示：

```json
{ "code": 0, "message": "ok", "data": { }, "traceId": "..." }
```

前端响应拦截器的处理规则：

| 返回情况 | 前端行为 |
| --- | --- |
| `code === 0` | 直接把 `data` 交给调用方（组件拿到的就是 `data`，无需解包） |
| `code === 40102` | 自动 `POST /auth/refresh` 续期，并**重放原请求一次**，页面不跳登录 |
| `code === 40101` | 清除令牌并跳转 `/login` |
| 其他非 0 `code` | `ElMessage.error` 弹提示（文案取 `message`，缺省用错误码字典）并 reject |
| 非 HTTP 200 / 网络中断 | 提示「服务异常（状态码）」或「网络异常」 |
| 响应体无 `code` 字段 | 原样透传（用于文件流等非标准响应） |

错误码定义见 [src/api/error-code.js](src/api/error-code.js)，全集与语义见 docs/API.md 的 1.5 节。

### 4.3 鉴权约定

| 请求头 | 说明 |
| --- | --- |
| `Authorization: Bearer <accessToken>` | 令牌存在 localStorage（`xq-token`），由拦截器自动附加 |
| `X-Guest-Mode: 1` | 游客体验模式（前端本地态，见 4.6） |

`POST /auth/login`、`POST /auth/register`、`POST /auth/refresh` 需返回
`{ accessToken, refreshToken, expiresIn, user }`，前端负责落盘。

### 4.4 流式对话（唯一不走 axios 的接口）

`POST /api/v1/chat/stream`，用原生 `fetch` 发起（[src/api/sse.js](src/api/sse.js)），
响应头 `Content-Type: text/event-stream`。

事件帧格式（`\n\n` 分隔，`data` 为 JSON）：

```
event: meta
data: {"sessionId":"s-1","messageId":"m-1","model":"...","riskLevel":"low"}

event: delta
data: {"content":"你好"}

event: done
data: {"finishReason":"stop","usage":{"promptTokens":120,"completionTokens":340}}

event: error
data: {"code":50001,"message":"模型繁忙，请稍后再试"}
```

前端按事件分派：`meta` 建消息骨架（`messageId` 用于点赞/点踩）、`delta` 逐字追加、
`done` 收尾并写入 token 统计、`error` 展示失败态。`data` 解析失败时按纯文本兜底。

**注意**：该接口不能被代理缓冲，若后端网关/Nginx 有响应缓冲需关闭（`X-Accel-Buffering: no`），
否则前端会等到全部生成完才一次性显示。

后端若暂时不支持 SSE，前端可切到非流式兜底 `POST /api/v1/chat/completions`
（[src/api/chat.js](src/api/chat.js) 的 `completion()`），返回结构与 `done` 事件一致。

### 4.5 需要后端实现的接口清单

共 44 个，逐个的字段定义见 docs/API.md 对应章节。

**认证（5）** — docs/API.md §2

| 方法 | 路径 |
| --- | --- |
| POST | `/auth/login` |
| POST | `/auth/register` |
| POST | `/auth/refresh` |
| POST | `/auth/logout` |
| GET | `/auth/me` |

**AI 对话（13）** — §3

| 方法 | 路径 |
| --- | --- |
| GET | `/chat/sessions` |
| POST | `/chat/sessions` |
| GET | `/chat/sessions/{id}` |
| PATCH | `/chat/sessions/{id}` |
| DELETE | `/chat/sessions/{id}` |
| DELETE | `/chat/sessions` |
| POST | `/chat/stream` *(SSE)* |
| POST | `/chat/completions` *(非流式兜底)* |
| POST | `/chat/messages/{id}/feedback` |
| DELETE | `/chat/messages/{id}` |
| GET | `/chat/suggestions` |
| GET | `/chat/hot-questions` |
| GET | `/chat/topics` |

**心理测评（7）** — §4

| 方法 | 路径 |
| --- | --- |
| GET | `/assessments/categories` |
| GET | `/assessments` |
| GET | `/assessments/{code}` |
| POST | `/assessments/{code}/submit` |
| GET | `/assessments/records` |
| GET | `/assessments/records/{id}` |
| DELETE | `/assessments/records/{id}` |

计分算法（PHQ-9 / GAD-7 / PSS-10 反向计分 / 高危题覆盖）在 §4.4，**必须由后端实现**。

**知识库（7）** — §5

| 方法 | 路径 |
| --- | --- |
| GET | `/knowledge/categories` |
| GET | `/knowledge/hot-keywords` |
| GET | `/knowledge/articles` |
| GET | `/knowledge/articles/{id}` |
| POST | `/knowledge/articles/{id}/favorite` *(幂等切换)* |
| GET | `/knowledge/favorites` |
| GET | `/knowledge/history` |

**情绪打卡（6）** — §6

| 方法 | 路径 |
| --- | --- |
| GET | `/emotions/meta` |
| POST | `/emotions` *(同日重复 = 更新)* |
| GET | `/emotions` |
| GET | `/emotions/trend` |
| GET | `/emotions/stats` |
| DELETE | `/emotions/{id}` |

`/emotions/trend` 在没打卡的日期必须返回 `null` 而不是 `0`，否则前端折线图会掉底。

**用户中心与危机资源（6）** — §7、§8

| 方法 | 路径 |
| --- | --- |
| GET | `/user/dashboard` |
| PUT | `/user/profile` *(支持单字段增量提交)* |
| GET | `/user/settings` |
| PUT | `/user/settings` *(增量语义)* |
| DELETE | `/user/data` |
| GET | `/crisis/resources` |

### 4.6 游客浏览模式

登录页的「以游客身份浏览」是**纯前端路由开关**（[src/stores/user.js](src/stores/user.js) 的 `enterGuest()`）：
不写入任何令牌、不伪造用户资料，只在 localStorage 打一个 `xq-guest-mode` 标记，
之后所有请求都不带 `Authorization`，仅附带 `X-Guest-Mode: 1`。

因此后端的处理规则很简单：

- 游客请求公开资源（`/assessments`、`/knowledge/*`、`/crisis/resources`）→ 正常返回
- 游客请求需要身份的接口（发消息、打卡、提交测评、`/user/*`）→ 返回 `40101`，前端会跳回登录页
- 不使用该模式时忽略这个请求头即可，行为与未登录一致

## 5. 建议联调顺序

0. `mysql -u root -p < docs/schema.sql` —— 建库 `mental_health_ai` + 25 张表 + 示例数据，
   脚本含 6 个内置量表的完整题库/选项/分档，前端测评页可直接跑通
1. `/auth/login` + `/auth/me` + 信封格式 + `40102` 续期 —— 先打通鉴权
2. `/chat/sessions` 系列 + `/chat/completions` —— 非流式先跑通对话
3. `/chat/stream` —— 再接 SSE 逐字输出
4. `/assessments/*` —— 重点核对计分与高危覆盖
5. `/knowledge/*`、`/emotions/*`、`/user/*`
6. 最后按 docs/API.md §11 的 17 条自测清单逐条验收

## 6. 已知限制

- 知识库文章封面使用外部生图服务 URL，首屏偶发加载中断（重试即恢复）。
  建议后端在 `GET /knowledge/articles` 中直接返回自有 CDN 的 `coverUrl`。
- `dist/` 中可能残留接入真实后端之前的旧构建产物，`npm run build` 会覆盖。
