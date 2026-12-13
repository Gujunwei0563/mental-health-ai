# 心理健康教育 AI 助手 — 安全审计与 Bug 修复报告

- **审计与修复时间**：2026-12-13
- **涉及范围**：后端 `ai-spingboot`（Spring Boot 3 / Spring Security / Spring AI / MyBatis-Plus / Redis）、前端 `mental_health_vue`（Vue 3 / Vite / Element Plus / Pinia）、部署配置 `ai-spingboot/deploy`
- **构建与测试状态**：
  - 后端单元测试（`.\mvnw.cmd test`）：**46 个测试全部通过**（0 失败、0 错误、0 跳过）
  - 前端生产构建（`npm run build` / `vite build`）：**构建成功**（耗时 786ms）

---

## 一、改动文件清单

### 1.1 后端修改与新增（24 个文件）

| 类别 | 文件路径 | 核心改动摘要 |
| --- | --- | --- |
| 安全配置 | `ai-spingboot/src/main/java/org/example/aispingboot/config/SecurityConfig.java` | `isPublicPATH` 区分 HTTP Method；CORS 允许源支持通过配置注入 |
| 鉴权过滤 | `ai-spingboot/src/main/java/org/example/aispingboot/util/JwtAuthticationFilter.java` | Redis 故障改为 Fail-Closed；用户不存在时安全拦截而不抛 500 |
| 异常响应 | `ai-spingboot/src/main/java/org/example/aispingboot/util/ResponseUtil.java` | `ResultCode.SYSTEM_ERROR` 映射 HTTP 503 状态码 |
| 科普鉴权 | `ai-spingboot/src/main/java/org/example/aispingboot/controller/KnowledgeController.java` | 公开接口可选解析用户时增加 Redis Token 有效性与账号状态校验 |
| 缓存限流 | `ai-spingboot/src/main/java/org/example/aispingboot/service/CacheService.java` | 登录失败改用原子 `increment` + 强制 TTL 防永久锁定；统一 `Asia/Shanghai` 时区；新增按 IP 每日限流 |
| 用户服务 | `ai-spingboot/src/main/java/org/example/aispingboot/service/UserService.java` | 登录支持用户名/邮箱/手机号及 `uid` 维度的防绕过限速；资料修改校验邮箱与手机号唯一性；设置更新捕获并发插入冲突 |
| 资料 DTO | `ai-spingboot/src/main/java/org/example/aispingboot/DTO/command/ProfileUpdateCommandDTO.java` | 补充手机号格式 `@Pattern` 校验 |
| 实体转换 | `ai-spingboot/src/main/java/org/example/aispingboot/service/convert/UserConvert.java` | 注册初始化默认 `consultationMode`、`reminder`、`anonymous` |
| 游客对话 | `ai-spingboot/src/main/java/org/example/aispingboot/controller/GuestChat.java` | 优先信任 Nginx `X-Real-IP` 防伪造；增加单 IP 每日总额度与超限回滚；移除每片 50ms 人工延迟 |
| 心理对话 | `ai-spingboot/src/main/java/org/example/aispingboot/controller/PsychologicalChat.java` | 尊重 `user_settings.crisis_auto_detect` 偏好；移除每片 50ms 人工延迟 |
| 危机检测 | `ai-spingboot/src/main/java/org/example/aispingboot/AiService/PromptManage.java` | 修复 `isCrisis` 中否定词直接跳过整句危机检测的绕过缺陷 |
| 对话洞察 | `ai-spingboot/src/main/java/org/example/aispingboot/AiService/ConversationInsightService.java` | 修复 `riskOf` 中否定词直接返回 `LOW` 的漏报缺陷 |
| AI 支持 | `ai-spingboot/src/main/java/org/example/aispingboot/AiService/PsychologicalSupportService.java` | 为游客内存 `ChatMemory` 增加 LRU 上限淘汰（300 会话）防 OOM；尊重用户 `memory_enabled` 设置 |
| 消息实体 | `ai-spingboot/src/main/java/org/example/aispingboot/entity/ConsultationMessage.java` | `feedback` 字段增加 `updateStrategy = FieldStrategy.ALWAYS` 允许传 `null` 取消 |
| 消息 DTO | `ai-spingboot/src/main/java/org/example/aispingboot/DTO/response/ConsultationMessageResponseDTO.java` | 新增 `feedback` 字段 |
| 消息服务 | `ai-spingboot/src/main/java/org/example/aispingboot/service/ConsultationMessageService.java` | `convertToResponseDTO` 赋值并返回 `feedback` |
| 测评 DTO | `ai-spingboot/src/main/java/org/example/aispingboot/DTO/command/AssessmentSubmitCommandDTO.java` | 移除冗余客户端 `score` 的 `@NotNull` 约束 |
| 情绪服务 | `ai-spingboot/src/main/java/org/example/aispingboot/service/EmotionService.java` | 趋势与连续天数计算统一采用 `CacheService.BIZ_ZONE`（`Asia/Shanghai`） |
| 知识服务 | `ai-spingboot/src/main/java/org/example/aispingboot/service/KnowledgeService.java` | 收藏列表保持收藏时间倒序；文章详情自动兼容转换历史 HTML 正文为 Markdown |
| 应用配置 | `ai-spingboot/src/main/resources/application.yml` | 新增 `app.cors.allowed-origin-patterns` 配置项 |
| 部署配置 | `ai-spingboot/deploy/redis-small.conf` | 调整为 `maxmemory 64mb` 与 `noeviction` 策略 |
| 部署配置 | `ai-spingboot/deploy/mental-health.service` | 补充 `-Duser.timezone=Asia/Shanghai`，运行用户由 `root` 改为 `mentalhealth` |
| 单元测试 | `ai-spingboot/src/test/java/org/example/aispingboot/AiService/PromptManageTest.java` | 增加复合句否定词 + 危机词测试用例 |
| 单元测试 | `ai-spingboot/src/test/java/org/example/aispingboot/AiService/ConversationInsightServiceTest.java` | 增加复合句否定词 + 高危词测试用例 |
| 单元测试（新增） | `ai-spingboot/src/test/java/org/example/aispingboot/SecurityAndServiceFixesTest.java` | 新增公开接口 Method 校验、登录限速原子自增、消息反馈读写测试 |

