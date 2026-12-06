# 心晴心理健康 AI 助手 — Skill（工具调用）功能需求分析报告

| 项 | 内容 |
|---|---|
| 文档版本 | v1.0 |
| 编写日期 | 2026-12-05 |
| 状态 | 待评审 |
| 适用项目 | 心晴 · 心理健康教育 AI 助手（Spring Boot 3.5 + Spring AI 1.0 + Vue 3） |
| 编写角色 | 全栈开发 |

---

## 1. 执行摘要

**结论先行**：当前项目**不具备** Skill 功能。`application.yml` 中的 `tool-calling: enabled: true` 是一个空开关——代码中没有注册任何工具，框架无工具可调，等同于未开启。

**本次需求目标**：让 AI 在心理疏导对话中，能够**自主判断何时需要外部数据或业务能力**，通过标准化工具接口调用后端已有的服务（科普检索、量表目录、情绪趋势、危机热线等），把结果融入回复，从而把"只会说话的聊天机器人"升级为"能查、能算、能引导的心理健康助手"。

**核心建议**：
1. 一期只做**只读型工具**，写入型操作（提交测评、情绪打卡）仍由用户在 UI 显式完成，避免 AI 替用户做健康数据决策。
2. 一期采用**后端消费模式**（工具结果融入 AI 回复文本），前端零改动，风险最低；SSE 协议扩展留到二期。
3. 最大技术风险是 **DeepSeek-V3 经硅基流动代理对 function calling 的支持度**，必须在开发前用 PoC 实测，若不稳则走"意图标记 + 规则分发"降级方案。

---

## 2. 现状分析（含代码证据）

### 2.1 配置层：开关已开，工具为空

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

全量检索 `src/main/java`：**无** `@Tool` 注解、**无** `ToolCallback`、**无** `.tools(...)` 注册。框架层允许模型发起工具调用请求，但没有任何工具定义可返回给模型，模型永远不会真正调用工具。

### 2.2 调用层：两套 SSE 链路，均为纯文本流

`PsychologicalSupportService.java` 中有两条链路：

| 链路 | 方法 | 落库 | 记忆隔离 | 超时/取消保护 |
|---|---|---|---|---|
| 登录用户 | `streamPsychologicalChat()` | 是（消息表） | `conversation_{userId}_{sessionId}` | 有（90s + onCancel） |
| 游客 | `streamGuestChat()` | 否 | `conversation_guest_{guestId}` | 有（90s + onCancel） |

两条链路都用 `chatClient.prompt(prompt).user(...).stream().content()` 构建，**没有挂载任何工具**。返回给控制器的是 `Flux<String>`（纯文本片段），控制器再包装成 SSE `message` 事件。

### 2.3 提示词层：三种模式是"模板切换"，不是 Skill

`PromptManage.systemPromptFor(mode)` 支持三种模式：

- 默认（supportive）：倾听陪伴
- `guide`：引导探索，多提问少建议
- `cbt`：CBT 练习，认知重评

本质是发送前给系统提示词追加段落，AI 只能输出文字，无法访问任何外部数据。

### 2.4 前端层：快捷话题是预设文本

`ChatView.vue` 的"快捷话题"和 `hot-questions` 是后端返回的字符串数组（如"最近总是失眠怎么办？"），点击后填入输入框作为用户消息发送；`MessageList.vue` 有 `goArticle()`、`openCrisis()` 等跳转交互。这些是 UX 快捷入口，不涉及 AI 自主决策。

### 2.5 已有可复用能力（Skill 的"原材料"）

以下服务方法都已实现并经过端到端验证，可直接包装为工具：

| 服务 | 可复用方法 | 返回内容 |
|---|---|---|
| `KnowledgeService` | `categories()` / `hotKeywords()` / `articles(...)` / `detail(userId, articleId)` / `favorites(...)` / `history(...)` | 科普分类、热词、文章列表与详情、收藏、历史 |
| `AssessmentService` | `categories()` / `page(...)` / `detail(id)` / `records(userId, ...)` / `record(userId, id)` | 量表目录、题目结构、测评历史 |
| `EmotionService` | `meta()` / `trend(userId, days)` / `stats(userId)` / `listByMonth(userId, month)` | 情绪字典、趋势、统计、打卡记录 |
| `ConsultationSessionService` | `listSessionsByUser(userId)` | 历史会话列表 |
| 静态配置 | 危机热线（12356 / 400-161-9995 等） | 求助资源 |

