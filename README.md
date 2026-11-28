# 心晴 · 心理健康教育 AI 助手

面向大学生群体的心理健康陪伴平台。AI 对话咨询为核心，配套心理测评、情绪打卡、知识科普与危机干预，前后端分离架构。

## 功能模块

| 模块 | 功能 |
|---|---|
| AI 心理咨询 | SSE 流式对话、多轮会话记忆、会话管理（重命名/置顶/删除/清空）、消息点赞反馈 |
| 心理测评 | 量表分类浏览、测评作答提交、历史记录查看 |
| 情绪打卡 | 每日心情记录与追踪 |
| 知识科普 | 心理健康文章、分类导航、热门关键词、浏览历史、收藏 |
| 危机干预 | 对话风险信号检测、心理援助热线入口 |
| 个人中心 | 数据仪表盘、资料编辑、偏好设置、匿名模式、数据一键清空 |
| 用户认证 | 注册/登录、JWT 短时效令牌 + refresh token 静默续期、登出双令牌失效 |

## 项目亮点

1. **AI 流式对话**：基于 Spring AI + SSE（Server-Sent Events）实现逐字实时输出，对话记忆按「用户 + 会话」隔离，杜绝跨用户上下文污染。
2. **完整认证安全体系**：
   - JWT access token + 不透明 refresh token 轮换机制，过期自动静默续期
   - Redis token 生命周期管理，令牌仅以 SHA-256 摘要作为 key 存储，凭证不落盘
   - 登录失败限速（5 次锁定 15 分钟）、注册强制普通用户角色、会话级 IDOR 防护
3. **缓存工程化**：互斥锁防缓存击穿、TTL 随机抖动防雪崩、类型安全反序列化、Redis 故障降级保可用。
4. **12-factor 配置管理**：所有密钥通过环境变量注入（`DB_PASSWORD` / `AI_API_KEY` / `JWT_SECRET`），代码仓库零密钥，提供 `.env.example` 模板。
5. **前后端契约统一**：统一错误码字典、统一响应结构 `{code, msg, data}`、Axios 拦截器自动处理 401 续期重放。
6. **低资源可部署**：附带 1核1G 服务器调优配置（JVM SerialGC + MySQL/Redis 内存压缩），个人项目也能低成本上线。

## 技术栈

### 后端（ai-spingboot/）

- **框架**：Spring Boot 3.5 + Spring Security
- **AI**：Spring AI 1.0（OpenAI 兼容协议，接入 SiliconFlow DeepSeek-V3）
- **ORM**：MyBatis-Plus 3.5
- **数据库**：MySQL 8 + Redis 7（Lettuce 连接池）
- **认证**：java-jwt（HMAC256 + audience/jti claim 校验）
- **构建**：Maven，JDK 17

### 前端（mental_health_vue/）

- **框架**：Vue 3（Composition API）+ Vite 8
- **状态管理**：Pinia
- **UI**：Element Plus
- **请求**：Axios（拦截器链：令牌附加 → 错误码映射 → 静默续期重放）+ 原生 fetch SSE 流解析
- **样式**：SCSS 设计变量系统

## 快速开始

### 环境要求

- JDK 17+、Node.js 18+、MySQL 8、Redis 7

### 后端

```bash
cd ai-spingboot
cp .env.example .env        # 填入真实密钥
# 导入数据库
mysql -u root -p < src/main/resources/static/mental_health_assistant.sql
./mvnw spring-boot:run       # 默认 8080 端口
```

### 前端

```bash
cd mental_health_vue
npm install
npm run dev                   # 默认 5173，已配置 /api 代理到 8080
```

### 部署

- **完整部署说明书**：[DEPLOYMENT-GUIDE.md](./DEPLOYMENT-GUIDE.md) — 架构、环境、密钥管理、全流程命令、7 个排障实录、验收清单、运维手册、已知限制
- **精简部署清单**：`ai-spingboot/deploy/README.md`

上述文档基于 openEuler 24.03 虚拟机 + Cloudflare 公网隧道的真实部署过程编写（2026-11-28 端到端验收通过），包含 DNS 修复、MySQL 8 配置注意项、Nginx 反向代理、systemd 密钥注入与 SSE 排障。

## 目录结构

```
pro/
├── ai-spingboot/            # Spring Boot 后端
│   ├── src/main/java/       # controller / service / mapper / config / util
│   ├── src/main/resources/  # application.yml（占位符配置）
│   ├── deploy/              # 部署脚本与低内存调优配置
│   └── .env.example         # 环境变量模板
└── mental_health_vue/       # Vue3 前端
    ├── src/api/             # axios 封装 + SSE 解析 + 错误码字典
    ├── src/stores/          # Pinia（user / chat）
    ├── src/views/           # 对话 / 测评 / 情绪 / 知识 / 个人中心
    └── deploy/              # Nginx 配置
```

## 已知限制

- AI 对话依赖 SiliconFlow API 余额，账户欠费时接口返回友好错误提示（SSE error 事件）。
- 情绪分析、风险等级等洞察数据当前为结构化默认值，待接入真实分析模型。
