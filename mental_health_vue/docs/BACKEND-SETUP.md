# 心晴 · 后端接入清单（前后端打通速查）

> 版本：`v1` ｜ 更新时间：2026-11-16 ｜ 依据：前端实际代码（`src/api/**`、`vite.config.js`）与 [API.md](./API.md) 契约
>
> 本文回答一个问题：**后端从零到与前端打通，需要准备什么。** 实现细节见 [BACKEND.md](./BACKEND.md)，建表见 [schema.sql](./schema.sql)。

---

## 目录

- [1. 网络约定](#1-网络约定)
- [2. 环境变量](#2-环境变量)
- [3. application.yml](#3-applicationyml)
- [4. 必须实现的配置类](#4-必须实现的配置类)
- [5. 统一响应信封（硬性契约）](#5-统一响应信封硬性契约)
- [6. 认证与错误码语义](#6-认证与错误码语义)
- [7. SSE 流式接口](#7-sse-流式接口)
- [8. 数据格式约定](#8-数据格式约定)
- [9. 接口清单（前端已实际调用）](#9-接口清单前端已实际调用)
- [10. 中间件与依赖](#10-中间件与依赖)
- [11. 联调打通顺序与常见坑](#11-联调打通顺序与常见坑)

---

## 1. 网络约定

| 项 | 值 | 依据 |
| --- | --- | --- |
| 后端端口 | **8080**（`server.port`） | `vite.config.js` 代理 target 写死 `http://localhost:8080` |
| 路径前缀 | **完整保留 `/api/v1`** | Vite 代理 `changeOrigin: true` 且未开 `rewrite`，后端必须响应 `/api/v1/auth/login` 这样的全路径 |
| 推荐做法 | `server.servlet.context-path: /api/v1`，Controller 只写 `/auth` | 与 API.md 1.1 Base URL 对齐 |
| CORS | 开发环境**不需要** | 走 Vite 代理（5173 → 8080）是同源请求；仅生产前后端分域部署时配置 |
| 前端 dev server | `localhost:5173` | 调试前端的浏览器应打开 5173，不是 8080 |

---

## 2. 环境变量

启动前必须注入，**绝不入 git**：

```bash
# 联调必需
DB_USER=root                          # MySQL 账号
DB_PASS=******                        # MySQL 密码
JWT_SECRET=<≥32字节随机串>             # openssl rand -base64 32 生成
REDIS_HOST=127.0.0.1                  # 有默认值，可不注入
REDIS_PASS=

# 功能模块用到才配（联调初期可跳过）
MAIL_HOST=smtp.xxx.com
MAIL_USER=xxx@xxx.com
MAIL_PASS=xxxxx
OSS_AK= / OSS_SK= / OSS_ENDPOINT= / OSS_BUCKET=
VOD_AK= / VOD_SK= / VOD_CALLBACK=
```

---

## 3. application.yml

```yaml
server:
  port: 8080                   # 前端 vite 代理 target 写死 8080，改端口需同步 vite.config.js
  servlet:
    context-path: /api/v1      # 路径必须带 /api/v1
  compression:
    enabled: true

spring:
  threads:
    virtual:
      enabled: true            # Boot 4 + Java 21：导出/发信等 IO 任务用虚拟线程
  mvc:
    async:
      request-timeout: 300000  # ★ SSE 必需：Tomcat 默认 30s 会掐断长回复
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/mental_health_ai?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
    username: ${DB_USER}
    password: ${DB_PASS}
    hikari:
      maximum-pool-size: 20
      connection-timeout: 3000
  data:
    redis:
      host: ${REDIS_HOST:127.0.0.1}
      password: ${REDIS_PASS:}
  servlet:
    multipart:
      enabled: true
      max-file-size: 10MB      # 图片简单上传上限；视频走 VOD 直传
      max-request-size: 12MB
  mail:                        # 发邮件功能；联调初期可不配
    host: ${MAIL_HOST}
    port: 465
    username: ${MAIL_USER}
    password: ${MAIL_PASS}
    properties:
      mail.smtp.auth: true
      mail.smtp.ssl.enable: true
      mail.smtp.connectiontimeout: 5000
      mail.smtp.timeout: 10000
      mail.smtp.writetimeout: 10000

mybatis-plus:
  mapper-locations: classpath*:/mapper/**/*.xml
  configuration:
    map-underscore-to-camel-case: true
  global-config:
    banner: false
    db-config:
      id-type: input           # 主键为带前缀业务字符串（sess-1001），服务层生成，禁用雪花

sa-token:
  token-name: Authorization    # 前端发 "Bearer {token}"
  token-prefix: Bearer
  is-read-header: true
  is-read-cookie: false
  timeout: 7200                # 2h，对齐契约 expiresIn=7200
  active-timeout: -1
  is-concurrent: true          # 同一账号多端并存
  is-share: false              # 每次 login 新 token，配合 refresh 轮换
  is-log: false
  jwt:
    secret-key: ${JWT_SECRET}  # 混合模式签名密钥，≥ 256bit

knife4j:
  enable: true
  production: false            # 生产置 true 关闭 /doc.html

app:
  refresh-ttl: 7d              # refreshToken 落 user_refresh_token 表
  upload:                      # 6.3 上传功能；联调初期可不配
    image-max-bytes: 5242880
    video-max-bytes: 524288000
    allowed-image: jpg,jpeg,png,gif,webp
    allowed-video: mp4,mov,webm
  export:
    max-rows: 50000
    link-ttl: 30m

ali:                            # OSS/VOD；联调初期可不配
  oss:
    endpoint: ${OSS_ENDPOINT}
    bucket: ${OSS_BUCKET}
    access-key: ${OSS_AK}
    secret-key: ${OSS_SK}
  vod:
    access-key: ${VOD_AK}
    secret-key: ${VOD_SK}
    callback-url: ${VOD_CALLBACK}
```

---

## 4. 必须实现的配置类

共 4 个，缺一个前端就会有对应功能失灵：

### 4.1 Sa-Token 路由拦截（白名单漏配会 40101，多配会裸奔）

```java
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {
    private static final String[] WHITE_LIST = {
            "/auth/login", "/auth/register", "/auth/refresh",
            "/crisis/resources", "/emotions/meta", "/knowledge/**",
            "/chat/topics", "/chat/hot-questions"
    };

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(h -> StpUtil.checkLogin()))
                .addPathPatterns("/**")
                .excludePathPatterns(WHITE_LIST);
    }
}
```

### 4.2 JWT 混合模式（一个 Bean）

```java
@Bean
public StpLogic stpLogic() { return new StpLogicJwtForMixing(); }
```

### 4.3 全局异常处理 → 统一信封

`@RestControllerAdvice` 捕获所有异常，保证**任何响应都是 HTTP 200 + 信封**：

- `NotLoginException` 按 `getType()` 分流：`TYPE_TOKEN_TIMEOUT / TYPE_BE_REPLACED / TYPE_KICK_OUT → 40102`，其余 → `40101`
- `NotPermissionException` → `40301`；参数校验 → `40001`；其余未知异常 → `50002` + 中文 message

### 4.4 MyBatis-Plus 插件

- `MybatisPlusInterceptor`：`PaginationInnerInterceptor(DbType.MYSQL)` + `BlockAttackInnerInterceptor`
- `MetaObjectHandler` 审计填充：`created_at / updated_at` 填 **Unix 毫秒 Long**（库列 BIGINT，实体字段为 Long，**无需 Jackson 时间序列化配置**）

---

## 5. 统一响应信封（硬性契约）

**所有 REST 接口——含业务失败和异常——必须返回 HTTP 200**：

```json
{ "code": 0, "message": "ok", "data": {}, "traceId": "trace-xxx" }
```

| 规则 | 原因（前端行为） |
| --- | --- |
| `code=0` | [request.js](../src/api/request.js) 自动解包，业务代码直接拿 `data` |
| `code≠0` | 抛 `ApiError { code, message, payload }` 并弹出 `message` |
| `message` 中文可读 | **直接展示给用户**，禁止英文/堆栈 |
| 裸 500/404 JSON 绝对禁止 | 前端只会显示「服务异常（500）」，静默续期等逻辑全部失效 |
| 唯一例外 | 响应体无 `code` 字段（文件流/Excel 下载），前端原样透传 |

---

## 6. 认证与错误码语义

### 6.1 请求头

```http
Content-Type: application/json
Authorization: Bearer {accessToken}     # Sa-Token 签发的纯 token 串
X-Guest-Mode: 1                        # 仅游客态携带，后端放行公开资源
X-Request-Id: {uuid}                   # 可选，幂等与日志对齐
```

### 6.2 Token 相关接口（前端硬依赖的字段）

| 接口 | 请求 | 响应 `data` 必含 |
| --- | --- | --- |
| `POST /auth/login` `POST /auth/register` | 账号 + 密码 | `{ accessToken, refreshToken, expiresIn, user }` 四个都得有 |
| `POST /auth/refresh` | `{ refreshToken }` | `{ accessToken, refreshToken }`——**缺 refreshToken 会导致下次续期失败**；此接口必须在白名单 |
| `GET /auth/me` | — | 用户对象 |
| `POST /auth/logout` | — | 无 |

### 6.3 错误码（与 `src/api/error-code.js` 严格一致）

| code | 语义 | 前端自动行为 |
| --- | --- | --- |
| `0` | 成功 | 取 `data` |
| `40001` | 参数错误 | 弹 message |
| `40101` | 未认证/token 无效 | **清 token → 跳登录页** |
| `40102` | token 过期 | **静默调 /auth/refresh 并重放原请求一次**（仅一次，`__retry` 标记） |
| `40301` | 越权 | 弹 message |
| `40302` | 危机干预命中 | 唤起求助资源弹窗（业务功能，非纯错误） |
| `40401` | 资源不存在 | 弹 message |
| `42901` | 限流 | 弹 message，禁用发送按钮 |
| `50002` | LLM 上游异常 | 消息气泡内展示重试入口 |

> 40101 与 40102 **绝不能混用**：返回 40102 前端会续期重放，返回 40101 前端直接踢下线。

---

## 7. SSE 流式接口

前端用**原生 fetch POST**（不是 EventSource GET），依据 [sse.js](../src/api/sse.js)：

```http
POST /api/v1/chat/stream
Content-Type: application/json
Accept: text/event-stream
Authorization: Bearer {token}      # 可选

{ "sessionId": "sess-1001", "messages": [...], "mode": "...", "model": "...", "temperature": 0.7 }
```

响应必须 **HTTP 200**（`res.ok` 非 true 直接报错）+ `Content-Type: text/event-stream`，事件以 `\n\n` 分隔：

```
event: meta
data: {"sessionId":"sess-1001"}

event: delta
data: {"content":"你好"}

event: done
data: {"messageId":"msg-1001-2"}

event: error
data: {"message":"生成失败"}
```

| 配套要求 | 说明 |
| --- | --- |
| `spring.mvc.async.request-timeout: 300000` | Tomcat 默认 30s 会掐断长回复 |
| 反代关闭缓冲 | nginx `proxy_buffering off`（生产）；Vite dev 代理对 SSE 无需特殊处理 |
| 兜底接口 | `POST /chat/completions`（非流式）；注意前端 axios 全局超时 **20s**，LLM 超时会被掐 |

---

## 8. 数据格式约定

| 项 | 约定 |
| --- | --- |
| 时间戳字段 | **Unix 毫秒**（long），如 `createdAt`、`updatedAt`；前端按浏览器时区渲染 |
| 纯日期字段 | `YYYY-MM-DD` 字符串（情绪打卡 `date`） |
| ID | 带业务前缀的**字符串**：`sess-1001`、`msg-1001-2`、`rec-8a2b`、`art-001` |
| 分页响应 | `{ total, page, pageSize, pages, list }`；请求 `page` 从 1 开始，建议 `pageSize` 上限 50 |
| 字段命名 | camelCase |
| 时区 | 服务端统一 UTC 存储 |

---

## 9. 接口清单（前端已实际调用）

全部在 `/api/v1` 之下，共 42 个：

### auth（5）
```
POST /auth/login            POST /auth/register         POST /auth/logout
GET  /auth/me               POST /auth/refresh
```

### user（5）
```
GET /user/dashboard         PUT /user/profile           GET /user/settings
PUT /user/settings          DELETE /user/data           GET /crisis/resources
```

### chat（14）
```
GET    /chat/sessions                   POST /chat/sessions
GET    /chat/sessions/{id}              PATCH /chat/sessions/{id}
DELETE /chat/sessions/{id}             DELETE /chat/sessions            # 清空全部
POST   /chat/messages/{messageId}/feedback
DELETE /chat/messages/{messageId}
GET    /chat/suggestions                GET /chat/hot-questions          GET /chat/topics
POST   /chat/completions                # 非流式兜底
POST   /chat/stream                     # SSE 流式（见第 7 节）
```

### assessments（7）
```
GET  /assessments/categories            GET  /assessments                GET  /assessments/{id}
POST /assessments/{id}/submit           GET  /assessments/records        GET  /assessments/records/{id}
DELETE /assessments/records/{id}
```

### emotions（6）
```
GET /emotions/meta           POST /emotions               GET /emotions
GET /emotions/trend          GET /emotions/stats          DELETE /emotions/{id}
```

### knowledge（7）
```
GET  /knowledge/categories          GET  /knowledge/hot-keywords
GET  /knowledge/articles            GET  /knowledge/articles/{id}
POST /knowledge/articles/{id}/favorite
GET  /knowledge/favorites           GET  /knowledge/history
```

> 后续新增的邮件 / 导出 / 上传接口契约见 [BACKEND.md 第 6 节](./BACKEND.md)，此处不重复。

---

## 10. 中间件与依赖

| 项 | 要求 |
| --- | --- |
| **MySQL** | 建库 `mental_health_ai`（utf8mb4），执行 [schema.sql](./schema.sql)（可重复执行，含 DROP 清单） |
| **Redis** | Sa-Token 会话（JWT 混合模式）+ 验证码限流 + 聊天历史缓存；**不装 Redis Sa-Token 起不来会话** |
| Java | 21（LTS） |
| Spring Boot | 4.0.x |
| Maven 依赖 | 见 [BACKEND.md 第 1 节](./BACKEND.md#1-maven-依赖)；注意缺失项：`cn.idev.excel:fastexcel`（导出）、`spring-boot-starter-data-redis`（sa-token-redis-template 前置）需显式补 |
| 暂时可缺 | 邮件凭据、OSS/VOD（对应接口先不实现或返回 50011） |

---

## 11. 联调打通顺序与常见坑

### 打通顺序（三条通了，其余都是标准 CRUD）

1. `server` + `datasource` + `redis` + `sa-token` 四段配置 + 配置类 4.1/4.2/4.3
2. 跑通 `POST /auth/login` → 信封 + `{ accessToken, refreshToken, expiresIn, user }`
3. 跑通 `GET /auth/me` → 携带 Bearer 返回用户
4. 跑通 `POST /chat/stream` → SSE meta/delta/done 事件流

### 常见坑

| 症状 | 原因 |
| --- | --- |
| 前端请求全部 404 | 后端没带 `/api/v1` 前缀（忘配 context-path，或 Controller 路径少了 `/api`） |
| 前端弹「服务异常（500）」 | 后端返回了裸异常 JSON 而非信封（缺全局异常处理器，或异常处理器漏兜某类异常） |
| 登录成功但随便点哪都被踢回登录页 | 40102 误返回成 40101；或 `/auth/refresh` 未在白名单/响应缺 `refreshToken` |
| 登录成功但所有接口 40101 | Sa-Token 没配 `token-prefix: Bearer`，或前端发的 `Bearer ` 前缀没被剥掉 |
| 聊天回复 30 秒必断 | 缺 `spring.mvc.async.request-timeout`，Tomcat 默认 30s 掐断 SSE |
| 聊天回复一次到达而非逐字 | 中间层缓冲了 `text/event-stream`（nginx 未关 `proxy_buffering`） |
| 前端日期渲染 Invalid Date | 时间字段返回了 ISO 字符串而非 Unix 毫秒 long |
| 分页 total 有值但列表不显示 | 分页响应缺 `list` 字段，或嵌套层级不对（`data` 直接就是分页对象） |
