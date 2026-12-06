# 心晴心理健康 AI 助手 — Skill（工具调用）功能需求分析报告

| 项 | 内容 |
|---|---|
| 文档版本 | **v2.0**（替代 v1.0，v1.0 归档于 `skill-requirement-analysis-v1.0.md`） |
| 编写日期 | 2026-12-06 |
| 状态 | 待评审（技术可行性已实测验证） |
| 适用项目 | 心晴 · 心理健康教育 AI 助手（Spring Boot 3.5.15 + Spring AI 1.0.0 + Vue 3） |
| 本版变更 | 新增第 3 章 PoC 实测；修正 v1.0 中 3 处已被证伪的设计假设；重排风险等级 |

---

## 1. 执行摘要

**结论先行**：项目当前**不具备** Skill 能力，但**技术可行性已经实测通过**——DeepSeek-V3 经硅基流动代理完整支持 OpenAI 兼容的 function calling，7 组 PoC 全部通过。v1.0 报告中"最大风险：模型可能不支持工具调用"这一项**已排除**，降级方案（意图标记 + 规则分发）**不需要准备**。

**本次需求目标**：让 AI 在心理疏导对话中自主判断何时需要外部数据，通过标准化工具接口调用后端已有服务（科普检索、量表目录、情绪趋势、测评记录、危机热线），把结果融入回复，把"只会说话的聊天机器人"升级为"能查、能算、能引导的心理健康助手"。

**v2.0 相对 v1.0 的三个关键修正**（均基于本次实测与源码核验）：

| # | v1.0 的假设 | 实测/核验结论 | 修正后 |
|---|---|---|---|
| 1 | 工具内用 `JwtTokenUtil.getCurrentToken()` 服务端注入 userId | **会失效**。Spring AI 1.0.0 流式工具执行被切到 `Schedulers.boundedElastic()` 线程，`RequestContextHolder` 是 ThreadLocal，工具方法里取不到请求上下文 | 改用 Spring AI 的 `ToolContext` 通道，在 Servlet 线程侧显式传入 userId |
| 2 | 一期限制"单轮最多 1 次工具调用" | **无需限制**。模型支持单轮并行返回多个 `tool_calls`（实测一句话触发 2 个工具） | 放开为"单轮最多 3 个工具"，只需防循环 |
| 3 | 首字节目标 ≤ 4s | 工具链路实测：决策轮 1.8~1.9s + 工具执行 + 二次生成，总耗时 4.3~5.2s | 首字节估算 2.5~3.5s（需集成后实测），保留 ≤ 4s 目标但列为需观测项 |

**核心建议**：
1. 一期只做**只读型工具**，写入型操作（提交测评、情绪打卡）仍由用户在 UI 显式完成，不让 AI 替用户做健康数据决策。
2. 一期采用**后端消费模式**（工具结果融入 AI 回复文本），前端零改动、SSE 协议不变，风险最低。
3. 工具的 `userId` **必须走 `ToolContext`**，这是本版最重要的实现约束（详见 5.1）。

---

## 2. 现状分析（含代码证据）

### 2.1 配置层：`tool-calling` 是一个**不存在的配置项**（比 v1.0 判断更严重）

`application.yml:24-28`：

```yaml
ai:
  openai:
    chat:
      options:
        model: deepseek-ai/DeepSeek-V3
        tool-calling:
          enabled: true
```

v1.0 判断这是"空开关"。**本次核验结论更严重**：这个配置项在 Spring AI 1.0.0 里根本不存在。

证据（解包 `~/.m2/.../spring-ai-openai-1.0.0-sources.jar`）：

- `OpenAiChatOptions.java` 只有 `tools`（第 162 行）和 `toolChoice`（第 170 行）两个工具相关字段；
- 全包检索 `toolCalling` / `tool-calling`：**仅命中 `OpenAiChatModel` 内部的 `ToolCallingManager` 成员变量，无任何配置属性**；
- `OpenAiChatOptions` 未声明 `ignoreUnknownFields = false`，Spring Boot 松散绑定会**静默忽略**未知属性——所以应用能正常启动，但这一行**完全没有作用**。

**影响**：如果开发者误以为"打开这个开关就启用了工具调用"，会得出错误结论。真正启用工具调用的唯一方式是**代码里注册工具**（`.defaultTools(...)` 或 `.tools(...)`）。

### 2.2 调用层：两条 SSE 链路，均为纯文本流，未挂载任何工具

`PsychologicalSupportService.java` 两条链路：

