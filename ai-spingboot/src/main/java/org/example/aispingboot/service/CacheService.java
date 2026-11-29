package org.example.aispingboot.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

// Redis 缓存服务：token 生命周期管理 + 登录限速 + 业务缓存
@Service
public class CacheService {

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private static final String KEY_TOKEN = "auth:token:";
    private static final String KEY_REFRESH_TOKEN = "auth:refresh:";
    private static final String KEY_LOGIN_FAIL = "auth:login-fail:";
    private static final String KEY_ASSESSMENT_CATEGORIES = "assessment:categories";
    private static final String KEY_KNOWLEDGE_CATEGORIES = "knowledge:categories";
    private static final String KEY_HOT_KEYWORDS = "knowledge:hot-keywords";
    private static final String KEY_GUEST_DAILY = "guest:daily:";

    private static final int MAX_LOGIN_FAILURES = 5;
    private static final int LOGIN_LOCK_MINUTES = 15;

    // ==================== Token 管理 ====================

    // 完整 JWT 不直接作为 key，改用摘要，避免凭证从 KEYS/SCAN、慢日志、RDB 中泄露
    public void saveToken(String token, Long userId, long expirationMillis) {
        // value 存字符串，避免 Jackson 把小整数反序列化为 Integer 导致后续 ClassCastException
        redisTemplate.opsForValue().set(tokenKey(token), String.valueOf(userId), expirationMillis, TimeUnit.MILLISECONDS);
    }

