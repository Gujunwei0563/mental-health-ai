package org.example.aispingboot.service;

import jakarta.annotation.Resource;
import org.example.aispingboot.config.JwtConfig;
import org.example.aispingboot.entity.User;
import org.example.aispingboot.mapper.UserMapper;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class AuthService {

    @Resource
    private CacheService cacheService;

    @Resource
    private JwtConfig jwtConfig;

    @Resource
    private UserMapper userMapper;

    // 登录时签发不透明 refresh token，仅以摘要存 Redis
    public String generateAndSaveRefreshToken(Long userId) {
        String refreshToken = UUID.randomUUID().toString() + "-" + UUID.randomUUID().toString();
        cacheService.saveRefreshToken(refreshToken, userId, jwtConfig.getRefreshExpiration());
        return refreshToken;
    }

    // 用 refresh token 轮换出新 access token；旧 refresh token 立即失效
    public Map<String, String> refresh(String refreshToken) {
        // 原子消费旧 refresh token（GETDEL），并发重放同一 token 时只有一个请求能成功
        Long userId = cacheService.consumeRefreshToken(refreshToken);
        if (userId == null) {
            return null;
        }
        User user = userMapper.selectById(userId);
        if (user == null || !user.isActive()) {
            return null;
        }

        String newRefreshToken = generateAndSaveRefreshToken(userId);
        String accessToken = JwtTokenUtil.generateToken(user.getId(), user.getUsername(), user.getUserType());
        cacheService.saveToken(accessToken, userId, jwtConfig.getExpiration());

        Map<String, String> tokens = new LinkedHashMap<>();
        tokens.put("accessToken", accessToken);
        tokens.put("token", accessToken); // 兼容旧字段名
        tokens.put("refreshToken", newRefreshToken);
        return tokens;
    }
}
