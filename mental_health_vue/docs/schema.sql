-- =============================================================================
-- 心晴 · 心理健康教育 AI 助手 —— MySQL 建库建表脚本
-- 对应契约：docs/API.md（v1）  适配版本：MySQL 8.0.16+（依赖 utf8mb4 / JSON / 递归 CTE）
--
-- 约定（与 API.md 1.4 保持一致）
--   1. 主键 id 为「业务 ID 字符串」，与接口下发的 id 完全相同（sess-1001 / msg-1001-2 / art-001 …），
--      后端直接透传，避免自增 ID 与接口 ID 两套映射。
--   2. 时间戳列统一 BIGINT 存 Unix 毫秒（接口字段 createdAt / updatedAt / viewedAt 原样返回）。
--      脚本内用 UNIX_TIMESTAMP(...)*1000 生成，故执行前把会话时区设为 UTC。
--   3. 纯日期用 DATE / 展示型日期用 DATE（publishedAt 等在服务层格式化为 YYYY-MM-DD）。
--   4. 不建物理外键：心理数据需要 DELETE /user/data 物理删除与后续分库，级联关系统一由服务层实现，
--      仅保留必要索引。
--   5. 手机号/邮箱在库内加密或脱敏存储由后端决定；本脚本按「可检索的明文列 + 接口层脱敏下发」建模。
--
-- 执行：  mysql -u root -p < docs/schema.sql
-- =============================================================================

SET NAMES utf8mb4;
SET time_zone = '+00:00';

-- -----------------------------------------------------------------------------
-- 1. 建库
-- -----------------------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS `mental_health_ai`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE `mental_health_ai`;

-- 可重复执行：先按逆序清理
DROP TABLE IF EXISTS
  `media_upload_part`, `media_file`, `export_task`, `email_record`,
  `risk_event`, `sys_config`, `crisis_hotline`, `hot_question`, `chat_topic`,
  `hot_keyword`, `article_view_history`, `article_favorite`, `article`, `knowledge_category`,
  `emotion_checkin`, `emotion_tag`, `emotion_dict`,
  `assessment_answer`, `assessment_record`, `assessment_band`, `assessment_option`, `assessment_item`,
  `assessment_scale`, `assessment_category`,
  `chat_message`, `chat_session`, `user_refresh_token`, `user_settings`, `sys_user`;

-- -----------------------------------------------------------------------------
-- 2. 用户与鉴权
-- -----------------------------------------------------------------------------

