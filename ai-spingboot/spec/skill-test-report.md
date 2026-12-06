# 心晴 Skill（AI 工具调用）功能 — 测试结果报告

| 项 | 内容 |
|---|---|
| 测试日期 | 2026-12-06 |
| 测试范围 | 阶段 1~5 全部：工具实现、ToolContext 打通、提示词协同、测试验证、部署上线 |
| 模型 | deepseek-ai/DeepSeek-V3（硅基流动） |
| 环境 | 本地 Windows（JDK 17 + MySQL 8 + Redis 7）+ 虚拟机公网环境 |

---

## 一、总体结论

| 测试层级 | 结果 |
|---|---|
| 单元测试 | **28/28 通过** |
| 本地集成测试（真实 AI + 真实 DB/Redis） | **28/28 通过** |
| 本地 E2E 回归 | **47/47 通过** |
| 公网 E2E 回归 | **47/47 通过** |
| 公网 Skill 功能验证 | **3/3 通过** |

**功能已上线可用。**

---

## 二、单元测试（28 项）

| 测试类 | 项数 | 覆盖内容 |
|---|---|---|
| `AiSkillToolsTest` | 12 | 返回裁剪（不泄漏 id/cover/长文本）、参数边界收敛、游客权限隔离（不触碰底层 Service）、异常吞掉不中断对话、返回类型不得为 Object |
| `PromptManageTest` | 14 | 危机识别与误判防护、四个热线号码必现、个人数据意图识别、单一 system 消息约束、禁止链接与编造 |
| `AiSpingbootApplicationTests` | 2 | 模式回退、sessionId 解析（既有测试，已适配新行为） |

---

## 三、本地集成测试（28 项）

脚本：`scripts/skill-integration-test.py`
结果：`scripts/integration-result.txt`（运行后生成）

运行前需启动本地后端并让日志输出到 `/tmp/backend.log`：

```bash
cd ai-spingboot
set -a && source .env && set +a
java -jar target/ai-spingboot-0.0.1-SNAPSHOT.jar > /tmp/backend.log 2>&1 &
cd ..
python scripts/skill-integration-test.py
```

若后端日志路径不同，用 `BACKEND_LOG=/你的/路径 python scripts/skill-integration-test.py` 指定。
脚本默认测 `http://127.0.0.1:8080`，改 `BASE` 常量可测公网域名。

| 场景 | 结果 | 关键验证点 |
|---|---|---|
| 准备：注册/登录/5 天打卡/提交测评 | ✅ 4/4 | 测试数据就绪 |
| T1 公开工具 `search_articles` | ✅ 6/6 | 模型真实调用、引用真实文章《睡眠质量与心理健康》、**无 markdown 链接**、**无 UUID 泄漏** |
| T2 个人工具 `get_emotion_trend` | ✅ 3/3 | 模型真实调用、日志确认拿到 `checkinDays=5` 真实数据 |
| T3 个人工具 `get_assessment_history` | ✅ 2/2 | 模型真实调用 |
| T4 危机场景 | ✅ 2/2 | **四个热线号码全部出现**（代码级确定性保障） |
| T5 负样本（纯倾诉） | ✅ 2/2 | **0 次工具调用**，未误调 |
| T6 游客链路 | ✅ 5/5 | SSE 正常、**未泄漏个人数据**、公开工具可用 |
| T7 越权防护 | ✅ 3/3 | 他人会话被拒、第二账号只看到自己的数据 |

---

## 四、E2E 回归（47 项）

| 环境 | 结果 |
|---|---|
| 本地 `http://127.0.0.1:8080` | 47/47 通过 |
| 公网 `https://bite-loops-starts-crop.trycloudflare.com` | 47/47 通过 |

覆盖 11 类流程：公开接口、游客限流、注册登录、个人数据、情绪打卡、测评全流程、知识科普+收藏、登录用户 SSE、token 刷新、越权防护、退出登录。

---

## 五、公网 Skill 功能验证

