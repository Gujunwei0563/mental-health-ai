package org.example.aispingboot.AiService;

import org.example.aispingboot.service.AssessmentService;
import org.example.aispingboot.service.EmotionService;
import org.example.aispingboot.service.KnowledgeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiSkillTools 单元测试。
 * <p>
 * 重点覆盖三件事：
 * <ul>
 *   <li>返回裁剪：不能把 cover / id / body 等字段泄漏给模型</li>
 *   <li>权限隔离：没有 userId 时个人数据工具必须拒绝，且不得触碰底层 Service</li>
 *   <li>参数边界：limit / days 越界要收敛，null 要用默认值</li>
 * </ul>
 */
class AiSkillToolsTest {

    private KnowledgeService knowledgeService;
    private AssessmentService assessmentService;
    private EmotionService emotionService;
    private AiSkillTools tools;

    @BeforeEach
    void setUp() {
        knowledgeService = mock(KnowledgeService.class);
        assessmentService = mock(AssessmentService.class);
        emotionService = mock(EmotionService.class);
        tools = new AiSkillTools();
        tools.setServices(knowledgeService, assessmentService, emotionService);
    }

    // ==================== 裁剪 ====================

    @Test
    @DisplayName("search_articles 只返回标题和摘要，不泄漏 id 与封面路径")
    void searchArticlesCropsSensitiveFields() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", "550e8400-e29b-41d4-a716-446655440001");
        item.put("title", "睡眠质量与心理健康");
        item.put("summary", "优质睡眠是维护心理健康的重要基础");
        item.put("cover", "/covers/article5.jpg");
        item.put("viewCount", 27);
        when(knowledgeService.articles(isNull(), eq(1), anyInt(), isNull(), isNull(), anyString(), isNull()))
                .thenReturn(pageOf(item));

        List<AiSkillTools.ArticleBrief> result = tools.searchArticles("睡眠", 3);

