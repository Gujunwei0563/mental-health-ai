# 心晴 · 后端技术实现规范（Spring Boot 4 + MyBatis-Plus + JWT）

> 版本：`v1` ｜ 更新时间：2026-09-19 ｜ 关联文档：[API.md](./API.md)（前后端契约）、[schema.sql](./schema.sql)（DDL）
>
> 本文回答三件事：① 持久层为什么选 MyBatis-Plus 及版本矩阵；② Spring Boot 4 + MyBatis-Plus + JWT 的企业级落地规范；③ 新增能力（发邮件、导出表格、上传图片/视频）的后端接口契约与数据库记录表。

---

## 目录

- [0. 选型结论与版本矩阵](#0-选型结论与版本矩阵)
- [1. Maven 依赖](#1-maven-依赖)
- [2. application.yml](#2-applicationyml)
- [3. 工程结构](#3-工程结构)
- [4. MyBatis-Plus 编码规范](#4-mybatis-plus-编码规范)
- [5. 认证实现（Sa-Token + JWT）](#5-认证实现sa-token--jwt)
- [6. 新增功能模块](#6-新增功能模块)
- [7. 新增错误码](#7-新增错误码)
- [8. 新增数据表](#8-新增数据表)
- [9. 上线检查清单](#9-上线检查清单)

---

## 0. 选型结论与版本矩阵

### 0.1 结论：MyBatis-Plus 为基座 + MPJ 处理规整连表

| 方案 | 判定 | 理由 |
| --- | --- | --- |
| 原生 MyBatis | 不选 | 本项目 22+ 张表里约八成是「字典/配置/流水」类单表 CRUD（`emotion_dict`、`sys_config`、`email_record`…），纯 MyBatis 要么手写样板 SQL 要么靠 Generator 生成大量死代码 |
| **MyBatis-Plus** | **采用** | `BaseMapper` 消灭单表样板；分页/防全表更新插件开箱即用；**与原生 MyBatis 完全兼容**——复杂 SQL 仍可写 XML，两套写法同工程共存，这正是国内企业级主流形态 |
| MPJ（MyBatis-Plus-Join） | **采用**（后端已引入） | 规整的 2~3 表连表用 `MPJLambdaWrapper` 替代 XML（文章列表 LEFT JOIN 收藏态/阅读历史、会话带最后一条消息摘要）；用到的 Mapper 需继承 `MPJBaseMapper<T>` |

> 经验法则：**单表用 Wrapper，规整连表用 MPJ，统计聚合 / 递归 CTE（streak）/ ngram 全文检索仍 XML 手写**——MPJ 覆盖不到这些场景。MPJ 是第三方增强，Boot 4 下先经 `mvn dependency:tree` 验证与 `mybatis-plus-spring-boot4-starter` 的适配版本后再锁死。

### 0.2 版本矩阵（Spring Boot 4 关键兼容点）

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Java | 21（LTS） | Boot 4 最低 17，推荐 21（虚拟线程） |
| Spring Boot | 4.0.x | 基于 Spring Framework 7 |
| MyBatis-Plus | **`mybatis-plus-spring-boot4-starter` 3.5.17** | Boot 4 需专用 starter（3.5.13+ 提供），**切勿混用 boot3 starter 或官方 `mybatis-spring-boot-starter`**，否则 mybatis-spring 版本冲突 |
| mybatis-plus-jsqlparser | 3.5.17 | 3.5.9 起分页插件拆包，**必须显式引入** |
| 认证 | **Sa-Token**（`sa-token-spring-boot4-starter` + `sa-token-jwt` + `sa-token-redis-template`） | 1.44.x（sa-token-bom 托管）；**不引入 Spring Security/jjwt**，jwt 用混合模式（JWT 形态 + Redis 会话可吊销），见第 5 节 |
| 对象存储/点播 | `aliyun-sdk-oss` 3.17.4、`vod20170321` 3.9.3、`alibabacloud-oss-v2` | 图片→OSS、视频→VOD（6.3）；v1/v2 两代 OSS SDK 并存，**建议收敛到 v2**；`alibabacloud-oss-v2` 不在 Boot BOM 内，需 import 其 BOM 提供版本 |
| 接口文档 | knife4j-openapi3-jakarta-spring-boot-starter | 4.5.x；确认 Boot 4 兼容版本，生产 `knife4j.production: true` 关闭 |
| 映射/工具 | mapstruct-plus、hutool-all | DO↔VO 转换；hutool 的 `BCrypt`/工具类替代 spring-security-crypto |
| FastExcel | 1.x（以中央仓库最新为准） | **当前依赖清单缺失，xlsx 导出必须补上**（`cn.idev.excel:fastexcel`，EasyExcel 停维后的社区续作） |
| mysql-connector-j | BOM 托管 | |
| Redis | 7.x | Sa-Token 会话、验证码、限流；`sa-token-redis-template` 依赖 `spring-boot-starter-data-redis`，**清单未显式声明，需补**（`commons-pool2` 已有） |

---

## 1. Maven 依赖

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>4.0.5</version>
</parent>

<properties>
  <java.version>21</java.version>
  <mybatis-plus.version>3.5.17</mybatis-plus.version>
  <mybatis-plus-join.version>1.5.4</mybatis-plus-join.version>  <!-- 以 dependency:tree 验证 boot4 适配后锁死 -->
  <fastexcel.version>1.3.0</fastexcel.version>
</properties>

<dependencies>
  <!-- Web / 校验 / AOP / 缓存 / 监控（Boot 4 中 web 已更名 webmvc） -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webmvc</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-validation</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-aspectj</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-cache</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>  <!-- 建议补充：健康检查 db/redis/mail -->
  </dependency>

  <!-- 持久层：MP Boot4 starter + 分页拆包 + MPJ 连表 -->
  <dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-spring-boot4-starter</artifactId>
    <version>${mybatis-plus.version}</version>
  </dependency>
  <dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-jsqlparser</artifactId>
    <version>${mybatis-plus.version}</version>
  </dependency>
  <dependency>
    <groupId>com.github.yulichang</groupId>
    <artifactId>mybatis-plus-join-boot-starter</artifactId>
    <version>${mybatis-plus-join.version}</version>
  </dependency>
  <dependency>
    <groupId>com.mysql</groupId>
    <artifactId>mysql-connector-j</artifactId>
    <scope>runtime</scope>
  </dependency>

  <!-- 认证：Sa-Token 整合 jwt（混合模式）+ Redis 会话；不再需要 Spring Security / jjwt -->
  <dependency>
    <groupId>cn.dev33</groupId>
    <artifactId>sa-token-spring-boot4-starter</artifactId>
  </dependency>
  <dependency>
    <groupId>cn.dev33</groupId>
    <artifactId>sa-token-jwt</artifactId>
  </dependency>
  <dependency>
    <groupId>cn.dev33</groupId>
    <artifactId>sa-token-redis-template</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-redis</artifactId>  <!-- 清单缺失，sa-token-redis-template 的前置，显式补 -->
  </dependency>
  <dependency>
    <groupId>org.apache.commons</groupId>
    <artifactId>commons-pool2</artifactId>
  </dependency>

  <!-- 邮件（发邮箱功能） -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-mail</artifactId>
  </dependency>

  <!-- Excel 导出（导出表格功能）：清单缺失，必须补 -->
  <dependency>
    <groupId>cn.idev.excel</groupId>
    <artifactId>fastexcel</artifactId>
    <version>${fastexcel.version}</version>
  </dependency>

  <!-- 对象存储与点播：图片→OSS，视频→VOD -->
  <dependency>
    <groupId>com.aliyun</groupId>
    <artifactId>vod20170321</artifactId>
    <version>3.9.3</version>
  </dependency>
  <dependency>
    <groupId>com.aliyun.oss</groupId>
    <artifactId>aliyun-sdk-oss</artifactId>
    <version>3.17.4</version>  <!-- ⚠ 原清单重复声明了两次，删一；并与下行二选一收敛 -->
  </dependency>
  <dependency>
    <groupId>com.aliyun</groupId>
    <artifactId>alibabacloud-oss-v2</artifactId>  <!-- 新代 SDK；需 import 其 BOM 提供 version -->
  </dependency>

  <!-- JSON：fastjson 1.2.83 已停维（1.x 终版，历史反序列化 CVE 多），建议迁 fastjson2 或直接用 Jackson -->
  <dependency>
    <groupId>com.alibaba</groupId>
    <artifactId>fastjson</artifactId>
    <version>1.2.83</version>
  </dependency>

  <!-- 映射 / 工具 / 接口文档 -->
  <dependency>
    <groupId>io.github.linpeilie</groupId>
    <artifactId>mapstruct-plus-spring-boot-starter</artifactId>
  </dependency>
  <dependency>
    <groupId>cn.hutool</groupId>
    <artifactId>hutool-all</artifactId>
  </dependency>
  <dependency>
    <groupId>com.github.xiaoymin</groupId>
    <artifactId>knife4j-openapi3-jakarta-spring-boot-starter</artifactId>
  </dependency>

  <dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <optional>true</optional>
  </dependency>

  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-webmvc-test</artifactId>
    <scope>test</scope>
  </dependency>
</dependencies>
```

> - 未标 `<version>` 的条目由你方 `dependencyManagement`/BOM 托管，缺 BOM 的（sa-token、knife4j、mapstruct-plus、hutool、oss-v2）建议 import 各自官方 BOM 统一管理，禁止散写版本号。
> - 图片宽高用 JDK `ImageIO` 即可；视频封面/时长/多码率播放地址交给 VOD 转码模板，服务端不再跑 ffmpeg（见 6.3）。

---

## 2. application.yml

```yaml
server:
  port: 8080                   # 前端 vite 代理 target 写死 8080，改端口需同步 vite.config.js
  servlet:
    context-path: /api/v1      # 与 API.md 1.1 的 Base URL 对齐
  compression:
    enabled: true              # SSE 与静态 JSON 收益明显

spring:
  threads:
    virtual:
      enabled: true            # Boot 4 + Java 21：导出/发信等 IO 任务用虚拟线程
  mvc:
    async:
      request-timeout: 300000  # SSE /chat/stream 长连接；Tomcat 默认 30s 会掐断长回复
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/mental_health_ai?useUnicode=true&characterEncoding=utf8&useSSL=false&serverTimezone=UTC&allowPublicKeyRetrieval=true
    username: ${DB_USER}
    password: ${DB_PASS}       # 时间戳列为 Unix 毫秒，连接时区固定 UTC（schema.sql 头部约定）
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
      max-file-size: 10MB      # 简单上传上限；视频走分片（6.3）
      max-request-size: 12MB
  mail:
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
  mapper-locations: classpath*:/mapper/**/*.xml   # 复杂 SQL 一律 XML
  configuration:
    map-underscore-to-camel-case: true
  global-config:
    banner: false
    db-config:
      id-type: input           # 主键是业务 ID 字符串（API.md 1.4），由服务层生成，禁用雪花

sa-token:
  token-name: Authorization    # 读 Header，契约 "Bearer {accessToken}"
  token-prefix: Bearer
  is-read-header: true
  is-read-cookie: false
  timeout: 7200                # accessToken 2h，对齐 API.md expiresIn=7200
  active-timeout: -1
  is-concurrent: true          # 同一账号多端并存（游客/多设备）
  is-share: false              # 每次 login 新 token，配合 refresh 轮换
  is-log: false
  jwt:
    secret-key: ${JWT_SECRET}  # sa-token-jwt 混合模式签名密钥，≥ 256bit，仅环境变量注入

knife4j:
  enable: true
  production: false            # 生产置 true 关闭 /doc.html

ali:
  oss:
    endpoint: ${OSS_ENDPOINT}
    bucket: ${OSS_BUCKET}
    access-key: ${OSS_AK}      # AK/SK 严禁入库入 git；客户端直传场景改发 STS
    secret-key: ${OSS_SK}
  vod:
    access-key: ${VOD_AK}
    secret-key: ${VOD_SK}
    callback-url: ${VOD_CALLBACK}   # 上传完成/转码完成回调（见 6.3）

app:
  refresh-ttl: 7d              # 自管 refreshToken：rt_ 随机串落 user_refresh_token 表，可吊销
  upload:
    image-max-bytes: 5242880   # 图片 5MB
    video-max-bytes: 524288000 # 视频 500MB（分片）
    part-size: 5242880         # 分片 5MB
    allowed-image: jpg,jpeg,png,gif,webp
    allowed-video: mp4,mov,webm
  export:
    max-rows: 50000
    link-ttl: 30m              # 下载链接有效期，对应 export_task.expires_at
```

---

## 3. 工程结构

```
src/main/java/com/mind/health/
├── MentalHealthApplication.java
├── common/                          # 与契约 1.2/1.5 对齐的横切件
│   ├── api/        R.java · PageResult.java · ErrorCode.java
│   ├── exception/  BizException.java · GlobalExceptionHandler.java
│   ├── id/         BizId.java       # sess- / rec- / mail- / exp- / file- 前缀生成器
│   └── mybatis/    BaseEntity.java · AuditMetaObjectHandler.java · MybatisPlusConfig.java
├── security/                        # Sa-Token，见第 5 节
│   ├── SaTokenConfig.java           # SaInterceptor 路由拦截 + 公开路径白名单
│   ├── StpInterfaceImpl.java        # 角色/权限源（member/ops/admin）
│   └── SaTokenExceptionHandler.java # NotLoginException → 40101/40102 信封
├── modules/
│   ├── auth/  user/  chat/  assessment/  knowledge/  emotion/  crisis/
│   ├── mail/        # 6.1 发邮件：MailService / EmailRecord 实体 / 提醒 Job
│   ├── export/      # 6.2 导出：ExportService / ExportTask / Excel 行模型
│   └── file/        # 6.3 上传：StorageService(接口)/Oss 实现 / VodService(直传凭证+回调) / MediaFile 实体
└── resources/mapper/               # 多表与统计 SQL（手写 XML）
```

每个 module 内部固定四层：`controller / service / mapper / entity(+dto,vo)`。Controller 不出现实体类，出入参一律 DTO/VO（Java 21 `record`），字段名与 API.md 的 camelCase 契约一致。

---

## 4. MyBatis-Plus 编码规范

### 4.1 审计字段自动填充（时间戳 = Unix 毫秒）

```java
// common/mybatis/BaseEntity.java —— 仅适用于带 created_at/updated_at 的表
public abstract class BaseEntity {
    @TableField(fill = FieldFill.INSERT)        private Long createdAt;
    @TableField(fill = FieldFill.INSERT_UPDATE) private Long updatedAt;
}

@Component
public class AuditMetaObjectHandler implements MetaObjectHandler {
    @Override public void insertFill(MetaObject m) {
        long now = System.currentTimeMillis();
        strictInsertFill(m, "createdAt", Long.class, now);
        strictInsertFill(m, "updatedAt", Long.class, now);
    }
    @Override public void updateFill(MetaObject m) {
        strictUpdateFill(m, "updatedAt", Long.class, System.currentTimeMillis());
    }
}
```

### 4.2 主键：业务 ID 字符串（`IdType.INPUT`）

schema.sql 头部约定主键即接口 ID（`sess-1001`、`art-001`），因此**不用 MP 的雪花/自增**，统一由服务层生成：

```java
public final class BizId {
    private static final String ALPHABET = "0123456789abcdef";
    public static String of(String prefix) {          // "file-", "mail-", "exp-", "emo-"...
        ThreadLocalRandom r = ThreadLocalRandom.current();
        StringBuilder sb = new StringBuilder(prefix);
        for (int i = 0; i < 8; i++) sb.append(ALPHABET.charAt(r.nextInt(16)));
        return sb.toString();
    }
}

@TableName("media_file")
public class MediaFileDO extends BaseEntity {
    @TableId(value = "id", type = IdType.INPUT)
    private String id;                                 // 保存前: file.setId(BizId.of("file-"))
    // ...
}
```

### 4.3 JSON 列（tags / suggestions / params）

```java
@TableName(value = "emotion_checkin", autoResultMap = true)
public class EmotionCheckinDO {
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;                         // MySQL JSON 列 ↔ List<String>
}
```

MP 的 `JacksonTypeHandler` 覆盖本项目全部 JSON 列，无需自定义 Handler。

### 4.4 插件配置（分页 + 防全表攻击）

```java
@Configuration
public class MybatisPlusConfig {
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor it = new MybatisPlusInterceptor();
        it.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL)); // 依赖 mybatis-plus-jsqlparser
        it.addInnerInterceptor(new BlockAttackInnerInterceptor());            // 拦截无 where 的 update/delete
        return it;
    }
}
```

分页统一出口（把 MP 的 `Page` 转成契约 1.3 的 `{total,page,pageSize,pages,list}`）：

```java
public record PageResult<T>(long total, long page, long pageSize, long pages, List<T> list) {
    public static <T> PageResult<T> of(IPage<T> p) {
        return new PageResult<>(p.getTotal(), p.getCurrent(), p.getSize(), p.getPages(), p.getRecords());
    }
}
```

### 4.5 边界：什么时候必须离开 Wrapper

| 场景 | 做法 |
| --- | --- |
| 单表 CRUD、按唯一键幂等写（`emotion_checkin` 的 `ON DUPLICATE KEY UPDATE`） | `BaseMapper` + `@Insert` 注解 SQL |
| 文章列表 LEFT JOIN 收藏态、`/user/dashboard` 多子查询聚合 | XML 手写 SQL |
| streak 连续打卡（递归 CTE）、ngram 全文检索 | XML 手写 SQL（Wrapper 表达不了） |
| 逻辑删除 | **不用** `@TableLogic`——本库仅 `chat_session` 用 `deleted_at` 且需物理删（合规），条件写在查询里更可控 |

---

## 5. 认证实现（Sa-Token + JWT）

### 5.1 双 Token 策略（与 API.md 2.1~2.5 严格对齐）

| Token | 形态 | 有效期 | 存储 | 说明 |
| --- | --- | --- | --- | --- |
| accessToken | Sa-Token 签发（`sa-token-jwt` **混合模式**：JWT 形态 + Redis 会话） | 2h（`sa-token.timeout=7200`，对齐 `expiresIn`） | Redis | 验签之外仍有服务端状态，支持 logout/踢人下线立即失效 |
| refreshToken | 随机串 `rt_` + 32hex（自管，不走 Sa-Token） | 7d | `user_refresh_token` 表（**schema 已有**） | 每次刷新**轮换**：旧记录 `revoked=1`，新记录插入；logout 全量吊销 |

```java
@Configuration
public class SaTokenConfigure {
    /** 混合模式 JWT：token 本身是 JWT（可本地验签），同时保留 Redis 会话（可吊销） */
    @Bean
    public StpLogic stpLogic() { return new StpLogicJwtForMixing(); }
}

@Service
@RequiredArgsConstructor
public class AuthService {
    private final UserRefreshTokenMapper refreshTokenMapper;

    /** 登录（契约 2.1）：StpUtil.login 产出 accessToken；refreshToken 落表 */
    public LoginResult login(SysUserDO user) {
        StpUtil.login(user.getId());
        String refresh = "rt_" + RandomUtil.randomString(32);
        refreshTokenMapper.insert(UserRefreshTokenDO.of(user.getId(), refresh,
                System.currentTimeMillis() + refreshTtlMs));
        return new LoginResult(toVO(user), StpUtil.getTokenValue(), refresh, 7200);
    }

    /** 刷新（契约 2.2）：验旧 → 轮换 → 重建会话；表内比对而非仅信任签名 */
    @Transactional
    public LoginResult refresh(String oldRefresh) {
        UserRefreshTokenDO row = refreshTokenMapper.selectValid(oldRefresh);
        if (row == null) throw new BizException(ErrorCode.UNAUTHORIZED);   // 40101 → 前端登出
        refreshTokenMapper.revoke(row.getToken());
        StpUtil.logout(row.getUserId());                                   // 旧 access 立即失效
        SysUserDO user = userMapper.selectById(row.getUserId());
        return login(user);                                                // 重新签发双 token
    }

    /** 登出（契约 2.3）：清 Sa-Token 会话 + 全量吊销 refreshToken */
    public void logout() {
        StpUtil.logout();
        refreshTokenMapper.revokeAllByUser(StpUtil.getLoginIdAsString());
    }
}
```

密码校验用 hutool `cn.hutool.crypto.digest.BCrypt.checkpw(raw, passwordHash)`（比对 `sys_user.password_hash`，schema 2.1 已约定 BCrypt）——有 hutool 即可，**无需引入 spring-security-crypto**。

### 5.2 路由拦截（错误响应走统一信封，而非裸 401/403）

不用 Spring Security 过滤器链，Sa-Token 用 MVC 拦截器即可，白名单集中一处维护：

```java
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {
    /** 无需登录的公开接口（与 API.md 契约一致） */
    private static final String[] WHITE_LIST = {
            "/auth/login", "/auth/register", "/auth/refresh",
            "/crisis/resources", "/emotions/meta", "/knowledge/**",
            "/chat/topics", "/chat/hot-questions"
    };

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/**")
                .excludePathPatterns(WHITE_LIST);
    }
}
```

`SaTokenExceptionHandler`（`@RestControllerAdvice`）捕获 `NotLoginException`，按 `getType()` 分类映射后返回 **HTTP 200 + 统一信封**——契约 1.2 要求所有业务错误恒 200，前端拦截器只认 `code`：

```java
@RestControllerAdvice
public class SaTokenExceptionHandler {
    @ExceptionHandler(NotLoginException.class)
    public ApiError notLogin(NotLoginException e) {
        // token 过期 / 被踢 / 会话超时 → 40102（前端静默续期后重放）
        // token 无效 / 缺失 / 篡改       → 40101（前端直接登出跳登录页）
        int code = switch (e.getType()) {
            case NotLoginException.TYPE_TOKEN_TIMEOUT,
                 NotLoginException.TYPE_BE_REPLACED,
                 NotLoginException.TYPE_KICK_OUT -> ErrorCode.TOKEN_EXPIRED;  // 40102
            default -> ErrorCode.UNAUTHORIZED;                               // 40101
        };
        return ApiError.of(code, null);   // HTTP 状态码保持 200
    }

    @ExceptionHandler(NotPermissionException.class)   // 同 NotRoleException
    public ApiError forbidden(Exception e) {
        return ApiError.of(ErrorCode.FORBIDDEN, null); // 40301
    }
}
```

角色/权限校验在使用点声明式即可：`@SaCheckLogin`、`@SaCheckRole("admin")`（管理员接口），或 `StpUtil.checkRole(...)` 手动调用；无需额外的 `StpInterface` 实现时可不写 `StpInterfaceImpl`（用户角色从 Redis 会话/DB 读取时再实现该接口）。

### 5.3 SSE `/chat/stream`

前端用原生 `fetch` 携带同一 `Authorization: Bearer`，经 `SaInterceptor` 完成登录校验后进入 SSE 处理；网关/反代需对 `text/event-stream` 关闭缓冲（nginx `proxy_buffering off`）。

---

## 6. 新增功能模块

> 以下接口沿用契约基础约定：`/api/v1` 前缀、统一信封（1.2）、Unix 毫秒时间戳（1.4）、分页（1.3）。**新增后需同步进 API.md 与 `src/api/error-code.js`。**

### 6.1 发邮箱

#### 接口

**① 发送邮箱验证码**

```
POST /emails/verification-code
{ "email": "user@example.com", "scene": "bind_email" }     # bind_email / reset_password
→ data: { "expiresIn": 300, "maskedEmail": "u***@example.com" }
```

限流：同地址 60s 一次、单用户 10 次/天，超限 `42902`。验证码 6 位数字存 Redis `mail:code:{scene}:{email}`（TTL 5min），**不进 MySQL**；`email_record` 记一条流水（`scene=verify_code`）。

**② 将测评报告发送到邮箱**

```
POST /emails/assessment-report
{ "recordId": "rec-8a2b", "toEmail": "parent@example.com", "withAttachment": true }
→ data: { "mailId": "mail-7f3a", "status": 0 }              # 0 排队（异步投递）
```

校验 `recordId` 属于当前用户（否则 `40301`）；`withAttachment` 复用导出管线生成 xlsx 报告附件。正文含 API.md 10 章要求的免责声明。

**③ 发送记录分页**

```
GET /emails/records?page=1&pageSize=10
→ data.list[]: { id, scene, toEmail(脱敏), subject, status, relatedId, sentAt, createdAt }
```

**④ 定时打卡提醒（无接口，Job）**：`@Scheduled` 每分钟扫描 `user_settings.reminder_enabled=1 AND reminder_time=当前 HH:mm`（按用户时区），命中则发信并落 `email_record(scene=checkin_reminder)`。

#### 实现要点

```java
public record EmailTask(String to, String subject, String htmlBody, byte[] attachment, String attachmentName) {}

@Service
@RequiredArgsConstructor
public class MailService {
    private final JavaMailSender sender;
    private final EmailRecordMapper recordMapper;

    @Async  // 虚拟线程池；失败重试 2 次后置 status=2 并记 error_message
    public void send(EmailTask task, String userId, String scene, String relatedId) {
        String id = BizId.of("mail-");
        recordMapper.insert(EmailRecordDO.queued(id, userId, scene, task.to(), task.subject(), relatedId));
        try {
            MimeMessage msg = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
            h.setTo(task.to()); h.setSubject(task.subject()); h.setText(task.htmlBody(), true);
            if (task.attachment() != null)
                h.addAttachment(task.attachmentName(), new ByteArrayResource(task.attachment()));
            sender.send(msg);
            recordMapper.markSent(id, System.currentTimeMillis());
        } catch (Exception e) {
            recordMapper.markFailed(id, StrUtil.maxLength(e.getMessage(), 480));
            throw new BizException(ErrorCode.MAIL_SEND_FAILED);      // 50010
        }
    }
}
```

- 发件账号密码走环境变量，**禁止入库入 git**；
- 收件人地址先做 RFC 5322 格式 + 黑名单校验；`to_email` 接口下发一律脱敏（同手机号 `138****6688` 规则）。

### 6.2 导出表格

大数据量导出同步写响应会打爆连接池，企业级做法是**异步任务 + 轮询 + 文件流下载**：

```
POST /exports
{ "type": "assessment_records", "format": "xlsx",
  "params": { "startDate": "2026-08-01", "endDate": "2026-09-19" } }
→ data: { "taskId": "exp-2c8d91aa", "status": 0 }

GET /exports/{taskId}       # 前端 2s 轮询
→ data: { id, type, format, status, rowCount, fileName, expiresAt, errorMessage }
       # status: 0排队 1生成中 2成功 3失败；成功后给 fileUrl 或直接引导调下载

GET /exports/{taskId}/download   # 成功后可用；响应为文件流（无 code 字段，契约 1.2 前端原样透传）
Content-Disposition: attachment; filename*=UTF-8''测评记录_20260919.xlsx

GET /exports?page=1&pageSize=10  # 任务历史
```

`type` 枚举：`assessment_records`（测评记录）、`emotion_checkins`（打卡）、`chat_sessions`（会话+消息）、`user_data`（个人信息副本，对应《个保法》可携带权）。**每个 type 的数据范围强制 `WHERE user_id = 当前登录人`**，运营侧导出走独立后台权限。

```java
@Service
@RequiredArgsConstructor
public class ExportService {
    private final ExportTaskMapper taskMapper;
    private final ExportRowProvider provider;   // 按 type 分发，内部即 6.4 的查询

    @Async
    public void run(String taskId) {
        ExportTaskDO t = taskMapper.selectById(taskId);
        taskMapper.markProcessing(taskId);
        try (OutputStream os = Files.newOutputStream(localPath(t))) {
            List<?> rows = provider.rows(t);    // 超过 app.export.max-rows 直接置 3 并提示缩小范围
            FastExcel.write(os, provider.headClass(t)).sheet("data").doWrite(rows);
            taskMapper.markSuccess(taskId, rowCount, System.currentTimeMillis() + linkTtlMs);
        } catch (Exception e) {
            taskMapper.markFailed(taskId, StrUtil.maxLength(e.getMessage(), 480));
        }
    }
}
```

- 下载链接带**一次性签名 token** 或校验登录态 + 任务归属，防止链接被转发后越权拉取他人测评数据；
- `expires_at` 过期由 Job 清临时文件（`status` 置 4 已过期，前端提示重新导出）；
- 单用户并发导出限制 1 个进行中任务，超限复用 `42901` 文案「操作太频繁」。

### 6.3 上传图片 / 视频

> 后端已引入阿里云 `aliyun-sdk-oss` / `alibabacloud-oss-v2` + `vod20170321`：**图片走 OSS、视频走 VOD**，转码、封面、时长、CDN 分发全部交给点播服务，服务端不跑 ffmpeg、不自管分片。

#### ① 图片简单上传（头像、图片，≤10MB，服务端代理传 OSS）

```
POST /files            (multipart/form-data)
  file: <binary>       # @RequestPart("file")
  bizType: avatar | image
→ data: { "id": "file-a1b2c3d4", "url": "https://cdn.../avatar/u-10086/xxx.png",
          "name": "原文件名.png", "size": 182344, "mimeType": "image/png",
          "width": 1024, "height": 768 }
```

服务端校验后用 OSS SDK `putObject` 落 `{bizType}/{userId}/{fileId}.{ext}`，元数据写 `media_file`（`storage=oss`）。上传头像后，`PUT /user/profile` 的 `avatar` 字段传这里的 `url`（契约 7.2 不变）。

#### ② 视频：VOD 客户端直传 + 转码回调（推荐）

大视频不经过应用服务器，前端用点播 Web SDK 直传，天然具备断点续传/分片并行：

```
POST /files/videos/init
{ "fileName": "talk.mp4", "title": "心理健康讲座", "size": 128849018 }
→ data: { "fileId": "file-9f0e1d2c",           # 预建的 media_file 记录，storage=vod、status=0
          "videoId": "…",                        # VOD VideoId，同时落 object_key
          "uploadAddress": "base64…", "uploadAuth": "base64…" }  # CreateUploadVideo 返回，供前端 SDK 直传

POST /files/videos/callback                      # 阿里云转码完成回调（配置 ali.vod.callback-url）
→ 服务端验签后按 videoId 回填：url=播放地址、duration_sec、cover_file_id（点播自动截图）、status=1

GET /files/{id}                                  # 元数据；DELETE /files/{id} 软删并联动 DeleteVideo
```

若不便开通回调，前端轮询 `GET /files/{id}`，服务端 `GetVideoInfo` 查转码状态兜底回填。

#### 实现与安全要点

| 项 | 规范 |
| --- | --- |
| 类型校验 | 扩展名白名单 + **魔数嗅探**（hutool/Tika 首字节比对），拒绝改名成 .jpg 的 exe；校验真实 MIME 与 `bizType` 匹配 |
| 大小 | 图片 ≤5MB；视频 ≤500MB（VOD 侧限制）；`multipart` 容器级兜底见第 2 节 |
| 凭证 | `uploadAuth/uploadAddress` **只由服务端用 RAM 子账号密钥调 VOD OpenAPI 生成，按视频单发、短时效**；绝不下发 AK/SK |
| 越权 | 文件属主校验；VOD 播放走 HLS 加密或带时效的签名地址；OSS 图片走签名 URL/CDN 防盗链；`/files/{id}` 仅属主与管理员可读 |
| 生命周期 | 未完成直传预建的 `status=0` 记录由 Job 超时清理（`GetUploadVideoInfo` 判断后 `DeleteVideo`）；`media_upload_part` 表保留给「不走 VOD 的 OSS 分片」兜底方案，当前方案不写入 |
| 合规 | UGC 视频/图片先审后公开（接入内容安全 API），失败置 `status=2` |

---

## 7. 新增错误码

与 `src/api/error-code.js` **同步新增**，否则前端落到兜底文案：

| code | 常量名 | 前端预置文案 | 触发场景 |
| --- | --- | --- | --- |
| `40020` | `FILE_TOO_LARGE` | 文件超过大小限制，请压缩后重试 | 上传超限 |
| `40021` | `FILE_TYPE_UNSUPPORTED` | 不支持的文件格式 | 扩展名/MIME/魔数任一不符 |
| `42902` | `MAIL_RATE_LIMITED` | 验证码发送太频繁，请稍后再试 | 6.1 限流 |
| `50010` | `MAIL_SEND_FAILED` | 邮件发送失败，请稍后重试 | SMTP 异常 |
| `50011` | `FILE_STORAGE_FAILED` | 文件存储服务异常 | 对象存储/本地盘写失败 |

其余复用现有：资源不存在 `40401`、越权 `40301`、参数 `40001`、导出并发限流 `42901`。

---

## 8. 新增数据表

四张记录表的完整 DDL 已按 schema.sql 原风格（业务 ID 字符串主键、BIGINT 毫秒、无物理外键）追加至 **[schema.sql](./schema.sql) 第 10 节**，并已并入脚本头部的可重复执行 `DROP` 清单：

| 表 | 用途 | 关键设计 |
| --- | --- | --- |
| `email_record` | 邮件发送流水（验证码/报告/提醒） | 状态机 0排队→1已发/2失败；`related_id` 回链测评记录等业务 |
| `export_task` | 异步导出任务 | `params` 存筛选快照；`expires_at` 控制下载链接与文件清理 |
| `media_file` | 图片/视频统一元数据 | `storage` 区分 oss/vod；`object_key` 存 OSS 键或 VOD VideoId；`md5` 支持图片秒传 |
| `media_upload_part` | 分片上传进度审计 | 当前视频走 VOD 直传不写此表，保留给「不走 VOD 的 OSS 分片」兜底方案；`uk_part` 保证分片幂等 |

数据删除合规：`DELETE /user/data` 需同步物理删除 `media_file`（含对象存储文件）、`email_record`（保留 `scene=verify_code` 的除外）、`export_task` 及其产物。

---

## 9. 上线检查清单

- [ ] `mybatis-plus-spring-boot4-starter`，工程内无第二份 mybatis-spring 依赖；`mybatis-plus-join-boot-starter` 与 boot4 starter 经 `mvn dependency:tree` 验证兼容
- [ ] 补齐缺失依赖：`cn.idev.excel:fastexcel`（导出）、`spring-boot-starter-data-redis`（sa-token-redis-template 前置）；删除重复声明的 `aliyun-sdk-oss`
- [ ] `sa-token.jwt.secret-key` ≥ 32 字节且来自环境变量；`StpLogicJwtForMixing` 生效（token 可本地验签且 logout 后 Redis 会话即刻失效）
- [ ] refresh 轮换与 logout 全量吊销生效；认证失败返回 HTTP 200 + `40101/40102` 信封（浏览器 Network 面板验证前端静默续期链路）
- [ ] Sa-Token 拦截器白名单与 API.md 公开接口逐条比对（漏配会 40101，多配会裸奔）
- [ ] 邮件凭据不落库不入 git；验证码限流 Redis 键生效
- [ ] 上传接口完成：伪造扩展名、超限、空文件三类用例；VOD 转码回调**验签**通过、伪造回调被拒
- [ ] 阿里云 AK/SK 使用 RAM 子账号最小权限（OSS 指定 bucket + VOD 必要 action），密钥仅存环境变量
- [ ] fastjson 1.2.83 停维：新代码禁用、逐步迁 Jackson/mapstruct-plus；knife4j 生产环境 `production: true` 关闭
- [ ] 导出任务完成：越权拉取他人 taskId、过期链接、并发限制三类用例
- [ ] traceId 进 MDC 并出现在统一响应（契约 1.2）
- [ ] actuator `/health`（db/redis/mail）接入监控；SSE 路由已关反代缓冲
- [ ] API.md 与 `src/api/error-code.js` 已同步第 6/7 节新增内容