| 链路 | 方法 | 落库 | 记忆隔离键 | 超时/取消保护 |
|---|---|---|---|---|
| 登录用户 | `streamPsychologicalChat()` | 是（消息表） | `conversation_{userId}_{sessionId}` | 有（90s + onCancel/onDispose） |
| 游客 | `streamGuestChat()` | 否 | `conversation_guest_{guestId}` | 有（90s + onCancel/onDispose） |

两条链路都用 `chatClient.prompt(prompt).user(...).stream().content()` 构建，**没有任何 `.tools(...)` / `.defaultTools(...)` 注册**。全量检索 `src/main/java`：**无** `@Tool`、**无** `ToolCallback`、**无** `ToolCallingManager` 引用。

返回给控制器的是 `Flux<String>`（纯文本片段），控制器包装成 SSE `message` 事件。

### 2.3 提示词层：三种模式是"模板切换"，不是 Skill

`PromptManage.systemPromptFor(mode)` 支持三种模式（默认 supportive / `guide` 引导探索 / `cbt` CBT 练习），本质是发送前给系统提示词追加段落。AI 只能输出文字，无法访问任何外部数据。

### 2.4 前端层：SSE 只认三种事件，零改动可行

`mental_health_vue/src/api/chat.js:108-117` 的解析逻辑：

```js
if (event === 'message')      onDelta?.(data?.data?.content ?? ...)
else if (event === 'done')    onDone?.(data?.data ?? data ?? {})
else if (event === 'error')   onError?.(new Error(data?.msg || ...))
```

**只处理 `message` / `done` / `error` 三种事件**。这意味着一期"后端消费模式"下，新增 `tool_call` 事件不会破坏前端（会被忽略），前端零改动成立。

### 2.5 已有可复用能力（Skill 的"原材料"，已逐一核验方法签名）

| 服务 | 可复用方法 | 返回内容 |
|---|---|---|
| `KnowledgeService` | `categories()` / `hotKeywords()` / `articles(userId,page,pageSize,...)` / `detail(userId, articleId)` / `favorites(...)` / `history(userId)` | 科普分类、热词、文章列表与详情、收藏、浏览历史 |
| `AssessmentService` | `categories()` / `page(page,pageSize,category,keyword,sort)` / `detail(id)` / `records(userId,page,pageSize)` / `record(userId,id)` | 量表目录、题目结构、测评历史 |
| `EmotionService` | `meta()` / `trend(userId, days)` / `stats(userId)` / `listByMonth(userId, month)` | 情绪字典、趋势、统计、打卡记录 |
| `ConsultationSessionService` | `listSessionsByUser(userId)` | 历史会话列表 |
| `CrisisController` | 静态热线（12356 / 400-161-9995 / 4009678920 / 010-82951332） | 求助资源 |

**关键判断**：不需要新建业务服务，Skill 层只做"薄封装 + 权限绑定"，工程量和风险都可控。

### 2.6 顺带发现的两个既有问题（不属本期范围，但建议记录）

1. **用户消息与 AI 回复都被重复写入对话记忆**（每轮各存 2 份）。以 `streamPsychologicalChat()` 为例：
   - 用户消息：代码手动 `chatMemory.add(conversationId, userMessages)` 存 1 份，`MessageChatMemoryAdvisor.before()`（源码第 95-96 行）又存 1 份；
   - AI 回复：代码在 `doOnComplete` 里手动 `chatMemory.add(...)` 存 1 份，`MessageChatMemoryAdvisor.after()`（第 102-112 行）又存 1 份。

   结果是每轮对话在记忆里占 **4 条**（应为 2 条）。`maxMessages(30)` 的窗口实际只够约 **7 轮**有效上下文（应为 15 轮），且第 8 轮起模型会看到"同一句话出现两次"的畸形上下文。游客链路 `streamGuestChat()` 有同样问题。工具调用会进一步占用上下文预算，建议同期修正。
2. **E2E 断言数口径**。`e2e-test.sh` 的断言由两部分组成：37 处 `check_status`/`check_body` 调用 + 10 处直接 `ok`/`bad` 断言（游客 SSE、token 获取、AI 流事件、越权防护等）= **运行时约 47 项**（正常路径下条件分支里的 `bad` 不触发）。此前记录的"47 项"与脚本实际一致，验收基线按 47 项即可，无需调整。

---

## 3. PoC 实测结果（v2.0 新增，本报告的核心依据）

### 3.1 测试目的与方法

v1.0 把"DeepSeek-V3 经硅基流动是否透传 function calling"列为**高风险**并要求开发前先做 PoC。本次已直接执行：

