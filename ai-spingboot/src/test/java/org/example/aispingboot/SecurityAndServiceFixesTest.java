package org.example.aispingboot;

import org.example.aispingboot.DTO.response.ConsultationMessageResponseDTO;
import org.example.aispingboot.config.SecurityConfig;
import org.example.aispingboot.entity.ConsultationMessage;
import org.example.aispingboot.entity.ConsultationSession;
import org.example.aispingboot.mapper.ConsultationMessageMapper;
import org.example.aispingboot.mapper.ConsultationSessionMapper;
import org.example.aispingboot.service.CacheService;
import org.example.aispingboot.service.ConsultationMessageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SecurityAndServiceFixesTest {

    @Test
    @DisplayName("公开接口放行遵循 HTTP Method 约束")
    void publicPathChecksHttpMethod() {
        assertTrue(SecurityConfig.isPublicPATH("GET", "/api/assessments"));
        assertFalse(SecurityConfig.isPublicPATH("POST", "/api/assessments"));
        assertFalse(SecurityConfig.isPublicPATH("GET", "/api/assessments/records"));
        assertTrue(SecurityConfig.isPublicPATH("GET", "/api/knowledge/articles/550e8400-e29b-41d4-a716-446655440001"));
        assertFalse(SecurityConfig.isPublicPATH("DELETE", "/api/knowledge/articles/550e8400-e29b-41d4-a716-446655440001"));
        assertTrue(SecurityConfig.isPublicPATH("POST", "/api/guest/stream"));
        assertFalse(SecurityConfig.isPublicPATH("GET", "/api/guest/stream"));
    }

    @Test
    @DisplayName("登录失败限速使用原子自增且首条必然设置 TTL，大小写归一化")
    @SuppressWarnings("unchecked")
    void loginFailureUsesAtomicIncrAndNormalizedKey() throws Exception {
        RedisTemplate<String, Object> redis = mock(RedisTemplate.class);
        ValueOperations<String, Object> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.increment(anyString())).thenReturn(1L);

        CacheService cacheService = new CacheService();
        Field f = CacheService.class.getDeclaredField("redisTemplate");
        f.setAccessible(true);
        f.set(cacheService, redis);

        cacheService.recordLoginFailure("  Alice ");
        cacheService.recordLoginFailure("alice");

        verify(ops, times(2)).increment(anyString());
        verify(redis, times(2)).expire(anyString(), eq(Duration.ofMinutes(15)));
    }

    @Test
    @DisplayName("消息列表转换包含 feedback 字段，取消赞踩可传入 null")
    void messageFeedbackReturnedAndClearable() throws Exception {
        ConsultationMessageMapper msgMapper = mock(ConsultationMessageMapper.class);
        ConsultationSessionMapper sessMapper = mock(ConsultationSessionMapper.class);

        ConsultationMessage msg = ConsultationMessage.builder()
                .id(10L)
                .sessionId(1L)
                .senderType(2)
                .messageType(1)
                .content("你好")
                .feedback("up")
                .createdAt(LocalDateTime.now())
                .build();
        ConsultationSession sess = ConsultationSession.builder()
                .id(1L)
                .userId(99L)
                .build();

        when(msgMapper.selectList(any())).thenReturn(List.of(msg));
        when(msgMapper.selectById(10L)).thenReturn(msg);
        when(sessMapper.selectById(1L)).thenReturn(sess);

        ConsultationMessageService svc = new ConsultationMessageService();
        Field mf = ConsultationMessageService.class.getDeclaredField("consultationMessageMapper");
        mf.setAccessible(true);
        mf.set(svc, msgMapper);
        Field sf = ConsultationMessageService.class.getDeclaredField("consultationSessionMapper");
        sf.setAccessible(true);
        sf.set(svc, sessMapper);

        List<ConsultationMessageResponseDTO> list = svc.listMessagesBySession(1L);
        assertEquals(1, list.size());
        assertEquals("up", list.get(0).getFeedback());

        svc.feedback(99L, 10L, null);
        assertNull(msg.getFeedback());
        verify(msgMapper).updateById(msg);
    }

    @Test
    @DisplayName("refresh token 以 GETDEL 原子消费，重复消费返回 null")
    @SuppressWarnings("unchecked")
    void consumeRefreshTokenIsAtomic() throws Exception {
        RedisTemplate<String, Object> redis = mock(RedisTemplate.class);
        ValueOperations<String, Object> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.getAndDelete(anyString())).thenReturn("7", (Object) null);

        CacheService cacheService = new CacheService();
        Field f = CacheService.class.getDeclaredField("redisTemplate");
        f.setAccessible(true);
        f.set(cacheService, redis);

        assertEquals(7L, cacheService.consumeRefreshToken("tok"));
        assertNull(cacheService.consumeRefreshToken("tok"));
        verify(ops, times(2)).getAndDelete(anyString());
    }

    @Test
    @DisplayName("@Builder 实体保留公开无参构造器，MyBatis 结果映射不依赖构造器列序兜底")
    void builderEntitiesHaveNoArgConstructor() throws Exception {
        assertEquals(org.example.aispingboot.entity.User.class,
                org.example.aispingboot.entity.User.class.getDeclaredConstructor().getDeclaringClass());
        assertEquals(org.example.aispingboot.entity.ConsultationSession.class,
                org.example.aispingboot.entity.ConsultationSession.class.getDeclaredConstructor().getDeclaringClass());
        assertEquals(org.example.aispingboot.entity.ConsultationMessage.class,
                org.example.aispingboot.entity.ConsultationMessage.class.getDeclaredConstructor().getDeclaringClass());
    }

    @Test
    @DisplayName("框架参数异常返回参数类错误码而非 500")
    void frameworkExceptionsMapToParamErrors() {
        org.example.aispingboot.common.GlobarExceptionHandler handler =
                new org.example.aispingboot.common.GlobarExceptionHandler();

        var missing = handler.handleMissingParam(new org.springframework.web.bind.MissingServletRequestParameterException(
                "guestId", "String"));
        assertEquals("4001", missing.getCode());

        var mismatch = handler.handleTypeMismatch(
                new org.springframework.web.method.annotation.MethodArgumentTypeMismatchException(
                        "abc", Long.class, "id", null, new NumberFormatException("x")));
        assertEquals("4002", mismatch.getCode());
    }
}
