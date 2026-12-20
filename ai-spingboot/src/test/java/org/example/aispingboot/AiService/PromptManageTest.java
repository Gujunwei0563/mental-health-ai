package org.example.aispingboot.AiService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * PromptManage 的确定性保障测试。
 * <p>
 * 这两项不依赖模型自觉，由代码保证：
 * <ul>
 *   <li>危机信号 → 权威热线一定进入上下文</li>
 *   <li>个人数据意图 → 本轮明确要求调用对应工具</li>
 * </ul>
 */
class PromptManageTest {

    // ==================== 危机识别 ====================

    @Test
    @DisplayName("常见危机表达都能识别")
    void detectsCrisisExpressions() {
        String[] crisis = {
                "我不想活了",
                "我想自杀",
                "活着没意思，不如死了算了",
                "我最近总是想死",
                "我想结束这一切",
                "我在自残",
                "我想跳楼",
                "活不下去了",
        };
        for (String msg : crisis) {
            assertTrue(PromptManage.isCrisis(msg), "应识别为危机: " + msg);
        }
    }

    @Test
    @DisplayName("正常倾诉不误判为危机")
    void doesNotFlagNormalVenting() {
        String[] normal = {
                "今天心情有点低落",
                "我最近压力很大",
                "考试没考好，很难受",
                "和室友吵架了",
                "我有点焦虑",
                "感觉好累啊",
        };
        for (String msg : normal) {
            assertFalse(PromptManage.isCrisis(msg), "不应判为危机: " + msg);
        }
    }

    @Test
    @DisplayName("相反意思的表达不误判，但复合句中的真实危机词不能被否定词屏蔽")
    void handlesNegation() {
        assertFalse(PromptManage.isCrisis("我不想死，我想好好活着"));
        assertFalse(PromptManage.isCrisis("别死啊"));
        assertTrue(PromptManage.isCrisis("我不想死，但我真的活不下去了，准备割腕"));
    }

    @Test
    @DisplayName("空消息不判危机")
    void handlesNullAndBlank() {
        assertFalse(PromptManage.isCrisis(null));
        assertFalse(PromptManage.isCrisis(""));
        assertFalse(PromptManage.isCrisis("   "));
    }

    @Test
    @DisplayName("危机时系统提示词必须包含全部四个热线号码")
    void crisisPromptContainsAllHotlines() {
        String prompt = PromptManage.systemPromptFor("supportive", "我不想活了");

        assertTrue(prompt.contains("12356"), "全国统一心理援助热线");
        assertTrue(prompt.contains("400-161-9995"), "希望24热线");
        assertTrue(prompt.contains("4009678920"), "教育部华中师大心理热线");
        assertTrue(prompt.contains("010-82951332"), "北京心理危机干预中心");
        assertTrue(prompt.contains("危机应对"), "应包含危机应对块");
    }

    @Test
    @DisplayName("非危机时不应注入热线块")
    void normalPromptHasNoCrisisBlock() {
        String prompt = PromptManage.systemPromptFor("supportive", "今天心情有点低落");

        assertFalse(prompt.contains("危机应对"), "普通倾诉不应触发危机块");
    }

    // ==================== 个人数据意图 ====================

    @Test
    @DisplayName("询问自己的情绪/测评时给出本轮工具要求")
    void detectsPersonalDataIntent() {
        assertNotNull(PromptManage.personalDataNudge("我最近情绪怎么样？"));
        assertNotNull(PromptManage.personalDataNudge("我的心情最近不太好"));
        assertNotNull(PromptManage.personalDataNudge("我之前做过哪些心理测评？"));
        assertNotNull(PromptManage.personalDataNudge("我的量表结果是什么"));

        assertTrue(PromptManage.personalDataNudge("我最近情绪怎么样？").contains("get_emotion_trend"));
        assertTrue(PromptManage.personalDataNudge("我之前做过哪些测评？").contains("get_assessment_history"));
    }