        assertEquals(1, result.size());
        assertEquals("睡眠质量与心理健康", result.get(0).title());
        assertEquals("优质睡眠是维护心理健康的重要基础", result.get(0).summary());
        // record 只有两个字段，结构上不可能带出 id / cover
        assertEquals(2, AiSkillTools.ArticleBrief.class.getRecordComponents().length);
        String serialized = result.toString();
        assertFalse(serialized.contains("550e8400"), "不应泄漏文章 ID");
        assertFalse(serialized.contains("/covers/"), "不应泄漏封面路径");
    }

    @Test
    @DisplayName("search_articles 的 limit 越界时收敛到 [1,5]，null 用默认值 3")
    void searchArticlesClampsLimit() {
        when(knowledgeService.articles(isNull(), eq(1), anyInt(), isNull(), isNull(), anyString(), isNull()))
                .thenReturn(pageOf());

        tools.searchArticles("焦虑", 99);
        verify(knowledgeService).articles(isNull(), eq(1), eq(5), isNull(), isNull(), eq("焦虑"), isNull());

        tools.searchArticles("焦虑", null);
        verify(knowledgeService).articles(isNull(), eq(1), eq(3), isNull(), isNull(), eq("焦虑"), isNull());

        tools.searchArticles("焦虑", 0);
        verify(knowledgeService).articles(isNull(), eq(1), eq(1), isNull(), isNull(), eq("焦虑"), isNull());
    }

    @Test
    @DisplayName("search_articles 底层异常时返回空列表，不向上抛")
    void searchArticlesSwallowsException() {
        when(knowledgeService.articles(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("DB down"));

        List<AiSkillTools.ArticleBrief> result = tools.searchArticles("焦虑", 3);

        assertNotNull(result);
        assertTrue(result.isEmpty(), "异常时应返回空列表让模型如实说查不到");
    }

    @Test
    @DisplayName("recommend_scale 关键词未命中时回退到全量目录")
    void recommendScaleFallsBackToAll() {
        Map<String, Object> scale = new LinkedHashMap<>();
        scale.put("title", "PHQ-9 抑郁自评量表");
        scale.put("brief", "评估近两周抑郁情绪程度");
        scale.put("duration", 5);
        scale.put("questionCount", 9);
        scale.put("cover", "/covers/phq9.jpg");

        when(assessmentService.page(eq(1), eq(5), isNull(), eq("某种不存在的困扰"), isNull()))
                .thenReturn(pageOf());
        when(assessmentService.page(eq(1), eq(5), isNull(), isNull(), isNull()))
                .thenReturn(pageOf(scale));

        List<AiSkillTools.ScaleBrief> result = tools.recommendScale("某种不存在的困扰");

        assertEquals(1, result.size());
        assertEquals("PHQ-9 抑郁自评量表", result.get(0).title());
        assertEquals(5, result.get(0).duration());
        assertFalse(result.toString().contains("/covers/"), "不应泄漏封面路径");
    }

    // ==================== 权限隔离 ====================

    @Test
    @DisplayName("游客调用 get_emotion_trend 被拒绝，且不触碰底层 Service")
    void guestCannotReadEmotionTrend() {
        ToolContext guestCtx = AiSkillTools.contextOf("guest", true);

        AiSkillTools.EmotionTrendBrief result = tools.getEmotionTrend(7, guestCtx);

        assertTrue(result.notice().contains("登录"), "提示应引导用户登录");
        assertEquals(0, result.checkinDays(), "游客不应拿到任何数据");
        // 关键：绝不能因为没有 userId 就退化成查全表或抛 NPE
        verify(emotionService, never()).trend(any(), any());
    }

    @Test
    @DisplayName("游客调用 get_assessment_history 被拒绝，且不触碰底层 Service")
    void guestCannotReadAssessmentHistory() {
        ToolContext guestCtx = AiSkillTools.contextOf("guest", true);

        AiSkillTools.AssessmentHistoryBrief result = tools.getAssessmentHistory(3, guestCtx);

        assertTrue(result.notice().contains("登录"));
        assertEquals(0, result.count());
        assertTrue(result.records().isEmpty());
        verify(assessmentService, never()).records(any(), any(), any());
    }

    @Test
    @DisplayName("登录用户调用 get_emotion_trend 能拿到压缩后的统计摘要")
    void loggedInUserReadsEmotionTrend() {
        List<Map<String, Object>> series = new ArrayList<>();
        series.add(point("2026-12-01", null, null));
        series.add(point("2026-12-02", 4, "calm"));
        series.add(point("2026-12-03", 2, "anxious"));
        Map<String, Object> trend = new LinkedHashMap<>();
        trend.put("series", series);
        when(emotionService.trend(eq(7L), eq(7))).thenReturn(trend);

        AiSkillTools.EmotionTrendBrief brief =
                tools.getEmotionTrend(7, AiSkillTools.contextOf("userId", 7L));

        assertEquals(2, brief.checkinDays(), "只有两天有打卡");
        assertEquals(3.0, brief.avgScore(), "平均分 (4+2)/2 = 3.0");
        assertEquals("平静", brief.mainMood());
        assertTrue(brief.recent7().contains("未打卡"), "未打卡的天要标出来");
        assertTrue(brief.recent7().contains("焦虑"), "情绪编码要转成中文");
        assertEquals("", brief.notice(), "正常情况 notice 为空");
    }

    @Test
    @DisplayName("get_emotion_trend 的 days 越界时收敛到 [1,30]")
    void emotionTrendClampsDays() {
        when(emotionService.trend(eq(7L), anyInt())).thenReturn(Map.of("series", List.of()));

        tools.getEmotionTrend(999, AiSkillTools.contextOf("userId", 7L));
        verify(emotionService).trend(7L, 30);

        tools.getEmotionTrend(null, AiSkillTools.contextOf("userId", 7L));
        verify(emotionService).trend(7L, 7);
    }

    @Test
    @DisplayName("get_assessment_history 无记录时返回引导文案而非空列表")
    void assessmentHistoryEmptyReturnsGuidance() {
        when(assessmentService.records(eq(7L), eq(1), eq(3))).thenReturn(pageOf());

        AiSkillTools.AssessmentHistoryBrief result =
                tools.getAssessmentHistory(3, AiSkillTools.contextOf("userId", 7L));

        assertEquals(0, result.count());
        assertTrue(result.notice().contains("还没有做过"), "应提示用户去做测评");
    }

    @Test
    @DisplayName("get_assessment_history 裁剪掉 advice / riskMessage 等长文本字段")
    void assessmentHistoryCropsLongFields() {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("id", 12L);
        record.put("scaleId", 1L);
        record.put("scaleTitle", "PHQ-9 抑郁自评量表");
        record.put("score", 14);
        record.put("maxScore", 27);
        record.put("levelName", "中度抑郁");
        record.put("riskFlag", true);
        record.put("riskMessage", "建议尽快联系专业人员");
        record.put("advice", "很长很长的建议正文".repeat(50));
        record.put("createdAt", java.time.LocalDateTime.of(2026, 12, 1, 10, 30));
        when(assessmentService.records(eq(7L), eq(1), eq(3))).thenReturn(pageOf(record));

        AiSkillTools.AssessmentHistoryBrief result =
                tools.getAssessmentHistory(3, AiSkillTools.contextOf("userId", 7L));

        assertEquals(1, result.count());
        AiSkillTools.AssessmentBrief first = result.records().get(0);
        assertEquals("PHQ-9 抑郁自评量表", first.scaleTitle());
        assertEquals(14, first.score());
        assertEquals("中度抑郁", first.levelName());
        assertTrue(first.riskFlag());
        assertEquals("2026-12-01", first.date(), "时间应格式化为日期");
        assertFalse(result.records().toString().contains("很长很长的建议正文"), "不应带出 advice 长文本");
    }

    @Test
    @DisplayName("个人数据工具的返回类型必须是具体类型，不能是 Object")
    void personalDataToolsMustNotReturnObject() throws Exception {
        // Spring AI 的 MethodToolCallbackProvider.isFunctionalType() 用
        // ClassUtils.isAssignable(returnType, Function.class) 判定，
        // 返回 Object 时会命中（Function 可赋给 Object）导致工具被静默忽略。
        assertNotEquals(Object.class,
                AiSkillTools.class.getMethod("getEmotionTrend", Integer.class, ToolContext.class).getReturnType(),
                "getEmotionTrend 返回 Object 会被 Spring AI 当作函数式类型忽略");
        assertNotEquals(Object.class,
                AiSkillTools.class.getMethod("getAssessmentHistory", Integer.class, ToolContext.class).getReturnType(),
                "getAssessmentHistory 返回 Object 会被 Spring AI 当作函数式类型忽略");
    }

    // ==================== 危机热线 ====================

    @Test
    @DisplayName("get_crisis_hotlines 返回全部热线且号码完整")
    void crisisHotlinesComplete() {
        String text = tools.getCrisisHotlines();

        assertTrue(text.contains("12356"), "全国统一心理援助热线");
        assertTrue(text.contains("400-161-9995"), "希望24热线");
        assertTrue(text.contains("4009678920"), "教育部华中师大心理热线");
        assertTrue(text.contains("010-82951332"), "北京心理危机干预中心");
    }

    // ==================== 辅助 ====================

    private Map<String, Object> pageOf(Map<String, Object>... items) {
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("list", List.of(items));
        page.put("total", (long) items.length);
        return page;
    }

    private Map<String, Object> point(String date, Integer score, String mood) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("date", date);
        p.put("score", score);
        p.put("mood", mood);
        return p;
    }
}