- **脚本**：`output/skill-poc-20261206/poc.py`（可复现，见附录 A）
- **结果存档**：`output/skill-poc-20261206/poc-result.txt`
- **请求方式**：直连 `https://api.siliconflow.cn/v1/chat/completions`，绕过 Spring AI，排除框架干扰
- **模型**：`deepseek-ai/DeepSeek-V3`（与 `application.yml` 一致）
- **工具定义**：2 个（`search_articles`、`get_emotion_trend`），OpenAI 标准 JSON Schema
- **未修改任何业务代码**

### 3.2 七组测试结果

| 编号 | 测试场景 | 期望 | 实测结果 | 耗时 | 结论 |
|---|---|---|---|---|---|
| T1 | 正样本（"我最近总是失眠，有没有相关的科普文章？"）非流式 | 触发 `search_articles` | `finish_reason=tool_calls`，返回 `search_articles {"keyword":"失眠","limit":5}` | 1.91s | ✅ 通过 |
| T2 | 负样本（"今天心情很低落…只想找人说说话"） | 不调用工具 | `finish_reason=stop`，纯文本共情回复，0 个 tool_call | 4.34s | ✅ 通过 |
| T3 | `tool_choice="none"` 强制禁用 | 不调用工具 | 0 个 tool_call，正常输出科普内容 | 11.16s | ✅ 通过 |
| T4 | 一句话需要两个工具（"我最近情绪怎么样？另外有没有关于焦虑的文章？"） | 并行 2 个 | 单轮返回 2 个 tool_calls：`get_emotion_trend{days:7}` + `search_articles{keyword:焦虑}` | 4.04s | ✅ 支持并行 |
| T5 | 工具结果二次回灌（`role:tool` 消息） | 输出自然语言、不再调工具 | `finish_reason=stop`，正确引用 2 篇文章的标题与摘要 | 5.18s | ✅ 通过 |
| T6 | **流式** + tools（首轮决策） | delta 中可解析 tool_calls | delta 中出现工具名 `search_articles`，arguments 可拼接为完整 JSON | 1.84s | ✅ 通过 |
| T7 | **流式**二次回灌（最终回复） | 流式文本输出 | 183 字完整回复，分片正常 | 4.27s | ✅ 通过 |

**7/7 全部通过。**

### 3.3 六条结论

1. **原生 function calling 完全可用**。返回结构是标准 OpenAI 格式（`tool_calls[].function.name/arguments` + `finish_reason: tool_calls`），Spring AI 的 `OpenAiChatModel` 可直接消费，**降级方案不需要准备**。
2. **支持单轮并行多工具**（T4）。v1.0 的"单轮最多 1 次"限制是过度保守，可放开。
3. **流式链路支持工具调用**（T6/T7）。决策轮的 `tool_calls` 通过 delta 分片下发、可拼接；二次回灌后的最终文本正常流式输出。
4. **工具选择可控**（T3）。`tool_choice` 支持 `auto` / `none`，可用于"强制不调用"或"强制调用"场景。
5. **延迟可接受但需观测**。工具决策轮约 1.8~1.9s，二次回灌全量生成 4.3~5.2s。**首字节未单独测量**，按分片规律估算约 2.5~3.5s，集成后需实测确认。
6. **负样本判断准确**（T2）。纯倾诉场景模型没有误调工具——但它在文本里主动说"我也可以为你推荐一些相关的心理科普文章"，说明**提示词仍需约束"不要空口承诺做不到的事"**。

### 3.4 PoC 暴露的两个实现坑（必须在设计阶段规避）

- **坑 1：模型会把文章 ID 当成 URL 输出 markdown 链接**。T5/T7 的回复形如 `**[标题](a1)**`。而站内文章 ID 实际是 UUID（`550e8400-e29b-41d4-a716-446655440001`），前端路由是 `knowledge/:id`。模型凭空拼出的链接会 404。**对策**：提示词明确要求"不要输出任何链接或 ID，用自然语言描述文章标题即可"，或在一期就规划前端卡片渲染（二期）。
- **坑 2：`tool_choice="none"` 时模型会自行编造科普内容**（T3 输出"75% 的大学生失眠与学业压力有关"这类无出处数据）。**对策**：工具不可用时必须在提示词中禁止编造统计数字。

---

## 4. 问题与目标

### 4.1 要解决的问题

1. **回答无据**：用户问"我这种情况适合做什么量表"，AI 只能凭通用知识回答，无法基于项目内真实量表目录给出准确建议。
2. **数据割裂**：用户已在系统里做过情绪打卡、测评，但 AI 对话时无法引用这些数据，"你最近情绪怎么样"只能空谈。
3. **引导无力**：发现用户有睡眠困扰时，AI 无法把站内对应的科普文章或量表推给用户，只能口头建议。
4. **能力闲置**：后端检索、统计、量表服务已完整，但只有走 HTTP 接口才能用，AI 层完全没有复用。

