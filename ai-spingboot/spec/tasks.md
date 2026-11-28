# 任务清单（按执行顺序）

## 阶段 A：数据库
- [x] A1 编写 upgrade.sql（DDL + 测评种子 + 封面图 UPDATE），在 MySQL 执行成功
- [x] A2 将 DDL 与种子追加到 static/mental_health_assistant.sql，删除临时 upgrade.sql

## 阶段 B：后端基础设施
- [x] B1 config/MybatisPlusConfig.java（分页拦截器）
- [x] B2 User 实体 + UserLoginResponseDTO + UserConvert 扩展（role/identity/consultationMode/reminder/anonymous/isNew）
- [x] B3 MyBatis-Plus 分页插件验证（实体+mapper 批量创建顺带完成）

## 阶段 C：情绪打卡模块
- [x] C1 entity/EmotionCheckin + mapper
- [x] C2 DTO EmotionCheckinCommandDTO + EmotionService（meta/checkIn/listByMonth/trend/stats/delete）
- [x] C3 controller/EmotionController

## 阶段 D：心理测评模块
- [x] D1 5 实体 + 5 mapper
- [x] D2 DTO AssessmentSubmitCommandDTO + AssessmentService（categories/list/detail/submit/records/delete）
- [x] D3 controller/AssessmentController

## 阶段 E：知识科普模块
- [x] E1 KnowledgeCategory/KnowledgeArticle/UserFavorite/KnowledgeViewHistory 实体 + mapper
- [x] E2 KnowledgeService（categories/hotKeywords/articles/detail+浏览埋点/favorite/favorites/history）
- [x] E3 controller/KnowledgeController

## 阶段 F：个人中心模块
- [x] F1 UserSettings 实体 + mapper
- [x] F2 UserService 扩展（dashboard/updateProfile/getSettings/updateSettings/clearUserData）+ 3 个 DTO
- [x] F3 User.java 控制器加 4 个端点 + controller/CrisisController

## 阶段 G：对话周边模块
- [x] G1 ConsultationSession/ConsultationMessage 实体加字段 + Service 扩展（rename/pin/delete/clear/feedback/deleteMessage）
- [x] G2 PsychologicalChat 扩展（PATCH/DELETE sessions、feedback、DELETE message、hot-questions、topics）+ 2 个 DTO

## 阶段 H：前端 & 联调
- [x] H1 chat.js 兜底桩替换为真实请求 + adaptSession pinned 映射
- [x] H2 mvnw -o clean compile 通过
- [x] H3 启动后端，逐接口验证全部新端点（全部通过）
- [x] H4 向用户总结

## 验收标准
- ✅ 前端 EmotionView/KnowledgeView/KnowledgeDetail/AssessmentView/AssessmentDetail/ProfileView/ChatView 全部接口真实落库
- ✅ 现有登录/注册/SSE 对话不回归
- ✅ 测试数据（用户、历史会话、文章）不被删除
