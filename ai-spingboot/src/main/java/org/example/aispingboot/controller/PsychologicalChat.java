package org.example.aispingboot.controller;

import cn.hutool.json.JSONUtil;
import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.example.aispingboot.AiService.PsychologicalSupportService;
import org.example.aispingboot.AiService.StructOutPut;
import org.example.aispingboot.DTO.command.ChatSessionPatchDTO;
import org.example.aispingboot.DTO.command.ConsultationSessionCreateDTO;
import org.example.aispingboot.DTO.command.ConsultationStreamDTO;
import org.example.aispingboot.DTO.command.MessageFeedbackDTO;
import org.example.aispingboot.DTO.response.ConsultationMessageResponseDTO;
import org.example.aispingboot.DTO.response.ConsultationSessionResponseDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.common.ResultCode;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.service.ConsultationMessageService;
import org.example.aispingboot.service.ConsultationSessionService;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.result.view.Fragment;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/psychological-chat")
public class PsychologicalChat {
    @Autowired
    private PsychologicalSupportService psychologicalSupportService;

    @Autowired
    private ConsultationSessionService consultationSessionService;

    @Autowired
    private ConsultationMessageService consultationMessageService;

    @Autowired
    private org.example.aispingboot.AiService.ConversationInsightService conversationInsightService;

    @Autowired(required = false)
    private org.example.aispingboot.mapper.UserSettingsMapper userSettingsMapper;

    // 从当前请求的token中解析用户ID
    private Long currentUserId() {
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        return jwt.getClaim("userId").asLong();
    }

    // 当前用户的会话列表
    @GetMapping("/sessions")
    public Result<List<ConsultationSessionResponseDTO>> listSessions() {
        Long userId = currentUserId();
        return Result.ok(consultationSessionService.listSessionsByUser(userId).stream()
                .map(ConsultationSessionResponseDTO::from)
                .collect(Collectors.toList()));
    }

    // 会话的历史消息
    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<ConsultationMessageResponseDTO>> listSessionMessages(@PathVariable String sessionId) {
        Long dbSessionId = psychologicalSupportService.extractSessionId(sessionId);
        if (dbSessionId == null) {
            return Result.error(ResultCode.PARAM_INVALID.getCode(), ResultCode.PARAM_INVALID.getMsg(), null);
        }
        // 校验会话归属，防止越权读取他人心理咨询记录
        consultationSessionService.getOwnedSession(currentUserId(), dbSessionId);
        return Result.ok(consultationMessageService.listMessagesBySession(dbSessionId));
    }