### 4.2 目标（本期）

| 编号 | 目标 | 衡量方式 |
|---|---|---|
| G1 | AI 能在对话中自主调用 6 个只读工具 | 工具调用成功率 ≥ 95% |
| G2 | 工具结果正确融入回复，不暴露原始 JSON、不编造链接 | 人工评测 20 组典型对话 |
| G3 | 严格数据隔离：AI 只能访问当前用户自己的数据 | 越权测试用例 100% 被拒 |
| G4 | 前端零改动 | 一期合入后前端 git diff 为空 |
| G5 | 不破坏现有 SSE 链路稳定性 | 现有 47 项 E2E 断言保持全绿 |

### 4.3 非目标（本期明确不做）

- ❌ 不让 AI 执行写入操作（提交测评、情绪打卡、删除记录、收藏）
- ❌ 不做 Skill 市场 / 用户自定义 Skill
- ❌ 不向前端暴露工具调用细节（SSE `tool_call` 事件留二期）
- ❌ 不接入站外数据源（天气、百科、搜索引擎）
- ❌ 不做工具调用的前端卡片渲染（二期）

---

## 5. 三个必须修正的设计（v2.0 核心）

### 5.1 【最重要】userId 必须走 `ToolContext`，不能靠 ThreadLocal

**问题**：v1.0 设计"工具方法内部调 `JwtTokenUtil.getCurrentToken()` 解析 userId"。经核验该方案**在流式链路下会失效**：

- `JwtTokenUtil.getCurrentToken()`（第 81-94 行）依赖 `RequestContextHolder.getRequestAttributes()`，这是 **ThreadLocal** 绑定的 Servlet 请求上下文；
- Spring AI 1.0.0 `OpenAiChatModel` 第 363-380 行，流式工具执行被显式切到 `Schedulers.boundedElastic()`，源码注释写着 `FIXME: bounded elastic needs to be used since tool calling is currently only synchronous`；
- 工具方法运行在 boundedElastic 线程上 → `getRequestAttributes()` 返回 null → **拿不到 userId**，个人数据工具全部失效。

**修正方案**：使用 Spring AI 官方的 `ToolContext` 通道（已核验 1.0.0 存在）：

- `ChatClientRequestSpec.toolContext(Map<String, Object>)`（`ChatClient.java:233`）——在**Servlet 线程侧**（控制器/服务入口）把 userId 放进上下文；
- `@Tool` 方法声明 `ToolContext` 形参，由 `MethodToolCallback.buildMethodArguments()`（第 133-135 行）自动注入，**不暴露给模型**，模型无法伪造或篡改。

**实现约束（必须遵守）**：`MethodToolCallback.validateToolContextSupport()`（第 118-123 行）规定——**方法声明了 `ToolContext` 形参但调用时未提供非空 toolContext，会直接抛 `IllegalArgumentException`**。因此游客链路也必须传一个非空 map（如 `{"guest": true}`），不能省略。

### 5.2 放开"单轮 1 次"限制

PoC T4 证明模型能在一轮内并行返回多个工具调用。改为：**单轮最多 3 个工具**，并设置**工具调用轮次上限（建议 3 轮）**防止模型陷入"调工具→再调工具"的循环。Spring AI 内部会递归重试（`internalStream`），需在配置层或提示词层约束。

### 5.3 延迟目标重估

实测数据：工具决策轮 1.8~1.9s，二次回灌 4.3~5.2s（183~300 字）。首字节未单独测量，估算 2.5~3.5s。保留"首字节 ≤ 4s"作为目标，但**列为集成后必须实测的观测项**，而非承诺值。缓解手段见第 9 章。

---

## 6. 用户场景与需求

### 6.1 核心用户故事

| ID | 角色 | 用户故事 | 期望工具 |
|---|---|---|---|
| US-1 | 学生 | 我说"最近总是睡不着"，AI 能基于站内量表建议我做测评，并给出对应科普文章 | `recommend_scale`、`search_articles` |
| US-2 | 学生 | 我问"我最近情绪怎么样"，AI 能读取我的打卡趋势后回答 | `get_emotion_trend` |
| US-3 | 学生 | 我问"有没有关于焦虑的文章"，AI 直接检索站内科普库给出标题和要点 | `search_articles` |
| US-4 | 学生 | 我表现出危机信号时，AI 能给出准确的援助热线 | `get_crisis_hotlines` |
| US-5 | 游客 | 未登录也能检索公开科普和量表目录，但 AI 不会假装了解我的个人数据 | 只读公开工具可用，个人数据工具返回"需登录" |
| US-6 | 学生 | 我问"我之前做过哪些测评"，AI 能列出我的测评记录和结果等级 | `get_assessment_history` |
| US-7 | 学生 | 我一句话同时问情绪和文章，AI 能一次调两个工具后综合回答 | 并行调用（PoC T4 已验证） |