**关键判断**：不需要新建业务服务，Skill 层只做"薄封装 + 权限绑定"，工程量和风险都可控。

---

## 3. 问题与目标

### 3.1 要解决的问题

1. **回答无据**：用户问"我这种情况适合做什么量表"，AI 只能凭通用知识回答，无法基于项目内真实的量表目录和题目结构给出准确建议。
2. **数据割裂**：用户已在系统里做过情绪打卡、测评，但 AI 对话时无法引用这些数据，"你最近情绪怎么样"这类问题只能空谈。
3. **引导无力**：发现用户有睡眠困扰时，AI 无法直接把站内对应的科普文章或 PHQ-9/ISI 量表推给用户，只能口头建议。
4. **能力闲置**：后端的检索、统计、量表服务已经很完整，但只有走 HTTP 接口才能用，AI 层完全没有复用。

### 3.2 目标（本期）

| 编号 | 目标 | 衡量方式 |
|---|---|---|
| G1 | AI 能在对话中自主调用 5~7 个只读工具 | 工具调用成功率 ≥ 95%（PoC + 集成测试） |
| G2 | 工具调用结果正确融入回复，不暴露原始数据 JSON | 人工评测 20 组典型对话，无"裸数据"输出 |
| G3 | 严格的数据隔离：AI 只能访问当前用户自己的数据 | 越权测试用例 100% 被拒 |
| G4 | 前端零改动 | 一期合入后前端 git diff 为空 |
| G5 | 不破坏现有 SSE 链路的稳定性 | 原有 47 项端到端测试保持全绿 |

### 3.3 非目标（本期明确不做）

- ❌ 不让 AI 执行写入操作（提交测评、情绪打卡、删除记录）
- ❌ 不做多工具编排（一个用户轮次调用多个工具）— 一期限制单轮最多 1 次工具调用
- ❌ 不做 Skill 市场 / 用户自定义 Skill
- ❌ 不向前端暴露工具调用细节（SSE `tool_call` 事件留到二期）
- ❌ 不接入站外数据源（天气、百科、搜索引擎）

---

## 4. 用户场景与需求

### 4.1 核心用户故事

| ID | 角色 | 用户故事 | 期望工具 |
|---|---|---|---|
| US-1 | 学生 | 我说"最近总是睡不着"，AI 能基于站内 ISI 失眠量表建议我做个测评，并给我对应的科普文章 | `recommend_scale`、`search_articles` |
| US-2 | 学生 | 我问"我最近情绪怎么样"，AI 能读取我的打卡趋势后回答，而不是让我自己翻记录 | `get_emotion_trend` |
| US-3 | 学生 | 我问"有没有关于焦虑的文章"，AI 直接检索站内科普库并给出标题和要点 | `search_articles` |
| US-4 | 学生 | 我表现出明显危机信号时，AI 能给出准确的援助热线列表 | `get_crisis_hotlines` |
| US-5 | 游客 | 我未登录，也能检索公开科普文章和量表目录，但 AI 不会假装了解我的个人数据 | 只读公开工具，个人数据工具对游客不可用 |
| US-6 | 学生 | 我已完成一次 CBT 对话，AI 能提醒我上次练习的建议（历史会话） | `list_sessions`（二期评估） |

### 4.2 触发方式设计

工具调用全部由**模型自主决策**，不做前端按钮触发。但系统提示词需明确约束调用时机：

- 用户提到具体症状/困扰 → 优先检索量表目录或科普文章
- 用户询问自身数据（情绪、测评记录）→ 调用对应查询工具
- 检测到危机信号 → 强制调用危机热线工具
- 用户只是倾诉情绪、寻求陪伴 → **不调用工具**，保持纯对话

---

## 5. 功能需求

### 5.1 工具清单（一期，建议 6 个）

| 工具名 | 描述（给模型看的 description） | 参数 | 数据来源 | 权限 |
|---|---|---|---|---|
| `search_articles` | 按关键词检索站内心理健康科普文章，返回标题、摘要、文章 ID | `keyword: string`, `limit: int ≤ 5` | `KnowledgeService.articles()` | 公开 |
| `get_article_summary` | 根据文章 ID 获取文章要点摘要 | `articleId: string` | `KnowledgeService.detail()` | 公开 |
| `recommend_scale` | 根据用户的困扰描述，从站内量表目录中推荐合适的心理测评量表 | `concern: string` | `AssessmentService.page()/detail()` | 公开 |
| `get_emotion_trend` | 查询当前用户最近 N 天的情绪打卡趋势和平均分 | `days: int ≤ 30` | `EmotionService.trend(userId, days)` | **需登录** |
| `get_assessment_history` | 查询当前用户最近的测评记录及结果等级 | `limit: int ≤ 5` | `AssessmentService.records(userId, ...)` | **需登录** |
| `get_crisis_hotlines` | 获取全国及地区心理援助热线列表 | 无 | 静态配置 | 公开 |