### 1.2 前端修改与新增（9 个文件）

| 类别 | 文件路径 | 核心改动摘要 |
| --- | --- | --- |
| 登录注册 API | `mental_health_vue/src/api/auth.js` | 手机号注册回传 `phone` 字段；邮箱含特殊字符时追加短哈希防用户名冲突 |
| 对话 API | `mental_health_vue/src/api/chat.js` | `adaptMessage` 保留 `feedback` 字段用于刷新回显 |
| 登录视图 | `mental_health_vue/src/views/Login.vue` | 注册表单补充手机号/邮箱格式校验；`safeRedirect` 拦截 `//` 协议相对跳转 |
| 文章详情 | `mental_health_vue/src/views/KnowledgeDetail.vue` | 滚动监听绑定到 `.detail` 容器修复 0% 进度条；使用 `await nextTick()` 替换 `setTimeout` 注入目录锚点 |
| 测评详情 | `mental_health_vue/src/views/AssessmentDetail.vue` | 提交作答安全处理非数字选项，避免产生 `NaN` |
| 主题工具（新增） | `mental_health_vue/src/utils/theme.js` | 实现 `applyTheme`（支持 `light` / `dark` / `system`） |
| 应用入口 | `mental_health_vue/src/main.js` | 引入 Element Plus 暗色 CSS 变量并在启动时应用已保存主题 |
| 用户 Store | `mental_health_vue/src/stores/user.js` | 拉取/更新/重置设置时同步应用主题 |
| 全局样式 | `mental_health_vue/src/styles/global.scss` | 增加 `html.dark` 暗色主题基础适配样式 |

---

## 二、安全问题详情与修复说明

### 2.1 【高危】游客限流可被请求头伪造绕过，且存在 JVM 内存耗尽风险
- **原问题**：
  1. Nginx 反代使用 `X-Forwarded-For $proxy_add_x_forwarded_for` 追加真实 IP，而 `GuestChat.rateKey()` 取 `X-Forwarded-For` 逗号分隔第一段，攻击者可通过自带伪造请求头并更换 `guestId` 绕过每日 5 次限额。
  2. 游客记忆 `conversation_guest_<guestId>` 存放在 JVM 内存 `MessageWindowChatMemory` 中且无淘汰上限，低内存实例（`-Xmx192m` / `-Xmx512m`）面临 OOM 风险。