### 6.2 触发方式

工具调用全部由**模型自主决策**，不做前端按钮触发。系统提示词需明确约束：

- 用户提到具体症状/困扰 → 优先检索量表目录或科普文章
- 用户询问自身数据（情绪、测评记录）→ 调用对应查询工具
- 检测到危机信号 → 强制调用危机热线工具
- 用户只是倾诉情绪、寻求陪伴 → **不调用工具**，保持纯对话（PoC T2 证明模型此判断准确）

---

## 7. 功能需求

### 7.1 工具清单（一期 6 个）

| 工具名 | 描述（给模型看的 description） | 参数 | 数据来源 | 权限 |
|---|---|---|---|---|
| `search_articles` | 按关键词检索站内心理健康科普文章，返回标题、摘要和文章ID。当用户询问某类心理问题的知识、科普或文章时使用 | `keyword: string`, `limit: int ≤ 5` | `KnowledgeService.articles()` | 公开 |
| `get_article_summary` | 根据文章 ID 获取文章要点摘要 | `articleId: string` | `KnowledgeService.detail()` | 公开 |
| `recommend_scale` | 根据用户困扰描述，从站内量表目录中推荐合适的心理测评量表 | `concern: string` | `AssessmentService.page()` | 公开 |
| `get_emotion_trend` | 查询当前用户最近 N 天的情绪打卡趋势和平均分。仅当用户询问自己的情绪状况时使用 | `days: int ≤ 30` | `EmotionService.trend()` | **需登录** |
| `get_assessment_history` | 查询当前用户最近的测评记录及结果等级 | `limit: int ≤ 5` | `AssessmentService.records()` | **需登录** |
| `get_crisis_hotlines` | 获取全国心理援助热线列表。当用户表达危机信号、自伤念头或明确求助时使用 | 无 | 静态配置 | 公开 |

**二期候选**（本期不做）：`get_emotion_stats`、`list_my_sessions`。

### 7.2 功能需求明细

**FR-1 工具注册机制**
- 新增 `AiSkillTools` 组件类，用 `@Tool(name, description)` + `@ToolParam(description, required)` 标注方法（注解包：`org.springframework.ai.tool.annotation`，已核验）
- 在 `ChatClientConfig` 的 `openAiChatClient` Bean 上通过 `.defaultTools(aiSkillTools)` 注册（`ChatClient.Builder.defaultTools(Object...)` 已核验存在于 1.0.0）
- 工具方法只做薄封装：参数校验 → 调既有 Service → 裁剪成精简 DTO 返回

**FR-2 用户上下文注入（v2.0 修正）**
- 工具需要 userId 时，**不得由模型传参**（防越权），也**不得依赖 ThreadLocal**（会失效）
- 必须在 `streamPsychologicalChat()` / `streamGuestChat()` 入口处（Servlet 线程）解析 userId，通过 `.toolContext(Map.of("userId", userId))` 传入
- `@Tool` 方法用 `ToolContext` 形参接收
- **游客链路必须传非空 toolContext**（如 `Map.of("guest", true)`），否则 `MethodToolCallback` 抛 `IllegalArgumentException`
- 游客触发需登录工具时，返回结构化提示："该能力需要登录后可查看你的个人记录"，而不是空数据或报错

**FR-3 返回数据裁剪**
- 工具返回必须是**精简、扁平、低 token** 的结构（如 `{title, summary, id}`）
- 禁止把完整文章正文、题目选项、数据库实体直接返回给模型
- 单次工具返回控制在 500 token 以内
- **禁止返回任何 URL 字段**（防模型拼链接，见 3.4 坑 1）

**FR-4 提示词协同**
- 在 `PromptManage` 追加"工具使用指引"段落，说明何时用/何时不用
- **明确禁止**：输出文章链接或 ID、编造统计数字、空口承诺"我可以帮你查"却不实际调用
- 对 `guide` / `cbt` 模式分别调整倾向：`cbt` 模式更倾向调用 `get_emotion_trend` 辅助练习

**FR-5 可观测性**
- 每次工具调用记录结构化日志：工具名、耗时、成功/失败、用户 ID（脱敏）、返回条数
- 不记录工具参数中的用户输入原文（隐私），不记录 token

**FR-6 失败降级**
- 工具调用失败时，向模型返回友好错误描述，让 AI 用自然语言解释"暂时查不到"
- **不得把异常堆栈或原始错误暴露给用户**
- 单个工具失败不影响整轮对话继续

