/*
 Navicat Premium Dump SQL

 Source Server         : mysql8.0
 Source Server Type    : MySQL
 Source Server Version : 80042 (8.0.42)
 Source Host           : localhost:3306
 Source Schema         : mental_health_assistant

 Target Server Type    : MySQL
 Target Server Version : 80042 (8.0.42)
 File Encoding         : 65001

 Date: 15/11/2025 11:15:33
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for ai_analysis_task
-- ----------------------------
DROP TABLE IF EXISTS `ai_analysis_task`;
CREATE TABLE `ai_analysis_task`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '任务ID',
  `diary_id` bigint NOT NULL COMMENT '日记ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `status` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '任务状态：PENDING-待处理，PROCESSING-处理中，COMPLETED-已完成，FAILED-失败',
  `task_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '任务类型：AUTO-自动触发，MANUAL-手动触发，ADMIN-管理员触发，BATCH-批量触发',
  `priority` int NOT NULL DEFAULT 2 COMMENT '优先级：1-低，2-正常，3-高，4-紧急',
  `retry_count` int NOT NULL DEFAULT 0 COMMENT '重试次数',
  `max_retry_count` int NOT NULL DEFAULT 3 COMMENT '最大重试次数',
  `error_message` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '错误信息',
  `started_at` datetime NULL DEFAULT NULL COMMENT '处理开始时间',
  `completed_at` datetime NULL DEFAULT NULL COMMENT '处理完成时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_diary_id`(`diary_id` ASC) USING BTREE,
  INDEX `idx_user_id`(`user_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE,
  INDEX `idx_task_type`(`task_type` ASC) USING BTREE,
  INDEX `idx_priority`(`priority` ASC) USING BTREE,
  INDEX `idx_created_at`(`created_at` ASC) USING BTREE,
  INDEX `idx_status_priority`(`status` ASC, `priority` ASC) USING BTREE,
  INDEX `idx_status_created_at`(`status` ASC, `created_at` ASC) USING BTREE,
  INDEX `idx_task_type_created_at`(`task_type` ASC, `created_at` ASC) USING BTREE,
  INDEX `idx_retry_status`(`status` ASC, `retry_count` ASC, `max_retry_count` ASC) USING BTREE,
  CONSTRAINT `fk_ai_task_diary` FOREIGN KEY (`diary_id`) REFERENCES `emotion_diary` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_ai_task_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 46 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = 'AI分析任务表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of ai_analysis_task
-- ----------------------------
INSERT INTO `ai_analysis_task` VALUES (32, 8, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-09-14 09:42:34', '2025-09-14 09:42:44', '2025-09-14 09:42:34', '2025-09-14 09:42:44');
INSERT INTO `ai_analysis_task` VALUES (33, 8, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-09-14 14:04:32', '2025-09-14 14:04:37', '2025-09-14 14:04:32', '2025-09-14 14:04:37');
INSERT INTO `ai_analysis_task` VALUES (34, 5, 2, 'COMPLETED', 'ADMIN', 3, 0, 3, NULL, '2025-09-14 14:05:48', '2025-09-14 14:05:52', '2025-09-14 14:05:48', '2025-09-14 14:05:52');
INSERT INTO `ai_analysis_task` VALUES (35, 8, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-09-14 14:13:21', '2025-09-14 14:13:26', '2025-09-14 14:13:21', '2025-09-14 14:13:26');
INSERT INTO `ai_analysis_task` VALUES (36, 8, 2, 'COMPLETED', 'ADMIN', 3, 0, 3, NULL, '2025-09-14 14:14:21', '2025-09-14 14:14:45', '2025-09-14 14:14:21', '2025-09-14 14:14:45');
INSERT INTO `ai_analysis_task` VALUES (37, 26, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-10 13:00:34', '2025-11-10 13:00:34', '2025-11-10 13:00:34', '2025-11-10 13:00:34');
INSERT INTO `ai_analysis_task` VALUES (38, 26, 2, 'COMPLETED', 'ADMIN', 3, 0, 3, NULL, '2025-11-10 13:02:16', '2025-11-10 13:02:16', '2025-11-10 13:02:16', '2025-11-10 13:02:16');
INSERT INTO `ai_analysis_task` VALUES (39, 26, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-10 19:05:55', '2025-11-10 19:06:00', '2025-11-10 19:05:55', '2025-11-10 19:06:00');
INSERT INTO `ai_analysis_task` VALUES (40, 26, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-10 19:06:00', '2025-11-10 19:06:08', '2025-11-10 19:06:00', '2025-11-10 19:06:08');
INSERT INTO `ai_analysis_task` VALUES (41, 26, 2, 'COMPLETED', 'ADMIN', 3, 0, 3, NULL, '2025-11-10 19:08:20', '2025-11-10 19:08:25', '2025-11-10 19:08:20', '2025-11-10 19:08:25');
INSERT INTO `ai_analysis_task` VALUES (42, 28, 4, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-11 09:34:41', '2025-11-11 09:34:49', '2025-11-11 09:34:41', '2025-11-11 09:34:49');
INSERT INTO `ai_analysis_task` VALUES (43, 27, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-11 10:08:14', '2025-11-11 10:08:34', '2025-11-11 10:08:14', '2025-11-11 10:08:34');
INSERT INTO `ai_analysis_task` VALUES (44, 27, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-11 10:10:28', '2025-11-11 10:10:35', '2025-11-11 10:10:28', '2025-11-11 10:10:35');
INSERT INTO `ai_analysis_task` VALUES (45, 27, 2, 'COMPLETED', 'AUTO', 2, 0, 3, NULL, '2025-11-11 10:12:13', '2025-11-11 10:12:18', '2025-11-11 10:12:13', '2025-11-11 10:12:18');

-- ----------------------------
-- Table structure for consultation_message
-- ----------------------------
DROP TABLE IF EXISTS `consultation_message`;
CREATE TABLE `consultation_message`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '消息ID',
  `session_id` bigint NOT NULL COMMENT '会话ID',
  `sender_type` tinyint NOT NULL COMMENT '发送者类型 1:用户 2:AI助手',
  `message_type` tinyint NULL DEFAULT 1 COMMENT '消息类型 1:文本',
  `content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '消息内容',
  `emotion_tag` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '情绪标签',
  `ai_model` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '使用的AI模型',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_session_message`(`session_id` ASC, `created_at` ASC) USING BTREE,
  CONSTRAINT `consultation_message_ibfk_1` FOREIGN KEY (`session_id`) REFERENCES `consultation_session` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 111 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '咨询消息表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of consultation_message
-- ----------------------------
INSERT INTO `consultation_message` VALUES (98, 17, 1, 1, '你好，我叫小明', NULL, NULL, '2025-09-14 14:11:53');
INSERT INTO `consultation_message` VALUES (99, 17, 2, 1, '你好呀小明！😊 很高兴认识你～我是你的心理健康助手，可以叫我\"暖心\"或者\"小暖\"都可以。最近过得怎么样呀？作为大学生，是不是有很多想分享的事情呢？💬\n\n有什么想聊的都可以跟我说说，无论是学习压力、人际关系，还是对未来的一些迷茫和困惑...我都在这里认真听着呢✨', NULL, 'openai', '2025-09-14 14:11:58');
INSERT INTO `consultation_message` VALUES (100, 17, 1, 1, '我考上研究生了，但是很迷茫', NULL, NULL, '2025-09-14 14:12:09');
INSERT INTO `consultation_message` VALUES (101, 17, 2, 1, '恭喜你考上研究生呀小明！🎉 这真是个值得骄傲的好消息呢～不过听到你说感到迷茫，这种心情我完全能理解😊\n\n读研确实和本科阶段很不一样呢。可以跟我多说说你的迷茫具体来自哪里吗？✨比如是：\n1️⃣ 担心学术压力太大？\n2️⃣ 对研究方向不确定？\n3️⃣ 还是对未来的职业规划有些困惑？\n\n你知道吗？这种\"上岸后的迷茫\"其实很常见哦～就像站在新的起跑线上，眼前有太多可能性时的正常反应🌟\n\n要不要我们一起来梳理看看？慢慢说，我都在听💛', NULL, 'openai', '2025-09-14 14:12:19');
INSERT INTO `consultation_message` VALUES (102, 17, 1, 1, '能给我一些读研建议吗', NULL, NULL, '2025-09-14 14:12:29');
INSERT INTO `consultation_message` VALUES (103, 17, 2, 1, '当然可以呀，小明！🎓 作为即将开启研究生生涯的你，这些建议或许能帮到你呢～✨\n\n🔍 **学术适应篇**：\n1️⃣ 主动联系导师：开学前可以给导师发封邮件，聊聊研究方向和学习计划哦\n2️⃣ 培养文献管理习惯：推荐试试Zotero/EndNote，从第一天就建立文献库\n3️⃣ 每周做学术笔记：记录灵感比事后回忆容易多啦\n\n💡 **心态调整贴士**：\n- 第一学期允许自己\"慢热\"⏳ 很多人需要3-6个月适应节奏\n- 把大目标拆解成季度/月度小目标，成就感UP↑\n- 实验室同门是最佳战友，多分享困惑和资源呀\n\n👩💻 **实用小工具**：\n✓ 番茄工作法APP（专注25分钟+5分钟休息）\n✓ 学术日历标记重要节点\n✓ 定期备份研究数据！（血泪教训预警）\n\n小明注意到你之前提到迷茫，特别想告诉你：研究生阶段迷茫真的太正常了~🤗 建议可以：\n- 9月开学后多参加实验室组会\n- 旁听1-2门相关领域的课\n- 和师兄师姐约咖啡聊聊经验\n\n记得哦，读研是场马拉松不是短跑🏃，找到自己的节奏最重要啦！你现在最想先从哪个方面开始准备呢？💭', NULL, 'openai', '2025-09-14 14:12:47');
INSERT INTO `consultation_message` VALUES (104, 18, 1, 1, '头有点疼', NULL, NULL, '2025-11-10 12:57:39');
INSERT INTO `consultation_message` VALUES (105, 19, 1, 1, '头疼', NULL, NULL, '2025-11-10 13:07:18');
INSERT INTO `consultation_message` VALUES (106, 19, 2, 1, '听到你说头疼，我能感受到你现在一定不太舒服呢。😔 大学生活确实容易因为学习压力、作息不规律等原因引起头痛。我们先深呼吸几次好吗？🌬️\n\n你可以试着：\n1. 找一个安静的地方闭眼休息5分钟\n2. 轻轻按摩太阳穴\n3. 喝些温水\n4. 如果是因为长时间看电脑，可以做做眼保健操\n\n要记住，你的身体是最重要的～如果持续不适的话，建议去校医院看看。需要我陪你聊聊是什么原因引起的头痛吗？', NULL, 'openai', '2025-11-10 13:07:25');
INSERT INTO `consultation_message` VALUES (107, 20, 1, 1, '你好，心情有点不好', NULL, NULL, '2025-11-10 19:05:17');
INSERT INTO `consultation_message` VALUES (108, 20, 2, 1, '亲爱的同学，我能感受到你现在的心情不太好。🥺 这种低落的感觉一定让你很不舒服吧？可以跟我聊聊是什么让你感到不开心吗？无论是学习压力、人际关系，还是其他烦恼，我都会认真倾听。\n\n记住，每个人都会有情绪低落的时候，这很正常。你愿意主动说出来，已经是很好的第一步了呢。💪 \n\n（如果你暂时不想说具体原因也没关系，我们可以先聊聊其他让你感觉好一点的事情哦）', NULL, 'openai', '2025-11-10 19:05:21');
INSERT INTO `consultation_message` VALUES (109, 21, 1, 1, '我想出去旅游', NULL, NULL, '2025-11-12 08:34:20');
INSERT INTO `consultation_message` VALUES (110, 21, 2, 1, '听到你说想出去旅游，我能感受到你对新鲜体验和放松心情的渴望呢～✨  \n\n旅游确实是给自己充电的好方式！不过你现在是遇到什么特别的原因突然想出发吗？比如最近压力有点大，还是单纯想换个环境？🧐  \n\n如果是想调节心情，其实哪怕在学校周边走走、探索些没去过的小店，也能带来新鲜感哦。当然啦，如果条件允许，做好攻略和预算去更远的地方也很棒！需要聊聊具体想去哪里吗？😊  \n\nP.S. 说走就走的旅行听起来很浪漫，但别忘了提前查好天气和交通信息呀～', NULL, 'openai', '2025-11-12 08:34:27');

-- ----------------------------
-- Table structure for consultation_session
-- ----------------------------
DROP TABLE IF EXISTS `consultation_session`;
CREATE TABLE `consultation_session`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '会话ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `session_title` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '会话标题',
  `started_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `last_emotion_analysis` json NULL COMMENT '最后一次情绪分析结果(JSON格式)',
  `last_emotion_updated_at` datetime NULL DEFAULT NULL COMMENT '最后一次情绪分析更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_user_session`(`user_id` ASC, `started_at` ASC) USING BTREE,
  INDEX `idx_last_emotion_updated_at`(`last_emotion_updated_at` ASC) USING BTREE,
  CONSTRAINT `consultation_session_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 22 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '咨询会话表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of consultation_session
-- ----------------------------
INSERT INTO `consultation_session` VALUES (17, 2, '小暖助手 - 9/14/2025, 2:11:52 PM', '2025-09-14 14:11:53', '{\"icon\": \"🤔\", \"label\": \"求知\", \"keywords\": [\"建议\", \"求知\", \"准备\", \"规划\", \"咨询\"], \"riskLevel\": 0, \"timestamp\": 1719216000000, \"isNegative\": false, \"suggestion\": \"很高兴能为你提供读研建议\", \"emotionScore\": 45, \"primaryEmotion\": \"思考\", \"riskDescription\": \"情绪稳定\", \"improvementSuggestions\": [\"列出具体问题清单\", \"咨询学长学姐经验\", \"规划研究方向\", \"制定学习计划\"]}', '2025-09-14 14:12:35');
INSERT INTO `consultation_session` VALUES (18, 2, '小暖助手 - 2025/11/10 12:57:39', '2025-11-10 12:57:39', '{\"icon\": \"😐\", \"label\": \"平静\", \"keywords\": [], \"riskLevel\": 0, \"timestamp\": 1762750675283, \"isNegative\": false, \"suggestion\": \"情绪状态平稳，慢慢来就好\", \"emotionScore\": 50, \"primaryEmotion\": \"中性\", \"riskDescription\": \"当前情绪状态稳定，无需特别关注\", \"improvementSuggestions\": [\"保持规律作息\", \"适当运动\", \"与朋友交流\"]}', '2025-11-10 12:57:55');
INSERT INTO `consultation_session` VALUES (19, 2, '小暖助手 - 2025/11/10 13:07:18', '2025-11-10 13:07:18', '{\"icon\": \"😔\", \"label\": \"困扰\", \"keywords\": [\"头疼\", \"不适\", \"烦恼\"], \"riskLevel\": 1, \"timestamp\": 1711430400000, \"isNegative\": true, \"suggestion\": \"头疼时不妨找个安静的地方休息一会儿\", \"emotionScore\": 45, \"primaryEmotion\": \"困扰\", \"riskDescription\": \"需要关注\", \"improvementSuggestions\": [\"喝杯温水\", \"闭目养神\", \"轻柔按摩太阳穴\"]}', '2025-11-10 13:07:25');
INSERT INTO `consultation_session` VALUES (20, 2, '小暖助手 - 2025/11/10 19:05:16', '2025-11-10 19:05:16', '{\"icon\": \"😢\", \"label\": \"低落\", \"keywords\": [\"心情\", \"不好\", \"低落\"], \"riskLevel\": 1, \"timestamp\": 1711861280000, \"isNegative\": true, \"suggestion\": \"抱抱你，不开心的时候可以找朋友聊聊\", \"emotionScore\": 45, \"primaryEmotion\": \"悲伤\", \"riskDescription\": \"需要关注\", \"improvementSuggestions\": [\"深呼吸放松\", \"听首喜欢的歌\", \"写写心情日记\"]}', '2025-11-10 19:05:23');
INSERT INTO `consultation_session` VALUES (21, 2, '小暖助手 - 2025/11/12 08:34:20', '2025-11-12 08:34:20', '{\"icon\": \"😊\", \"label\": \"开心\", \"keywords\": [\"旅游\", \"期待\", \"放松\"], \"riskLevel\": 0, \"timestamp\": 1713866220000, \"isNegative\": false, \"suggestion\": \"祝你旅途愉快，享受美好时光\", \"emotionScore\": 65, \"primaryEmotion\": \"开心\", \"riskDescription\": \"情绪稳定\", \"improvementSuggestions\": [\"规划旅行路线\", \"准备旅行清单\", \"分享旅行想法\"]}', '2025-11-12 08:34:26');

-- ----------------------------
-- Table structure for emotion_diary
-- ----------------------------
DROP TABLE IF EXISTS `emotion_diary`;
CREATE TABLE `emotion_diary`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '日记ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `diary_date` date NOT NULL COMMENT '日记日期',
  `mood_score` tinyint NOT NULL COMMENT '情绪评分(1-10)',
  `dominant_emotion` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '主要情绪',
  `emotion_triggers` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '情绪触发因素',
  `diary_content` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '日记内容',
  `sleep_quality` tinyint NULL DEFAULT NULL COMMENT '睡眠质量(1-5)',
  `stress_level` tinyint NULL DEFAULT NULL COMMENT '压力水平(1-5)',
  `ai_emotion_analysis` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT 'AI情绪分析结果(JSON格式)',
  `ai_analysis_updated_at` datetime NULL DEFAULT NULL COMMENT 'AI分析更新时间',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `user_date_unique`(`user_id` ASC, `diary_date` ASC) USING BTREE,
  INDEX `idx_user_diary`(`user_id` ASC, `diary_date` ASC) USING BTREE,
  INDEX `idx_ai_analysis_time`(`ai_analysis_updated_at` ASC) USING BTREE,
  CONSTRAINT `emotion_diary_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 29 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '情绪日记表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of emotion_diary
-- ----------------------------
INSERT INTO `emotion_diary` VALUES (2, 2, '2025-09-08', 7, '愉快', '完成了一个重要项目', '今天成功完成了一个重要的项目，感觉很有成就感。团队合作也很顺利，大家都很配合。', 4, 2, NULL, NULL, '2025-09-08 09:41:02', '2025-09-08 09:41:02');
INSERT INTO `emotion_diary` VALUES (3, 2, '2025-09-09', 6, '平静', '日常学习', '今天是比较平常的一天，按计划完成了学习任务。没有特别的事情发生，心情比较平静。', 4, 2, NULL, NULL, '2025-09-09 09:41:02', '2025-09-09 09:41:02');
INSERT INTO `emotion_diary` VALUES (4, 2, '2025-09-10', 8, '兴奋', '收到好消息', '收到了期待已久的好消息！心情特别好，忍不住想要分享给身边的朋友。', 5, 1, NULL, NULL, '2025-09-10 09:41:02', '2025-09-10 09:41:02');
INSERT INTO `emotion_diary` VALUES (5, 2, '2025-09-11', 4, '焦虑', '考试压力', '明天有一场重要的考试，复习得不够充分，感到很焦虑。担心会考不好。', 3, 4, '{\"primaryEmotion\":\"焦虑\",\"emotionScore\":40,\"isNegative\":true,\"riskLevel\":1,\"keywords\":[\"考试\",\"压力\",\"焦虑\",\"复习\"],\"suggestion\":\"适当的压力可以转化为动力\",\"icon\":\"😰\",\"label\":\"焦虑\",\"riskDescription\":\"需要关注\",\"improvementSuggestions\":[\"深呼吸放松\",\"做最后一次重点复习\",\"保证充足睡眠\"],\"timestamp\":1716192000000}', '2025-09-14 14:05:52', '2025-09-11 09:41:02', '2025-09-14 14:05:51');
INSERT INTO `emotion_diary` VALUES (6, 2, '2025-09-12', 6, '轻松', '考试结束', '考试终于结束了，虽然不知道结果如何，但至少压力释放了。可以好好休息一下。', 4, 2, NULL, NULL, '2025-09-12 09:41:02', '2025-09-12 09:41:02');
INSERT INTO `emotion_diary` VALUES (7, 2, '2025-09-13', 5, '疲惫', '工作繁忙', '今天工作特别忙，一直在处理各种事务。感觉身心都有些疲惫，需要好好休息。', 3, 3, NULL, NULL, '2025-09-13 09:41:02', '2025-09-13 09:41:02');
INSERT INTO `emotion_diary` VALUES (8, 2, '2025-09-14', 3, '焦虑', '和朋友闹矛盾', '和朋友闹矛盾，很难过', 2, 4, '{\"primaryEmotion\":\"焦虑\",\"emotionScore\":75,\"isNegative\":true,\"riskLevel\":2,\"keywords\":[\"朋友\",\"矛盾\",\"焦虑\",\"压力\",\"睡眠\"],\"suggestion\":\"和朋友之间的矛盾让你焦虑，试着冷静下来沟通\",\"icon\":\"😰\",\"label\":\"焦虑\",\"riskDescription\":\"需要心理疏导\",\"improvementSuggestions\":[\"深呼吸放松心情\",\"和朋友坦诚沟通\",\"改善睡眠环境\",\"适当运动缓解压力\"],\"timestamp\":1719216000000}', '2025-09-14 14:14:45', '2025-09-14 09:41:02', '2025-09-14 14:14:44');
INSERT INTO `emotion_diary` VALUES (14, 4, '2025-09-08', 5, '紧张', '新环境适应', '刚到新环境，对一切都感到陌生。需要时间去适应新的生活节奏。', 3, 3, NULL, NULL, '2025-09-08 09:41:02', '2025-09-08 09:41:02');
INSERT INTO `emotion_diary` VALUES (15, 4, '2025-09-09', 6, '好奇', '探索新事物', '开始探索周围的环境，发现了很多有趣的地方。对未来充满好奇。', 4, 2, NULL, NULL, '2025-09-09 09:41:02', '2025-09-09 09:41:02');
INSERT INTO `emotion_diary` VALUES (16, 4, '2025-09-10', 8, '兴奋', '结识新朋友', '今天认识了几个很有趣的新朋友，大家聊得很投机。感觉生活开始变得丰富多彩。', 5, 1, NULL, NULL, '2025-09-10 09:41:02', '2025-09-10 09:41:02');
INSERT INTO `emotion_diary` VALUES (17, 4, '2025-09-11', 4, '孤独', '思念家乡', '突然很想念家乡和家人，感到有些孤独。虽然新环境很好，但还是会想家。', 3, 3, NULL, NULL, '2025-09-11 09:41:02', '2025-09-11 09:41:02');
INSERT INTO `emotion_diary` VALUES (18, 4, '2025-09-12', 7, '充实', '忙碌的一天', '今天过得很充实，完成了很多事情。感觉自己在慢慢适应新的生活。', 4, 2, NULL, NULL, '2025-09-12 09:41:02', '2025-09-12 09:41:02');
INSERT INTO `emotion_diary` VALUES (19, 4, '2025-09-13', 3, '挫折', '遇到困难', '遇到了一些困难，感到有些挫败。但我相信通过努力一定能够克服。', 2, 4, NULL, NULL, '2025-09-13 09:41:02', '2025-09-13 09:41:02');
INSERT INTO `emotion_diary` VALUES (20, 4, '2025-09-14', 6, '坚定', '制定计划', '为自己制定了详细的计划，感觉目标更加清晰了。有了方向就有了动力。', 4, 2, NULL, NULL, '2025-09-14 09:41:02', '2025-09-14 09:41:02');
INSERT INTO `emotion_diary` VALUES (26, 2, '2025-11-10', 10, '开心', '开心', '愉快', 5, 1, '{\"primaryEmotion\":\"开心\",\"emotionScore\":100,\"isNegative\":false,\"riskLevel\":0,\"keywords\":[\"愉快\",\"开心\",\"满足\"],\"suggestion\":\"保持这份美好心情，享受当下的快乐\",\"icon\":\"😊\",\"label\":\"愉快\",\"riskDescription\":\"情绪稳定\",\"improvementSuggestions\":[\"分享快乐时刻\",\"记录美好心情\",\"做些喜欢的事\"],\"timestamp\":1711861280000}', '2025-11-10 19:08:25', '2025-11-10 13:00:26', '2025-11-10 19:08:24');
INSERT INTO `emotion_diary` VALUES (27, 2, '2025-11-11', 10, '开心', '开心', '开心', 5, 1, '{\"primaryEmotion\":\"开心\",\"emotionScore\":100,\"isNegative\":false,\"riskLevel\":0,\"keywords\":[\"开心\",\"兴奋\",\"满足\"],\"suggestion\":\"继续保持这份美好的心情吧\",\"icon\":\"😄\",\"label\":\"开心\",\"riskDescription\":\"情绪极佳\",\"improvementSuggestions\":[\"分享你的快乐\",\"记录美好时刻\",\"做些有趣的事\"],\"timestamp\":1715000000000}', '2025-11-11 10:12:18', '2025-11-11 08:44:08', '2025-11-11 10:12:17');
INSERT INTO `emotion_diary` VALUES (28, 4, '2025-11-11', 6, '平静', '开心', '开心', 4, 2, '{\"primaryEmotion\":\"开心\",\"emotionScore\":60,\"isNegative\":false,\"riskLevel\":0,\"keywords\":[\"开心\",\"平静\",\"满足\"],\"suggestion\":\"保持这份开心的心情吧\",\"icon\":\"😊\",\"label\":\"开心\",\"riskDescription\":\"情绪稳定\",\"improvementSuggestions\":[\"记录美好时刻\",\"分享快乐给朋友\",\"做点喜欢的事\"],\"timestamp\":1715000000000}', '2025-11-11 09:34:49', '2025-11-11 09:34:07', '2025-11-11 09:34:48');

-- ----------------------------
-- Table structure for knowledge_article
-- ----------------------------
DROP TABLE IF EXISTS `knowledge_article`;
CREATE TABLE `knowledge_article`  (
  `id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文章ID(UUID)',
  `category_id` bigint NOT NULL COMMENT '分类ID',
  `title` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文章标题',
  `summary` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '文章摘要',
  `content` longtext CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文章内容',
  `cover_image` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '封面图片',
  `tags` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '标签',
  `author_id` bigint NULL DEFAULT NULL COMMENT '作者ID',
  `read_count` int NULL DEFAULT 0 COMMENT '阅读次数',
  `status` tinyint NULL DEFAULT 1 COMMENT '状态 1:已发布',
  `published_at` datetime NULL DEFAULT NULL COMMENT '发布时间',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `author_id`(`author_id` ASC) USING BTREE,
  INDEX `idx_category_article`(`category_id` ASC, `published_at` ASC) USING BTREE,
  INDEX `idx_title`(`title` ASC) USING BTREE,
  CONSTRAINT `knowledge_article_ibfk_1` FOREIGN KEY (`category_id`) REFERENCES `knowledge_category` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT `knowledge_article_ibfk_2` FOREIGN KEY (`author_id`) REFERENCES `user` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '知识文章表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of knowledge_article
-- ----------------------------
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440001', 1, '如何识别和管理焦虑情绪', '焦虑是现代生活中常见的情绪反应，学会识别和管理焦虑对心理健康至关重要。', '<p>焦虑是一种正常的情绪反应，但过度的焦虑可能会影响我们的日常生活。本文将介绍如何识别焦虑的症状，以及一些有效的管理方法。</p><h3>识别焦虑的症状</h3><ul><li>心跳加速、出汗</li><li>呼吸急促</li><li>思维混乱</li><li>难以集中注意力</li></ul><h3>管理焦虑的方法</h3><ol><li>深呼吸练习</li><li>正念冥想</li><li>适度运动</li><li>寻求专业帮助</li></ol>', '', '焦虑,情绪管理,心理健康', 1, 15, 1, '2025-09-01 10:00:00', '2025-09-01 10:00:00', '2025-09-01 10:00:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440002', 2, '情绪调节的五个有效策略', '掌握情绪调节技巧，让生活更加平衡和谐。', '<p>情绪调节是心理健康的重要组成部分。以下是五个经过科学验证的情绪调节策略：</p><h3>1. 认知重构</h3><p>学会从不同角度看待问题，挑战负面思维模式。</p><h3>2. 情绪标记</h3><p>准确识别和命名自己的情绪状态。</p><h3>3. 渐进式肌肉放松</h3><p>通过身体放松来缓解情绪紧张。</p><h3>4. 表达性写作</h3><p>通过写作来处理复杂的情绪体验。</p><h3>5. 社交支持</h3><p>寻求朋友和家人的理解与支持。</p>', '', '情绪调节,心理技巧,自我管理', 1, 23, 1, '2025-09-02 14:30:00', '2025-09-02 14:30:00', '2025-09-02 14:30:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440003', 3, '职场压力管理指南', '在快节奏的工作环境中，学会有效管理压力是职业成功的关键。', '<p>职场压力是现代工作生活中不可避免的挑战。本指南将帮助您建立有效的压力管理体系。</p><h3>识别压力源</h3><ul><li>工作量过大</li><li>人际关系紧张</li><li>职业发展焦虑</li><li>工作与生活平衡困难</li></ul><h3>压力管理策略</h3><ol><li>时间管理技巧</li><li>设定合理目标</li><li>建立支持网络</li><li>培养兴趣爱好</li><li>定期休息和放松</li></ol><h3>长期压力预防</h3><p>建立健康的工作习惯和生活方式，预防压力累积。</p>', '', '职场压力,时间管理,工作生活平衡', 1, 31, 1, '2025-09-03 09:15:00', '2025-09-03 09:15:00', '2025-09-03 09:15:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440004', 4, '建立健康的人际关系', '良好的人际关系是心理健康和生活幸福的基石。', '<p>人际关系质量直接影响我们的心理健康和生活满意度。本文将探讨如何建立和维护健康的人际关系。</p><h3>健康关系的特征</h3><ul><li>相互尊重和信任</li><li>有效沟通</li><li>情感支持</li><li>个人边界清晰</li></ul><h3>沟通技巧</h3><ol><li>积极倾听</li><li>表达真实感受</li><li>非暴力沟通</li><li>冲突解决</li></ol><h3>维护关系的方法</h3><p>定期联系、表达感激、共同成长、处理分歧。</p>', '', '人际关系,沟通技巧,社交能力', 1, 18, 1, '2025-09-04 16:20:00', '2025-09-04 16:20:00', '2025-09-04 16:20:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440005', 1, '睡眠质量与心理健康', '优质睡眠是维护心理健康的重要基础。', '<p>睡眠质量与心理健康密切相关。充足的睡眠不仅能恢复身体机能，还对情绪调节和认知功能有重要影响。</p><h3>睡眠对心理健康的影响</h3><ul><li>情绪稳定性</li><li>压力应对能力</li><li>记忆和学习能力</li><li>注意力集中</li></ul><h3>改善睡眠质量的方法</h3><ol><li>建立规律作息</li><li>创造良好睡眠环境</li><li>睡前放松活动</li><li>避免刺激性物质</li><li>适度运动</li></ol>', '', '睡眠健康,心理健康,生活习惯', 1, 27, 1, '2025-09-05 11:45:00', '2025-09-05 11:45:00', '2025-09-05 11:45:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440006', 2, '正念练习入门指南', '正念练习是现代心理学推荐的有效减压和情绪调节方法。', '<p>正念是一种专注于当下体验的练习方法，能够帮助我们更好地管理情绪和压力。</p><h3>什么是正念</h3><p>正念是有意识地、不带评判地关注当下时刻的能力。</p><h3>正念的益处</h3><ul><li>减少焦虑和抑郁</li><li>提高专注力</li><li>改善情绪调节</li><li>增强自我觉察</li></ul><h3>基础正念练习</h3><ol><li>呼吸观察</li><li>身体扫描</li><li>行走冥想</li><li>日常正念</li></ol><h3>练习建议</h3><p>从每天5-10分钟开始，逐渐增加练习时间。</p>', '', '正念,冥想,减压,专注力', 1, 42, 1, '2025-09-06 13:10:00', '2025-09-06 13:10:00', '2025-09-06 13:10:00');
INSERT INTO `knowledge_article` VALUES ('550e8400-e29b-41d4-a716-446655440007', 3, '学生心理压力应对策略', '帮助学生识别和应对学习生活中的各种心理压力。', '<p>学生时期面临着学业、人际、未来规划等多重压力。掌握有效的应对策略对学生心理健康至关重要。</p><h3>常见压力源</h3><ul><li>学业成绩压力</li><li>同伴关系</li><li>家庭期望</li><li>未来规划焦虑</li></ul><h3>应对策略</h3><ol><li>合理规划学习时间</li><li>培养兴趣爱好</li><li>建立支持网络</li><li>学会放松技巧</li><li>寻求专业帮助</li></ol><h3>预防措施</h3><p>建立健康的学习习惯和生活方式。</p>', '', '学生心理,学业压力,青少年心理', 1, 35, 1, '2025-09-07 08:30:00', '2025-09-07 08:30:00', '2025-11-10 19:07:53');

-- ----------------------------
-- Table structure for knowledge_category
-- ----------------------------
DROP TABLE IF EXISTS `knowledge_category`;
CREATE TABLE `knowledge_category`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `parent_id` bigint NULL DEFAULT 0 COMMENT '父分类ID',
  `category_name` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '分类名称',
  `category_code` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '分类代码',
  `description` text CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL COMMENT '分类描述',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序',
  `status` tinyint NULL DEFAULT 1 COMMENT '状态 0:禁用 1:启用',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `category_code`(`category_code` ASC) USING BTREE,
  INDEX `idx_parent_id`(`parent_id` ASC) USING BTREE,
  INDEX `idx_sort_order`(`sort_order` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 12 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '知识文章分类表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of knowledge_category
-- ----------------------------
INSERT INTO `knowledge_category` VALUES (1, 0, '心理健康基础', NULL, '心理健康基础知识和概念.', 30, 1, '2025-09-04 12:50:03', '2025-09-13 11:48:16');
INSERT INTO `knowledge_category` VALUES (2, 0, '情绪管理', NULL, '情绪识别、调节和管理技巧', 40, 1, '2025-09-04 12:50:03', '2025-09-13 11:48:16');
INSERT INTO `knowledge_category` VALUES (3, 0, '压力缓解', NULL, '压力来源分析和缓解方法', 20, 1, '2025-09-04 12:50:03', '2025-09-13 11:48:16');
INSERT INTO `knowledge_category` VALUES (4, 0, '人际关系', NULL, '人际交往和关系处理', 10, 1, '2025-09-04 12:50:03', '2025-09-13 11:48:16');

-- ----------------------------
-- Table structure for sys_file_info
-- ----------------------------
DROP TABLE IF EXISTS `sys_file_info`;
CREATE TABLE `sys_file_info`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '文件ID，主键自增',
  `original_name` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '原始文件名（用户上传时的文件名）',
  `file_path` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文件访问路径（服务器存储路径）',
  `file_size` bigint NOT NULL DEFAULT 0 COMMENT '文件大小，单位：字节',
  `file_type` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文件类型（IMG/PDF/TXT/DOC/XLS等）',
  `business_type` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '业务类型（用于区分文件用途，如：avatar/document/attachment）',
  `business_id` char(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '业务对象ID（关联的业务数据主键）',
  `business_field` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '业务字段名（对应业务表中的字段名）',
  `upload_user_id` bigint NULL DEFAULT NULL COMMENT '上传用户ID（记录谁上传的文件）',
  `is_temp` tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否临时文件（0:否 1:是）',
  `status` tinyint(1) NOT NULL DEFAULT 1 COMMENT '状态（0:删除 1:正常）',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `expire_time` datetime NULL DEFAULT NULL COMMENT '过期时间（仅对临时文件有效）',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_business`(`business_type` ASC, `business_id` ASC) USING BTREE,
  INDEX `idx_upload_user`(`upload_user_id` ASC) USING BTREE,
  INDEX `idx_status`(`status` ASC) USING BTREE,
  INDEX `idx_temp_expire`(`is_temp` ASC, `expire_time` ASC) USING BTREE,
  INDEX `idx_create_time`(`create_time` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 57 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统文件信息表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of sys_file_info
-- ----------------------------
INSERT INTO `sys_file_info` VALUES (46, '7487e74da9ec1ee07b5064348942b2ca.png', '/files/bussiness/article/1756963989972.png', 178205, 'IMG', 'ARTICLE', 'b51ecba7-db3c-4a30-84ab-3a19e1e8264b', 'cover', 1, 0, 1, '2025-09-04 13:33:10', NULL);
INSERT INTO `sys_file_info` VALUES (47, '7487e74da9ec1ee07b5064348942b2ca.png', '/files/bussiness/article/1756964062385.png', 178205, 'IMG', 'ARTICLE', 'null', 'cover', 1, 0, 1, '2025-09-04 13:34:22', NULL);
INSERT INTO `sys_file_info` VALUES (48, '7487e74da9ec1ee07b5064348942b2ca.png', '/files/bussiness/article/1756964101109.png', 178205, 'IMG', 'ARTICLE', 'e26ad80e-87b2-490f-87c3-2d5f981ba7bf', 'cover', 1, 0, 1, '2025-09-04 13:35:01', NULL);
INSERT INTO `sys_file_info` VALUES (49, '7487e74da9ec1ee07b5064348942b2ca.png', '/files/bussiness/article/1756964116665.png', 178205, 'IMG', 'ARTICLE', '8d79085d-4686-4af7-813d-4f97c936ff3e', 'cover', 1, 0, 1, '2025-09-04 13:35:17', NULL);
INSERT INTO `sys_file_info` VALUES (50, 'image323232s.jpg', '/files/temp/1757670438125.jpg', 7727, 'IMG', 'USER_AVATAR', '1', 'avatar', 1, 0, 0, '2025-09-12 17:47:18', '2025-09-13 17:47:18');
INSERT INTO `sys_file_info` VALUES (51, 'Untitled.jpg', '/files/temp/1757670832161.jpg', 7393, 'IMG', 'USER_AVATAR', '1', 'avatar', 1, 0, 0, '2025-09-12 17:53:52', '2025-09-13 17:53:52');
INSERT INTO `sys_file_info` VALUES (52, 'ima9897ges.jpg', '/files/temp/1757670856780.jpg', 4977, 'IMG', 'USER_AVATAR', '1', 'avatar', 1, 0, 0, '2025-09-12 17:54:17', '2025-09-13 17:54:17');
INSERT INTO `sys_file_info` VALUES (53, 'image323232s.jpg', '/files/bussiness/user_avatar/1757687320361.jpg', 7727, 'IMG', 'USER_AVATAR', '1', 'avatar', 1, 0, 1, '2025-09-12 22:28:40', NULL);
INSERT INTO `sys_file_info` VALUES (54, '0a157ddd8a7070c5240fb3ad23a5fc38.jpeg', '/files/bussiness/article/1757687894684.jpeg', 135321, 'IMG', 'ARTICLE', '550e8400-e29b-41d4-a716-446655440008', 'cover', 1, 0, 1, '2025-09-12 22:38:15', NULL);
INSERT INTO `sys_file_info` VALUES (55, 'Unti555tled.jpg', '/files/bussiness/user_avatar/1757816752928.jpg', 6389, 'IMG', 'USER_AVATAR', '2', 'avatar', 2, 0, 1, '2025-09-14 10:25:53', NULL);
INSERT INTO `sys_file_info` VALUES (56, '8b3e121c9f4bb2cfc3603a6ad576da8f.jpg', '/files/bussiness/article/1762908097203.jpg', 75721, 'IMG', 'ARTICLE', '550e8400-e29b-41d4-a716-446655440007', 'cover', 1, 0, 1, '2025-11-12 08:41:37', NULL);

-- ----------------------------
-- Table structure for user
-- ----------------------------
DROP TABLE IF EXISTS `user`;
CREATE TABLE `user`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `username` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '用户名',
  `email` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '邮箱',
  `phone` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '手机号',
  `password` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '密码',
  `nickname` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '昵称',
  `avatar` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT '头像URL',
  `gender` tinyint NULL DEFAULT NULL COMMENT '性别 0:未知 1:男 2:女',
  `birthday` date NULL DEFAULT NULL COMMENT '生日',
  `user_type` tinyint NULL DEFAULT 1 COMMENT '用户类型 1:普通用户 2:管理员',
  `status` tinyint NULL DEFAULT 1 COMMENT '状态 0:禁用 1:正常',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `username`(`username` ASC) USING BTREE,
  UNIQUE INDEX `email`(`email` ASC) USING BTREE,
  UNIQUE INDEX `phone`(`phone` ASC) USING BTREE,
  INDEX `idx_username`(`username` ASC) USING BTREE,
  INDEX `idx_user_type`(`user_type` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 5 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '用户表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of user
-- ----------------------------
INSERT INTO `user` VALUES (1, 'admin', 'admin@example.com', '13123456789', '$2a$10$qUjCfQLqf9qVt1w1LDoaj.f5TUzBYcXh3FNNA0BhoQ54Vv2cSUt7K', '系统管理员', '/files/bussiness/user_avatar/1757687320361.jpg', 1, '2019-09-02', 2, 1, '2025-08-30 12:00:01', '2025-09-12 22:28:42');
INSERT INTO `user` VALUES (2, 'test', '15165@qq.com', '13132584165', '$2a$10$qUjCfQLqf9qVt1w1LDoaj.f5TUzBYcXh3FNNA0BhoQ54Vv2cSUt7K', 'tyest', '/files/bussiness/user_avatar/1757816752928.jpg', 1, '2002-08-01', 1, 1, '2025-08-30 17:22:24', '2025-09-14 10:25:54');
INSERT INTO `user` VALUES (4, 'ces', '111111111111@qq.com', '13123456654', '$2a$10$Sy22CXQJe5OAS.Xvmbb60ul9O4a5qi5FtnOjFC2v/Ruk2binJ7vEm', '1561', NULL, 1, '2025-09-10', 1, 1, '2025-08-30 18:53:07', '2025-11-10 19:07:27');

-- ----------------------------
-- Table structure for user_favorite
-- ----------------------------
DROP TABLE IF EXISTS `user_favorite`;
CREATE TABLE `user_favorite`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '收藏ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `article_id` varchar(36) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL COMMENT '文章ID',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP COMMENT '收藏时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `user_article_unique`(`user_id` ASC, `article_id` ASC) USING BTREE,
  INDEX `article_id`(`article_id` ASC) USING BTREE,
  CONSTRAINT `user_favorite_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `user_favorite_ibfk_2` FOREIGN KEY (`article_id`) REFERENCES `knowledge_article` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB AUTO_INCREMENT = 9 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '用户收藏表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of user_favorite
-- ----------------------------
INSERT INTO `user_favorite` VALUES (8, 2, '550e8400-e29b-41d4-a716-446655440007', '2025-11-10 19:06:27');

/* ==================== 结构升级（2026-11）：缺省模块补全 ==================== */
/*
 mental_health_assistant 结构升级脚本
 在初始 dump（mental_health_assistant.sql）之后执行：
 1) user / consultation_session / consultation_message 扩展字段
 2) 新增：emotion_checkin / user_settings / knowledge_view_history / assessment_* 5 张表
 3) 测评种子数据（4 分类、4 量表、28 题、17 评分区间）
 4) 知识文章封面图与 Markdown 正文重写
*/
SET NAMES utf8mb4;