### 5.2 功能需求明细

**FR-1 工具注册机制**
- 新增 `AiSkillTools` 组件类，用 `@Tool(name, description)` 注解标注方法
- 在 `ChatClientConfig` 的 `openAiChatClient` Bean 上通过 `.defaultTools(...)` 注册（或在调用点 `.tools(...)` 动态注册）
- 工具方法只做薄封装：参数校验 → 调既有 Service → 裁剪成精简 DTO 返回

**FR-2 用户上下文注入**
- 工具需要 `userId` 时，**不得由模型传参**（防止越权），必须从 `JwtTokenUtil.getCurrentToken()` 在服务端解析注入
- `AiSkillTools` 中注入 `AssessmentService` / `EmotionService` 等，方法内部取当前用户身份
- 游客触发需登录工具时，返回结构化提示："该能力需要登录后可查看你的个人记录"，而不是空数据或报错

**FR-3 返回数据裁剪**
- 工具返回必须是**精简、扁平、低 token** 的结构（如 `{title, summary, id}`），禁止把完整文章正文、题目选项、数据库实体直接返回给模型
- 单次工具返回控制在 500 token 以内

**FR-4 提示词协同**
- 在 `PromptManage` 中追加"工具使用指引"段落，说明何时用/何时不用工具
- 对 `guide` / `cbt` 模式分别调整调用倾向：`cbt` 模式更倾向调用 `get_emotion_trend` 辅助练习

**FR-5 可观测性**
- 每次工具调用记录结构化日志：工具名、耗时、成功/失败、用户 ID（脱敏）、返回条数
- 不记录工具参数中的用户输入原文（隐私），不记录 token

**FR-6 失败降级**
- 工具调用失败（服务异常、超时）时，向模型返回友好错误描述，让 AI 用自然语言解释"暂时查不到"，**不得把异常堆栈或原始错误暴露给用户**
- 单个工具失败不影响整轮对话继续

---

## 6. 技术方案设计

### 6.1 架构位置

```
用户消息 → PsychologicalChat.streamChat()
         → PsychologicalSupportService.streamPsychologicalChat()
         → ChatClient (已注册 Tools)
              ├─ 模型决定不调用工具 → 直接流式输出文本
              └─ 模型决定调用工具 → Spring AI ToolCallback
                                   → AiSkillTools.xxx()
                                   → 既有 Service 层（只读）
                                   → 精简结果回灌模型
                                   → 模型基于结果流式输出文本
         → SSE message 事件 → 前端（零改动）
```

**关键设计**：工具调用发生在 `ChatClient` 内部，对上层 `Flux<String>` 链路透明。控制器、DTO、前端 SSE 解析全部无需改动。

### 6.2 与现有代码的衔接点

| 文件 | 改动 | 说明 |
|---|---|---|
| `config/ChatClientConfig.java` | 小改 | `.defaultTools(aiSkillTools)` 注册工具 |
| `AiService/AiSkillTools.java` | **新增** | 6 个 `@Tool` 方法，薄封装既有 Service |
| `AiService/PromptManage.java` | 小改 | 追加工具使用指引段落 |
| `application.yml` | 保持 | `tool-calling: enabled: true` 已就位 |
| `controller/PsychologicalChat.java` | **不改** | SSE 链路透明 |
| `PsychologicalSupportService.java` | **不改**（或仅日志增强） | 流式处理逻辑不变 |
| 前端 | **不改** | 一期后端消费模式 |

### 6.3 SSE 协议（一期保持不变）

一期工具调用结果融入文本回复，SSE 事件仍为 `message` / `done` / `error` 三种，前端 `chat.js:108-117` 的解析逻辑完全兼容。

二期如需在前端渲染"文章卡片""量表卡片"，再扩展 `tool_call` / `tool_result` 事件，并在前端新增事件分支（不在本期范围）。

### 6.4 权限模型

```
模型传入参数        服务端注入
   keyword  ──┐
   limit   ──┼──> AiSkillTools.searchArticles(keyword, limit)     → 公开，无用户上下文
              │
   days    ──┘
                  AiSkillTools.getEmotionTrend(days)              → 内部取 userId
                                                                   → 游客返回提示文案
```