**FR-7 调用次数约束（v2.0 新增）**
- 单轮最多 3 个并行工具调用
- 单次对话请求内工具调用轮次上限 3 轮，防止递归循环

---

## 8. 技术方案设计

### 8.1 架构位置

| 层次 | 组件 | 一期改动 |
|---|---|---|
| 接入层 | `PsychologicalChat.streamChat()` / `GuestChat.stream()` | 不改 |
| 编排层 | `PsychologicalSupportService.stream*Chat()` | **小改**：入口解析 userId → `.toolContext(...)` |
| 客户端 | `ChatClient`（`ChatClientConfig` Bean） | **小改**：`.defaultTools(aiSkillTools)` |
| 工具层 | `AiSkillTools`（新增） | **新增**：6 个 `@Tool` 方法 |
| 提示词 | `PromptManage` | **小改**：追加工具使用指引 |
| 业务层 | `KnowledgeService` / `AssessmentService` / `EmotionService` | 不改 |
| 传输层 | SSE `message` / `done` / `error` | 不改 |
| 前端 | `chat.js` / `ChatView.vue` | **不改** |

**关键设计**：工具调用发生在 `ChatClient` 内部（`OpenAiChatModel` 的 `toolCallingManager.executeToolCalls()` + `internalStream()` 二次请求），对上层 `Flux<String>` 链路**完全透明**。控制器、DTO、前端 SSE 解析全部无需改动。

### 8.2 Spring AI 1.0.0 的流式工具调用机制（已核验源码）

`OpenAiChatModel` 第 363-380 行的执行路径：

1. 首轮流式请求返回 `delta.tool_calls`
2. `toolExecutionEligibilityPredicate.isToolExecutionRequired()` 判定需要执行
3. `Flux.defer(...)` 内同步执行 `toolCallingManager.executeToolCalls(prompt, response)`
4. 结果不 `returnDirect` 时，用 `toolExecutionResult.conversationHistory()`（含 `ToolResponseMessage`）**再次调用 `internalStream()`**
5. 二次响应作为最终文本流式输出

**默认行为**：`ToolCallingChatOptions.internalToolExecutionEnabled` 默认 `true`，即工具自动执行并回灌，**无需手写工具调用循环**。

### 8.3 记忆与工具消息的关系（好消息）

核验 `MessageChatMemoryAdvisor` 源码：

- `before()`（第 79-96 行）：取记忆 + 追加本次 prompt 指令，再把 user message 存入记忆
- `after()`（第 102-112 行）：只存 `g.getOutput()`，即**聚合后的最终 AssistantMessage 文本**

**结论**：工具调用产生的中间消息（带 `tool_calls` 的 AssistantMessage、`ToolResponseMessage`）在模型内部流转，**不会写入 ChatMemory**。因此不会出现"记忆里残留 tool 消息但缺少配对 tool_call_id 导致下次请求 400"的问题。记忆里只有用户文本和最终 AI 文本，与现有行为一致。

### 8.4 权限模型（v2.0 修正）

| 模型可见参数 | 服务端注入（ToolContext） | 工具 |
|---|---|---|
| `keyword`, `limit` | — | `searchArticles` → 公开 |
| `articleId` | — | `getArticleSummary` → 公开 |
| `concern` | — | `recommendScale` → 公开 |
| `days` | `userId` | `getEmotionTrend` → 需登录 |
| `limit` | `userId` | `getAssessmentHistory` → 需登录 |
| — | — | `getCrisisHotlines` → 公开 |

**安全红线**：任何涉及用户数据的工具，其**参数列表中不出现 userId**。userId 只能来自 `ToolContext`。这是防止模型被诱导查询他人数据的结构性保证。

### 8.5 关键代码示例

工具类骨架（含 v2.0 修正的 ToolContext 用法）：