- **修复方案**：
  - `GuestChat.clientIp()` 改为优先读取 Nginx `X-Real-IP`（由反代直接设为 `$remote_addr`），回退 `HttpServletRequest.getRemoteAddr()`；
  - 新增单 IP 每日总次数限制（`IP_DAILY_QUOTA = 15`），并将预检+自增合并为原子扣减，超限立即回滚；
  - `PsychologicalSupportService` 新增 `guestMemoryLru`（上限 300 个游客会话），超出后自动调用 `chatMemory.clear(...)` 释放旧会话记忆。

### 2.2 【高危】危机识别“否定词优先放行”导致高危信号漏报
- **原问题**：`PromptManage.isCrisis()` 与 `ConversationInsightService.riskOf()` 均先判断 `msg.contains(neg)`，命中 `"不想死"`、`"别死"` 等词后直接返回非危机/低危，导致包含否定词的复合自伤表达无法触发热线与高危预警。
- **修复方案**：改为先将否定短语从临时副本中剥离，再对剩余文本匹配高/中危关键词。既保证“我不想死，我想好好活着”不误判，又确保“我不想死，但我准备割腕/跳楼”稳定触发危机应对。

### 2.3 【中危】Redis 故障鉴权 Fail-Open 与 LRU 淘汰认证凭证
- **原问题**：
  1. `JwtAuthticationFilter` 在捕获 `DataAccessException` 时设置 `tokenValid = true`，Redis 故障会导致已登出的旧 JWT 在有效期内恢复可用；且当解析到不存在的用户时 `userService.getUserById()` 抛出 `BusinessException`，在过滤器阶段会引起 500。
  2. `deploy/redis-small.conf` 配置 `maxmemory 32mb` + `allkeys-lru`，缓存满时会淘汰已登录用户的 `auth:token:*` 与 `auth:refresh:*`。
- **修复方案**：
  - Redis 异常时过滤器直接返回 503（`ResultCode.SYSTEM_ERROR`），不再降级放行；用户查询异常捕获后按无权限处理；
  - `redis-small.conf` 调整为 `maxmemory 64mb` 与 `noeviction`。

### 2.4 【中危】公开接口缺少 HTTP Method 约束与已注销 Token 写浏览历史
- **原问题**：
  1. `SecurityConfig.isPublicPATH()` 未校检请求方法；
  2. `KnowledgeController.currentUserIdOrNull()` 仅校验 JWT 签名而未核对 Redis 登录态与用户状态，已登出或被封禁 Token 仍可写入 `knowledge_view_history` 并查询个人收藏状态。
- **修复方案**：`isPublicPATH(method, uri)` 严格按 `GET` / `POST` 划分公开路径；`currentUserIdOrNull()` 补充 `cacheService.isTokenValid(token)` 与 `UserStatus.NORMAL` 校验。

### 2.5 【中危】登录失败限速绕过与永久锁定缺陷
- **原问题**：
  1. 登录同时支持用户名与邮箱，但限速仅按输入字符串原样做哈希，切换大小写或用户名/邮箱即可绕过 5 次锁定；
  2. `CacheService.recordLoginFailure()` 先 `get` 再 `increment`，临界过期或并发时会导致 Redis 生成无 TTL 的永久锁定键。
- **修复方案**：限速键统一 `trim().toLowerCase()`，登录成功或失败同时关联 `uid:<userId>`；`recordLoginFailure()` 改用原子 `increment` 并在首条计数或发现 `ttl < 0` 时强制写入 15 分钟过期时间。

### 2.6 【中危】个人资料修改未校验邮箱/手机号唯一性及格式
- **原问题**：`UserService.updateProfile()` 直接覆盖写入 `email` 与 `phone`，未做唯一性查重及手机号正则校验，可能导致 `DuplicateKeyException`（500）或同邮箱多账号冲突导致无法邮箱登录。
- **修复方案**：更新前排除当前 `userId` 进行数据库查重，空手机号置 `null`，并在 `ProfileUpdateCommandDTO` 增加手机号 `@Pattern` 校验。

### 2.7 【低/中危】部署与配置安全加固
- **原问题**：`mental-health.service` 使用 `User=root` 运行；`SecurityConfig` 硬编码 `allowedOriginPatterns("*")` + `allowCredentials(true)`。
- **修复方案**：服务运行用户改为非特权账户 `mentalhealth`；CORS 改为配置项 `app.cors.allowed-origin-patterns`，默认仅放行本地开发端口，线上可通过环境变量 `CORS_ALLOWED_ORIGINS` 控制。

