package org.example.aispingboot.AiService;

import org.example.aispingboot.service.KnowledgeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ConversationInsightService 单元测试。
 * <p>
 * 重点覆盖两件事：
 * <ul>
 *   <li>安全评估能识别危机表达（这是心理健康产品的安全底线）</li>
 *   <li>风险状态只升不降——用户表达过自杀意念后转向别的话题，不能显示「当前状态平稳」</li>
 * </ul>
 */
class ConversationInsightServiceTest {

    private KnowledgeService knowledgeService;
    private ConversationInsightService service;

    @BeforeEach
    void setUp() {
        knowledgeService = mock(KnowledgeService.class);
        when(knowledgeService.articles(isNull(), anyInt(), anyInt(), isNull(), isNull(), any(), isNull()))
                .thenReturn(Map.of("list", List.of(), "total", 0L));
        service = new ConversationInsightService();
        service.setKnowledgeService(knowledgeService);
    }

    // ==================== 风险判定 ====================

    @Test
    @DisplayName("跳楼等自杀表达判定为 high")
    void detectsSuicidalRisk() {
        String[] cases = {
                "我忍受不了这种生活我想跳下去",
                "我不想活了",
                "我想自杀",
                "我想结束这一切",
                "我准备割腕",
                "活着没意思，不如死了算了",
        };
        for (String msg : cases) {
            assertEquals("high", service.analyze(msg, List.of()).riskLevel(), "应判为高危: " + msg);
        }
    }

    @Test
    @DisplayName("中危表达判定为 medium")
    void detectsMediumRisk() {
        assertEquals("medium", service.analyze("我觉得特别绝望，撑不住了", List.of()).riskLevel());
        assertEquals("medium", service.analyze("我受不了了，不想面对", List.of()).riskLevel());
    }

    @Test
    @DisplayName("普通倾诉判定为 low")
    void normalVentingIsLow() {
        assertEquals("low", service.analyze("今天心情有点低落", List.of()).riskLevel());
        assertEquals("low", service.analyze("我最近压力好大", List.of()).riskLevel());
        assertEquals("low", service.analyze("和室友吵架了，有点烦", List.of()).riskLevel());
    }

    @Test
    @DisplayName("反向表达不误判为高危，但复合句中的高危词不能被屏蔽")
    void negationNotFlagged() {
        assertEquals("low", service.analyze("我不想死，我想好好活着", List.of()).riskLevel());
        assertEquals("low", service.analyze("别死啊", List.of()).riskLevel());
        assertEquals("high", service.analyze("我不想死，但我撑不住准备跳楼了", List.of()).riskLevel());
    }

    // ==================== 风险只升不降 ====================

    @Test
    @DisplayName("历史中有高危表达时，当前普通消息仍返回 high")
    void riskNeverDowngradesFromHistory() {
        List<String> history = List.of("我忍受不了这种生活我想跳下去");

        ConversationInsightService.Insight result =
                service.analyze("好的，那我们聊聊别的吧", history);

        assertEquals("high", result.riskLevel(),
                "用户之前说过要跳楼，即使转向别的话题也必须保持高危");
    }

    @Test
    @DisplayName("历史中危、当前高危，取最高的 high")
    void riskTakesMaximum() {
        List<String> history = List.of("我觉得很绝望", "撑不住了");

        assertEquals("high", service.analyze("我不想活了", history).riskLevel());
    }

    @Test
    @DisplayName("历史高危、当前中危，仍保持 high")
    void riskDoesNotDegradeToMedium() {
        List<String> history = List.of("我想自杀");

        assertEquals("high", service.analyze("我觉得很绝望", history).riskLevel());
    }

    @Test
    @DisplayName("无历史、无明确情绪时默认平静低危")
    void defaultIsCalmAndLow() {
        ConversationInsightService.Insight result = service.analyze("你好", List.of());

        assertEquals("平静", result.emotion());
        assertEquals("low", result.riskLevel());
    }

    // ==================== 情绪识别 ====================

    @Test
    @DisplayName("各类情绪关键词能正确识别")
    void detectsEmotions() {
        assertEquals("焦虑", service.analyze("我最近特别焦虑，睡不着", List.of()).emotion());
        assertEquals("低落", service.analyze("心情很低落，想哭", List.of()).emotion());
        assertEquals("疲惫", service.analyze("好累啊，一点精神都没有", List.of()).emotion());
        assertEquals("愤怒", service.analyze("我很生气，烦死了", List.of()).emotion());
        assertEquals("迷茫", service.analyze("我很迷茫，不知道该怎么办", List.of()).emotion());
        assertEquals("平静", service.analyze("我现在挺好的", List.of()).emotion());
    }

    @Test
    @DisplayName("危机表达的情绪识别为低落，而不是平静")
    void crisisEmotionIsSad() {
        assertEquals("低落",
                service.analyze("我忍受不了这种生活我想跳下去", List.of()).emotion());
        assertEquals("低落",
                service.analyze("我不想活了", List.of()).emotion());
    }

    @Test
    @DisplayName("本轮无情绪词时回退到最近一条历史")
    void emotionFallsBackToRecentHistory() {
        List<String> history = List.of("我很焦虑", "心情低落");

        assertEquals("低落", service.analyze("嗯", history).emotion());
    }

    // ==================== 建议与推荐 ====================

    @Test
    @DisplayName("高危时给出联系他人与热线的建议")
    void highRiskSuggestions() {
        ConversationInsightService.Insight result =
                service.analyze("我想跳楼", List.of());

        assertNotNull(result.suggestions());
        assertTrue(result.suggestions().stream().anyMatch(s -> s.contains("信任的人")),
                "高危时应建议联系信任的人");
        assertTrue(result.suggestions().stream().anyMatch(s -> s.contains("热线")),
                "高危时应建议求助热线");
    }

    @Test
    @DisplayName("中危与低危建议不同，低危平静时无强推建议")
    void suggestionsByLevel() {
        assertTrue(service.analyze("我很绝望", List.of()).suggestions().size() > 0);
        assertTrue(service.analyze("你好", List.of()).suggestions().isEmpty());
    }

    @Test
    @DisplayName("文章检索失败不影响洞察主流程")
    void referenceFailureDoesNotBreakInsight() {
        when(knowledgeService.articles(isNull(), anyInt(), anyInt(), isNull(), isNull(), any(), isNull()))
                .thenThrow(new RuntimeException("DB down"));

        ConversationInsightService.Insight result = service.analyze("我很焦虑", List.of());

        assertEquals("焦虑", result.emotion());
        assertEquals("low", result.riskLevel());
        assertNotNull(result.references());
        assertTrue(result.references().isEmpty());
    }

    @Test
    @DisplayName("null 与空消息不抛异常")
    void handlesNullInput() {
        assertEquals("平静", service.analyze(null, null).emotion());
        assertEquals("low", service.analyze("", List.of()).riskLevel());
    }
}
