package org.example.aispingboot.AiService;

import org.example.aispingboot.DTO.command.ConsultationSessionCreateDTO;
import org.example.aispingboot.DTO.response.ConsultationMessageResponseDTO;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.entity.UserSettings;
import org.example.aispingboot.mapper.UserSettingsMapper;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PsychologicalSupportService {
    private static final int MAX_GUEST_MEMORY_SESSIONS = 300;

    @Autowired
    @Qualifier("open-ai")
    private ChatClient chatClient;

    @Autowired
    private ChatMemory chatMemory;

    @Autowired
    private ConsultationSessionService consultationSessionService;

    @Autowired
    private ConsultationMessageService consultationMessageService;

    @Autowired(required = false)
    private UserSettingsMapper userSettingsMapper;

    /** LRU 追踪游客会话记忆，超过上限自动清理最久未活跃的游客上下文，防止内存 OOM */
    private final Map<String, Long> guestMemoryLru = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    if (size() > MAX_GUEST_MEMORY_SESSIONS) {
                        chatMemory.clear(eldest.getKey());
                        return true;
                    }
                    return false;
                }
            });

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

            // 对话记忆按用户+会话隔离，并尊重用户的长期记忆偏好开关
            String conversationId = conversationIdForUser(userId, dbSessionId);
            boolean memoryEnabled = true;
            if (userSettingsMapper != null && userId != null) {
                UserSettings settings = userSettingsMapper.selectById(userId);
                if (settings != null && Integer.valueOf(0).equals(settings.getMemoryEnabled())) {
                    memoryEnabled = false;
                }
            }
            final boolean useMemory = memoryEnabled;

            // 消息顺序必须是「唯一 system 在最前 → 历史 → 本轮用户消息」。
            List<Message> messages = new ArrayList<>();
            messages.add(new SystemMessage(PromptManage.systemPromptFor(mode, userMessage,
                    loadSessionUserMessages(dbSessionId))));
            if (useMemory) {
                messages.addAll(chatMemory.get(conversationId));
            }
            messages.add(new UserMessage(userMessage));
            Prompt prompt = new Prompt(messages);

            // 用于存储AI完成的响应
            StringBuilder fullResponse = new StringBuilder();

            // 工具上下文：userId 必须在 Servlet 线程侧注入。
            // Spring AI 的流式工具执行发生在 boundedElastic 线程上，Servlet 的 ThreadLocal
            // （RequestContextHolder）在那里已失效，所以不能用 JwtTokenUtil.getCurrentToken()。
            // userId 不作为模型可见参数，模型无法伪造或篡改。
            Map<String, Object> toolContext = new LinkedHashMap<>();
            if (userId != null) {
                toolContext.put("userId", userId);
            } else {
                // 声明了 ToolContext 形参的工具要求上下文非空，否则 MethodToolCallback 抛异常
                toolContext.put("guest", true);
            }

            // 使用chatClient发送消息到Open AI
            // 客户端断开（关页面/隧道中断）时必须取消上游订阅，否则 HTTP 连接会悬挂占满连接池
            Disposable subscription = chatClient.prompt(prompt)
                    .toolContext(toolContext)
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
                        if (useMemory) {
                            List<Message> turn = new ArrayList<>();
                            turn.add(new UserMessage(userMessage));
                            turn.add(new AssistantMessage(completeRes));
                            chatMemory.add(conversationId, turn);
                        }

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
            guestMemoryLru.put(conversationId, System.currentTimeMillis());

            List<Message> history = chatMemory.get(conversationId);
            List<String> priorUserMessages = new ArrayList<>();
            for (Message m : history) {
                if (m instanceof UserMessage um && um.getText() != null) {
                    priorUserMessages.add(um.getText());
                }
            }

            // 与登录链路同理：唯一 system 在最前 → 历史 → 本轮用户消息
            List<Message> messages = new ArrayList<>();
            messages.add(new SystemMessage(PromptManage.systemPromptFor(mode, userMessage, priorUserMessages)));
            messages.addAll(history);
            messages.add(new UserMessage(userMessage));
            Prompt prompt = new Prompt(messages);

            StringBuilder fullResponse = new StringBuilder();
            // 游客没有 userId，但仍必须传非空 toolContext：
            // 需要登录的工具会从中读不到 userId 并返回"请先登录"提示，
            // 而不是让 MethodToolCallback 抛 IllegalArgumentException 中断整轮对话。
            Map<String, Object> toolContext = new LinkedHashMap<>();
            toolContext.put("guest", true);

            Disposable subscription = chatClient.prompt(prompt)
                    .toolContext(toolContext)
                    .stream()
                    .content()
                    .timeout(Duration.ofSeconds(90))
                    .doOnNext(fragment -> {
                        fullResponse.append(fragment);
                        if (!sink.isCancelled()) sink.next(fragment);
                    })
                    .doOnComplete(() -> {
                        if (sink.isCancelled()) return;
                        List<Message> turn = new ArrayList<>();
                        turn.add(new UserMessage(userMessage));
                        turn.add(new AssistantMessage(fullResponse.toString()));
                        chatMemory.add(conversationId, turn);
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

    /** 会话记忆在 ChatMemory 中的 key：按用户 + 数据库会话 ID 隔离 */
    public static String conversationIdForUser(Long userId, Long dbSessionId) {
        return "conversation_" + userId + "_session_" + dbSessionId;
    }

    /** 读取本会话已有用户消息文本，用于系统提示词的危机兜底判断（覆盖历史，不只本轮） */
    private List<String> loadSessionUserMessages(Long dbSessionId) {
        List<String> result = new ArrayList<>();
        try {
            for (ConsultationMessageResponseDTO m : consultationMessageService.listMessagesBySession(dbSessionId)) {
                if (m.getSenderType() != null && m.getSenderType() == 1 && m.getContent() != null) {
                    result.add(m.getContent());
                }
            }
        } catch (Exception e) {
            // 历史读取失败不应阻断本轮对话；本轮消息的危机检测仍生效
        }
        return result;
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
