package org.example.aispingboot.config;

import org.example.aispingboot.AiService.AiSkillTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatClientConfig {
    @Bean
    public ChatMemory chatMemory(RedisChatMemoryRepository repository) {
        // 挂 Redis Repository：会话记忆跨重启保留、多实例共享；
        // 窗口仍为 30 条，Redis 不可用时 Repository 降级为空记忆，对话不中断。
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(repository)
                .maxMessages(30) // 保留最新30条消息
                .build();
    }

    @Bean("open-ai")
    public ChatClient openAiChatClient(OpenAiChatModel openAiChatModel, AiSkillTools aiSkillTools) {
        // 注意：这里刻意不设 defaultSystem，也不挂 MessageChatMemoryAdvisor。
        // 实测 DeepSeek-V3 经硅基流动要求「有且仅有一个 system 消息且位于最前」，
        // 否则会完全停止调用工具：
        //   - defaultSystem 会与业务侧 Prompt 里的 SystemMessage 叠加成两个 system；
        //   - MessageChatMemoryAdvisor 会把历史消息插到 system 之前。
        // 系统提示词与历史消息由 PsychologicalSupportService 手工组装，保证顺序正确。
        return ChatClient.builder(openAiChatModel)
                // 注册 AI 可调用的工具。工具在 ChatClient 内部自动执行并回灌，
                // 对上层 Flux<String> 链路透明，控制器与前端 SSE 协议均无需改动。
                .defaultTools(aiSkillTools)
                .build();
    }
}