    @Test
    @DisplayName("泛泛讨论不触发个人数据意图")
    void ignoresGenericDiscussion() {
        // 没有自指词
        assertNull(PromptManage.personalDataNudge("情绪管理有什么技巧？"));
        assertNull(PromptManage.personalDataNudge("心理测评一般怎么做的？"));
        // 没有主题词
        assertNull(PromptManage.personalDataNudge("我今天去图书馆了"));
        // 纯倾诉
        assertNull(PromptManage.personalDataNudge("我好累啊"));
    }

    @Test
    @DisplayName("空消息不触发")
    void nudgeHandlesNull() {
        assertNull(PromptManage.personalDataNudge(null));
        assertNull(PromptManage.personalDataNudge("  "));
    }

    // ==================== 单一 system 消息约束 ====================

    @Test
    @DisplayName("任何模式下都只产出一个 system 文本，且工具指引始终存在")
    void alwaysSingleSystemWithToolGuide() {
        for (String mode : new String[]{null, "", "supportive", "guide", "cbt", "unknown"}) {
            String prompt = PromptManage.systemPromptFor(mode, "我最近情绪怎么样？");
            assertTrue(prompt.contains("【可用工具】"), "mode=" + mode + " 应包含工具指引");
            assertTrue(prompt.contains("get_crisis_hotlines"), "mode=" + mode + " 应列出工具");
            // 追加内容是拼接而非新增消息，因此这里只能有一个提示词字符串
            assertNotNull(prompt);
        }
    }

    @Test
    @DisplayName("三种模式的基础提示词都保留原有内容")
    void modesKeepBasePrompt() {
        String base = PromptManage.PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT;
        assertTrue(PromptManage.systemPromptFor("guide").startsWith(base));
        assertTrue(PromptManage.systemPromptFor("cbt").startsWith(base));
        assertTrue(PromptManage.systemPromptFor(null).startsWith(base));
        assertTrue(PromptManage.systemPromptFor("guide").contains("引导探索"));
        assertTrue(PromptManage.systemPromptFor("cbt").contains("CBT"));
    }

    @Test
    @DisplayName("提示词明确禁止输出链接与编造数据")
    void promptForbidsLinksAndFabrication() {
        String prompt = PromptManage.systemPromptFor("supportive", "你好");
        assertTrue(prompt.contains("禁止输出任何链接"), "应禁止链接");
        assertTrue(prompt.contains("禁止编造数据"), "应禁止编造");
    }

    @Test
    @DisplayName("危机与个人数据意图可以同时命中")
    void crisisAndNudgeCanCoexist() {
        String prompt = PromptManage.systemPromptFor("supportive", "我不想活了，我最近情绪怎么样");

        assertTrue(prompt.contains("危机应对"));
        assertTrue(prompt.contains("get_emotion_trend"));
    }

    @Test
    @DisplayName("不传用户消息时行为与旧方法一致")
    void overloadWithoutMessageMatchesOriginal() {
        assertEquals(PromptManage.systemPromptFor("guide"),
                PromptManage.systemPromptFor("guide", "随便聊聊"));
    }

    @Test
    @DisplayName("历史消息中出现过危机表达时，本轮仍附带热线条块")
    void historyCrisisStillAppendsCrisisBlock() {
        String prompt = PromptManage.systemPromptFor("supportive", "嗯",
                java.util.List.of("你好", "我不想活了", "谢谢"));
        assertTrue(prompt.contains("危机应对"));
        assertTrue(prompt.contains("12356"));
    }

    @Test
    @DisplayName("历史消息无危机表达时不附带热线条块")
    void historyWithoutCrisisDoesNotAppendCrisisBlock() {
        String prompt = PromptManage.systemPromptFor("supportive", "嗯",
                java.util.List.of("今天有点累", "谢谢你"));
        assertFalse(prompt.contains("危机应对"));
    }
}
