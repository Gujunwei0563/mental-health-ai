package org.example.aispingboot;

import org.example.aispingboot.AiService.PromptManage;
import org.example.aispingboot.AiService.PsychologicalSupportService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 纯逻辑单元测试：不加载 Spring 上下文，不依赖数据库/Redis/外部 API，
 * 因此在任何环境都能运行（原 @SpringBootTest contextLoads 需要外部依赖，本地必失败）。
 */
class AiSpingbootApplicationTests {

    @Test
    void promptModeFallback() {
        String base = PromptManage.PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT;
        // 空/未知模式回退默认：基础提示词 + 工具使用指引（工具指引对所有模式生效）
        assertTrue(PromptManage.systemPromptFor(null).startsWith(base));
        assertTrue(PromptManage.systemPromptFor("").startsWith(base));
        assertTrue(PromptManage.systemPromptFor("unknown").startsWith(base));
        // 三种模式返回内容一致（默认模式没有额外段落），确认回退确实生效
        assertEquals(PromptManage.systemPromptFor(null), PromptManage.systemPromptFor("unknown"));
        assertEquals(PromptManage.systemPromptFor(null), PromptManage.systemPromptFor("supportive"));
        // 工具指引必须存在于所有模式
        assertTrue(PromptManage.systemPromptFor(null).contains("【可用工具】"));
        assertTrue(PromptManage.systemPromptFor("guide").contains("【可用工具】"));
        assertTrue(PromptManage.systemPromptFor("cbt").contains("【可用工具】"));
        // 已知模式带对应标记
        assertTrue(PromptManage.systemPromptFor("guide").contains("引导探索"));
        assertTrue(PromptManage.systemPromptFor("cbt").contains("CBT 练习"));
        assertTrue(PromptManage.systemPromptFor("supportive").contains("心理健康助手"));
    }

    @Test
    void extractSessionId() {
        PsychologicalSupportService svc = new PsychologicalSupportService();
        // 正常格式
        assertEquals(123L, svc.extractSessionId("session_123"));
        // null / 空 / 错误前缀
        assertNull(svc.extractSessionId(null));
        assertNull(svc.extractSessionId(""));
        assertNull(svc.extractSessionId("foo_123"));
        // 畸形数字不应抛异常，返回 null
        assertNull(svc.extractSessionId("session_abc"));
    }
}