    public boolean isTokenValid(String token) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(tokenKey(token)));
    }

    public void removeToken(String token) {
        redisTemplate.delete(tokenKey(token));
    }

    // refresh token 为不透明随机串，同样只以摘要作为 key 存入 Redis
    public void saveRefreshToken(String refreshToken, Long userId, long expirationMillis) {
        redisTemplate.opsForValue().set(refreshTokenKey(refreshToken), String.valueOf(userId),
                expirationMillis, TimeUnit.MILLISECONDS);
    }

    public Long getRefreshTokenUserId(String refreshToken) {
        Object value = safeGet(refreshTokenKey(refreshToken));
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        if (value instanceof String) {
            try {
                return Long.valueOf((String) value);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public void removeRefreshToken(String refreshToken) {
        redisTemplate.delete(refreshTokenKey(refreshToken));
    }

    // ==================== 登录失败限速 ====================

    public boolean isLoginLocked(String username) {
        Object value = redisTemplate.opsForValue().get(loginFailKey(username));
        return value instanceof Number && ((Number) value).intValue() >= MAX_LOGIN_FAILURES;
    }

    public void recordLoginFailure(String username) {
        String key = loginFailKey(username);
        Object value = redisTemplate.opsForValue().get(key);
        if (value instanceof Number && ((Number) value).intValue() > 0) {
            redisTemplate.opsForValue().increment(key);
        } else {
            redisTemplate.opsForValue().set(key, 1, Duration.ofMinutes(LOGIN_LOCK_MINUTES));
        }
    }

    public void clearLoginFailures(String username) {
        redisTemplate.delete(loginFailKey(username));
    }

    // ==================== 游客每日限流 ====================

    /**
     * 游客当日已用次数（未使用返回 0）。Redis 不可用时降级为 0，保证业务不中断。
     */
    public int getGuestDailyCount(String guestId) {
        Object value = safeGet(guestDailyKey(guestId));
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    /**
     * 游客当日使用次数 +1，首次使用时设置 TTL 到当天 23:59:59（自然日重置）。
     * 返回自增后的值。Redis 不可用时降级返回 0（不阻断游客）。
     */
    public int incrGuestDailyCount(String guestId) {
        String key = guestDailyKey(guestId);
        try {
            Long n = redisTemplate.opsForValue().increment(key);
            int count = n == null ? 1 : n.intValue();
            if (count == 1) {
                // 只在首次设置过期，避免每次调用都刷新 TTL
                java.time.LocalDate tomorrow = java.time.LocalDate.now().plusDays(1);
                java.time.LocalDateTime midnight = tomorrow.atStartOfDay();
                long seconds = java.time.Duration.between(java.time.LocalDateTime.now(), midnight).getSeconds();
                try {
                    redisTemplate.expire(key, Duration.ofSeconds(Math.max(seconds, 60)));
                } catch (DataAccessException e) {
                    // TTL 设置失败会导致次日无法重置，删除 key 让下次调用重新计数
                    redisTemplate.delete(key);
                }
            }
            return count;
        } catch (DataAccessException e) {
            return 0;
        }
    }

    /**
     * 游客当日次数 -1（AI 失败时退还额度），最低为 0。
     */
    public void decrementGuestDailyCount(String guestId) {
        String key = guestDailyKey(guestId);
        try {
            Object value = safeGet(key);
            if (value instanceof Number && ((Number) value).intValue() > 0) {
                redisTemplate.opsForValue().decrement(key);
            }
        } catch (DataAccessException ignored) {
            // 退还失败不影响主流程
        }
    }

    private static String guestDailyKey(String guestId) {
        // guestId 为客户端随机串，做摘要避免污染 Redis key 空间 / 注入
        String date = java.time.LocalDate.now().toString();
        return KEY_GUEST_DAILY + date + ":" + sha256Hex(guestId == null ? "" : guestId);
    }

    // ==================== 业务缓存 ====================

    // 读取缓存，未命中则加互斥锁回源，防止热点 key 过期瞬间的缓存击穿
    @SuppressWarnings("unchecked")
    public <T> T getOrLoad(String key, Duration ttl, Class<?> rawType, Supplier<T> loader) {
        Object cached = safeGet(key);
        if (cached != null && rawType.isInstance(cached)) {
            return (T) cached;
        }

        String lockKey = key + ":lock";
        Boolean locked = false;
        try {
            locked = redisTemplate.opsForValue().setIfAbsent(lockKey, "1", Duration.ofSeconds(5));
        } catch (DataAccessException ignored) {
            // Redis 不可用时直接回源，保证业务可用
        }

        if (Boolean.TRUE.equals(locked)) {
            try {
                Object again = safeGet(key);
                if (again != null && rawType.isInstance(again)) {
                    return (T) again;
                }
                T value = loader.get();
                if (value != null) {
                    // TTL 加随机抖动，避免多个 key 同时过期形成雪崩
                    Duration jittered = ttl.plusSeconds(ThreadLocalRandom.current().nextInt(10));
                    redisTemplate.opsForValue().set(key, value, jittered);
                }
                return value;
            } finally {
                try {
                    redisTemplate.delete(lockKey);
                } catch (DataAccessException ignored) {
                    // 锁会在 5 秒后自动过期，删除失败不影响正确性
                }
            }
        }

        // 未抢到锁：短暂等待后重读缓存，仍无结果才回源
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        Object waited = safeGet(key);
        if (waited != null && rawType.isInstance(waited)) {
            return (T) waited;
        }
        return loader.get();
    }

    // 数据变更后主动失效缓存
    public void evict(String key) {
        try {
            redisTemplate.delete(key);
        } catch (DataAccessException ignored) {
            // 缓存失效失败不影响主流程
        }
    }

    public String assessmentCategoriesKey() {
        return KEY_ASSESSMENT_CATEGORIES;
    }

    public String knowledgeCategoriesKey() {
        return KEY_KNOWLEDGE_CATEGORIES;
    }

    public String hotKeywordsKey() {
        return KEY_HOT_KEYWORDS;
    }

    private Object safeGet(String key) {
        try {
            return redisTemplate.opsForValue().get(key);
        } catch (DataAccessException e) {
            return null;
        }
    }

    private static String tokenKey(String token) {
        return KEY_TOKEN + sha256Hex(token);
    }

    private static String refreshTokenKey(String refreshToken) {
        return KEY_REFRESH_TOKEN + sha256Hex(refreshToken);
    }

    private static String loginFailKey(String username) {
        return KEY_LOGIN_FAIL + sha256Hex(username == null ? "" : username);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