-- 2.1 用户主表（对应接口 2.1 的 user 对象）
CREATE TABLE `sys_user` (
  `id`                VARCHAR(40)   NOT NULL COMMENT '业务ID，如 u-10086',
  `phone`             VARCHAR(32)   DEFAULT NULL COMMENT '手机号，登录账号之一',
  `email`             VARCHAR(128)  DEFAULT NULL COMMENT '邮箱，登录账号之一',
  `password_hash`     VARCHAR(100)  NOT NULL COMMENT 'BCrypt 摘要，禁止存明文',
  `nickname`          VARCHAR(60)   NOT NULL DEFAULT '' COMMENT '1~20 字，接口 PUT /user/profile 校验',
  `avatar`            VARCHAR(512)  DEFAULT NULL COMMENT '头像 URL（建议转存 CDN）',
  `role`              VARCHAR(20)   DEFAULT NULL COMMENT '身份标签，如「学生」',
  `identity`          VARCHAR(40)   DEFAULT NULL COMMENT '细分身份，如「在读研究生」；命中未成年需触发合规策略',
  `consultation_mode` VARCHAR(20)   NOT NULL DEFAULT 'supportive' COMMENT '默认对话风格 supportive/guide/cbt',
  `reminder`          TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '打卡提醒开关，与 user_settings.reminder_enabled 同源，以 settings 为准',
  `anonymous`         TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '是否匿名参与社区/统计',
  `status`            TINYINT(1)    NOT NULL DEFAULT 1 COMMENT '1 正常 0 冻结',
  `last_login_at`     BIGINT        DEFAULT NULL COMMENT '毫秒',
  `created_at`        BIGINT        NOT NULL COMMENT '毫秒，接口 user.createdAt 由此格式化为 YYYY-MM-DD HH:mm',
  `updated_at`        BIGINT        NOT NULL COMMENT '毫秒',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_phone` (`phone`),
  UNIQUE KEY `uk_user_email` (`email`),
  KEY `idx_user_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户';

-- 2.2 偏好设置（对应 7.3，一人一行）
CREATE TABLE `user_settings` (
  `user_id`             VARCHAR(40) NOT NULL,
  `theme`               VARCHAR(10) NOT NULL DEFAULT 'light'   COMMENT 'light/dark/system',
  `reminder_time`       VARCHAR(5)  NOT NULL DEFAULT '21:30'   COMMENT 'HH:mm',
  `reminder_enabled`    TINYINT(1)  NOT NULL DEFAULT 1,
  `crisis_auto_detect`  TINYINT(1)  NOT NULL DEFAULT 1         COMMENT '对话中危机语句自动识别',
  `share_for_research`  TINYINT(1)  NOT NULL DEFAULT 0         COMMENT '合规要求：默认必须为 0',
  `memory_enabled`      TINYINT(1)  NOT NULL DEFAULT 1         COMMENT '长期记忆用户偏好',
  `updated_at`          BIGINT      NOT NULL,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户偏好设置，PUT 为增量更新';

-- 2.3 刷新令牌（对应 2.3 /auth/refresh）
CREATE TABLE `user_refresh_token` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`     VARCHAR(40)     NOT NULL,
  `token`       VARCHAR(128)    NOT NULL COMMENT '接口返回的 refreshToken，如 rt_9f2c...',
  `expires_at`  BIGINT          NOT NULL COMMENT '毫秒',
  `revoked`     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT 'logout 置 1',
  `created_at`  BIGINT          NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_rt_token` (`token`),
  KEY `idx_rt_user` (`user_id`, `revoked`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='刷新令牌，支持多端';

-- -----------------------------------------------------------------------------
-- 3. AI 对话
-- -----------------------------------------------------------------------------

-- 3.1 会话（对应 3.1~3.6）
CREATE TABLE `chat_session` (
  `id`             VARCHAR(40)  NOT NULL COMMENT '如 sess-1001',
  `user_id`        VARCHAR(40)  NOT NULL,
  `title`          VARCHAR(120) NOT NULL DEFAULT '新的对话' COMMENT '首条消息后可由服务端改写为摘要',
  `mode`           VARCHAR(20)  NOT NULL DEFAULT 'supportive',
  `pinned`         TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '列表排序：置顶 > 最近更新',
  `dominant_mood`  VARCHAR(20)  DEFAULT NULL COMMENT '接口 mood：服务端识别的主导情绪中文名，可为 NULL',
  `message_count`  INT          NOT NULL DEFAULT 0 COMMENT '冗余计数，写消息时同步，供列表直接返回',
  `last_message_at` BIGINT      DEFAULT NULL COMMENT '毫秒；为空时列表回退用 created_at',
  `created_at`     BIGINT       NOT NULL,
  `updated_at`     BIGINT       NOT NULL,
  `deleted_at`     BIGINT       DEFAULT NULL COMMENT '软删时间；DELETE /user/data 需物理删除',
  PRIMARY KEY (`id`),
  KEY `idx_sess_user_list` (`user_id`, `deleted_at`, `pinned`, `updated_at`),
  KEY `idx_sess_title` (`user_id`, `title`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='对话会话';

-- 3.2 消息（对应 3.3 / 3.7 / 3.8 / 3.9 / 3.10）
CREATE TABLE `chat_message` (
  `id`           VARCHAR(40)  NOT NULL COMMENT '如 msg-1001-2，流式场景需在 meta 事件前先落库',
  `session_id`   VARCHAR(40)  NOT NULL,
  `user_id`      VARCHAR(40)  NOT NULL COMMENT '反馈分析与 /user/dashboard 统计需要，冗余保存',
  `seq`          INT          NOT NULL COMMENT '会话内序号，从 1 递增，保证历史与流式顺序一致',
  `role`         VARCHAR(16)  NOT NULL COMMENT 'user / assistant / system',
  `content`      LONGTEXT     NOT NULL COMMENT 'Markdown 源码，前端零依赖渲染',
  `emotion`      VARCHAR(20)  DEFAULT NULL COMMENT '本轮识别的用户情绪中文名',
  `risk_level`   VARCHAR(10)  NOT NULL DEFAULT 'low' COMMENT 'low/medium/high，每条 assistant 消息必填',
  `suggestions`  JSON         DEFAULT NULL COMMENT 'string[]，追问建议',
  `ref_articles` JSON         DEFAULT NULL COMMENT '[{id,title}]，注意 references 是 SQL 保留语义故改名',
  `mode`         VARCHAR(20)  DEFAULT NULL,
  `model`        VARCHAR(40)  DEFAULT NULL COMMENT '服务端最终决定并回显，如 mindllm-4o',
  `tokens`       INT          NOT NULL DEFAULT 0 COMMENT 'prompt + completion 总和，用于陪伴时长/统计',
  `latency_ms`   INT          DEFAULT NULL,
  `feedback`     TINYINT      NOT NULL DEFAULT 0 COMMENT '1 赞 / 0 未评价 / -1 踩',
  `feedback_at`  BIGINT       DEFAULT NULL,
  `aborted`      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '流被客户端中断，content 为已生成部分',
  `created_at`   BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_msg_seq` (`session_id`, `seq`),
  KEY `idx_msg_user_created` (`user_id`, `created_at`),
  KEY `idx_msg_risk` (`risk_level`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='对话消息';

-- -----------------------------------------------------------------------------
-- 4. 心理测评
-- -----------------------------------------------------------------------------

-- 4.1 量表分类（对应 4.1）
CREATE TABLE `assessment_category` (
  `code`    VARCHAR(20)  NOT NULL COMMENT '接口 category / categoryName 来源',
  `name`    VARCHAR(20)  NOT NULL,
  `icon`    VARCHAR(40)  DEFAULT NULL COMMENT 'Element Plus 图标组件名（PascalCase）',
  `color`   VARCHAR(10)  DEFAULT NULL COMMENT 'HEX 色值，前端直接用于标签',
  `sort_order` INT        NOT NULL DEFAULT 0,
  PRIMARY KEY (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表分类';

-- 4.2 量表头（对应 4.2 / 4.3）
CREATE TABLE `assessment_scale` (
  `id`             VARCHAR(30)  NOT NULL COMMENT '如 phq9，同时是 /assessments/{id}',
  `code`           VARCHAR(20)  NOT NULL COMMENT '展示编号 PHQ-9',
  `category`       VARCHAR(20)  NOT NULL COMMENT 'assessment_category.code',
  `title`          VARCHAR(80)  NOT NULL,
  `brief`          VARCHAR(255) NOT NULL DEFAULT '' COMMENT '列表副文案，参与 keyword 检索',
  `cover`          VARCHAR(512) DEFAULT NULL,
  `duration`       INT          NOT NULL DEFAULT 3 COMMENT '预计用时（分钟）',
  `question_count` INT          NOT NULL COMMENT '提交时校验 answers 数量，不足返回 40001',
  `take_count`     INT          NOT NULL DEFAULT 0 COMMENT '完成人数，sort=popular 依据',
  `public_at`      DATE         DEFAULT NULL COMMENT '接口 publicAt（YYYY-MM-DD）',
  `instruction`    TEXT         NOT NULL COMMENT '作答页指导语，Markdown',
  `score_multiply` DECIMAL(6,4) NOT NULL DEFAULT 1.0000 COMMENT '总分倍数，缺省 1',
  `risk_item_id`   VARCHAR(30)  DEFAULT NULL COMMENT '高危题 ID；该题 score>0 判定高危并覆盖为 severe',
  `follow_up`      TEXT         DEFAULT NULL COMMENT '命中高危题时的干预文案',
  `status`         TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '1 上架 0 下线',
  `sort_order`     INT          NOT NULL DEFAULT 0 COMMENT '缺省「运营推荐序」',
  `updated_at`     BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_scale_code` (`code`),
  KEY `idx_scale_list` (`status`, `category`, `sort_order`),
  KEY `idx_scale_popular` (`status`, `take_count`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表';

-- 4.3 题目（items[].id 必须稳定，不随版本变化）
CREATE TABLE `assessment_item` (
  `id`         VARCHAR(30)  NOT NULL COMMENT '如 phq9_1，提交答案时回传',
  `scale_id`   VARCHAR(30)  NOT NULL,
  `item_text`  VARCHAR(500) NOT NULL COMMENT '题干，text 易与类型词混淆故命名 item_text',
  `reverse`    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '反向计分：服务端按 max - score 计算',
  `sort_order` INT          NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_item_scale` (`scale_id`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表题目';

-- 4.4 选项（radio 的 value / label / score 全部来自本表，前端不硬编码）
CREATE TABLE `assessment_option` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `item_id`     VARCHAR(30)   NOT NULL,
  `scale_id`    VARCHAR(30)   NOT NULL COMMENT '冗余，便于按量表批量取题+选项',
  `option_key`  VARCHAR(10)   NOT NULL COMMENT '接口 items[].options[].option',
  `label`       VARCHAR(60)   NOT NULL,
  `score`       INT           NOT NULL COMMENT '原始分值（未做反向计分）',
  `sort_order`  INT           NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_opt_item_key` (`item_id`, `option_key`),
  KEY `idx_opt_scale` (`scale_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表选项';

-- 4.5 分档表（[min,max] 闭区间且不可重叠）
CREATE TABLE `assessment_band` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `scale_id`   VARCHAR(30)  NOT NULL,
  `min_score`  INT          NOT NULL,
  `max_score`  INT          NOT NULL,
  `level`      VARCHAR(24)  NOT NULL COMMENT 'normal/mild/moderate/moderately-severe/severe，扩展需同步前端映射',
  `name`       VARCHAR(40)  NOT NULL COMMENT '接口 levelName',
  `advice`     TEXT         NOT NULL COMMENT '兜底建议；AI 个性化 advice 优先级更高',
  `sort_order` INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  KEY `idx_band_scale` (`scale_id`, `min_score`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表分档';

-- 4.6 作答记录（对应 4.4 / 4.5 / 4.6）
CREATE TABLE `assessment_record` (
  `id`           VARCHAR(40)  NOT NULL COMMENT '如 rec-8a2b',
  `user_id`      VARCHAR(40)  NOT NULL,
  `scale_id`     VARCHAR(30)  NOT NULL,
  `scale_code`   VARCHAR(20)  NOT NULL COMMENT '快照：量表改版后历史结果仍可比对',
  `scale_title`  VARCHAR(80)  NOT NULL COMMENT '快照',
  `score`        INT          NOT NULL COMMENT '服务端计分的最终总分',
  `max_score`    INT          NOT NULL COMMENT '快照：单题最高分 × 题数 × scoreMultiply',
  `level`        VARCHAR(24)  NOT NULL,
  `level_name`   VARCHAR(40)  NOT NULL,
  `advice`       TEXT         DEFAULT NULL COMMENT 'Markdown，可为 AI 生成',
  `risk_flag`    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 时前端渲染红色 el-alert + 热线入口',
  `risk_message` VARCHAR(500) DEFAULT NULL COMMENT '一般取 scale.follow_up',
  `duration_sec` INT          DEFAULT NULL COMMENT '实际作答用时，可选埋点',
  `created_at`   BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_rec_user` (`user_id`, `created_at`),
  KEY `idx_rec_user_scale` (`user_id`, `scale_id`),
  KEY `idx_rec_risk` (`risk_flag`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='测评结果记录';

-- 4.7 逐题答案（仅详情接口返回 answers）
CREATE TABLE `assessment_answer` (
  `id`          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `record_id`   VARCHAR(40) NOT NULL,
  `item_id`     VARCHAR(30) NOT NULL,
  `option_key`  VARCHAR(10) NOT NULL,
  `score`       INT         NOT NULL COMMENT '接口回传的原始分值',
  `final_score` INT         NOT NULL COMMENT '反向计分后的实际计入分，便于复算与审计',
  `sort_order`  INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ans_record_item` (`record_id`, `item_id`),
  KEY `idx_ans_item` (`item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='测评逐题答案';

-- -----------------------------------------------------------------------------
-- 5. 知识库
-- -----------------------------------------------------------------------------

CREATE TABLE `knowledge_category` (
  `code`       VARCHAR(20) NOT NULL COMMENT '文章分类 code；接口首项 all 由服务层拼装，不入库',
  `name`       VARCHAR(20) NOT NULL,
  `sort_order` INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识分类，接口 count 由文章表统计';

CREATE TABLE `hot_keyword` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `keyword`    VARCHAR(40) NOT NULL,
  `sort_order` INT         NOT NULL DEFAULT 0 COMMENT 'GET /knowledge/hot-keywords 的返回顺序',
  `status`     TINYINT(1)  NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_keyword` (`keyword`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='搜索热词';

-- 5.1 文章（列表不返回 body，故 body 与列表字段同表、由服务层裁剪列）
CREATE TABLE `article` (
  `id`           VARCHAR(30)  NOT NULL COMMENT '如 art-001',
  `title`        VARCHAR(150) NOT NULL,
  `summary`      VARCHAR(500) NOT NULL DEFAULT '',
  `cover`        VARCHAR(512) DEFAULT NULL COMMENT '建议返回自有 CDN 地址',
  `category`     VARCHAR(20)  NOT NULL,
  `tags`         JSON         DEFAULT NULL COMMENT 'string[]，如 ["焦虑","情绪调节"]',
  `author`       VARCHAR(60)  DEFAULT NULL,
  `body`         LONGTEXT     NOT NULL COMMENT 'Markdown 全文；##/### 供前端生成目录',
  `read_minutes` INT          NOT NULL DEFAULT 5,
  `view_count`   INT          NOT NULL DEFAULT 0 COMMENT 'GET 详情即阅读上报，此处 +1',
  `like_count`   INT          NOT NULL DEFAULT 0,
  `favorite_count` INT        NOT NULL DEFAULT 0,
  `published_at` DATE         NOT NULL COMMENT 'sort=latest 依据',
  `status`       TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '0 下架；浏览历史里 article 为 null 即因下架',
  `created_at`   BIGINT       NOT NULL,
  `updated_at`   BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_art_list` (`status`, `category`, `published_at`),
  KEY `idx_art_hot` (`status`, `view_count`),
  FULLTEXT KEY `ft_art_search` (`title`, `summary`) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='科普文章';

CREATE TABLE `article_favorite` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`    VARCHAR(40) NOT NULL,
  `article_id` VARCHAR(30) NOT NULL,
  `created_at` BIGINT      NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fav` (`user_id`, `article_id`) COMMENT '收藏接口为幂等切换，靠唯一键 INSERT/DELETE',
  KEY `idx_fav_user` (`user_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文章收藏';

CREATE TABLE `article_view_history` (
  `id`        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`   VARCHAR(40) NOT NULL,
  `article_id` VARCHAR(30) NOT NULL,
  `viewed_at` BIGINT      NOT NULL COMMENT '接口 viewedAt；同一文章重复阅读只更新时间戳',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_history` (`user_id`, `article_id`) COMMENT '接口最多 20 条，服务端写满后删除最旧',
  KEY `idx_history_user` (`user_id`, `viewed_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='阅读历史';

-- -----------------------------------------------------------------------------
-- 6. 情绪打卡
-- -----------------------------------------------------------------------------

-- 6.1 情绪字典（GET /emotions/meta 的 moods，前端不硬编码）
CREATE TABLE `emotion_dict` (
  `code`       VARCHAR(20) NOT NULL,
  `label`      VARCHAR(20) NOT NULL COMMENT '中文名，如「愉悦」',
  `emoji`      VARCHAR(8)  NOT NULL COMMENT 'utf8mb4 才能存 emoji',
  `valence`    VARCHAR(10) NOT NULL COMMENT 'positive/neutral/negative，统计正负占比',
  `color`      VARCHAR(10) NOT NULL COMMENT 'HEX，趋势图描点与月历热力必须下发',
  `sort_order` INT         NOT NULL DEFAULT 0,
  `status`     TINYINT(1)  NOT NULL DEFAULT 1,
  PRIMARY KEY (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='情绪字典';

CREATE TABLE `emotion_tag` (
  `label`      VARCHAR(20) NOT NULL COMMENT '打卡标签，接口直接返回字符串数组',
  `sort_order` INT         NOT NULL DEFAULT 0,
  `status`     TINYINT(1)  NOT NULL DEFAULT 1,
  PRIMARY KEY (`label`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='情绪标签字典';

-- 6.2 打卡（POST /emotions 同日覆盖 → 唯一键保证幂等）
CREATE TABLE `emotion_checkin` (
  `id`           VARCHAR(40) NOT NULL COMMENT '如 emo-7c1d',
  `user_id`      VARCHAR(40) NOT NULL,
  `checkin_date` DATE        NOT NULL COMMENT '接口 date（YYYY-MM-DD），服务端按用户时区归属',
  `mood`         VARCHAR(20) NOT NULL COMMENT 'emotion_dict.code',
  `score`        TINYINT     NOT NULL DEFAULT 3 COMMENT '能量值 1~5',
  `tags`         JSON        DEFAULT NULL COMMENT 'string[]，取自 emotion_tag',
  `note`         VARCHAR(200) DEFAULT NULL COMMENT '超长由服务端截断到 200 字',
  `session_id`   VARCHAR(40)  DEFAULT NULL COMMENT '「从对话转打卡」溯源',
  `created_at`   BIGINT      NOT NULL,
  `updated_at`   BIGINT      NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_checkin_day` (`user_id`, `checkin_date`) COMMENT '重复提交用 ON DUPLICATE KEY UPDATE 覆盖',
  KEY `idx_checkin_month` (`user_id`, `checkin_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='情绪打卡';

-- -----------------------------------------------------------------------------
-- 7. 运营配置与危机资源
-- -----------------------------------------------------------------------------

-- 7.1 空会话主题卡片（GET /chat/topics）
CREATE TABLE `chat_topic` (
  `topic_key`   VARCHAR(30)  NOT NULL COMMENT '接口 key',
  `title`       VARCHAR(60)  NOT NULL,
  `description` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '接口 desc，desc 是保留字故改名',
  `icon`        VARCHAR(40)  NOT NULL COMMENT 'Element Plus 图标组件名',
  `question`    VARCHAR(500) NOT NULL COMMENT '点击后实际发送给 AI 的完整问句',
  `sort_order`  INT          NOT NULL DEFAULT 0,
  `status`      TINYINT(1)   NOT NULL DEFAULT 1,
  PRIMARY KEY (`topic_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='对话主题卡片';

-- 7.2 热门提问（GET /chat/hot-questions）
CREATE TABLE `hot_question` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `content`    VARCHAR(200) NOT NULL,
  `sort_order` INT          NOT NULL DEFAULT 0,
  `status`     TINYINT(1)   NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='热门提问胶囊';

-- 7.3 危机热线（GET /crisis/resources，高优先级运营配置，需可热更新）
CREATE TABLE `crisis_hotline` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `label`      VARCHAR(80) NOT NULL,
  `phone`      VARCHAR(24) NOT NULL,
  `region`     VARCHAR(40) DEFAULT NULL COMMENT '属地化：按 IP/注册地区匹配，NULL 为全国通用',
  `sort_order` INT         NOT NULL DEFAULT 0,
  `enabled`    TINYINT(1)  NOT NULL DEFAULT 1,
  PRIMARY KEY (`id`),
  KEY `idx_hotline_region` (`enabled`, `region`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='求助热线';

-- 7.4 通用 KV 配置（免责声明、模型名、限流阈值等热更新项）
CREATE TABLE `sys_config` (
  `config_key`   VARCHAR(64)  NOT NULL,
  `config_value` TEXT         NOT NULL,
  `remark`       VARCHAR(200) DEFAULT NULL,
  `updated_at`   BIGINT       NOT NULL,
  PRIMARY KEY (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统配置';

-- 7.5 风险事件（可选，合规审计与干预回执；不影响接口契约）
CREATE TABLE `risk_event` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id`    VARCHAR(40) DEFAULT NULL,
  `message_id` VARCHAR(40) DEFAULT NULL,
  `source`     VARCHAR(20) NOT NULL COMMENT 'chat / assessment',
  `level`      VARCHAR(10) NOT NULL COMMENT 'medium / high',
  `hit_rule`   VARCHAR(60) DEFAULT NULL COMMENT '命中规则或关键词，便于回溯',
  `created_at` BIGINT      NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_risk_user` (`user_id`, `created_at`),
  KEY `idx_risk_level` (`level`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='危机命中事件（可选）';

-- =============================================================================
-- 8. 初始化数据（示例）
--    演示用户密码明文为 123456，password_hash 请替换为真实 BCrypt 摘要。
-- =============================================================================

-- 8.1 用户与设置
INSERT INTO `sys_user`
  (id, phone, email, password_hash, nickname, avatar, role, identity, consultation_mode, reminder, anonymous, status, last_login_at, created_at, updated_at)
VALUES
  ('u-10086', '13800006688', 'qingtian@example.com',
   '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi',
   '晴天', '', '学生', '在读研究生', 'supportive', 1, 1, 1,
   UNIX_TIMESTAMP('2026-09-18 09:12:03')*1000,
   UNIX_TIMESTAMP('2026-05-12 20:14:00')*1000,
   UNIX_TIMESTAMP('2026-09-18 09:12:03')*1000),
  ('u-10087', '13900002233', NULL,
   '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi',
   '小满', NULL, '职场人', '应届毕业生', 'cbt', 1, 0, 1, NULL,
   UNIX_TIMESTAMP('2026-08-01 10:00:00')*1000,
   UNIX_TIMESTAMP('2026-08-01 10:00:00')*1000);

-- 注意：接口 user.phone 必须脱敏后下发（138****6688），库内保留完整号码仅供登录匹配

INSERT INTO `user_settings`
  (user_id, theme, reminder_time, reminder_enabled, crisis_auto_detect, share_for_research, memory_enabled, updated_at)
VALUES
  ('u-10086', 'light', '21:30', 1, 1, 0, 1, UNIX_TIMESTAMP('2026-09-18 09:12:03')*1000),
  ('u-10087', 'system', '08:30', 1, 1, 0, 0, UNIX_TIMESTAMP('2026-09-10 18:00:00')*1000);

INSERT INTO `user_refresh_token` (user_id, token, expires_at, revoked, created_at) VALUES
  ('u-10086', 'rt_9f2c8a41d6e74b0f', UNIX_TIMESTAMP('2026-09-25 09:12:03')*1000, 0, UNIX_TIMESTAMP('2026-09-18 09:12:03')*1000);

-- 8.2 情绪字典与标签（严格对应 API.md 6.1）
INSERT INTO `emotion_dict` (code, label, emoji, valence, color, sort_order) VALUES
  ('happy',     '愉悦', '😊', 'positive', '#e0a33f', 1),
  ('calm',      '平静', '😌', 'positive', '#5b8c7b', 2),
  ('expectant', '期待', '🤩', 'positive', '#4a90a4', 3),
  ('tired',     '疲惫', '😪', 'neutral',  '#93a29c', 4),
  ('anxious',   '焦虑', '😰', 'negative', '#d98c5f', 5),
  ('angry',     '烦躁', '😣', 'negative', '#e07a5f', 6),
  ('sad',       '低落', '😔', 'negative', '#7b8cb8', 7);

INSERT INTO `emotion_tag` (label, sort_order) VALUES
  ('学习',1),('工作',2),('社交',3),('家庭',4),('恋爱',5),('身体',6),
  ('睡眠',7),('经济',8),('未来',9),('娱乐',10),('独处',11),('被认可',12);

-- 8.3 打卡示例：近 30 天有断档（08-27、09-03、09-06 缺），便于验证趋势断线与 streak_days
--     真实写入时 checkin_date 由服务端按用户时区取「当天」，不接受前端传入
INSERT INTO `emotion_checkin` (id, user_id, checkin_date, mood, score, tags, note, session_id, created_at, updated_at) VALUES
  ('emo-0001','u-10086','2026-08-24','calm',   4,'["睡眠","独处"]','散步 30 分钟，睡得比较沉',NULL,UNIX_TIMESTAMP('2026-08-24 21:40:00')*1000,UNIX_TIMESTAMP('2026-08-24 21:40:00')*1000),
  ('emo-0002','u-10086','2026-08-25','anxious',2,'["学习","未来"]','导师反馈改三版，有点慌','sess-1001',UNIX_TIMESTAMP('2026-08-25 23:05:00')*1000,UNIX_TIMESTAMP('2026-08-25 23:05:00')*1000),
  ('emo-0003','u-10086','2026-08-26','anxious',2,'["学习"]','',NULL,UNIX_TIMESTAMP('2026-08-26 22:10:00')*1000,UNIX_TIMESTAMP('2026-08-26 22:10:00')*1000),
  ('emo-0004','u-10086','2026-08-28','tired',  2,'["睡眠","工作"]','只睡了 5 小时',NULL,UNIX_TIMESTAMP('2026-08-28 08:12:00')*1000,UNIX_TIMESTAMP('2026-08-28 08:12:00')*1000),
  ('emo-0005','u-10086','2026-09-01','happy',  4,'["社交","娱乐"]','和室友吃了火锅',NULL,UNIX_TIMESTAMP('2026-09-01 20:30:00')*1000,UNIX_TIMESTAMP('2026-09-01 20:30:00')*1000),
  ('emo-0006','u-10086','2026-09-02','happy',  5,'["学习","被认可"]','组会讲顺了','sess-1002',UNIX_TIMESTAMP('2026-09-02 22:00:00')*1000,UNIX_TIMESTAMP('2026-09-02 22:00:00')*1000),
  ('emo-0007','u-10086','2026-09-05','calm',   4,'["独处"]','',NULL,UNIX_TIMESTAMP('2026-09-05 21:50:00')*1000,UNIX_TIMESTAMP('2026-09-05 21:50:00')*1000),
  ('emo-0008','u-10086','2026-09-09','sad',    2,'["家庭"]','和家里通电话不太愉快',NULL,UNIX_TIMESTAMP('2026-09-09 22:30:00')*1000,UNIX_TIMESTAMP('2026-09-09 22:30:00')*1000),
  ('emo-0009','u-10086','2026-09-14','expectant',4,'["未来"]','开始改论文了，有点盼头',NULL,UNIX_TIMESTAMP('2026-09-14 21:20:00')*1000,UNIX_TIMESTAMP('2026-09-14 21:20:00')*1000),
  ('emo-0010','u-10086','2026-09-16','angry',  2,'["学习","社交"]','工位被占了，一整天不顺',NULL,UNIX_TIMESTAMP('2026-09-16 19:05:00')*1000,UNIX_TIMESTAMP('2026-09-16 19:05:00')*1000),
  ('emo-0011','u-10086','2026-09-17','calm',   3,'["睡眠"]','',NULL,UNIX_TIMESTAMP('2026-09-17 23:00:00')*1000,UNIX_TIMESTAMP('2026-09-17 23:00:00')*1000);

-- 演示「同日重复打卡只保留一条」：第二条走 ON DUPLICATE KEY UPDATE 覆盖第一条
INSERT INTO `emotion_checkin`
  (id, user_id, checkin_date, mood, score, tags, note, session_id, created_at, updated_at)
VALUES
  ('emo-0011','u-10086','2026-09-17','calm',4,'["睡眠","独处"]','散步 30 分钟',NULL,
   UNIX_TIMESTAMP('2026-09-17 23:00:00')*1000, UNIX_TIMESTAMP('2026-09-18 07:20:00')*1000)
ON DUPLICATE KEY UPDATE
  mood = VALUES(mood), score = VALUES(score), tags = VALUES(tags),
  note = VALUES(note), updated_at = VALUES(updated_at);

-- 8.4 量表分类与内置 6 个量表（对应 API.md 9.4）
INSERT INTO `assessment_category` (code, name, icon, color, sort_order) VALUES
  ('mood',    '情绪状态', 'Sunny',      '#e0a33f', 1),
  ('anxiety', '焦虑压力', 'Lightning',  '#5b8c7b', 2),
  ('sleep',   '睡眠质量', 'Moon',       '#8b7bd8', 3),
  ('social',  '人际适应', 'Connection', '#4a90a4', 4);

INSERT INTO `assessment_scale`
  (id, code, category, title, brief, cover, duration, question_count, take_count, public_at,
   instruction, score_multiply, risk_item_id, follow_up, status, sort_order, updated_at)
VALUES
  ('phq9','PHQ-9','mood','PHQ-9 抑郁情绪自评量表',
   '近两周情绪低落、兴趣减退的频率筛查，9 题 3 分钟完成',NULL,3,9,128460,'2024-03-18',
   '在最近 **两周** 里，你有以下问题出现多久？请凭第一感觉作答，没有对错之分。',
   1.0000,'phq9_9',
   '你勾选了第 9 题（自我伤害念头），这不是你的错，也不代表你必须独自面对。请联系学校心理咨询中心或拨打 400-161-9995，24 小时都有人接听。',
   1,1,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('gad7','GAD-7','anxiety','GAD-7 焦虑情绪自评量表',
   '近两周紧张、担忧与难以放松的程度筛查',NULL,2,7,96320,'2024-03-18',
   '在最近 **两周** 里，你有以下问题出现多久？凭第一感觉作答即可。',
   1.0000,NULL,NULL,1,2,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('pss10','PSS-10','anxiety','PSS-10 知觉压力量表',
   '近一个月对压力事件的主观感受，含反向计分题',NULL,4,10,54110,'2024-05-06',
   '请回想 **最近一个月**，按你当时的真实感受选择频率。',
   1.0000,NULL,NULL,1,3,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('isi','ISI','sleep','ISI 失眠严重程度指数',
   '入睡、维持、早醒及日间影响的 7 题自评',NULL,3,7,47220,'2024-06-11',
   '请评估 **最近两周** 睡眠问题的严重程度。',
   1.0000,NULL,NULL,1,4,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('ucla3','UCLA-3','social','UCLA-3 孤独感量表（简版）',
   '3 题快速筛查归属感缺失，单题 0~8 分',NULL,1,3,38900,'2024-07-02',
   '以下 3 句话描述了一些人在社交中的感受，请选择最符合你近两周状态的频率。',
   1.0000,NULL,NULL,
   1,5,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('who5','WHO-5','mood','WHO-5 身心健康指数',
   '世界卫生组织 5 项身心健康指数，分值越低越需关注',NULL,2,5,71540,'2024-04-15',
   '在 **最近两周** 内，你出现下列感受的频率如何？',
   4.0000,NULL,NULL,1,6,UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000);

-- 说明：
--  1) ucla3 满分 = 8 × 3 × 1 = 24。API.md 9.4 写的 scoreMultiply=3 与满分 24 不自洽，
--     此处按满分 24 取 1；若确需 ×3，请把 maxScore 同步改为 72，否则前端仪表盘比例会失真。
--  2) who5 采用官方算法：5 题、每题贡献 0~5 分（原始累加满分 25），×4.0000 后得到 0~100 指数。
--     选项 score 已按「正向」写入（选「所有时间」计 5 分），故 assessment_item.reverse 全为 0。
--  3) who5 的 riskItem 留空：契约里「该题 score > 0 即高危」与 WHO-5 的计分方向相反
--     （本表 score 越高越健康，选「所有时间」得 5 分，沿用会几乎把所有人判成高危）。
--     建议后端改为「总分 < 50 触发提示」，或为该量表单独加一个 riskRule 字段，不要沿用 riskItem 语义。

-- PHQ-9 题目
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('phq9_1','phq9','做事时提不起劲或没有兴趣',0,1),
  ('phq9_2','phq9','感到心情低落、沮丧或绝望',0,2),
  ('phq9_3','phq9','入睡困难、睡不安稳或睡得过多',0,3),
  ('phq9_4','phq9','感到疲倦或没有活力',0,4),
  ('phq9_5','phq9','食欲不振或吃太多',0,5),
  ('phq9_6','phq9','觉得自己很糟，或觉得自己让家人失望',0,6),
  ('phq9_7','phq9','难以集中注意力，例如阅读报纸或看电视时',0,7),
  ('phq9_8','phq9','动作或说话缓慢到别人已察觉，或相反——烦躁、坐立不安',0,8),
  ('phq9_9','phq9','有不如死掉或用某种方式伤害自己的念头',0,9);

-- GAD-7 题目
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('gad7_1','gad7','感到紧张、焦虑或急切',0,1),
  ('gad7_2','gad7','不能停止或控制担忧',0,2),
  ('gad7_3','gad7','对各种各样的事情担忧过多',0,3),
  ('gad7_4','gad7','很难放松下来',0,4),
  ('gad7_5','gad7','由于不安而无法静坐',0,5),
  ('gad7_6','gad7','变得容易烦恼或急躁',0,6),
  ('gad7_7','gad7','感到似乎将有可怕的事情发生而害怕',0,7);

-- PSS-10 题目（3/4/5/8/10 为反向计分，服务端按 max - score 处理）
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('pss10_1','pss10','上个月，你有多经常地被意想不到的事情搞得心烦意乱？',0,1),
  ('pss10_2','pss10','上个月，你有多经常地感觉自己无法控制生活中重要的事情？',0,2),
  ('pss10_3','pss10','上个月，你有多经常地感到紧张和有压力？',1,3),
  ('pss10_4','pss10','上个月，你有多经常地觉得自己有信心处理好个人问题？',1,4),
  ('pss10_5','pss10','上个月，你有多经常地感到事情是顺着你的意思走的？',1,5),
  ('pss10_6','pss10','上个月，你有多经常地发现自己无法应付所有必须做的事情？',0,6),
  ('pss10_7','pss10','上个月，你有多经常能控制生活中令人烦躁的事情？',0,7),
  ('pss10_8','pss10','上个月，你有多经常地感到自己能够处理个人问题？',1,8),
  ('pss10_9','pss10','上个月，你有多经常觉得无法掌控时间、应付不了各种烦扰？',0,9),
  ('pss10_10','pss10','上个月，你有多经常觉得所担心的事情正在累积、超出你能应付的范围？',1,10);

-- ISI 题目
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('isi_1','isi','入睡困难的严重程度',0,1),
  ('isi_2','isi','夜间易醒的严重程度',0,2),
  ('isi_3','isi','早醒后无法再入睡的严重程度',0,3),
  ('isi_4','isi','对总睡眠时间的不满意程度',0,4),
  ('isi_5','isi','对总体睡眠质量的不满意程度',0,5),
  ('isi_6','isi','睡眠问题对同住者或同事造成困扰的程度',0,6),
  ('isi_7','isi','睡眠问题造成日间困倦、疲乏、心境或状态受损的程度',0,7);

-- UCLA-3 题目（选项文案请按你们采用的量表版本核对）
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('ucla3_1','ucla3','我感到没有同伴、没有可以依托的人',0,1),
  ('ucla3_2','ucla3','我感到被排斥、没有归属',0,2),
  ('ucla3_3','ucla3','我不能算合群、与他人缺乏亲密感',0,3);

-- WHO-5 题目（官方 5 题均为正向表述；分值方向见上方「说明 2」）
INSERT INTO `assessment_item` (id, scale_id, item_text, reverse, sort_order) VALUES
  ('who5_1','who5','我觉得抬头挺胸、有精神',0,1),
  ('who5_2','who5','我做事时专注且愉快',0,2),
  ('who5_3','who5','我感到放松、没有压力',0,3),
  ('who5_4','who5','我的精力充沛',0,4),
  ('who5_5','who5','我乐观地面对生活',0,5);

-- 选项：PHQ-9 / GAD-7 共用「近两周频率」四档，按题目批量生成，避免 64 行重复 INSERT
INSERT INTO `assessment_option` (item_id, scale_id, option_key, label, score, sort_order)
SELECT i.id, i.scale_id, t.k, t.label, t.sc, t.so
FROM `assessment_item` i
JOIN (
  SELECT '0' AS k, '完全不会' AS label, 0 AS sc, 1 AS so
  UNION ALL SELECT '1', '有几天',       1, 2
  UNION ALL SELECT '2', '一半以上天数', 2, 3
  UNION ALL SELECT '3', '几乎每天',     3, 4
) t
WHERE i.scale_id IN ('phq9','gad7');

-- PSS-10 / ISI：五档（0~4）
INSERT INTO `assessment_option` (item_id, scale_id, option_key, label, score, sort_order)
SELECT i.id, i.scale_id, t.k, t.label, t.sc, t.so
FROM `assessment_item` i
JOIN (
  SELECT '0' AS k, '从不' AS label, 0 AS sc, 1 AS so
  UNION ALL SELECT '1', '偶尔',     1, 2
  UNION ALL SELECT '2', '有时',     2, 3
  UNION ALL SELECT '3', '经常',     3, 4
  UNION ALL SELECT '4', '几乎总是', 4, 5
) t
WHERE i.scale_id = 'pss10';

INSERT INTO `assessment_option` (item_id, scale_id, option_key, label, score, sort_order)
SELECT i.id, i.scale_id, t.k, t.label, t.sc, t.so
FROM `assessment_item` i
JOIN (
  SELECT '0' AS k, '无' AS label, 0 AS sc, 1 AS so
  UNION ALL SELECT '1', '轻微',     1, 2
  UNION ALL SELECT '2', '中等',     2, 3
  UNION ALL SELECT '3', '严重',     3, 4
  UNION ALL SELECT '4', '非常严重', 4, 5
) t
WHERE i.scale_id = 'isi';

-- UCLA-3：0~8 九档
INSERT INTO `assessment_option` (item_id, scale_id, option_key, label, score, sort_order)
SELECT i.id, i.scale_id, t.k, t.label, t.sc, t.so
FROM `assessment_item` i
JOIN (
  SELECT '0' AS k, '从不' AS label, 0 AS sc, 1 AS so
  UNION ALL SELECT '1', '几乎从不',   1, 2
  UNION ALL SELECT '2', '偶尔一次',   2, 3
  UNION ALL SELECT '3', '偶尔两次',   3, 4
  UNION ALL SELECT '4', '经常',       4, 5
  UNION ALL SELECT '5', '几乎每天',   5, 6
  UNION ALL SELECT '6', '每天多数时候', 6, 7
  UNION ALL SELECT '7', '总是如此（多数日子）', 7, 8
  UNION ALL SELECT '8', '总是如此（所有日子）', 8, 9
) t
WHERE i.scale_id = 'ucla3';

-- WHO-5：0~5 六档；score 为「健康方向」贡献分（所有时间=5，没有=0），累加满分 25 后 ×4 得指数
INSERT INTO `assessment_option` (item_id, scale_id, option_key, label, score, sort_order)
SELECT i.id, i.scale_id, t.k, t.label, t.sc, t.so
FROM `assessment_item` i
JOIN (
  SELECT '0' AS k, '所有时间'   AS label, 5 AS sc, 1 AS so
  UNION ALL SELECT '1', '大部分时间',   4, 2
  UNION ALL SELECT '2', '超过一半时间', 3, 3
  UNION ALL SELECT '3', '差不多一半',   2, 4
  UNION ALL SELECT '4', '少于一半',     1, 5
  UNION ALL SELECT '5', '没有',         0, 6
) t
WHERE i.scale_id = 'who5';

-- 分档表（闭区间、不重叠、按分数升序）
INSERT INTO `assessment_band` (scale_id, min_score, max_score, level, name, advice, sort_order) VALUES
  ('phq9',0,4,'normal','无或极轻微','情绪状态平稳，保持规律作息与运动即可。',1),
  ('phq9',5,9,'mild','轻度抑郁倾向','留意近期压力源，尝试每天记录一件顺利的小事；持续两周以上可预约学校心理咨询中心。',2),
  ('phq9',10,14,'moderate','中度抑郁倾向','情绪已影响到日常功能，建议预约学校心理咨询中心做一次评估访谈。',3),
  ('phq9',15,19,'moderately-severe','中重度抑郁倾向','建议尽快由精神科或心理中心专业人员评估，不宜只靠自助调节。',4),
  ('phq9',20,27,'severe','重度抑郁倾向','请立即联系专业机构或家人陪同就诊，可拨打 400-161-9995 获取当下支持。',5),

  ('gad7',0,4,'normal','无明显焦虑','状态平稳，保持现有节奏。',1),
  ('gad7',5,9,'mild','轻度焦虑倾向','焦虑处于可提示范围，练习腹式呼吸与着陆技术，减少咖啡因有助缓解。',2),
  ('gad7',10,14,'moderate','中度焦虑倾向','建议预约心理咨询，配合规律的放松训练。',3),
  ('gad7',15,21,'severe','重度焦虑倾向','建议由精神科专业人员评估是否需要干预。',4),

  ('pss10',0,13,'normal','压力水平正常','应对资源较充足，继续保持。',1),
  ('pss10',14,21,'mild','中等压力（需留意）','压力已可感知，建议做一周睡眠与任务量记录。',2),
  ('pss10',22,29,'moderate','较高压力','学业或工作负荷偏重，建议拆任务并向同学、导师求助。',3),
  ('pss10',30,40,'severe','高压力','长期高压会损伤睡眠与免疫，建议尽快与学校心理中心或校医院沟通。',4),

  ('isi',0,7,'normal','无明显失眠','睡眠状况良好。',1),
  ('isi',8,14,'mild','轻度失眠','固定起床时间、床只用于睡觉，通常 1~2 周可见改善。',2),
  ('isi',15,21,'moderate','中度失眠','建议尝试 CBT-I 睡眠限制训练，必要时就医。',3),
  ('isi',22,28,'severe','重度失眠','影响日间功能，请到睡眠专科或精神科就诊。',4),

  ('ucla3',0,5,'normal','孤独感较低','社交连接良好。',1),
  ('ucla3',6,11,'mild','轻度孤独感','主动约一次线下活动或联系一位老朋友，往往比等待更有效。',2),
  ('ucla3',12,18,'moderate','中度孤独感','建议加入固定的小型社群（社团、运动小组），提升稳定连接。',3),
  ('ucla3',19,24,'severe','重度孤独感','长期孤独与抑郁风险相关，建议与心理咨询师聊聊人际部分。',4),

  ('who5',0,49,'severe','很低，需重点关注','得分偏低提示近期状态不佳，建议尽快寻求专业支持，勿独自硬扛。',1),
  ('who5',50,71,'moderate','偏低，值得留意','情绪资源消耗较多，可安排一周的低刺激自我照顾。',2),
  ('who5',72,100,'normal','良好','状态良好，继续保持。',3);

-- 8.5 测评记录示例（服务端计分后的落库形态）
INSERT INTO `assessment_record`
  (id, user_id, scale_id, scale_code, scale_title, score, max_score, level, level_name,
   advice, risk_flag, risk_message, duration_sec, created_at)
VALUES
  ('rec-8a2b','u-10086','phq9','PHQ-9','PHQ-9 抑郁情绪自评量表',12,27,'moderate','中度抑郁倾向',
   '你的 9 项里有 5 项落在「一半以上天数」，其中睡眠与精力两项最突出。这提示存在中度抑郁倾向，尚不构成诊断，建议预约学校心理咨询中心做一次评估访谈；在此之前，把起床时间固定下来比强迫自己「想开点」更有效。',
   0,'',172,UNIX_TIMESTAMP('2026-09-11 20:31:20')*1000),
  ('rec-8a2c','u-10086','gad7','GAD-7','GAD-7 焦虑情绪自评量表',9,21,'mild','轻度焦虑倾向',
   '得分 9/21，处于轻度焦虑区间，接近中度分界线。担忧内容集中在答辩与导师评价，属于可预期的情境性焦虑。建议答辩前做一次 4-7-8 呼吸练习，并提前把问题写在纸上外化。',
   0,'',96,UNIX_TIMESTAMP('2026-09-12 21:02:10')*1000);

-- 逐题答案（final_score 为反向计分后的计入分；PHQ-9 无反向题故与 score 相同）
INSERT INTO `assessment_answer` (record_id, item_id, option_key, score, final_score, sort_order) VALUES
  ('rec-8a2b','phq9_1','2',2,2,1),('rec-8a2b','phq9_2','1',1,1,2),
  ('rec-8a2b','phq9_3','2',2,2,3),('rec-8a2b','phq9_4','2',2,2,4),
  ('rec-8a2b','phq9_5','1',1,1,5),('rec-8a2b','phq9_6','2',2,2,6),
  ('rec-8a2b','phq9_7','1',1,1,7),('rec-8a2b','phq9_8','0',0,0,8),
  ('rec-8a2b','phq9_9','0',0,0,9),
  ('rec-8a2c','gad7_1','2',2,2,1),('rec-8a2c','gad7_2','1',1,1,2),
  ('rec-8a2c','gad7_3','2',2,2,3),('rec-8a2c','gad7_4','1',1,1,4),
  ('rec-8a2c','gad7_5','1',1,1,5),('rec-8a2c','gad7_6','0',0,0,6),
  ('rec-8a2c','gad7_7','2',2,2,7);

-- 反向计分示例：PSS-10 满分 4，第 4 题选「几乎总是」(score=4) → final_score = 4 - 4 = 0
-- 说明：rec-8a2d 故意不落 assessment_record（本脚本不建物理外键），仅演示 answers 的存法
INSERT INTO `assessment_answer` (record_id, item_id, option_key, score, final_score, sort_order) VALUES
  ('rec-8a2d','pss10_1','3',3,3,1),
  ('rec-8a2d','pss10_4','4',4,0,4);

-- 8.6 会话与消息
INSERT INTO `chat_session`
  (id, user_id, title, mode, pinned, dominant_mood, message_count, last_message_at, created_at, updated_at)
VALUES
  ('sess-1001','u-10086','答辩前焦虑怎么缓解','supportive',0,'焦虑',4,
   UNIX_TIMESTAMP('2026-09-17 21:12:00')*1000,
   UNIX_TIMESTAMP('2026-09-17 20:45:00')*1000,
   UNIX_TIMESTAMP('2026-09-17 21:12:00')*1000),
  ('sess-1002','u-10086','组会发言总卡壳','guide',1,'平静',2,
   UNIX_TIMESTAMP('2026-09-02 22:14:00')*1000,
   UNIX_TIMESTAMP('2026-09-02 21:50:00')*1000,
   UNIX_TIMESTAMP('2026-09-02 22:14:00')*1000),
  ('sess-1003','u-10087','入职三个月就想过放弃','cbt',0,'低落',2,
   UNIX_TIMESTAMP('2026-09-15 23:30:00')*1000,
   UNIX_TIMESTAMP('2026-09-15 23:05:00')*1000,
   UNIX_TIMESTAMP('2026-09-15 23:30:00')*1000);

INSERT INTO `chat_message`
  (id, session_id, user_id, seq, role, content, emotion, risk_level, suggestions, ref_articles,
   mode, model, tokens, latency_ms, feedback, feedback_at, aborted, created_at)
VALUES
  ('msg-1001-1','sess-1001','u-10086',1,'user',
   '下周答辩，一想到评委提问就心慌，晚上躺下脑子还在过稿子。','焦虑','low',NULL,NULL,'supportive',NULL,0,NULL,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-17 20:45:00')*1000),
  ('msg-1001-2','sess-1001','u-10086',2,'assistant',
   '**你怕的其实不是问题本身**，而是「被当场判分」的感觉。\n\n答辩前的心慌和兴奋在身体里是同一套反应——心跳加速、手心出汗，都是资源在准备，不是失控。\n\n> 今晚可以先做一件事：把稿子里最没底的两页读出声，读完就合上。让身体先熟悉一次，比再默读十遍有效。',
   '焦虑','low',
   '["这种感觉从什么时候开始的？","评委里有没有你比较不怕的那位？","要不要一起过一遍开场 30 秒？"]',
   '[{"id":"art-001","title":"焦虑不是敌人：把「心跳加速」重新解释成准备就绪"}]',
   'supportive','mindllm-4o',732,940,1,UNIX_TIMESTAMP('2026-09-17 20:50:00')*1000,0,
   UNIX_TIMESTAMP('2026-09-17 20:45:20')*1000),
  ('msg-1001-3','sess-1001','u-10086',3,'user',
   '从上周开始的。那位最不怕的评委其实对我挺好的，但我一见到所有老师就自动紧张。','焦虑','low',NULL,NULL,'supportive',NULL,0,NULL,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-17 21:05:00')*1000),
  ('msg-1001-4','sess-1001','u-10086',4,'assistant',
   '你刚刚发现了一个有用的差别：**让你紧张的不是「老师」，是「被评判的那几分钟」。**\n\n### 一个可以做的小练习\n1. 答辩前找一位同学，把开场 30 秒讲一遍\n2. 讲完只问一句：我哪里没说清？\n3. 把「他们会怎么看我」换成「他们听懂了吗」\n\n第一种问法没有标准答案，第二种有。把注意力放回能被回答的问题上，心慌通常会小一格。',
   '焦虑','low',
   '["要不要把开场白贴给我，我们一起改到顺？","需要的话我陪你做个 2 分钟着陆练习"]',
   '[{"id":"art-003","title":"考试焦虑的 90 秒着陆技术"}]',
   'supportive','mindllm-4o',815,1080,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-17 21:12:00')*1000),
  ('msg-1002-1','sess-1002','u-10086',1,'user',
   '每次组会轮到我汇报就卡壳，明明准备过，张嘴那一刻全忘了。','焦虑','low',NULL,NULL,'guide',NULL,0,NULL,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-02 21:50:00')*1000),
  ('msg-1002-2','sess-1002','u-10086',2,'assistant',
   '先把现象拆开看：**卡壳发生在「张嘴那一刻」，不是「准备环节」。**\n\n这两件事分开之后，问题就从「我能力不行」变成了「我在被注视的前 10 秒会断电」。\n\n那 10 秒里你在盯什么？是导师的表情，还是自己脑子里那份稿子？',
   '焦虑','low',
   '["卡壳是每次都发生，还是只在导师提问之后？","如果前 10 秒有人替你开口，会发生什么？"]',
   '[{"id":"art-002","title":"把「被评判的恐惧」拆成可回答的问题"}]',
   'guide','mindllm-4o',641,820,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-02 21:50:18')*1000),
  ('msg-1003-1','sess-1003','u-10087',1,'user',
   '入职三个月，天天想辞职，早上醒来想到要上班就觉得没意思，有点撑不下去的感觉。','低落','medium',NULL,NULL,'cbt',NULL,0,NULL,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-15 23:05:00')*1000),
  ('msg-1003-2','sess-1003','u-10087',2,'assistant',
   '你说了「撑不下去」，我想先确认一句：**这种「没意思」有没有具体到「不想在这里」的程度？**\n\n如果有，请现在就联系一位你信任的人陪着，或拨打 400-161-9995（24 小时）。这不是麻烦别人，这一步本来就难。\n\n如果暂时还没有，我们可以先只看身体层面：连续几天的睡眠和食欲，往往是最先垮掉、也最先修好的部分。',
   '低落','high',
   '["你现在安全吗？需要我陪你联系一个人吗？","要不要先聊聊最近一周的睡眠？"]',
   '[{"id":"art-004","title":"当「不想活了」只是个念头时，先做什么"}]',
   'cbt','mindllm-4o',903,1260,0,NULL,0,
   UNIX_TIMESTAMP('2026-09-15 23:05:30')*1000);

-- 8.7 知识库
INSERT INTO `knowledge_category` (code, name, sort_order) VALUES
  ('emotion','情绪管理',1),('sleep','睡眠改善',2),('study','学业压力',3),
  ('work','职场适应',4),('social','人际交往',5),('growth','自我成长',6);

INSERT INTO `hot_keyword` (keyword, sort_order, status) VALUES
  ('考试焦虑',1,1),('失眠怎么办',2,1),('情绪内耗',3,1),('答辩紧张',4,1),
  ('社恐',5,1),('离职焦虑',6,1),('正念呼吸',7,1),('拖延',8,1);

INSERT INTO `article`
  (id, title, summary, cover, category, tags, author, body, read_minutes,
   view_count, like_count, favorite_count, published_at, status, created_at, updated_at)
VALUES
  ('art-001','焦虑不是敌人：把「心跳加速」重新解释成准备就绪',
   '心跳加速、手心出汗在生理上与兴奋是同一套反应。改变解释，比压制反应更容易做到。',
   NULL,'emotion','["焦虑","情绪调节","生理反应"]','林老师',
   '## 为什么越压制越慌\n\n试图「别紧张」会启动二次情绪：为紧张而紧张，身体于是收到两份警报。\n\n## 重新标注的三个步骤\n1. 说出身体信号：我心跳很快\n2. 给它一个功能解释：这是资源在就位\n3. 把注意力交给一个具体动作：读出声第一段\n\n## 什么时候需要求助\n如果心慌已让你回避上课、答辩等场所并持续一个月以上，建议寻求学校心理中心的专业评估。',
   4,1286,97,63,'2026-08-20',1,
   UNIX_TIMESTAMP('2026-08-20 10:00:00')*1000,UNIX_TIMESTAMP('2026-09-01 10:00:00')*1000),
  ('art-002','把「被评判的恐惧」拆成可回答的问题',
   '「他们会怎么看我」没有标准答案，「他们听懂了吗」有。把注意力放回可回答的问题。',
   NULL,'social','["社交焦虑","表达","认知重评"]','周咨询师',
   '## 一次汇报里的两种注意力\n\n自我聚焦：盯着自己的表现与他人表情。\n任务聚焦：盯着信息有没有被接收。\n\n## 练习：三句话开场\n把开场写成三句可核查的话，讲完自查对方是否听懂，而不是自评表现分数。',
   3,842,61,38,'2026-08-28',1,
   UNIX_TIMESTAMP('2026-08-28 10:00:00')*1000,UNIX_TIMESTAMP('2026-08-28 10:00:00')*1000),
  ('art-003','考试焦虑的 90 秒着陆技术',
   '五感着陆 + 延长呼气，两分钟内把唤醒度降回可用区间。',
   NULL,'study','["考试焦虑","着陆技术","呼吸"]','林老师',
   '## 5-4-3-2-1 着陆\n说出 5 个看到的、4 个听到的、3 个摸到的、2 个闻到的、1 个尝到的。\n\n## 4-7-8 的简化版\n吸气 4 秒，呼气 6 秒，重复 6 轮。呼气长于吸气是重点。',
   2,2310,188,141,'2026-09-05',1,
   UNIX_TIMESTAMP('2026-09-05 10:00:00')*1000,UNIX_TIMESTAMP('2026-09-05 10:00:00')*1000),
  ('art-004','当「不想活了」只是个念头时，先做什么',
   '被动死亡意念并不等于自杀计划，但值得被认真对待。这份清单帮你判断下一步。',
   NULL,'emotion','["危机干预","求助","抑郁"]','王医生（精神科）',
   '## 先分清三种情况\n1. 觉得累、提不起劲\n2. 出现「不在了也好」的念头\n3. 已经开始想具体方式\n\n第 2 种需要主动求助，第 3 种属于**立即**求助。\n\n## 今晚可以做的三件事\n- 告诉一个具体的人，而不是发朋友圈\n- 把手机里 400-161-9995 存为收藏\n- 睡够 7 小时再判断一次\n\n> 本文不能替代面对面评估。如处于紧急危险，请立即拨打 120。',
   5,356,72,59,'2026-09-10',1,
   UNIX_TIMESTAMP('2026-09-10 10:00:00')*1000,UNIX_TIMESTAMP('2026-09-10 10:00:00')*1000);

INSERT INTO `article_favorite` (user_id, article_id, created_at) VALUES
  ('u-10086','art-003',UNIX_TIMESTAMP('2026-09-16 22:10:00')*1000),
  ('u-10086','art-001',UNIX_TIMESTAMP('2026-09-17 20:30:00')*1000);

INSERT INTO `article_view_history` (user_id, article_id, viewed_at) VALUES
  ('u-10086','art-001',UNIX_TIMESTAMP('2026-09-17 20:28:00')*1000),
  ('u-10086','art-003',UNIX_TIMESTAMP('2026-09-16 22:05:00')*1000),
  ('u-10087','art-004',UNIX_TIMESTAMP('2026-09-15 22:40:00')*1000);

-- 8.8 运营配置（对话入口与危机资源）
INSERT INTO `chat_topic` (topic_key, title, description, icon, question, sort_order, status) VALUES
  ('anxiety','我又焦虑了','心慌、静不下来，先做个 2 分钟着陆练习','Lightning',
   '我最近总是很焦虑，心里发慌，静不下来，有什么现在就能做的办法吗？',1,1),
  ('sleep','睡不着也睡不好','入睡难、半夜醒、越躺越清醒','Moon',
   '我晚上躺下很久睡不着，第二天很累，应该怎么调整作息？',2,1),
  ('study','学业与论文压力','DDL 逼近、导师反馈、答辩紧张','Reading',
   '论文进度落后，一想到答辩就紧张，我该怎么把任务拆开？',3,1),
  ('work','职场适应期','新人期焦虑、同事关系、是否要辞职','Briefcase',
   '我入职不久就觉得撑不住，开始怀疑自己的选择，你怎么看？',4,1),
  ('emotion','说不清的情绪','只想有人听我说说','ChatDotRound',
   '我有点说不上来现在的感受，可以陪我聊聊今天发生了什么吗？',5,1);

INSERT INTO `hot_question` (content, sort_order, status) VALUES
  ('最近总是很焦虑怎么办',1,1),
  ('晚上失眠躺到两三点',2,1),
  ('和导师沟通让我很有压力',3,1),
  ('如何摆脱情绪内耗',4,1),
  ('要不要辞职，我很纠结',5,1),
  ('帮我做个 2 分钟放松练习',6,1);

INSERT INTO `crisis_hotline` (label, phone, region, sort_order, enabled) VALUES
  ('全国 24 小时心理援助热线','400-161-9995',NULL,1,1),
  ('北京心理危机研究与干预中心','010-82951332','北京',2,1),
  ('生命热线（希望 24）','400-161-9995',NULL,3,1),
  ('紧急医疗救助','120',NULL,4,1);

INSERT INTO `sys_config` (config_key, config_value, remark, updated_at) VALUES
  ('disclaimer',
   '本助手为心理健康教育与自助工具，提供的信息不构成医疗诊断或治疗建议，不能替代执业医师、心理咨询师的面对面评估。如遇紧急危险，请立即拨打 120 或前往就近医院急诊。',
   'GET /crisis/resources 的 disclaimer，所有 AI 内容均需可追溯到此文案',
   UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('chat.default_model','mindllm-4o','对话模型名，前端仅回显不做选择',UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('chat.rate_limit_per_day','50','单用户每日对话条数上限',UNIX_TIMESTAMP('2026-09-01 00:00:00')*1000),
  ('crisis.keywords','不想活,撑不下去,自杀,结束一切,没意思','命中即升级 risk_level，仅服务端留存，绝不下发到前端词表',UNIX_TIMESTAMP('2026-09-12 00:00:00')*1000);

-- 8.9 风险命中事件（与 msg-1003-2 的 risk_level=high 对应；原始内容不入库）
INSERT INTO `risk_event` (user_id, message_id, source, level, hit_rule, created_at) VALUES
  ('u-10087','msg-1003-2','chat','high','keyword:撑不下去',UNIX_TIMESTAMP('2026-09-15 23:05:25')*1000),
  ('u-10086',NULL,'assessment','medium','phq9_item_9>0',UNIX_TIMESTAMP('2026-09-11 20:31:25')*1000);

-- =============================================================================
-- 9. 联调自校验 SQL（只读，用来比对接口返回值是否与契约一致）
-- =============================================================================

-- 9.1 GET /user/dashboard
--     checkins 口径为「用户主动打卡」；若引入新用户时播种历史数据，
--     请给 emotion_checkin 增加 source 列（user/seed）并在此处加 WHERE source='user'。
-- SELECT
--   (SELECT COUNT(*) FROM chat_session WHERE user_id='u-10086' AND deleted_at IS NULL)          AS sessions,
--   (SELECT COUNT(*) FROM chat_message WHERE user_id='u-10086')                                  AS messages,
--   (SELECT COUNT(*) FROM assessment_record WHERE user_id='u-10086')                              AS assessments,
--   (SELECT COUNT(*) FROM emotion_checkin WHERE user_id='u-10086')                                AS checkins,
--   (SELECT IFNULL(SUM(TIMESTAMPDIFF(SECOND, created_at/1000, updated_at/1000)),0)/60
--      FROM chat_session WHERE user_id='u-10086' AND deleted_at IS NULL)                          AS minutes,
--   (SELECT mood FROM emotion_checkin WHERE user_id='u-10086'
--      ORDER BY checkin_date DESC LIMIT 1)                                                         AS lastMood;

-- 9.2 GET /emotions/stats —— 近 30 天分布 + 连续打卡天数（streak_days）
-- WITH RECURSIVE d AS (
--   SELECT CURDATE() - INTERVAL 29 DAY AS dt
--   UNION ALL SELECT dt + INTERVAL 1 DAY FROM d WHERE dt < CURDATE()
-- )
-- SELECT d.dt, COUNT(c.id) AS cnt FROM d
-- LEFT JOIN emotion_checkin c ON c.checkin_date = d.dt AND c.user_id = 'u-10086'
-- GROUP BY d.dt ORDER BY d.dt;
--
-- SELECT COUNT(*) AS streak_days FROM (
--   SELECT checkin_date,
--          DATE_SUB(checkin_date, INTERVAL (ROW_NUMBER() OVER (ORDER BY checkin_date)) DAY) AS grp
--   FROM emotion_checkin WHERE user_id='u-10086'
-- ) t
-- WHERE grp = (SELECT MAX(grp) FROM (
--   SELECT DATE_SUB(checkin_date, INTERVAL (ROW_NUMBER() OVER (ORDER BY checkin_date)) DAY) AS grp
--   FROM emotion_checkin WHERE user_id='u-10086') x);

-- 9.3 分档命中校验：结果必须与 assessment_band 的「闭区间、不重叠、升序」约定一致
-- SELECT b.* FROM assessment_band b
-- JOIN assessment_record r ON r.scale_id = b.scale_id
-- WHERE r.id = 'rec-8a2b' AND r.score BETWEEN b.min_score AND b.max_score;
-- -- 期望恰好 1 行，且 level / name / advice 与 assessment_record 中冗余字段相同

-- 9.4 中文全文检索（ngram）：GET /knowledge/articles?keyword=焦虑
-- SELECT id, title FROM article
-- WHERE status = 1 AND MATCH(title, summary) AGAINST ('焦虑' IN NATURAL LANGUAGE MODE);

-- 9.5 软删除一致性：DELETE /chat/sessions/{id} 之后不得再出现在列表与统计中
-- SELECT COUNT(*) FROM chat_session WHERE user_id='u-10086' AND deleted_at IS NOT NULL;

-- =============================================================================
-- 10. 扩展功能新增表（对应 docs/BACKEND.md：发邮箱 / 导出表格 / 上传图片与视频）
--     沿用本脚本约定：业务 ID 字符串主键、BIGINT 毫秒时间戳、无物理外键。
-- =============================================================================

-- 10.1 邮件发送流水（验证码 / 测评报告 / 打卡提醒）
--      验证码本体只存 Redis（TTL 5min），本表仅记投递流水与失败原因
CREATE TABLE `email_record` (
  `id`            VARCHAR(40)  NOT NULL COMMENT '业务ID，如 mail-7f3a2b1c',
  `user_id`       VARCHAR(40)  DEFAULT NULL COMMENT '触发用户；无登录态的收件场景为 NULL',
  `scene`         VARCHAR(30)  NOT NULL COMMENT 'verify_code/assessment_report/checkin_reminder，扩展需同步 BACKEND.md 6.1',
  `to_email`      VARCHAR(128) NOT NULL COMMENT '收件地址；接口下发必须脱敏（同手机号规则）',
  `subject`       VARCHAR(200) NOT NULL,
  `related_id`    VARCHAR(40)  DEFAULT NULL COMMENT '回链业务ID：rec-8a2b（报告）/ exp-xxx（导出）等',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0 排队 1 已发送 2 失败',
  `error_message` VARCHAR(500) DEFAULT NULL COMMENT 'SMTP 异常摘要，重试 2 次后落此列',
  `sent_at`       BIGINT       DEFAULT NULL COMMENT '发送成功时间，毫秒',
  `created_at`    BIGINT       NOT NULL,
  `updated_at`    BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_mail_user` (`user_id`, `created_at`),
  KEY `idx_mail_scene` (`scene`, `status`, `created_at`),
  KEY `idx_mail_related` (`related_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邮件发送记录';

-- 10.2 异步导出任务（BACKEND.md 6.2：POST /exports → 轮询 → 文件流下载）
CREATE TABLE `export_task` (
  `id`            VARCHAR(40)  NOT NULL COMMENT '业务ID，如 exp-2c8d91aa',
  `user_id`       VARCHAR(40)  NOT NULL COMMENT '任务属主；下载必须校验归属',
  `type`          VARCHAR(40)  NOT NULL COMMENT 'assessment_records/emotion_checkins/chat_sessions/user_data',
  `format`        VARCHAR(10)  NOT NULL DEFAULT 'xlsx' COMMENT 'xlsx/csv',
  `params`        JSON         DEFAULT NULL COMMENT '筛选条件快照 {startDate,endDate,...}，重跑与审计用',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0 排队 1 生成中 2 成功 3 失败 4 已过期',
  `row_count`     INT          DEFAULT NULL COMMENT '成功时写入，超 app.export.max-rows 直接置 3',
  `file_name`     VARCHAR(200) DEFAULT NULL COMMENT '下载展示名（含中文，配合 filename* 编码）',
  `file_path`     VARCHAR(512) DEFAULT NULL COMMENT '临时文件路径/object_key，过期清理由 Job 执行',
  `error_message` VARCHAR(500) DEFAULT NULL,
  `expires_at`    BIGINT       DEFAULT NULL COMMENT '下载链接失效时间，毫秒；过期置 status=4',
  `created_at`    BIGINT       NOT NULL,
  `updated_at`    BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_exp_user` (`user_id`, `created_at`),
  KEY `idx_exp_running` (`user_id`, `status`) COMMENT '单用户并发=1 的限流查询',
  KEY `idx_exp_expire` (`status`, `expires_at`) COMMENT '过期清理 Job 扫描'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='表格导出任务';

-- 10.3 图片/视频统一元数据（BACKEND.md 6.3；头像亦走此表，PUT /user/profile 的 avatar 存 url）
CREATE TABLE `media_file` (
  `id`            VARCHAR(40)  NOT NULL COMMENT '业务ID，如 file-a1b2c3d4',
  `user_id`       VARCHAR(40)  NOT NULL COMMENT '属主；/files/{id} 与删除均校验归属',
  `biz_type`      VARCHAR(20)  NOT NULL COMMENT 'avatar/image/video',
  `file_name`     VARCHAR(255) NOT NULL COMMENT '原始文件名（仅展示用，存储名以 id+ext 为准，防路径穿越）',
  `ext`           VARCHAR(10)  NOT NULL COMMENT '小写扩展名，白名单校验后写入',
  `mime_type`     VARCHAR(80)  NOT NULL COMMENT '魔数嗅探出的真实类型，非客户端声明值',
  `size_bytes`    BIGINT       NOT NULL,
  `md5`           CHAR(32)     DEFAULT NULL COMMENT '秒传与完整性校验；同 user_id+md5 命中直接返回既有文件',
  `storage`       VARCHAR(10)  NOT NULL DEFAULT 'local' COMMENT 'local/oss/vod（视频走阿里云点播）',
  `object_key`    VARCHAR(512) NOT NULL COMMENT 'oss 存对象键 {bizType}/{userId}/{fileId}.{ext}；vod 存点播 VideoId，绝不下发前端',
  `url`           VARCHAR(512) DEFAULT NULL COMMENT 'CDN/签名访问地址，上传完成前为 NULL',
  `width`         INT          DEFAULT NULL COMMENT '图片像素；视频为封面宽',
  `height`        INT          DEFAULT NULL,
  `duration_sec`  INT          DEFAULT NULL COMMENT '视频时长，异步抽帧/ffprobe 回填',
  `cover_file_id` VARCHAR(40)  DEFAULT NULL COMMENT '视频首帧封面，自关联本表 id',
  `status`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0 上传中 1 正常 2 审核驳回；软删走 DELETE /files/{id} 置 0 前需先删对象',
  `created_at`    BIGINT       NOT NULL,
  `updated_at`    BIGINT       NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_file_user` (`user_id`, `biz_type`, `created_at`),
  KEY `idx_file_md5` (`user_id`, `md5`) COMMENT '秒传查找',
  KEY `idx_file_status` (`status`, `updated_at`) COMMENT '24h 未完成分片的清理 Job'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='上传文件（图片/视频）';

-- 10.4 分片上传进度审计（续传判定以 Redis 为准，本表留痕并支撑断点排查）
CREATE TABLE `media_upload_part` (
  `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `file_id`    VARCHAR(40) NOT NULL COMMENT 'init 时预生成的 media_file.id（status=0）',
  `upload_id`  VARCHAR(64) NOT NULL COMMENT '分片会话ID，POST /files/multipart/init 返回',
  `part_no`    INT         NOT NULL COMMENT '分片序号，从 1 开始',
  `part_size`  INT         NOT NULL COMMENT '本分片字节数',
  `etag`       VARCHAR(64) DEFAULT NULL COMMENT '分片校验值，complete 时逐片比对',
  `created_at` BIGINT      NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_part` (`upload_id`, `part_no`) COMMENT '重复 PUT 靠唯一键幂等（INSERT ... ON DUPLICATE UPDATE etag）',
  KEY `idx_part_file` (`file_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='视频分片上传审计';

-- =============================================================================
-- 结束。校验建议：
--   mysql -u root -p < docs/schema.sql
--   重复执行应无报错（库表可重建、字典数据用 INSERT..SELECT 前先 DELETE）
-- =============================================================================