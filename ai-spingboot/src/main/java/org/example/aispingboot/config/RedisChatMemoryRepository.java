package org.example.aispingboot.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 基于 Redis 的 ChatMemoryRepository：会话记忆跨进程重启保留，支持多实例共享。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>只存文本型消息（user/assistant/system），用自绘 DTO 而非直接序列化 Spring AI 内部类，
 *       避免 Jackson 对 AssistantMessage 等无默认构造器类型的反序列化失败；</li>
 *   <li>每条会话一个 key，整存整取（会话消息上限由 MessageWindowChatMemory 控制 30 条），
 *       避免逐条写入产生竞态；</li>
 *   <li>设置 TTL，防止废弃会话永久占用 Redis 内存；</li>
 *   <li>Redis 故障时降级为空记忆而非抛异常——AI 对话不应因记忆存储不可用而中断，
 *       代价是故障期间该轮无历史上下文（与内存版服务重启后的表现一致）。</li>
 * </ul>
 */
@Repository
public class RedisChatMemoryRepository implements ChatMemoryRepository {

    private static final Logger log = LoggerFactory.getLogger(RedisChatMemoryRepository.class);
    private static final String KEY_PREFIX = "chat:memory:";
    private static final Duration TTL = Duration.ofDays(7);
    private static final TypeReference<List<StoredMessage>> LIST_TYPE = new TypeReference<>() {};

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public List<String> findConversationIds() {
        try {
            var keys = redisTemplate.keys(KEY_PREFIX + "*");
            if (keys == null) {
                return Collections.emptyList();
            }
            return keys.stream()
                    .map(k -> k.startsWith(KEY_PREFIX) ? k.substring(KEY_PREFIX.length()) : k)
                    .sorted()
                    .collect(Collectors.toList());
        } catch (DataAccessException e) {
            log.warn("Redis 读取会话记忆 ID 列表失败，返回空列表", e);
            return Collections.emptyList();
        }
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return Collections.emptyList();
        }
        try {
            Object value = redisTemplate.opsForValue().get(key(conversationId));
            if (!(value instanceof String json) || json.isBlank()) {
                return Collections.emptyList();
            }
            List<StoredMessage> stored = objectMapper.readValue(json, LIST_TYPE);
            List<Message> messages = new ArrayList<>(stored.size());
            for (StoredMessage m : stored) {
                Message message = toMessage(m);
                if (message != null) {
                    messages.add(message);
                }
            }
            return messages;
        } catch (DataAccessException e) {
            log.warn("Redis 读取会话记忆失败 conversationId={}，本轮按无历史处理", conversationId, e);
            return Collections.emptyList();
        } catch (Exception e) {
            log.warn("会话记忆反序列化失败 conversationId={}，本轮按无历史处理", conversationId, e);
            return Collections.emptyList();
        }
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        if (conversationId == null || conversationId.isBlank()) {
            return;
        }
        try {
            if (messages == null || messages.isEmpty()) {
                redisTemplate.delete(key(conversationId));
                return;
            }
            List<StoredMessage> stored = messages.stream()
                    .map(this::fromMessage)
                    .filter(m -> m != null)
                    .collect(Collectors.toList());
            redisTemplate.opsForValue().set(key(conversationId), objectMapper.writeValueAsString(stored), TTL);
        } catch (DataAccessException e) {
            log.warn("Redis 保存会话记忆失败 conversationId={}，本轮记忆不持久化", conversationId, e);
        } catch (Exception e) {
            log.warn("会话记忆序列化失败 conversationId={}，本轮记忆不持久化", conversationId, e);
        }
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return;
        }
        try {
            redisTemplate.delete(key(conversationId));
        } catch (DataAccessException e) {
            log.warn("Redis 删除会话记忆失败 conversationId={}", conversationId, e);
        }
    }

    private String key(String conversationId) {
        return KEY_PREFIX + conversationId;
    }

    private StoredMessage fromMessage(Message message) {
        if (message == null) {
            return null;
        }
        MessageType type = message.getMessageType();
        if (type == null) {
            return null;
        }
        String text = message.getText();
        if (text == null) {
            return null;
        }
        return new StoredMessage(type.getValue(), text);
    }

    private Message toMessage(StoredMessage stored) {
        if (stored == null || stored.type() == null || stored.text() == null) {
            return null;
        }
        return switch (stored.type()) {
            case "user" -> new UserMessage(stored.text());
            case "assistant" -> new AssistantMessage(stored.text());
            case "system" -> new SystemMessage(stored.text());
            default -> null; // tool 消息含结构化返回，本场景不落库也不重建
        };
    }

    /** 只存消息类型与文本，避免绑定 Spring AI 内部类的构造器/字段结构 */
    private record StoredMessage(String type, String text) {}

    /** 供测试注入 RedisTemplate，避免依赖 Spring 容器 */
    void setRedisTemplate(RedisTemplate<String, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }
}