-- ----------------------------
-- 1) 扩展字段
-- ----------------------------
ALTER TABLE `user`
  ADD COLUMN `role_label` varchar(50) NULL COMMENT '角色标签' AFTER `nickname`,
  ADD COLUMN `identity` varchar(50) NULL COMMENT '身份' AFTER `role_label`,
  ADD COLUMN `consultation_mode` varchar(20) NULL DEFAULT 'supportive' COMMENT '默认对话风格' AFTER `identity`,
  ADD COLUMN `reminder` tinyint NULL DEFAULT 1 COMMENT '打卡提醒' AFTER `consultation_mode`,
  ADD COLUMN `anonymous` tinyint NULL DEFAULT 1 COMMENT '匿名模式' AFTER `reminder`;

ALTER TABLE `consultation_session` ADD COLUMN `pinned` tinyint NULL DEFAULT 0 COMMENT '置顶' AFTER `session_title`;
ALTER TABLE `consultation_message` ADD COLUMN `feedback` varchar(10) NULL COMMENT '反馈 up/down' AFTER `ai_model`;

-- ----------------------------
-- 2) 情绪打卡表
-- ----------------------------
DROP TABLE IF EXISTS `emotion_checkin`;
CREATE TABLE `emotion_checkin` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '打卡ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `checkin_date` date NOT NULL COMMENT '打卡日期',
  `mood` varchar(50) NOT NULL COMMENT '情绪编码',
  `score` tinyint NOT NULL COMMENT '能量水平1-5',
  `tags` varchar(500) NULL COMMENT '标签JSON数组',
  `note` varchar(500) NULL COMMENT '一句话笔记',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_user_date`(`user_id` ASC, `checkin_date` ASC) USING BTREE,
  CONSTRAINT `fk_checkin_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '情绪打卡表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- 3) 用户偏好设置表