```java
@Component
public class AiSkillTools {

    @Resource private KnowledgeService knowledgeService;
    @Resource private AssessmentService assessmentService;
    @Resource private EmotionService emotionService;

    @Tool(description = "按关键词检索站内心理健康科普文章，返回标题和摘要。"
            + "当用户询问某类心理问题的知识、科普或文章时使用。")
    public List<ArticleBrief> searchArticles(
            @ToolParam(description = "检索关键词，如'焦虑'、'失眠'") String keyword,
            @ToolParam(description = "返回条数，最大5") int limit) {
        int size = Math.max(1, Math.min(limit, 5));
        Map<String, Object> page = knowledgeService.articles(null, 1, size, null, null, keyword, null);
        return toBriefs(page);   // 裁剪成 {title, summary}，不返回 URL
    }

    @Tool(description = "查询当前用户最近N天的情绪打卡趋势和平均分。"
            + "仅当用户询问自己的情绪状况时使用；未登录时返回登录提示。")
    public String getEmotionTrend(
            @ToolParam(description = "查询天数，最大30") int days,
            ToolContext toolContext) {              // ← v2.0：不用 ThreadLocal
        Long userId = currentUserId(toolContext);  // 从 ToolContext 读取，模型不可见
        if (userId == null) return "该能力需要登录后可查看你的个人记录";
        int safeDays = Math.max(1, Math.min(days, 30));
        return compactSummary(emotionService.trend(userId, safeDays));
    }

    @Tool(description = "获取心理援助热线列表。当用户表达危机信号、自伤念头或明确求助时使用。")
    public String getCrisisHotlines() {
        return "全国心理援助热线 12356；希望24热线 400-161-9995；"
             + "教育部华中师大心理热线 4009678920；北京心理危机干预中心 010-82951332";
    }
}
```

服务侧注入（**Servlet 线程**执行，必须在流构建前完成）：

```java
// streamPsychologicalChat 入口
Long userId = resolveUserIdFromRequest();       // 此时仍在 Servlet 线程
Map<String, Object> toolCtx = (userId != null)
        ? Map.of("userId", userId)
        : Map.of("guest", true);                // 游客也必须传非空，否则抛异常

chatClient.prompt(prompt)
        .user(userMessage)
        .toolContext(toolCtx)                   // ← v2.0 关键
        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
        .stream().content()
```

---

## 9. 技术风险与缓解（PoC 后重新评级）

| 风险 | 等级 | 说明 | 缓解方案 |
|---|---|---|---|
| **ThreadLocal 上下文在工具线程失效** | **高** | 已确认：boundedElastic 线程无 Servlet 上下文，v1.0 方案会失效 | 改用 `ToolContext`（见 5.1）；集成阶段必须有专门用例验证个人数据工具能拿到 userId |
| **工具声明 ToolContext 但未传值 → 启动即抛异常** | **高** | `MethodToolCallback` 会抛 `IllegalArgumentException` | 游客链路也传非空 map；两条链路都加单元测试 |
| 模型把文章 ID 拼成 markdown 链接 | 中 | PoC T5/T7 实测出现 `[标题](a1)`，站内 ID 是 UUID，会 404 | 提示词禁止输出链接/ID；工具返回不含 URL；评测重点检查 |
| 模型编造统计数字 | 中 | PoC T3 工具不可用时输出"75% 的大学生失眠与压力有关" | 提示词禁止编造数据；工具失败时明确要求"查不到就说查不到" |
| 工具调用增加首字节延迟 | 中 | 实测决策轮 1.8~1.9s，二次回灌 4.3~5.2s | 工具查询加超时（≤ 3s）；只读服务走缓存；限制工具返回条数；提示词约束回复长度 |
| 模型漏调/乱调工具 | 中 | 小模型对工具描述敏感 | 优化 description 触发条件；提示词给出示例；上线后按日志统计准确率并迭代 |
| 工具调用递归循环 | 中 | Spring AI 内部会递归重试 | 单轮最多 3 个工具；轮次上限 3；监控异常长的工具链 |
| 越权访问他人数据 | 高 | 若 userId 由模型传参则存在诱导风险 | 结构性隔离：userId 只走 ToolContext；越权测试覆盖 |
| SSE 连接泄漏叠加 | 中 | 工具调用使单次请求时间变长 | 沿用现有 `onCancel`/`onDispose` + 90s timeout；工具内查询独立超时 |
| 重复写入用户消息挤占上下文 | 低 | 既有 bug（见 2.6），工具会加剧 | 同期修正：去掉手动 `chatMemory.add` |

**已排除的风险**：~~DeepSeek-V3 经硅基流动不支持 function calling~~ —— PoC 7/7 通过，无需降级方案。

---

## 10. 非功能需求

| 类别 | 要求 |
|---|---|
| 性能 | 工具查询超时 ≤ 3s；首字节目标 ≤ 4s（集成后实测确认）；不降低现有对话体验 |
| 安全 | 用户数据工具强制 `ToolContext` 注入 userId；工具不返回敏感字段（邮箱、手机号、token）；日志不记录用户输入原文 |
| 可靠性 | 工具失败不中断对话；降级为友好提示；单轮 ≤ 3 个工具、轮次 ≤ 3 |
| 兼容性 | 一期前端零改动；现有 47 项 E2E 断言全绿；游客/登录两条链路均不受影响 |
| 可观测 | 工具调用日志含工具名、耗时、成功标志、返回条数；无敏感信息 |
| 可维护 | 工具定义集中在 `AiSkillTools` 一个类；新增工具只需加方法 + 注册；不侵入业务 Service |