---

## 三、功能与逻辑 Bug 修复说明

1. **消息点赞/点踩取消失效与刷新状态丢失**：为 `ConsultationMessage.feedback` 增加 `@TableField(value = "feedback", updateStrategy = FieldStrategy.ALWAYS)` 使 `null` 能够真正更新至数据库；并在 `ConsultationMessageResponseDTO`、`ConsultationMessageService.convertToResponseDTO()` 及前端 `adaptMessage()` 中补齐 `feedback`。
2. **知识科普 HTML/Markdown 混用与阅读进度条失效**：
   - `KnowledgeService.detail()` 新增 `normalizeContentToMarkdown()`，当数据库文章正文以 `<` 开头时自动将块级 HTML 标签转为 Markdown，解决前端 `escapeHtml` 转义输出源码标签及目录提取失效的问题；
   - `KnowledgeDetail.vue` 改用 `.detail` 容器监听滚动修复进度条常驻 `0%` 的问题，并用 `await nextTick()` 确保目录锚点可靠注入；
   - `KnowledgeService.favorites()` 修复 `selectBatchIds` 打乱收藏时间倒序的问题。
3. **注册账号映射冲突**：`auth.js` 对手机号注册补全 `phone` 字段及 `u_<phone>` 用户名，后端 `UserService.login()` 同步支持按 `phone` 登录；含特殊字符的邮箱注册附加 FNV-1a 短哈希防 `a.b@qq.com` 与 `a_b@qq.com` 碰撞。
4. **用户设置与主题未生效**：
   - 前端新增 `src/utils/theme.js` 与 `html.dark` 样式规则，使个人中心的“浅色 / 深色 / 跟随系统”设置真正生效；
   - 后端 `PsychologicalSupportService` 与 `PsychologicalChat` 接入用户的 `memoryEnabled` 和 `crisisAutoDetect` 开关。
5. **跨日时区偏差**：`EmotionService` 与 `CacheService` 全部显式使用 `Asia/Shanghai` 时区，服务启动脚本补充 `-Duser.timezone=Asia/Shanghai`，消除 UTC 服务器每日 00:00–08:00 跨天误差。
6. **流式输出人工延迟与测评提交边界**：
   - 移除 `GuestChat` 与 `PsychologicalChat` 中每片 `.delayElements(Duration.ofMillis(50))`，消除长文本输出被人为拖慢数秒的问题；
   - 移除 `AssessmentSubmitCommandDTO.Answer.score` 的 `@NotNull` 强制校验并在 `AssessmentDetail.vue` 规避 `NaN`。

---

## 四、验证与上线注意事项

### 4.1 自动化验证结果
- **前端构建**：`cd mental_health_vue && npm run build`
  - 结果：`vite v8.3.0` 构建成功（1711 modules transformed，产物输出至 `mental_health_vue/dist`）。
- **后端单元测试**：`cd ai-spingboot && .\mvnw.cmd test`
  - 结果：**Tests run: 46, Failures: 0, Errors: 0, Skipped: 0 (`BUILD SUCCESS`)**
  - 覆盖：`AiSkillToolsTest` (12)、`ConversationInsightServiceTest` (15)、`PromptManageTest` (14)、`AiSpingbootApplicationTests` (2)、`SecurityAndServiceFixesTest` (3)。

### 4.2 线上部署前检查清单
1. **创建非特权系统用户**：由于 `ai-spingboot/deploy/mental-health.service` 已将运行用户调整为 `mentalhealth`，部署新 unit 文件前需在服务器执行：
   ```bash
   useradd -r -s /sbin/nologin mentalhealth
   chown -R mentalhealth:mentalhealth /opt/app /etc/mental-health
   chmod 600 /etc/mental-health/app.env
   ```
2. **确认数据库表列**：请确认线上 `consultation_message` 表已包含 `feedback` 列，以及 `user` 表的 `role_label`、`identity`、`consultation_mode`、`reminder`、`anonymous` 列与实体定义一致。
3. **环境变量确认**：若前后端非同域部署（未走 Nginx `/api/` 反代），请在服务器 `/etc/mental-health/app.env` 中配置 `CORS_ALLOWED_ORIGINS=https://你的前端域名`。
4. **Redis 配置生效**：将更新后的 `redis-small.conf` 同步到服务器并重启 Redis，使 `maxmemory 64mb` 与 `noeviction` 生效。