    @PostMapping("/session/start")
    public Result<StructOutPut.StreamChatSession> startSession(@Valid @RequestBody ConsultationSessionCreateDTO createDTO) {
        // 获取当前用户
        Long userId = currentUserId();
        StructOutPut.StreamChatSession session = psychologicalSupportService.startSession(userId, createDTO);
        return Result.ok(session);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamChat(@Valid @RequestBody ConsultationStreamDTO streamDTO) {
        // 获取当前用户
        Long userId = currentUserId();

        if (userId == null) {
            return Flux.just(ServerSentEvent.<String>builder()
                    .event("error")
                    .data(JSONUtil.toJsonStr(Result.error(ResultCode.UNAUTHORIZED.getCode(), ResultCode.UNAUTHORIZED.getMsg(), "用户未登录")))
                    .build());
        }

        Long dbSessionId = psychologicalSupportService.extractSessionId(streamDTO.getSessionId());
        if (dbSessionId == null) {
            return Flux.just(ServerSentEvent.<String>builder()
                    .event("error")
                    .data(JSONUtil.toJsonStr(Result.error(ResultCode.PARAM_INVALID.getCode(), ResultCode.PARAM_INVALID.getMsg(), null)))
                    .build());
        }
        // 校验会话归属，防止向他人会话注入消息或窃听 AI 回复
        try {
            consultationSessionService.getOwnedSession(userId, dbSessionId);
        } catch (BusinessException e) {
            return Flux.just(ServerSentEvent.<String>builder()
                    .event("error")
                    .data(JSONUtil.toJsonStr(Result.error(ResultCode.TOKEN_ACCESS_FORBIDDEN.getCode(), e.getMessage(), null)))
                    .build());
        }

        // 开始流式对话
        return psychologicalSupportService.streamPsychologicalChat(userId, streamDTO.getSessionId(), streamDTO.getUserMessage(), streamDTO.getMode())
                .map(Fragment -> {
                    return ServerSentEvent.<String>builder()
                            .event("message")
                            .data(JSONUtil.toJsonStr(Result.ok(Map.of("content", Fragment, "type", "normal"))))
                            .build();
                })
                .concatWith(Flux.defer(() -> {
                    // 流结束时才查询：此时 AI 回复已入库，回填真实 messageId 供点赞/点踩/删除使用
                    Long lastUserId = null;
                    Long lastAiId = null;
                    List<String> historyUserMessages = new ArrayList<>();
                    try {
                        var list = consultationMessageService.listMessagesBySession(dbSessionId);
                        for (var m : list) {
                            // list 按 createdAt,id 升序：两条都取最后一条，回填的是本轮刚产生的消息
                            if (m.getSenderType() != null && m.getSenderType() == 1) {
                                lastUserId = m.getId();
                                // 收集全部用户消息用于风险扫描（风险状态只升不降）
                                if (m.getContent() != null) historyUserMessages.add(m.getContent());
                            }
                            if (m.getSenderType() != null && m.getSenderType() == 2) lastAiId = m.getId();
                        }
                    } catch (Exception e) {
                        log.warn("回填 messageId 失败 sessionId={}", dbSessionId, e);
                    }
                    // analyze 内部会再追加本轮 userMessage，这里移除刚入库的本轮用户消息避免重复计入
                    if (!historyUserMessages.isEmpty()
                            && streamDTO.getUserMessage().equals(historyUserMessages.get(historyUserMessages.size() - 1))) {
                        historyUserMessages.remove(historyUserMessages.size() - 1);
                    }

                    // 实时情绪识别 + 安全评估（尊重用户的 crisisAutoDetect 偏好；AI 系统提示词侧仍保留兜底危机指引）
                    boolean crisisAutoDetect = true;
                    if (userSettingsMapper != null) {
                        var settings = userSettingsMapper.selectById(userId);
                        if (settings != null && Integer.valueOf(0).equals(settings.getCrisisAutoDetect())) {
                            crisisAutoDetect = false;
                        }
                    }
                    org.example.aispingboot.AiService.ConversationInsightService.Insight insight;
                    try {
                        insight = conversationInsightService.analyze(
                                streamDTO.getUserMessage(), historyUserMessages);
                    } catch (Exception e) {
                        log.warn("对话洞察分析失败 sessionId={}", dbSessionId, e);
                        insight = new org.example.aispingboot.AiService.ConversationInsightService.Insight(
                                "平静", "low", List.of(), List.of());
                    }

                    Map<String, Object> done = new java.util.LinkedHashMap<>();
                    done.put("emotion", insight.emotion());
                    done.put("riskLevel", crisisAutoDetect ? insight.riskLevel() : "low");
                    done.put("suggestions", insight.suggestions());
                    done.put("references", insight.references());
                    done.put("usage", Map.of("totalTokens", 0));
                    if (lastUserId != null) done.put("userMessageId", lastUserId);
                    if (lastAiId != null) done.put("messageId", lastAiId);
                    return Flux.just(ServerSentEvent.<String>builder()
                            .event("done")
                            .data(JSONUtil.toJsonStr(Result.ok(done)))
                            .build());
                }))
                .onErrorResume(error -> {
                    log.error("流式对话失败", error);
                    return Flux.just(ServerSentEvent.<String>builder()
                            .event("error")
                            .data(JSONUtil.toJsonStr(Result.error(ResultCode.SYSTEM_ERROR.getCode(),
                                    "AI 服务暂时不可用，请稍后再试", null)))
                            .build());
                })
                // error 事件后必须显式结束流，否则客户端会一直等待 done 直到超时
                .doFinally(signal -> log.debug("流式对话结束 signal={}", signal));
    }

    // 更新会话（重命名/置顶）
    @PatchMapping("/sessions/{sessionId}")
    public Result<Void> updateSession(@PathVariable String sessionId,
                                       @Valid @RequestBody ChatSessionPatchDTO patchDTO) {
        Long userId = currentUserId();
        Long dbSessionId = psychologicalSupportService.extractSessionId(sessionId);
        if (dbSessionId == null) {
            return Result.error(ResultCode.PARAM_INVALID.getCode(), ResultCode.PARAM_INVALID.getMsg(), null);
        }
        consultationSessionService.updateSession(userId, dbSessionId, patchDTO.getTitle(), patchDTO.getPinned());
        return Result.ok();
    }

    // 删除会话
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(@PathVariable String sessionId) {
        Long userId = currentUserId();
        Long dbSessionId = psychologicalSupportService.extractSessionId(sessionId);
        if (dbSessionId == null) {
            return Result.error(ResultCode.PARAM_INVALID.getCode(), ResultCode.PARAM_INVALID.getMsg(), null);
        }
        consultationSessionService.deleteSession(userId, dbSessionId);
        return Result.ok();
    }

    // 清空全部会话
    @DeleteMapping("/sessions")
    public Result<Void> clearSessions() {
        Long userId = currentUserId();
        consultationSessionService.clearSessions(userId);
        return Result.ok();
    }

    // 消息反馈（点赞/点踩/取消）
    @PostMapping("/messages/{messageId}/feedback")
    public Result<Void> feedbackMessage(@PathVariable Long messageId,
                                         @RequestBody MessageFeedbackDTO feedbackDTO) {
        Long userId = currentUserId();
        consultationMessageService.feedback(userId, messageId, feedbackDTO.getFeedback());
        return Result.ok();
    }

    // 删除消息
    @DeleteMapping("/messages/{messageId}")
    public Result<Void> deleteMessage(@PathVariable Long messageId) {
        Long userId = currentUserId();
        consultationMessageService.deleteMessage(userId, messageId);
        return Result.ok();
    }

    // 热门问题
    @GetMapping("/hot-questions")
    public Result<List<String>> hotQuestions() {
        return Result.ok(List.of(
                "最近总是失眠怎么办？",
                "如何缓解考试前的焦虑？",
                "和室友相处不好，想聊聊怎么调整",
                "毕设压力太大，怎么安排时间？",
                "情绪低落的时候可以做什么？",
                "怎么开始一次正念练习？"));
    }

    // 快捷话题
    @GetMapping("/topics")
    public Result<List<Map<String, Object>>> topics() {
        return Result.ok(List.of(
                Map.of("key", "study", "icon", "Reading",
                        "title", "学业压力", "desc", "考试、毕设与时间规划",
                        "question", "最近学业压力有点大，帮我梳理一下怎么安排？"),
                Map.of("key", "social", "icon", "ChatDotRound",
                        "title", "人际困扰", "desc", "室友、朋友与导师关系",
                        "question", "我在人际关系上遇到一些困扰，想和你聊聊。"),
                Map.of("key", "mood", "icon", "Sunny",
                        "title", "情绪低落", "desc", "莫名难过、提不起劲",
                        "question", "最近情绪有点低落，做什么都提不起劲，能陪我说说话吗？"),
                Map.of("key", "sleep", "icon", "Moon",
                        "title", "睡眠问题", "desc", "入睡困难、容易惊醒",
                        "question", "我最近睡眠不太好，有什么改善的办法吗？")));
    }
}