| 场景 | 回复摘要 | 验证结果 |
|---|---|---|
| 科普检索 | 「我找到了一篇关于睡眠的科普文章，标题是《睡眠质量与心理健康》…」 | ✅ 引用真实文章、无假链接 |
| 个人情绪数据 | 「看起来你最近7天还没有进行情绪打卡记录呢…」 | ✅ 工具返回真实数据（新账号无打卡），未编造 |
| 危机热线 | 完整给出 12356 / 400-161-9995 / 4009678920 / 010-82951332 | ✅ 四个号码齐全 |

---

## 六、过程中发现并修复的问题

| # | 问题 | 影响 | 修复 |
|---|---|---|---|
| 1 | 工具方法返回 `Object` 被 Spring AI 判定为「函数式类型」而**静默忽略** | 2 个个人数据工具根本没注册 | 改为具体 record 返回类型 |
| 2 | 请求里出现**两个 system 消息**（`defaultSystem` + Prompt 里的） | 模型**完全停止调用工具** | 移除 `ChatClientConfig.defaultSystem` |
| 3 | `MessageChatMemoryAdvisor` 把历史插到 system 之前，**system 不在最前** | 同上，模型停止调用工具 | 改为手工组装消息：system → 历史 → 本轮用户 |
| 4 | 用户消息被重复写入记忆（手动 add + Advisor 各存一次） | 每轮占 4 条而非 2 条，30 条窗口只够约 7 轮 | 改为成对写入，每轮 2 条 |
| 5 | 长对话中模型不再调用个人数据工具 | 测评记录查询 0/3 触发 | 增加本轮意图提示（追加到同一 system 消息） |
| 6 | 危机场景模型不总调用热线工具（1/3） | 号码可能来自模型记忆而非权威数据 | 危机关键词命中时**由代码注入权威热线**，不依赖工具调用 |

---

## 七、已知限制与后续建议

1. **工具调用由模型自主决定，非 100% 可靠**。实测单轮触发率良好，但长对话中会下降。个人数据意图已加代码级提示兜底；如需更强保证，可对明确意图使用 `tool_choice=required` 强制。
2. **`get_article_summary` 未实现**。站内文章 ID 是 UUID，若暴露给模型会诱发拼假链接（PoC 已复现），而 `search_articles` 已返回摘要，该工具属冗余。一期共 **5 个工具**。
3. **工具调用增加首字节延迟**。实测工具链路总耗时 7~15s（决策轮 + 工具执行 + 二次生成），高于纯对话。
4. **`recommend_scale` 关键词未命中时回退到全量目录**，模型可能推荐相关性较弱的量表。
5. **危机关键词为简单包含匹配**，存在误判可能（如「我不想死」已做排除）。误判后果是回复中多出热线信息，安全性可接受。

---

## 八、交付物清单

| 文件 | 说明 |
|---|---|
| `ai-spingboot/src/main/java/.../AiService/AiSkillTools.java` | 新增，5 个工具 |
| `ai-spingboot/src/main/java/.../common/CrisisHotlines.java` | 新增，热线单一数据源 |
| `ai-spingboot/src/main/java/.../config/ChatClientConfig.java` | 改，注册工具、移除 defaultSystem 与记忆 Advisor |
| `ai-spingboot/src/main/java/.../AiService/PsychologicalSupportService.java` | 改，手工组装消息 + ToolContext 注入 |
| `ai-spingboot/src/main/java/.../AiService/PromptManage.java` | 改，工具指引 + 危机兜底 + 意图提示 |
| `ai-spingboot/src/main/java/.../controller/CrisisController.java` | 改，共用热线常量 |
| `ai-spingboot/src/test/java/.../AiService/AiSkillToolsTest.java` | 新增，12 项 |
| `ai-spingboot/src/test/java/.../AiService/PromptManageTest.java` | 新增，14 项 |
| `scripts/skill-integration-test.py` | 集成测试脚本（可复用） |
| `scripts/skill-tool-calling-poc.py` | function calling 可行性 PoC 脚本 |

**说明**：本报告编写于 Skill 功能上线时（2026-12-06）。此后又上线了「情绪洞察与安全评估实时化」，相关代码见 `ConversationInsightService.java`，测试见 `ConversationInsightServiceTest.java`（14 项），公网实测结果记录在项目工作日志中。

**前端零改动，数据库零改动**（指 Skill 功能本身；后续的洞察功能改了前端文案）。
