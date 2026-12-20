package org.example.aispingboot.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RedisChatMemoryRepositoryTest {

    private RedisChatMemoryRepository repository;
    private RedisTemplate<String, Object> redis;
    private ValueOperations<String, Object> ops;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        redis = mock(RedisTemplate.class);
        ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        repository = new RedisChatMemoryRepository();
        repository.setRedisTemplate(redis);
    }

    @Test
    @DisplayName("保存消息后按会话读回，user/assistant 类型正确重建")
    void saveAndLoadRoundTrip() {
        List<Message> messages = List.of(
                new UserMessage("我不想活了"),
                new AssistantMessage("我在，先陪你说说话"));

        repository.saveAll("conversation_1_session_2", messages);

        verify(ops).set(eq("chat:memory:conversation_1_session_2"), anyString(), eq(Duration.ofDays(7)));
        String json = capturingJson();

        when(ops.get("chat:memory:conversation_1_session_2")).thenReturn(json);
        List<Message> loaded = repository.findByConversationId("conversation_1_session_2");

        assertEquals(2, loaded.size());
        assertInstanceOf(UserMessage.class, loaded.get(0));
        assertEquals("我不想活了", loaded.get(0).getText());
        assertInstanceOf(AssistantMessage.class, loaded.get(1));
        assertEquals("我在，先陪你说说话", loaded.get(1).getText());
    }

    @Test
    @DisplayName("删除与空消息列表都会清除对应会话 key")
    void deleteAndEmptySaveClearKey() {
        repository.deleteByConversationId("c1");
        verify(redis).delete("chat:memory:c1");

        repository.saveAll("c2", List.of());
        verify(redis).delete("chat:memory:c2");
    }

    @Test
    @DisplayName("Redis 不可用时读返回空、写不抛异常")
    void redisFailureDegradesGracefully() {
        when(ops.get(anyString())).thenThrow(new DataAccessResourceFailureException("down"));
        doThrow(new DataAccessResourceFailureException("down"))
                .when(ops).set(anyString(), anyString(), any(Duration.class));

        assertEquals(List.of(), repository.findByConversationId("c1"));
        assertDoesNotThrow(() -> repository.saveAll("c1", List.of(new UserMessage("hi"))));
        assertDoesNotThrow(() -> repository.deleteByConversationId("c1"));
    }

    @Test
    @DisplayName("损坏的 JSON 不抛异常，按无历史处理")
    void corruptJsonDegradesGracefully() {
        when(ops.get("chat:memory:c1")).thenReturn("{not json");
        assertEquals(List.of(), repository.findByConversationId("c1"));
    }

    @Test
    @DisplayName("findConversationIds 去掉 key 前缀并返回排序后的会话 ID")
    void listConversationIds() {
        when(redis.keys("chat:memory:*")).thenReturn(Set.of(
                "chat:memory:conversation_2_session_9",
                "chat:memory:conversation_1_session_3"));
        assertEquals(List.of("conversation_1_session_3", "conversation_2_session_9"),
                repository.findConversationIds());
    }

    private String capturingJson() {
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(ops).set(eq("chat:memory:conversation_1_session_2"), captor.capture(), any(Duration.class));
        return captor.getValue();
    }
}
