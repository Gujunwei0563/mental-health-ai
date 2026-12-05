# 后端缺失模块补全规格

目标：按前端契约（mental_health_vue/src/api/*.js 及对应 view）补全 Spring Boot 后端缺失模块。
原则：前端不动（仅 chat.js 把本地兜底桩换成真实请求 + adaptSession 补 pinned 映射），后端遵循现有模式（MyBatis-Plus + Result + currentUserId()）。

## 一、数据库变更（DDL + 种子数据，执行到 MySQL 后追加到 static/mental_health_assistant.sql）

```sql
-- 1) user 表扩展个人资料字段
ALTER TABLE `user`
  ADD COLUMN `role` varchar(50) NULL COMMENT '角色标签',
  ADD COLUMN `identity` varchar(50) NULL COMMENT '身份',
  ADD COLUMN `consultation_mode` varchar(20) NULL DEFAULT 'supportive' COMMENT '默认对话风格',
  ADD COLUMN `reminder` tinyint NULL DEFAULT 1 COMMENT '打卡提醒',
  ADD COLUMN `anonymous` tinyint NULL DEFAULT 1 COMMENT '匿名模式';

-- 2) 会话/消息扩展
ALTER TABLE `consultation_session` ADD COLUMN `pinned` tinyint NULL DEFAULT 0 COMMENT '置顶';
ALTER TABLE `consultation_message` ADD COLUMN `feedback` varchar(10) NULL COMMENT '反馈 up/down';

-- 3) 情绪打卡表（前端契约：mood 编码 + 1-5 分 + tags + note，与 emotion_diary 结构不同，独立建表）
CREATE TABLE `emotion_checkin` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `checkin_date` date NOT NULL,
  `mood` varchar(50) NOT NULL COMMENT '情绪编码',
  `score` tinyint NOT NULL COMMENT '能量水平1-5',
  `tags` varchar(500) NULL COMMENT '标签JSON数组',
  `note` varchar(500) NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_date` (`user_id`,`checkin_date`),
  CONSTRAINT `fk_checkin_user` FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='情绪打卡表';

-- 4) 用户设置表
CREATE TABLE `user_settings` (
  `user_id` bigint NOT NULL,
  `theme` varchar(20) DEFAULT 'light',
  `reminder_time` varchar(10) DEFAULT '21:30',
  `reminder_enabled` tinyint DEFAULT 1,
  `crisis_auto_detect` tinyint DEFAULT 1,
  `share_for_research` tinyint DEFAULT 0,
  `memory_enabled` tinyint DEFAULT 1,
  `updated_at` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_settings_user` FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户偏好设置表';

-- 5) 文章浏览历史表
CREATE TABLE `knowledge_view_history` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `article_id` varchar(36) NOT NULL,
  `viewed_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_article` (`user_id`,`article_id`),
  CONSTRAINT `fk_history_user` FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文章浏览历史表';

-- 6) 心理测评 5 张表
CREATE TABLE `assessment_category` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(50) NOT NULL,
  `name` varchar(100) NOT NULL,
  `icon` varchar(50) NULL,
  `sort_order` int DEFAULT 0,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_code` (`code`)
) COMMENT='测评分类表';

CREATE TABLE `assessment_scale` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(50) NOT NULL COMMENT '量表编号',
  `title` varchar(200) NOT NULL,
  `brief` varchar(500) NULL,
  `instruction` text NULL,
  `cover` varchar(500) NULL,
  `category_id` bigint NOT NULL,
  `duration` int DEFAULT 5 COMMENT '预计分钟',
  `question_count` int DEFAULT 0,
  `take_count` int DEFAULT 0,
  `status` tinyint DEFAULT 1,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), UNIQUE KEY `uk_code` (`code`),
  CONSTRAINT `fk_scale_cat` FOREIGN KEY (`category_id`) REFERENCES `assessment_category`(`id`)
) COMMENT='测评量表表';

CREATE TABLE `assessment_question` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scale_id` bigint NOT NULL,
  `question_text` text NOT NULL,
  `sort_order` int NOT NULL DEFAULT 0,
  `options` varchar(1000) NOT NULL COMMENT 'JSON [{option,label,score}]，option=score 保证前端直接可用',
  PRIMARY KEY (`id`), KEY `idx_scale` (`scale_id`),
  CONSTRAINT `fk_question_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale`(`id`) ON DELETE CASCADE
) COMMENT='测评题目表';

CREATE TABLE `assessment_band` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `scale_id` bigint NOT NULL,
  `level` varchar(50) NOT NULL COMMENT 'normal/mild/moderate/moderately-severe/severe',
  `name` varchar(100) NOT NULL,
  `min_score` int NOT NULL, `max_score` int NOT NULL,
  `advice` text NOT NULL,
  `risk_flag` tinyint DEFAULT 0,
  `risk_message` text NULL,
  `sort_order` int DEFAULT 0,
  PRIMARY KEY (`id`), KEY `idx_scale` (`scale_id`),
  CONSTRAINT `fk_band_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale`(`id`) ON DELETE CASCADE
) COMMENT='评分区间表';

CREATE TABLE `assessment_record` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `scale_id` bigint NOT NULL,
  `answers` text NOT NULL COMMENT '作答JSON',
  `score` int NOT NULL, `max_score` int NOT NULL,
  `level` varchar(50) NOT NULL, `level_name` varchar(100) NOT NULL,
  `advice` text NULL, `risk_flag` tinyint DEFAULT 0, `risk_message` text NULL,
  `created_at` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`), KEY `idx_user` (`user_id`),
  CONSTRAINT `fk_record_user` FOREIGN KEY (`user_id`) REFERENCES `user`(`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_record_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale`(`id`)
) COMMENT='测评记录表';
```

种子数据：
- 4 个测评分类：depression 抑郁情绪(Umbrella) / anxiety 焦虑情绪(Lightning) / stress 压力与睡眠(MoonNight) / wellbeing 幸福感(Sunny)
- 4 个量表（option 与 score 一致）：PHQ-9(9题,0-27,分类depression)、GAD-7(7题,0-21,anxiety)、ISI 失眠严重指数(7题,0-28,stress)、WHO-5 幸福指数(5题,0-25,wellbeing，低分差)
  - PHQ-9 bands：0-4 normal 无明显症状 / 5-9 mild 轻度 / 10-14 moderate 中度 / 15-19 moderately-severe 中重度(risk) / 20-27 severe 重度(risk)
  - GAD-7 bands：0-4 normal / 5-9 mild / 10-14 moderate / 15-21 severe(risk)
  - ISI bands：0-7 normal / 8-14 mild / 15-21 moderate / 22-28 severe(risk)
  - WHO-5 bands（分数越高越好）：20-25 normal 状态良好 / 14-19 mild 尚可 / 10-13 moderate 需要关注 / 0-9 severe 状态较差(risk)
- UPDATE 7 篇现有文章 + 4 个量表的 cover 为 `https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt={URL编码prompt}&image_size=landscape_16_9`（量表用 landscape_4_3），符合图片规范

## 二、后端接口规格（统一 Result 包装，全部走 JWT 鉴权）

### 1. EmotionController `/api/emotions`
- `GET /meta` → `{moods:[{code,emoji,label,color}×6], tags:[×12]}`（静态常量：happy😊开心#f0a202 / calm😌平静#5b8c7b / anxious😰焦虑#e0a33f / sad😢低落#6b8fc9 / angry😤烦躁#e07a5f / tired😪疲惫#8b7bd8；tags=学习压力/人际关系/睡眠/天气/身体状态/独处/家庭/恋爱/经济/未来规划/运动/饮食）
- `POST /` body `{mood, score(1-5), tags:[], note, date:"yyyy-MM-dd"}` → 按 (userId,date) 存在则更新否则插入
- `GET /?month=YYYY-MM` → `[{id, date, mood, score, tags:[], note}]`（tags JSON→数组）
- `GET /trend?days=30` → `{series:[{date,score|null,mood|null}]}`，从今天往前 N 天逐日填充，无记录为 null
- `GET /stats` → `{totalCheckins, avgScore(1位小数), streakDays, moodDistribution:[{mood,count}]}`
- `DELETE /{id}` → 校验属主后删除

### 2. AssessmentController `/api/assessments`
- `GET /categories` → `[{code,name,icon}]`
- `GET /?page&pageSize&category&keyword&sort(popular)` → `{list:[{id,code,title,brief,cover,categoryName,category,duration,questionCount,takeCount}], total}`（keyword 匹配 code/title/brief）
- `GET /{id}` → `{id,code,title,brief,instruction,duration,questionCount,items:[{id,text,options:[{option,label,score}]}],bands:[{level,name,min,max}]}`
- `POST /{id}/submit` body `{answers:[{itemId,option,score}]}` → 校验题目属该量表、按 option 匹配库存 score 求和 → 命中区间（min≤s≤max）→ 落 assessment_record + take_count+1 → 返回 `{score,maxScore(Σ每题最高分),level,levelName,advice,riskFlag,riskMessage}`
- `GET /records?page&pageSize` → `{list:[{id,scaleId,scaleTitle,score,maxScore,level,levelName,riskFlag,advice,createdAt}], total}`
- `GET /records/{id}`、`DELETE /records/{id}`（属主校验）

### 3. KnowledgeController `/api/knowledge`
- `GET /categories` → `[{code:String(分类id),name,count(已发布文章数)}]`
- `GET /hot-keywords` → 标签词频 Top8
- `GET /articles?page&pageSize&category&tag&keyword&sort(hot|latest)` → `{list:[{id,title,summary,cover,tags:[],author(作者昵称),categoryName,category,readMinutes(max(1,len/500)),viewCount(read_count),favorited}], total}`
- `GET /articles/{id}` → 详情 body=content；read_count+1；upsert 浏览历史 viewed_at=now；返回含 favorited
- `POST /articles/{id}/favorite` → 幂等切换 user_favorite → `{favorited}`
- `GET /favorites?page&pageSize` → `{list:[文章卡片结构], total}`（按收藏时间倒序）
- `GET /history` → `[{id(文章id),title,viewedAt}]` Top20 倒序

### 4. User.java 控制器扩展 `/api/user`
- `GET /dashboard` → `{sessions(会话数),messages(消息数),assessments(测评数),checkins(打卡数),minutes(≈messages),lastMood(最近打卡mood|null)}`
- `PUT /profile` body `{nickname,role,identity,phone,email,consultationMode,reminder,anonymous}` → 更新后返回完整 UserDetailResponseDTO
- `GET /settings` / `PUT /settings` → user_settings 无行返回默认值；PUT upsert 后返回最新
- `DELETE /data` → 清空该用户 consultation_session(级联消息)/emotion_checkin/assessment_record/user_favorite/knowledge_view_history，保留资料与设置
- UserDetailResponseDTO 增加字段：role,identity,consultationMode,reminder,anonymous,isNew(createdAt 距今≤30天)；User 实体/UserConvert 同步

### 5. CrisisController `/api/crisis/resources`
- `GET /` → `{hotlines:[{label,phone}]}` 静态：全国心理援助热线 12356 / 希望24热线 400-161-9995 / 教育部华中师大心理热线 4009678920 / 北京心理危机干预中心 010-82951332

### 6. PsychologicalChat 扩展 `/api/psychological-chat`
- `PATCH /sessions/{sessionId}` body `{title?,pinned?}` → 校验属主更新（sessionId 用 extractSessionId）
- `DELETE /sessions/{sessionId}` / `DELETE /sessions`（清空全部）
- `POST /messages/{messageId}/feedback` body `{feedback:'up'|'down'|null}` → 写 feedback 列（需经 session 校验属主）
- `DELETE /messages/{messageId}`（同上校验）
- `GET /hot-questions` → `["最近总是失眠怎么办？","如何缓解考试前的焦虑？","和室友相处不好怎么调整？？","毕设压力太大，怎么安排时间？","情绪低落时可以做什么？","怎么开始一次正念练习？"]`
- `GET /topics` → `[{key,icon,title,desc,question}×4]`：study/Reading/学业压力、social/ChatDotRound/人际困扰、mood/Sunny/情绪低落、sleep/Moon/睡眠问题

### 7. config/MybatisPlusConfig.java（新增）
分页拦截器 PaginationInnerInterceptor(MYSQL)，分页接口依赖它。

## 三、前端唯一改动：src/api/chat.js
- 8 个本地兜底桩替换为真实请求（PATCH/DELETE sessions、DELETE sessions、POST/DELETE messages、GET hot-questions、GET topics；getFollowUpSuggestions 保留桩，无调用方）
- adaptSession 增加 `pinned: s.pinned ? 1 : 0`

## 四、新增文件清单
entity(10)/mapper(11)/service(3:EmotionService,AssessmentService,KnowledgeService)/controller(4:Emotion,Assessment,Knowledge,Crisis)/config(1)/DTO(6:EmotionCheckinCommand,AssessmentSubmitCommand,ProfileUpdateCommand,SettingsUpdateCommand,ChatSessionPatch,MessageFeedback)
修改：User.java(controller)、UserService、UserConvert、UserLoginResponseDTO、User(entity)、ConsultationSessionService、ConsultationMessageService、PsychologicalChat.java、chat.js(前端)、mental_health_assistant.sql

## 五、验证步骤
1. DDL+种子执行：`mysql -uroot -p<数据库密码> mental_health_assistant < upgrade.sql`（密码从环境变量读取，不要写死在文档或命令历史里；失败则用其他方式直连执行）
2. 编译：`.\mvnw.cmd -o clean compile`（必须 clean）
3. 启动：`.\mvnw.cmd -o dependency:copy-dependencies "-DoutputDirectory=target\lib"` + `java -cp "target\classes;target\lib\*" org.example.aispingboot.AiSpingbootApplication`
4. 经 http://localhost:5173/api 代理 curl 验证：登录 → emotions(meta/checkin/list/trend/stats/delete) → assessments(categories/list/detail/submit/records) → knowledge(categories/articles/detail/favorite/history) → user(dashboard/profile/settings/data) → psychological-chat(PATCH/DELETE/hot-questions/topics) → crisis/resources
5. 测试数据不删除；完成后向用户总结