**安全红线**：任何涉及用户数据的工具，其参数列表中**不出现 userId**。这是防止模型被诱导查询他人数据的结构性保证。

---

## 7. 技术风险与缓解

| 风险 | 等级 | 说明 | 缓解方案 |
|---|---|---|---|
| **DeepSeek-V3 经硅基流动是否支持 function calling** | **高** | OpenAI 兼容协议不等于完整支持 tool_calling；代理层可能不透传 `tools` 字段 | **开发前先做 PoC**：用 curl 直接请求 `https://api.siliconflow.cn/v1/chat/completions` 带 `tools` 参数，验证返回 `tool_calls`。若不支持，走降级方案（见下） |
| 模型不按预期调用工具（漏调/乱调） | 中 | 小模型对工具描述敏感度不一 | 优化 description 的触发条件；提示词中给出明确示例；设置单轮最多 1 次调用 |
| 工具返回污染回复（模型读出原始 JSON） | 中 | 模型可能把工具结果原文念出来 | 返回精简 DTO；提示词要求"基于结果自然语言作答，不要复述数据格式" |
| 工具调用增加首字节延迟 | 中 | 一次工具调用多一次 Service 查询 + 模型二次生成 | 工具查询加超时（≤ 3s）；只读服务命中缓存；首字节目标 ≤ 4s |
| 越权访问他人数据 | 高 | 若 userId 由模型传参则存在诱导风险 | 结构性隔离：userId 服务端注入，参数不含 userId；越权测试覆盖 |
| SSE 连接泄漏叠加 | 中 | 工具调用使单次请求时间变长 | 沿用现有 `onCancel` + 90s timeout；工具内查询独立超时 |

### 7.1 降级方案（若 PoC 不支持 function calling）

改为 **"意图标记 + 后端规则分发"**，不依赖模型 function calling：

1. 在系统提示词中约定：需要外部数据时，模型在回复中输出特殊标记，如 `[[TOOL:search_articles keyword=焦虑]]`
2. 后端在主循环前先让模型输出一段"决策文本"，用正则解析标记
3. 命中标记则后端调用对应工具，把结果作为上下文再次请求模型生成最终回复
4. 对前端同样透明

代价：多一次模型请求、延迟增加、可靠性略低；但完全可控，不依赖上游能力。

---

## 8. 非功能需求

| 类别 | 要求 |
|---|---|
| 性能 | 工具查询超时 ≤ 3s；单次工具调用后首字节 ≤ 4s；不降低现有对话体验 |
| 安全 | 用户数据工具强制服务端注入 userId；工具不返回敏感字段（邮箱、手机号、token）；不记录用户输入原文到日志 |
| 可靠性 | 工具失败不中断对话；降级为友好提示；单轮最多 1 次工具调用防止循环 |
| 兼容性 | 一期前端零改动；现有 47 项 E2E 测试全绿；游客/登录两条链路均不受影响 |
| 可观测 | 工具调用日志含工具名、耗时、成功标志、返回条数；无敏感信息 |
| 可维护 | 工具定义集中在一个 `AiSkillTools` 类；新增工具只需加方法 + 注册；不侵入业务 Service |

---

## 9. 实施计划

| 阶段 | 工作内容 | 产出 | 预估 |
|---|---|---|---|
| **0. PoC 验证** | curl 直连硅基流动验证 tool_calling 支持度 | PoC 结论 + 技术选型（原生 / 降级） | 0.5 天 |
| **1. 工具骨架** | 新增 `AiSkillTools`，实现 2 个只读工具（`search_articles`、`get_crisis_hotlines`），注册到 ChatClient | 可运行的最小闭环 | 1 天 |
| **2. 提示词协同** | `PromptManage` 追加工具使用指引；调试调用准确率 | 20 组对话评测记录 | 0.5 天 |
| **3. 工具补全** | 补齐其余 4 个工具（含 2 个需登录工具）及权限隔离 | 完整工具集 | 1 天 |
| **4. 测试验证** | 单元测试（工具方法）+ 集成测试（真实 DB/Redis）+ 47 项 E2E 回归 | 测试报告 | 1 天 |
| **5. 部署上线** | 打包 jar → 停服 → 上传 → 启服 → 公网验证 | 线上可用 | 0.5 天 |

**总计约 4.5 个工作日**（不含评审和缓冲）。

