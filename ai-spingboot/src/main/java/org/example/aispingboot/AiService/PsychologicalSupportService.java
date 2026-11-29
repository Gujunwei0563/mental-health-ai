package org.example.aispingboot.AiService;

import org.example.aispingboot.DTO.command.ConsultationSessionCreateDTO;
import org.example.aispingboot.DTO.response.ConsultationMessageResponseDTO;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.service.ConsultationMessageService;
import org.example.aispingboot.service.ConsultationSessionService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Service
public class PsychologicalSupportService {
    @Autowired
    @Qualifier("open-ai")
    private ChatClient chatClient;

    @Autowired
    private ChatMemory chatMemory;

    @Autowired
    private ConsultationSessionService consultationSessionService;

    @Autowired
    private ConsultationMessageService consultationMessageService;

    public StructOutPut.StreamChatSession startSession(Long userId, ConsultationSessionCreateDTO createDTO) {
        // 创建数据库会话记录
        ConsultationSession consultationSession = consultationSessionService.createSession(userId, createDTO);
        // createSession 在用户不存在时返回 null，必须判空，否则下方 getId() 抛 NPE 导致 500
        if (consultationSession == null) {
            throw new org.example.aispingboot.exception.BusinessException("用户不存在或已被禁用，请重新登录");
        }

        // 将初始用户消息保存到Message表
        consultationMessageService.saveUserMessage(consultationSession.getId(), createDTO.getInitialMessage(), null);

        // 创建会话信息
        String sessionId = "session_" + consultationSession.getId();
        return new StructOutPut.StreamChatSession(
                sessionId,
                userId,
                createDTO.getInitialMessage(),
                System.currentTimeMillis(),
                System.currentTimeMillis() + 86400000L, // 24小时
                1,
                "ACTIVE"
        );
    }

    public Flux<String> streamPsychologicalChat(Long userId, String sessionId, String userMessage, String mode) {
        // BUFFER 策略避免上游快于下游时直接报错；配合 onCancel 释放上游连接
        return Flux.create(sink -> {
            // sink.next("数据1") // 发布数据
            // sink.complete(); // 完成流
            // sink.error(exception); // 发布错误
            Long dbSessionId = extractSessionId(sessionId);
            if (dbSessionId == null) {
                sink.error(new RuntimeException("会话ID格式错误"));
                return;
            }
            // 是否为初始消息
            boolean isInitialMessage = false;
            // 检查是否为初始消息，避免重复保存
            Integer messageCount = consultationMessageService.getMessageCountBySessionId(dbSessionId);
            if (messageCount == 1) {
               ConsultationMessageResponseDTO lastMessage = consultationMessageService.getLastMessageBySessionId(dbSessionId);
                if (lastMessage != null && lastMessage.getSenderType() == 1 && userMessage.equals(lastMessage.getContent())) {
                    isInitialMessage = true;
                }
            }
            if (!isInitialMessage) {
                // 保存用户消息到数据库
                consultationMessageService.saveUserMessage(dbSessionId, userMessage, null);
            }

            // 进行流式对话
            // 对话记忆按用户+会话隔离，避免不同用户共用同一段上下文
            String conversationId = "conversation_" + userId + "_" + sessionId;
            // 构建系统提示词
            List<Message> userMessages = new ArrayList<>();
            userMessages.add(new UserMessage(userMessage));
            chatMemory.add(conversationId, userMessages);
            Prompt prompt = new Prompt(List.of(
                    new SystemMessage(PromptManage.systemPromptFor(mode))
            ));

            //用于存储AI完成的响应
            StringBuilder fullResponse = new StringBuilder();

            // 使用chatClient发送消息到Open AI
            // 客户端断开（关页面/隧道中断）时必须取消上游订阅，否则 HTTP 连接会悬挂占满连接池
            Disposable subscription = chatClient.prompt(prompt)
                    .user(userMessage)
                    .advisors(advisorSpec -> advisorSpec.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .stream()
                    .content()
                    // 上游长时间无响应时主动结束，避免无限等待
                    .timeout(Duration.ofSeconds(90))
                    .doOnNext(Fragment -> {
                        fullResponse.append(Fragment);
                        if (!sink.isCancelled()) {
                            sink.next(Fragment);
                        }
                    })
                    .doOnComplete(() -> {
                        if (sink.isCancelled()) {
                            return;
                        }
                        String completeRes = fullResponse.toString();
                        // 将AI返回的内容保存到数据库
                        consultationMessageService.saveAimessage(dbSessionId, completeRes, "openai");
                        // 添加AI回复到chatMemory
                        List<Message> aiMessages = new ArrayList<>();
                        aiMessages.add(new AssistantMessage(completeRes));
                        chatMemory.add(conversationId, aiMessages);

                        sink.complete();
                    })
                    .doOnError(error -> {
                        if (!sink.isCancelled()) {
                            sink.error(error);
                        }
                    })
                    .subscribe(); // 订阅并启动流

            // 取消传播：外层 Flux 被取消时释放上游订阅与底层连接
            sink.onCancel(subscription::dispose);
            sink.onDispose(subscription::dispose);
        }, FluxSink.OverflowStrategy.BUFFER);
    }

    /**
     * 游客流式对话：与登录用户用同一套 ChatClient + 提示词 + 记忆机制，
     * 但不落数据库、不建会话，用 guestId 隔离记忆。服务重启后游客记忆清空，符合临时体验定位。
     * 保留取消传播与超时，避免连接泄漏。
     */
    public Flux<String> streamGuestChat(String guestId, String userMessage, String mode) {
        return Flux.create(sink -> {
            String conversationId = "conversation_guest_" + guestId;
            List<Message> userMessages = new ArrayList<>();
            userMessages.add(new UserMessage(userMessage));
            chatMemory.add(conversationId, userMessages);
            Prompt prompt = new Prompt(List.of(
                    new SystemMessage(PromptManage.systemPromptFor(mode))
            ));

            StringBuilder fullResponse = new StringBuilder();
            Disposable subscription = chatClient.prompt(prompt)
                    .user(userMessage)
                    .advisors(advisorSpec -> advisorSpec.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .stream()
                    .content()
                    .timeout(Duration.ofSeconds(90))
                    .doOnNext(fragment -> {
                        fullResponse.append(fragment);
                        if (!sink.isCancelled()) sink.next(fragment);
                    })
                    .doOnComplete(() -> {
                        if (sink.isCancelled()) return;
                        List<Message> aiMessages = new ArrayList<>();
                        aiMessages.add(new AssistantMessage(fullResponse.toString()));
                        chatMemory.add(conversationId, aiMessages);
                        sink.complete();
                    })
                    .doOnError(error -> {
                        if (!sink.isCancelled()) sink.error(error);
                    })
                    .subscribe();

            sink.onCancel(subscription::dispose);
            sink.onDispose(subscription::dispose);
        }, FluxSink.OverflowStrategy.BUFFER);
    }

    // 获取参数中的sessionId
    public Long extractSessionId(String sessionId) {
        if (sessionId != null && sessionId.startsWith("session_")) {
            try {
                return Long.parseLong(sessionId.substring("session_".length()));
            } catch (NumberFormatException e) {
                // 畸形 ID 返回 null，由调用方转成 400，避免 500
                return null;
            }
        }
        return null;
    }
}