---

## 11. 实施计划

| 阶段 | 工作内容 | 产出 | 预估 |
|---|---|---|---|
| **0. PoC 验证** | ✅ **已完成**（本次） | `output/skill-poc-20261206/` 脚本与结果 | — |
| **1. 工具骨架** | 新增 `AiSkillTools`，实现 2 个公开只读工具（`search_articles`、`get_crisis_hotlines`），注册到 ChatClient | 可运行最小闭环 | 1 天 |
| **2. 上下文打通** | `ToolContext` 注入 userId；游客链路传非空上下文；验证两条链路都能跑通 | 权限隔离可用 | 0.5 天 |
| **3. 提示词协同** | `PromptManage` 追加工具使用指引（含禁链接、禁编造）；调试调用准确率 | 20 组对话评测记录 | 0.5 天 |
| **4. 工具补全** | 补齐其余 4 个工具（含 2 个需登录工具） | 完整工具集 | 1 天 |
| **5. 测试验证** | 单元测试（工具方法 + ToolContext）+ 集成测试（真实 DB/Redis）+ 47 项 E2E 回归 | 测试报告 | 1 天 |
| **6. 部署上线** | 打包 jar → 停服 → 上传 → 启服 → 公网验证 | 线上可用 | 0.5 天 |

**总计约 4.5 个工作日**（PoC 已完成，比 v1.0 少 0.5 天）。

---

## 12. 验收标准

### 12.1 功能验收

- [ ] 6 个工具全部注册成功，无启动时 Bean 冲突
- [ ] US-1 ~ US-7 七个用户故事逐条人工验证通过
- [ ] 模型主动调用工具时，回复自然融入数据，不出现原始 JSON
- [ ] 回复中**不出现任何 markdown 链接或文章 ID**
- [ ] 模型在纯情绪倾诉场景**不调用**工具（验证 10 组，误调 ≤ 1）
- [ ] 游客触发个人数据工具时得到"需登录"提示，无异常、无越权
- [ ] 一句话需要两个工具时能并行调用（US-7）

### 12.2 安全验收

- [ ] 工具参数中无 userId（代码审查）
- [ ] 个人数据工具的 userId 仅来自 `ToolContext`（代码审查）
- [ ] 越权测试：用 A 用户 token 无法拿到 B 用户数据
- [ ] 游客链路传入非空 `toolContext`，无 `IllegalArgumentException`
- [ ] 日志中无用户对话原文、无 token

### 12.3 回归验收

- [ ] `npm run build` 通过
- [ ] `mvnw -DskipTests package` 通过
- [ ] `bash e2e-test.sh <线上域名>` 47/47 通过
- [ ] 前端 git diff 为空（一期零改动）
- [ ] 公网实测：带工具调用的对话 SSE 流 `message` + `done` 齐全、0 error
- [ ] 首字节延迟实测记录（确认是否 ≤ 4s）

---

## 附录 A：PoC 复现方法

```bash
cd ai-spingboot
set -a && source .env && set +a        # 加载 AI_API_KEY
cd ../output/skill-poc-20261206
python poc.py                          # 7 组测试，约 35 秒
```

> **Windows 环境注意**：系统 curl 走 schannel 会报 `CRYPT_E_REVOCATION_OFFLINE`，需加 `--ssl-no-revoke`。`poc.py` 用 Python urllib + 自定义 SSL 上下文，不受此影响。

PoC 脚本覆盖：非流式正样本、负样本、`tool_choice=none`、并行多工具、工具结果二次回灌、流式决策轮、流式最终回复。

---

## 附录 B：待在评审中确认的问题

1. **工具粒度**：`recommend_scale` 是返回量表目录让模型挑，还是后端硬编码"症状→量表"映射？前者灵活但依赖模型判断，后者准确但不智能。
2. **危机热线**：一期用静态文案即可，还是需要考虑地区差异（接入定位/省市热线）？
3. **二期排期**：SSE `tool_call` 事件 + 前端卡片渲染是否纳入近期规划？若确定要做，一期设计需预留事件结构（前端现有解析只认 3 种事件，新增事件会被忽略，不会破坏）。
4. **上下文预算**：是否同期修复"记忆重复写入"（2.6）？该问题使每轮对话占用 4 条记忆而非 2 条，30 条窗口实际只够约 7 轮。工具调用会进一步加剧上下文消耗，建议一起做。
5. **工具调用轮次上限**：定为 3 轮是否合适？需在实测中观察模型是否会出现无意义递归。

---

**报告结束。技术可行性已实测确认，等待评审后进入阶段 1（工具骨架）。**