-- ----------------------------
DROP TABLE IF EXISTS `user_settings`;
CREATE TABLE `user_settings` (
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `theme` varchar(20) NULL DEFAULT 'light' COMMENT '主题 light/dark/system',
  `reminder_time` varchar(10) NULL DEFAULT '21:30' COMMENT '提醒时间 HH:mm',
  `reminder_enabled` tinyint NULL DEFAULT 1 COMMENT '打卡提醒开关',
  `crisis_auto_detect` tinyint NULL DEFAULT 1 COMMENT '危机语句自动识别',
  `share_for_research` tinyint NULL DEFAULT 0 COMMENT '匿名用于科研',
  `memory_enabled` tinyint NULL DEFAULT 1 COMMENT '长期记忆开关',
  `updated_at` datetime NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`) USING BTREE,
  CONSTRAINT `fk_settings_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '用户偏好设置表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- 4) 文章浏览历史表
-- ----------------------------
DROP TABLE IF EXISTS `knowledge_view_history`;
CREATE TABLE `knowledge_view_history` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `article_id` varchar(36) NOT NULL COMMENT '文章ID',
  `viewed_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '浏览时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_user_article`(`user_id` ASC, `article_id` ASC) USING BTREE,
  CONSTRAINT `fk_history_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_history_article` FOREIGN KEY (`article_id`) REFERENCES `knowledge_article` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '文章浏览历史表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- 5) 心理测评相关表
-- ----------------------------
DROP TABLE IF EXISTS `assessment_category`;
CREATE TABLE `assessment_category` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '分类ID',
  `code` varchar(50) NOT NULL COMMENT '分类编码',
  `name` varchar(100) NOT NULL COMMENT '分类名称',
  `icon` varchar(50) NULL COMMENT '图标名',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_code`(`code` ASC) USING BTREE
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '测评分类表' ROW_FORMAT = DYNAMIC;

DROP TABLE IF EXISTS `assessment_scale`;
CREATE TABLE `assessment_scale` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '量表ID',
  `code` varchar(50) NOT NULL COMMENT '量表编号',
  `title` varchar(200) NOT NULL COMMENT '量表名称',
  `brief` varchar(500) NULL COMMENT '简介',
  `instruction` text NULL COMMENT '作答指导语',
  `cover` varchar(500) NULL COMMENT '封面图',
  `category_id` bigint NOT NULL COMMENT '分类ID',
  `duration` int NULL DEFAULT 5 COMMENT '预计用时(分钟)',
  `question_count` int NULL DEFAULT 0 COMMENT '题目数',
  `take_count` int NULL DEFAULT 0 COMMENT '测评人次',
  `status` tinyint NULL DEFAULT 1 COMMENT '状态 1:上架',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_code`(`code` ASC) USING BTREE,
  CONSTRAINT `fk_scale_category` FOREIGN KEY (`category_id`) REFERENCES `assessment_category` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '测评量表表' ROW_FORMAT = DYNAMIC;

DROP TABLE IF EXISTS `assessment_question`;
CREATE TABLE `assessment_question` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '题目ID',
  `scale_id` bigint NOT NULL COMMENT '量表ID',
  `question_text` text NOT NULL COMMENT '题干',
  `sort_order` int NOT NULL DEFAULT 0 COMMENT '排序',
  `options` varchar(1000) NOT NULL COMMENT '选项JSON [{option,label,score}]，option与score一致',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scale`(`scale_id` ASC) USING BTREE,
  CONSTRAINT `fk_question_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '测评题目表' ROW_FORMAT = DYNAMIC;

DROP TABLE IF EXISTS `assessment_band`;
CREATE TABLE `assessment_band` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '区间ID',
  `scale_id` bigint NOT NULL COMMENT '量表ID',
  `level` varchar(50) NOT NULL COMMENT '等级编码 normal/mild/moderate/moderately-severe/severe',
  `name` varchar(100) NOT NULL COMMENT '等级名称',
  `min_score` int NOT NULL COMMENT '最低分',
  `max_score` int NOT NULL COMMENT '最高分',
  `advice` text NOT NULL COMMENT '建议(Markdown)',
  `risk_flag` tinyint NULL DEFAULT 0 COMMENT '高危提示',
  `risk_message` text NULL COMMENT '高危提示语',
  `sort_order` int NULL DEFAULT 0 COMMENT '排序',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_scale`(`scale_id` ASC) USING BTREE,
  CONSTRAINT `fk_band_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '评分区间表' ROW_FORMAT = DYNAMIC;

DROP TABLE IF EXISTS `assessment_record`;
CREATE TABLE `assessment_record` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  `user_id` bigint NOT NULL COMMENT '用户ID',
  `scale_id` bigint NOT NULL COMMENT '量表ID',
  `answers` text NOT NULL COMMENT '作答JSON',
  `score` int NOT NULL COMMENT '得分',
  `max_score` int NOT NULL COMMENT '满分',
  `level` varchar(50) NOT NULL COMMENT '等级编码',
  `level_name` varchar(100) NOT NULL COMMENT '等级名称',
  `advice` text NULL COMMENT '建议',
  `risk_flag` tinyint NULL DEFAULT 0 COMMENT '高危提示',
  `risk_message` text NULL COMMENT '高危提示语',
  `created_at` datetime NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_user`(`user_id` ASC) USING BTREE,
  CONSTRAINT `fk_record_user` FOREIGN KEY (`user_id`) REFERENCES `user` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT,
  CONSTRAINT `fk_record_scale` FOREIGN KEY (`scale_id`) REFERENCES `assessment_scale` (`id`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '测评记录表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- 6) 测评种子数据
-- ----------------------------
INSERT INTO `assessment_category` VALUES (1, 'depression', '抑郁情绪', 'Umbrella', 10);
INSERT INTO `assessment_category` VALUES (2, 'anxiety', '焦虑情绪', 'Lightning', 20);
INSERT INTO `assessment_category` VALUES (3, 'stress', '压力与睡眠', 'MoonNight', 30);
INSERT INTO `assessment_category` VALUES (4, 'wellbeing', '幸福感', 'Sunny', 40);

INSERT INTO `assessment_scale` (`id`, `code`, `title`, `brief`, `instruction`, `cover`, `category_id`, `duration`, `question_count`, `take_count`, `status`) VALUES
(1, 'PHQ-9', '抑郁自评量表（PHQ-9）', '国际通用的抑郁症状自评量表，帮您快速了解近两周的情绪状态。', '在过去两周里，你有多经常被以下问题困扰？凭第一印象作答，选择最贴近你最近状态的选项。', 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20soft%20illustration%20of%20gentle%20rain%20clouds%20parting%20to%20reveal%20sunlight%2C%20hopeful%20mood%2C%20muted%20blue%20green%20palette%2C%20minimalist%20flat%20style%2C%20no%20text&image_size=landscape_4_3', 1, 3, 9, 0, 1),
(2, 'GAD-7', '焦虑自评量表（GAD-7）', '广泛使用的焦虑症状自评量表，7 道题了解您近两周的焦虑水平。', '在过去两周里，你有多经常被以下问题困扰？凭第一印象作答即可。', 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20minimalist%20illustration%20of%20a%20paper%20boat%20floating%20on%20calm%20water%20at%20dawn%2C%20soft%20warm%20palette%2C%20peaceful%20mood%2C%20flat%20style%2C%20no%20text&image_size=landscape_4_3', 2, 2, 7, 0, 1),
(3, 'ISI', '失眠严重程度指数（ISI）', '评估近两周失眠严重程度，包含入睡、维持睡眠与早醒等维度。', '请评估过去两周您的失眠问题严重程度，逐题选择最贴近的选项。', 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20cozy%20illustration%20of%20a%20person%20sleeping%20peacefully%20under%20a%20starry%20night%20sky%2C%20deep%20navy%20and%20soft%20gold%20palette%2C%20flat%20style%2C%20no%20text&image_size=landscape_4_3', 3, 3, 7, 0, 1),
(4, 'WHO-5', 'WHO-5 幸福感指数', '世界卫生组织幸福感指数，关注您近两周的积极情绪与活力状态。', '请根据您最近两周的感受作答，选择最符合的频率。', 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20cheerful%20illustration%20of%20a%20person%20stretching%20happily%20in%20a%20sunlit%20meadow%2C%20bright%20pastel%20palette%2C%20uplifting%20mood%2C%20flat%20style%2C%20no%20text&image_size=landscape_4_3', 4, 2, 5, 0, 1);

-- PHQ-9 题目
INSERT INTO `assessment_question` (`scale_id`, `question_text`, `sort_order`, `options`) VALUES
(1, '做事时提不起劲或没有兴趣', 1, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '感到心情低落、沮丧或绝望', 2, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '入睡困难、睡不安稳或睡眠过多', 3, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '感觉疲倦或没有活力', 4, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '食欲不振或吃得太多', 5, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '觉得自己很糟，或觉得自己很失败，或让自己、家人失望', 6, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '对事物专注有困难，例如阅读书籍或看电视时', 7, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '动作或说话速度缓慢到别人可以察觉，或正好相反——烦躁或坐立不安', 8, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(1, '有不如死掉或用某种方式伤害自己的念头', 9, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]');

-- GAD-7 题目
INSERT INTO `assessment_question` (`scale_id`, `question_text`, `sort_order`, `options`) VALUES
(2, '感觉紧张、焦虑或急切', 1, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '不能停止担忧或控制不了担忧', 2, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '对各种各样的事情担忧过多', 3, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '很难放松下来', 4, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '由于不安而无法静坐', 5, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '变得容易烦恼或急躁', 6, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]'),
(2, '感到似乎将有可怕的事情发生而害怕', 7, '[{"option":0,"label":"完全不会","score":0},{"option":1,"label":"好几天","score":1},{"option":2,"label":"一半以上的天数","score":2},{"option":3,"label":"几乎每天","score":3}]');

-- ISI 题目（0-4 分制）
INSERT INTO `assessment_question` (`scale_id`, `question_text`, `sort_order`, `options`) VALUES
(3, '入睡困难的严重程度', 1, '[{"option":0,"label":"没有","score":0},{"option":1,"label":"轻度","score":1},{"option":2,"label":"中度","score":2},{"option":3,"label":"重度","score":3},{"option":4,"label":"极重度","score":4}]'),
(3, '维持睡眠困难的严重程度（易醒、难再入睡）', 2, '[{"option":0,"label":"没有","score":0},{"option":1,"label":"轻度","score":1},{"option":2,"label":"中度","score":2},{"option":3,"label":"重度","score":3},{"option":4,"label":"极重度","score":4}]'),
(3, '早醒的严重程度', 3, '[{"option":0,"label":"没有","score":0},{"option":1,"label":"轻度","score":1},{"option":2,"label":"中度","score":2},{"option":3,"label":"重度","score":3},{"option":4,"label":"极重度","score":4}]'),
(3, '对当前睡眠模式的满意度', 4, '[{"option":0,"label":"很满意","score":0},{"option":1,"label":"满意","score":1},{"option":2,"label":"一般","score":2},{"option":3,"label":"不满意","score":3},{"option":4,"label":"很不满意","score":4}]'),
(3, '睡眠问题对白天状态（疲劳、注意力、情绪）的影响程度', 5, '[{"option":0,"label":"完全没有","score":0},{"option":1,"label":"轻微","score":1},{"option":2,"label":"有些","score":2},{"option":3,"label":"较大","score":3},{"option":4,"label":"非常大","score":4}]'),
(3, '身边人观察到你的生活质量受睡眠影响的程度', 6, '[{"option":0,"label":"完全没有","score":0},{"option":1,"label":"有一点","score":1},{"option":2,"label":"有些","score":2},{"option":3,"label":"比较明显","score":3},{"option":4,"label":"非常明显","score":4}]'),
(3, '对当前睡眠问题的担忧与苦恼程度', 7, '[{"option":0,"label":"完全不担心","score":0},{"option":1,"label":"略微担心","score":1},{"option":2,"label":"有些担心","score":2},{"option":3,"label":"较常担心","score":3},{"option":4,"label":"极度担心","score":4}]');

-- WHO-5 题目（0-5 分制）
INSERT INTO `assessment_question` (`scale_id`, `question_text`, `sort_order`, `options`) VALUES
(4, '我觉得心情舒畅、精神饱满', 1, '[{"option":0,"label":"从不","score":0},{"option":1,"label":"偶尔","score":1},{"option":2,"label":"有时(少于一半)","score":2},{"option":3,"label":"有时(多于一半)","score":3},{"option":4,"label":"大多数时候","score":4},{"option":5,"label":"总是","score":5}]'),
(4, '我觉得平静放松', 2, '[{"option":0,"label":"从不","score":0},{"option":1,"label":"偶尔","score":1},{"option":2,"label":"有时(少于一半)","score":2},{"option":3,"label":"有时(多于一半)","score":3},{"option":4,"label":"大多数时候","score":4},{"option":5,"label":"总是","score":5}]'),
(4, '我觉得积极活跃、精力充沛', 3, '[{"option":0,"label":"从不","score":0},{"option":1,"label":"偶尔","score":1},{"option":2,"label":"有时(少于一半)","score":2},{"option":3,"label":"有时(多于一半)","score":3},{"option":4,"label":"大多数时候","score":4},{"option":5,"label":"总是","score":5}]'),
(4, '醒来时我觉得焕然一新、休息充分', 4, '[{"option":0,"label":"从不","score":0},{"option":1,"label":"偶尔","score":1},{"option":2,"label":"有时(少于一半)","score":2},{"option":3,"label":"有时(多于一半)","score":3},{"option":4,"label":"大多数时候","score":4},{"option":5,"label":"总是","score":5}]'),
(4, '我的日常生活充满了有趣的事情', 5, '[{"option":0,"label":"从不","score":0},{"option":1,"label":"偶尔","score":1},{"option":2,"label":"有时(少于一半)","score":2},{"option":3,"label":"有时(多于一半)","score":3},{"option":4,"label":"大多数时候","score":4},{"option":5,"label":"总是","score":5}]');

-- PHQ-9 评分区间
INSERT INTO `assessment_band` (`scale_id`, `level`, `name`, `min_score`, `max_score`, `advice`, `risk_flag`, `risk_message`, `sort_order`) VALUES
(1, 'normal', '无明显症状', 0, 4, '## 目前状态不错\n\n分数处于正常范围，说明近两周情绪平稳。保持规律作息、适度运动与正常社交，就是最好的心理保养。', 0, NULL, 1),
(1, 'mild', '轻度情绪波动', 5, 9, '## 轻度情绪波动\n\n可能只是阶段性压力带来的低落，建议：\n- 每天记录一件让自己有成就感的小事\n- 保持每周 3 次、每次 30 分钟的运动\n- 与信任的朋友聊聊近期感受\n\n若持续两周以上没有好转，建议到学校心理咨询中心聊一聊。', 0, NULL, 2),
(1, 'moderate', '中度症状', 10, 14, '## 中度症状，建议关注\n\n这个分数提示近期情绪负担较重，建议：\n- 预约学校心理咨询中心做一次面对面评估\n- 减少独自硬扛，主动向信任的人求助\n- 优先恢复睡眠与作息节律', 0, NULL, 3),
(1, 'moderately-severe', '中重度症状', 15, 19, '## 症状较重，请认真对待\n\n建议尽快预约专业心理咨询或前往医院心理科评估。同时：\n- 不要独自承受，告诉身边信任的人你的状态\n- 保留情绪记录，帮助咨询师更快了解情况\n- 若暂时无法就诊，可先拨打心理援助热线倾诉', 1, '当前分数较高，建议尽快寻求专业心理支持。', 4),
(1, 'severe', '重度症状', 20, 27, '## 你的状态需要专业支持\n\n请尽快前往医院精神心理科就诊，或预约专业心理咨询。这并不是小题大做，而是像感冒发烧一样正常的求助。', 1, '分数提示症状已达重度水平。**你不必独自面对**：请尽快联系学校心理咨询中心或前往医院心理科，也可以先拨打 24 小时心理援助热线 12356。如果出现伤害自己的念头，请立即告诉身边的人或拨打热线。', 5);

-- GAD-7 评分区间
INSERT INTO `assessment_band` (`scale_id`, `level`, `name`, `min_score`, `max_score`, `advice`, `risk_flag`, `risk_message`, `sort_order`) VALUES
(2, 'normal', '焦虑水平正常', 0, 4, '## 焦虑水平正常\n\n偶尔的紧张是正常的应激反应。保持规律的生活节奏，遇到压力时先照顾好身体：深呼吸、喝杯温水、起来走一走。', 0, NULL, 1),
(2, 'mild', '轻度焦虑', 5, 9, '## 轻度焦虑\n\n建议：\n- 练习 4-7-8 呼吸法：吸气 4 秒、屏息 7 秒、缓慢呼气 8 秒\n- 减少咖啡因与熬夜，规律作息\n- 把担忧写下来，区分可控与不可控的部分，只处理可控的', 0, NULL, 2),
(2, 'moderate', '中度焦虑', 10, 14, '## 中度焦虑，建议关注\n\n这个分数提示焦虑已开始影响日常生活。建议预约学校心理咨询中心，系统学习焦虑管理技巧；同时留意是否因拖延而积累了过多压力。', 0, NULL, 3),
(2, 'severe', '重度焦虑', 15, 21, '## 焦虑程度较高\n\n建议尽快寻求专业心理帮助。在等待咨询期间：\n- 每天固定做 10 分钟放松练习\n- 减少过度浏览引发焦虑的信息\n- 与信任的人保持联系，不要独自硬扛', 1, '当前焦虑水平较高，可能已影响睡眠与专注力。请尽快预约学校心理咨询中心，或拨打心理援助热线 12356 获取即时支持。', 4);

-- ISI 评分区间
INSERT INTO `assessment_band` (`scale_id`, `level`, `name`, `min_score`, `max_score`, `advice`, `risk_flag`, `risk_message`, `sort_order`) VALUES
(3, 'normal', '睡眠状况良好', 0, 7, '## 睡眠状况良好\n\n继续保持规律作息。睡前 1 小时远离手机屏幕、让卧室只用于睡觉，是长期维持睡眠质量的关键。', 0, NULL, 1),
(3, 'mild', '轻度失眠', 8, 14, '## 轻度失眠\n\n建议：\n- 固定起床时间（比固定入睡时间更重要）\n- 睡前安排放松活动：阅读、拉伸、冥想音乐\n- 白天午睡不超过 30 分钟', 0, NULL, 2),
(3, 'moderate', '中度失眠', 15, 21, '## 中度失眠，建议关注\n\n失眠可能已影响白天状态。建议预约学校心理咨询中心了解失眠认知行为疗法（CBT-I）的方法，不建议自行长期服用助眠药物。', 0, NULL, 3),
(3, 'severe', '重度失眠', 22, 28, '## 失眠程度较重\n\n建议前往医院睡眠门诊或心理科评估。同时：\n- 记录两周睡眠日记，帮助医生诊断\n- 躺床 20 分钟仍无睡意就起来，做些放松的事再回床\n- 白天保持适量活动，避免躺床补觉', 1, '长期重度失眠会显著影响情绪与身体状态，请尽快寻求专业医疗帮助。', 4);

-- WHO-5 评分区间（分数越高越好）
INSERT INTO `assessment_band` (`scale_id`, `level`, `name`, `min_score`, `max_score`, `advice`, `risk_flag`, `risk_message`, `sort_order`) VALUES
(4, 'normal', '状态良好', 20, 25, '## 状态良好\n\n你的幸福感指数很不错。继续保持让你恢复能量的活动，也别忘了在忙碌中给自己留出休息空间。', 0, NULL, 1),
(4, 'mild', '状态尚可', 14, 19, '## 状态尚可\n\n整体积极情绪适中，建议：\n- 每周安排至少两件纯粹让自己快乐的小事\n- 保持社交与运动的节奏\n- 觉察持续消耗你能量的事情，学会适度说不', 0, NULL, 2),
(4, 'moderate', '需要关注', 10, 13, '## 幸福感偏低\n\n这个分数提示近期积极情绪不足，可能是疲劳或压力的信号。建议主动调整生活节奏，并预约学校心理咨询中心聊一聊。', 0, NULL, 3),
(4, 'severe', '状态较差', 0, 9, '## 幸福感指数偏低\n\n请认真对待这个结果。建议尽快预约心理咨询，同时检查是否存在长期睡眠不足、社交隔离或过度压力。', 1, '低幸福感指数常与抑郁情绪相关，建议尽快寻求专业心理支持，必要时可先拨打心理援助热线 12356 倾诉。', 4);

-- ----------------------------
-- 7) 知识文章：封面图 + Markdown 正文重写
-- ----------------------------
UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20minimalist%20illustration%20of%20a%20person%20breathing%20calmly%20by%20an%20open%20window%2C%20soft%20morning%20light%2C%20pastel%20green%20and%20cream%20tones%2C%20mental%20health%20blog%20cover%2C%20clean%20modern%20flat%20style%2C%20no%20text&image_size=landscape_16_9', `content` = '焦虑是一种正常的情绪反应，但过度的焦虑可能会影响我们的日常生活。本文介绍如何识别焦虑的症状，以及一些有效的管理方法。\n\n## 识别焦虑的症状\n\n- 心跳加速、出汗、呼吸急促\n- 思维混乱、难以集中注意力\n- 肌肉紧张、肠胃不适\n- 对日常事务产生过度的灾难化想象\n\n## 管理焦虑的方法\n\n1. **深呼吸练习**：吸气 4 秒、屏息 4 秒、缓慢呼气 6 秒，重复 5 轮\n2. **正念冥想**：每天 10 分钟，把注意力锚定在呼吸上\n3. **适度运动**：每周 3 次 30 分钟有氧运动，天然的抗焦虑药\n4. **书写担忧**：把担忧写下来，区分"可控"与"不可控"\n5. **寻求专业帮助**：当焦虑持续影响生活超过两周，请及时求助\n\n> 焦虑本身不是敌人，它只是提醒你"有些事情需要被照顾"。学会与它相处，比消灭它更现实。' WHERE `id` = '550e8400-e29b-41d4-a716-446655440001';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20serene%20illustration%20of%20balanced%20stones%20and%20gentle%20water%20ripples%2C%20soft%20pastel%20palette%2C%20emotional%20wellness%20theme%2C%20clean%20modern%20flat%20style%2C%20no%20text&image_size=landscape_16_9', `content` = '情绪调节是心理健康的重要组成部分。以下是五个经过科学验证的情绪调节策略：\n\n## 1. 认知重构\n\n学会从不同角度看待问题，挑战负面思维模式。问自己："还有别的解释吗？最坏的结果真的会发生吗？"\n\n## 2. 情绪标记\n\n准确识别和命名自己的情绪状态。研究表明，**给情绪贴标签**本身就能降低杏仁核的激活水平，让情绪强度下降。\n\n## 3. 渐进式肌肉放松\n\n从头到脚依次绷紧-放松各组肌群，通过身体放松来缓解情绪紧张。\n\n## 4. 表达性写作\n\n通过写作来处理复杂的情绪体验。每天 15 分钟，连续写 3-4 天，就能感受到情绪负担的减轻。\n\n## 5. 社交支持\n\n寻求朋友和家人的理解与支持。倾诉不是软弱，而是人类最古老的自我疗愈方式。' WHERE `id` = '550e8400-e29b-41d4-a716-446655440002';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20minimalist%20flat%20illustration%20of%20an%20office%20desk%20with%20a%20small%20plant%20and%20warm%20lamp%2C%20calm%20evening%20mood%2C%20soft%20muted%20colors%2C%20work%20life%20balance%20theme%2C%20no%20text&image_size=landscape_16_9', `content` = '职场压力是现代工作生活中不可避免的挑战。本指南帮助你建立有效的压力管理体系。\n\n## 识别压力源\n\n- 工作量过大、多任务并行\n- 人际关系紧张\n- 职业发展焦虑\n- 工作与生活平衡困难\n\n## 压力管理策略\n\n1. **时间管理**：用四象限法区分紧急/重要，每天只锁定 3 件核心任务\n2. **设定合理目标**：把大目标拆成可完成的小步骤，减少挫败感\n3. **建立支持网络**：与同事保持良性沟通，找到可以互相吐槽的伙伴\n4. **培养兴趣爱好**：工作之外的身份认同是对抗职业倦怠的缓冲垫\n5. **定期休息**：每工作 50 分钟休息 10 分钟，效率反而更高\n\n## 长期压力预防\n\n建立健康的工作习惯和生活方式，预防压力累积。**记住：离开工位的勇气，也是一种职业能力。**' WHERE `id` = '550e8400-e29b-41d4-a716-446655440003';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20warm%20illustration%20of%20two%20people%20having%20a%20friendly%20conversation%20over%20tea%2C%20soft%20pastel%20colors%2C%20cozy%20atmosphere%2C%20flat%20modern%20style%2C%20no%20text&image_size=landscape_16_9', `content` = '人际关系质量直接影响我们的心理健康和生活满意度。本文探讨如何建立和维护健康的人际关系。\n\n## 健康关系的特征\n\n- 相互尊重和信任\n- 有效且坦诚的沟通\n- 情感支持\n- 个人边界清晰\n\n## 沟通技巧\n\n1. **积极倾听**：不打断、不急于给建议，先让对方感到被理解\n2. **表达真实感受**：用"我感到……因为……我希望……"代替指责\n3. **非暴力沟通**：观察-感受-需要-请求四步走\n4. **冲突解决**：对事不对人，聚焦解决方案而非翻旧账\n\n## 维护关系的方法\n\n定期联系、表达感激、共同成长、妥善处理分歧。**关系不是找对了人就一劳永逸，而是两个人持续的共同经营。**' WHERE `id` = '550e8400-e29b-41d4-a716-446655440004';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20dreamy%20night%20illustration%20of%20a%20crescent%20moon%20over%20a%20sleeping%20city%2C%20deep%20blue%20and%20lavender%20palette%2C%20calm%20bedtime%20mood%2C%20flat%20minimalist%20style%2C%20no%20text&image_size=landscape_16_9', `content` = '睡眠质量与心理健康密切相关。充足的睡眠不仅能恢复身体机能，还对情绪调节和认知功能有重要影响。\n\n## 睡眠对心理健康的影响\n\n- 情绪稳定性：睡不足时杏仁核反应增强，更容易烦躁\n- 压力应对能力下降\n- 记忆巩固与学习能力受损\n- 注意力难以集中\n\n## 改善睡眠质量的方法\n\n1. **建立规律作息**：固定起床时间，包括周末\n2. **创造睡眠环境**：黑暗、安静、凉爽（18-22 度最佳）\n3. **睡前放松**：阅读、拉伸、冥想音乐代替刷手机\n4. **限制刺激物**：下午后远离咖啡因，睡前不饮酒\n5. **白天适度运动**：但睡前 3 小时避免剧烈运动\n\n> 如果躺床 20 分钟仍无睡意，起来做点放松的事，有困意再回床。床只用于睡觉，大脑会学会这个联结。' WHERE `id` = '550e8400-e29b-41d4-a716-446655440005';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20person%20meditating%20in%20lotus%20position%20surrounded%20by%20gentle%20leaves%2C%20zen%20minimalist%20illustration%2C%20sage%20green%20palette%2C%20peaceful%2C%20no%20text&image_size=landscape_16_9', `content` = '正念是一种专注于当下体验的练习方法，能够帮助我们更好地管理情绪和压力。\n\n## 什么是正念\n\n正念是**有意识地、不带评判地关注当下时刻**的能力。它不是清空念头，而是觉察念头来去而不被裹挟。\n\n## 正念的益处\n\n- 减少焦虑和抑郁情绪\n- 提高专注力\n- 改善情绪调节能力\n- 增强自我觉察\n\n## 基础正念练习\n\n1. **呼吸观察**：数呼吸，从 1 数到 10 再重来，走神了就温柔地拉回来\n2. **身体扫描**：从头顶到脚底，逐个部位觉察感受\n3. **行走冥想**：感受脚掌接触地面的每一步\n4. **日常正念**：刷牙、吃饭、洗碗时全然投入当下\n\n## 练习建议\n\n从每天 5-10 分钟开始，逐渐增加。**正念不追求"做得好"，走神一百次就拉回一百次，这个过程本身就是练习。**' WHERE `id` = '550e8400-e29b-41d4-a716-446655440006';

UPDATE `knowledge_article` SET `cover_image` = 'https://trae-api-cn.mchost.guru/api/ide/v1/text_to_image?prompt=A%20bright%20illustration%20of%20a%20student%20studying%20with%20books%20and%20a%20small%20succulent%20on%20desk%2C%20hopeful%20morning%20light%2C%20soft%20pastel%20palette%2C%20flat%20modern%20style%2C%20no%20text&image_size=landscape_16_9', `content` = '学生时期面临学业、人际、未来规划等多重压力。掌握有效的应对策略对学生心理健康至关重要。\n\n## 常见压力源\n\n- 学业与考试压力\n- 同伴关系与社交焦虑\n- 家庭期望\n- 未来规划迷茫\n\n## 应对策略\n\n1. **合理规划学习时间**：用番茄工作法保持专注，避免熬夜赶工的恶性循环\n2. **培养兴趣爱好**：给情绪一个出口，给身份多一个支点\n3. **建立支持网络**：找到可以说真话的朋友，不必事事独自消化\n4. **学会放松技巧**：考试紧张时的 4-7-8 呼吸法，睡前身体扫描\n5. **寻求专业帮助**：学校心理咨询中心通常免费且保密，被使用是它的荣幸\n\n## 预防措施\n\n把大目标拆成可执行的小步骤，每完成一步都值得肯定。**压力不会因为你忽略它而消失，但会因为被照顾而松动。**' WHERE `id` = '550e8400-e29b-41d4-a716-446655440007';

SET FOREIGN_KEY_CHECKS = 1;
