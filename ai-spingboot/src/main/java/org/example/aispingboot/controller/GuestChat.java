package org.example.aispingboot.controller;

import cn.hutool.json.JSONUtil;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.example.aispingboot.AiService.PsychologicalSupportService;
import org.example.aispingboot.DTO.command.GuestChatDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.common.ResultCode;
import org.example.aispingboot.service.CacheService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 游客 AI 对话：无需登录，按客户端 guestId 每日限额。
 * 不落数据库、不建会话，仅内存记忆（重启即清空），定位为「先体验后注册」。
 */
@Slf4j
@RestController
@RequestMapping("/api/guest")
public class GuestChat {

    /** 游客每日免费体验次数 */
    private static final int DAILY_QUOTA = 5;
    /** 同 IP 每日游客总额度上限，防止客户端频繁更换 guestId 绕过限流 */
    private static final int IP_DAILY_QUOTA = 15;

    @Autowired
    private PsychologicalSupportService psychologicalSupportService;

    @Autowired
    private CacheService cacheService;

    @Autowired
    private org.example.aispingboot.AiService.ConversationInsightService conversationInsightService;

    @Autowired
    private org.springframework.ai.chat.memory.ChatMemory chatMemory;

    @jakarta.annotation.Resource
    private jakarta.servlet.http.HttpServletRequest httpRequest;

    /**
     * 获取可信客户端 IP：仅当请求来自本机反向代理（Nginx proxy_pass 127.0.0.1:8080）时才读取
     * proxy_set_header 写入的 X-Real-IP；直连 8080 的请求无法伪造该头绕过单 IP 游客限额。
     * 禁止信任客户端可控的 X-Forwarded-For 首段。
     */
    private String clientIp() {
        String remote = httpRequest.getRemoteAddr();
        if (isLoopback(remote)) {
            String ip = httpRequest.getHeader("X-Real-IP");
            if (ip != null && !ip.isBlank()) {
                return ip.trim();
            }
        }
        return remote == null ? "unknown" : remote;
    }

    private static boolean isLoopback(String addr) {
        return "127.0.0.1".equals(addr)
                || "0:0:0:0:0:0:0:1".equals(addr)
                || "::1".equals(addr)
                || "::ffff:127.0.0.1".equals(addr);
    }

    /** 复合限流键：guestId + 客户端 IP */
    private String rateKey(String guestId) {
        return guestId + "|" + clientIp();
    }

    /**
     * 查询游客当日剩余次数（前端进入聊天页时调用，用于展示）。
     */
    @GetMapping("/quota")
    public Result<Map<String, Object>> quota(@RequestParam String guestId) {
        String ip = clientIp();
        int guestRemaining = Math.max(0, DAILY_QUOTA - cacheService.getGuestDailyCount(guestId + "|" + ip));
        int ipRemaining = Math.max(0, IP_DAILY_QUOTA - cacheService.getGuestIpDailyCount(ip));
        int remaining = Math.min(guestRemaining, ipRemaining);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("remaining", remaining);
        data.put("quota", DAILY_QUOTA);
        return Result.ok(data);
    }

    /**
     * 游客流式对话。同时限制 guestId 额度与单 IP 总额度，超限原子回滚并返回 SSE error 事件。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@Valid @RequestBody GuestChatDTO dto) {
        String guestId = dto.getGuestId();
        String ip = clientIp();
        String rateKey = guestId + "|" + ip;

        int used = cacheService.incrGuestDailyCount(rateKey);
        if (used > DAILY_QUOTA) {
            cacheService.decrementGuestDailyCount(rateKey);
            return Flux.just(errorEvent(ResultCode.GUEST_QUOTA_EXCEEDED));
        }
        int ipUsed = cacheService.incrGuestIpDailyCount(ip);
        if (ipUsed > IP_DAILY_QUOTA) {
            cacheService.decrementGuestDailyCount(rateKey);
            cacheService.decrementGuestIpDailyCount(ip);
            return Flux.just(errorEvent(ResultCode.GUEST_QUOTA_EXCEEDED));
        }
        int remaining = Math.max(0, Math.min(DAILY_QUOTA - used, IP_DAILY_QUOTA - ipUsed));
        log.info("游客对话 guestId={} 当日第{}次，剩余{}次", mask(guestId), used, remaining);

        return psychologicalSupportService.streamGuestChat(guestId, dto.getUserMessage(), dto.getMode())
                .map(fragment -> ServerSentEvent.<String>builder()
                        .event("message")
                        .data(JSONUtil.toJsonStr(Result.ok(Map.of("content", fragment, "type", "normal"))))
                        .build())
                .concatWith(Flux.defer(() -> {
                    // 游客不落库，历史从内存记忆取，保证同一游客风险状态只升不降
                    List<String> historyUserMessages = new ArrayList<>();
                    try {
                        String conversationId = "conversation_guest_" + guestId;
                        for (org.springframework.ai.chat.messages.Message m : chatMemory.get(conversationId)) {
                            if (m instanceof org.springframework.ai.chat.messages.UserMessage um
                                    && um.getText() != null) {
                                historyUserMessages.add(um.getText());
                            }
                        }
                    } catch (Exception e) {
                        log.warn("游客洞察历史读取失败 guestId={}", mask(guestId), e);
                    }
                    // analyze 内部会再追加本轮 userMessage，这里移除刚存入记忆的本轮消息避免重复计入
                    if (!historyUserMessages.isEmpty()
                            && dto.getUserMessage().equals(historyUserMessages.get(historyUserMessages.size() - 1))) {
                        historyUserMessages.remove(historyUserMessages.size() - 1);
                    }
                    org.example.aispingboot.AiService.ConversationInsightService.Insight insight;
                    try {
                        insight = conversationInsightService.analyze(
                                dto.getUserMessage(), historyUserMessages);
                    } catch (Exception e) {
                        log.warn("游客对话洞察分析失败 guestId={}", mask(guestId), e);
                        insight = new org.example.aispingboot.AiService.ConversationInsightService.Insight(
                                "平静", "low", java.util.List.of(), java.util.List.of());
                    }
                    Map<String, Object> done = new LinkedHashMap<>();
                    done.put("guestRemaining", remaining);
                    done.put("emotion", insight.emotion());
                    done.put("riskLevel", insight.riskLevel());
                    done.put("suggestions", insight.suggestions());
                    done.put("references", insight.references());
                    done.put("usage", Map.of("totalTokens", 0));
                    return Flux.just(ServerSentEvent.<String>builder()
                            .event("done")
                            .data(JSONUtil.toJsonStr(Result.ok(done)))
                            .build());
                }))
                .onErrorResume(error -> {
                    log.error("游客流式对话失败 guestId={}", mask(guestId), error);
                    // AI 失败时退还本次扣除的额度，避免用户因服务端故障白白损失次数
                    cacheService.decrementGuestDailyCount(rateKey);
                    cacheService.decrementGuestIpDailyCount(ip);
                    return Flux.just(ServerSentEvent.<String>builder()
                            .event("error")
                            .data(JSONUtil.toJsonStr(Result.error(ResultCode.SYSTEM_ERROR.getCode(),
                                    "AI 服务暂时不可用，请稍后再试", null)))
                            .build());
                });
    }

    private ServerSentEvent<String> errorEvent(ResultCode code) {
        return ServerSentEvent.<String>builder()
                .event("error")
                .data(JSONUtil.toJsonStr(Result.error(code.getCode(), code.getMsg(), null)))
                .build();
    }

    private static String mask(String guestId) {
        if (guestId == null || guestId.length() <= 8) return guestId;
        return guestId.substring(0, 8) + "***";
    }
}