---

## 10. 验收标准

### 10.1 功能验收

- [ ] PoC 明确记录 DeepSeek-V3 + 硅基流动的 tool calling 支持结论
- [ ] 6 个工具全部注册成功，无启动时 Bean 冲突
- [ ] US-1 ~ US-5 五个核心用户故事逐条人工验证通过
- [ ] 模型主动调用工具时，回复中自然融入数据，不出现原始 JSON
- [ ] 模型在纯情绪倾诉场景**不调用**工具（验证 10 组，误调 ≤ 1）
- [ ] 游客触发个人数据工具时，得到"需登录"提示，无异常、无越权

### 10.2 安全验收

- [ ] 工具参数中无 userId（代码审查）
- [ ] 越权测试：用 A 用户 token 无法拿到 B 用户数据（工具层面结构性保证）
- [ ] 日志中无用户对话原文、无 token

### 10.3 回归验收

- [ ] `npm run build` 通过
- [ ] `mvnw -DskipTests package` 通过
- [ ] `bash e2e-test.sh <线上域名>` 47/47 通过
- [ ] 前端 git diff 为空（一期零改动）
- [ ] 公网实测：带工具调用的对话 SSE 流 `message` + `done` 齐全、0 error

---

## 11. 附录 A：工具定义示例（伪代码）

```java
@Component
public class AiSkillTools {

    @Resource private KnowledgeService knowledgeService;
    @Resource private AssessmentService assessmentService;
    @Resource private EmotionService emotionService;

    @Tool(description = "按关键词检索站内心理健康科普文章，返回标题、摘要和文章ID。"
            + "当用户询问某类心理问题的知识、科普或文章时使用。")
    public List<ArticleBrief> searchArticles(
            @ToolParam(description = "检索关键词，如'焦虑'、'失眠'") String keyword,
            @ToolParam(description = "返回条数，最大5") int limit) {
        int size = Math.max(1, Math.min(limit, 5));
        Map<String, Object> page = knowledgeService.articles(null, 1, size, null, null, keyword, null);
        // 裁剪成精简 DTO，禁止把正文塞进返回
        return toBriefs(page);
    }

    @Tool(description = "查询当前用户最近N天的情绪打卡趋势和平均分。"
            + "仅当用户询问自己的情绪状况时使用；未登录时返回登录提示。")
    public String getEmotionTrend(
            @ToolParam(description = "查询天数，最大30") int days) {
        Long userId = currentUserIdOrNull();   // 服务端注入，不由模型传参
        if (userId == null) return "该能力需要登录后可查看你的个人记录";
        int safeDays = Math.max(1, Math.min(days, 30));
        Map<String, Object> trend = emotionService.trend(userId, safeDays);
        return compactSummary(trend);          // 精简为自然语言友好的结构
    }

    @Tool(description = "获取心理援助热线列表。当用户表达危机信号、自伤念头或明确求助时使用。")
    public String getCrisisHotlines() {
        return "全国心理援助热线 12356；希望24热线 400-161-9995；"
             + "教育部华中师大心理热线 4009678920；北京心理危机干预中心 010-82951332";
    }
}
```

注册（在 `ChatClientConfig` 中注入 `AiSkillTools`）：

```java
@Bean("open-ai")
public ChatClient openAiChatClient(OpenAiChatModel model, AiSkillTools tools) {
    return ChatClient.builder(model)
        .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory()).build())
        .defaultSystem("你是一个专业的心理疏导师……")
        .defaultTools(tools)          // ← 一期唯一新增的注册点
        .build();
}
```

---

## 12. 附录 B：需在评审中确认的问题

1. **模型选型**：DeepSeek-V3 是否确为最优？硅基流动平台上是否有 tool calling 支持更好的模型（如 Qwen、GLM）可供备选？
2. **工具粒度**：`recommend_scale` 是返回量表目录让模型挑，还是后端硬编码"症状→量表"映射？前者灵活但依赖模型判断，后者准确但不智能。
3. **危机热线**：一期用静态文案即可，还是需要考虑地区差异（接入定位/省市热线）？
4. **二期排期**：SSE `tool_call` 事件 + 前端卡片渲染是否纳入近期规划？若确定要做，一期设计需预留事件结构。
5. **多工具编排**：一期限制单轮 1 次调用，若用户同时问"我情绪怎么样，推荐篇文章"，需要两次工具调用，是否接受"分两轮回答"？

---

**报告结束。等待评审后进入 PoC 阶段。**
