package org.example.aispingboot.controller;

import jakarta.annotation.Resource;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.common.ResultCode;
import org.example.aispingboot.service.AuthService;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Resource
    private AuthService authService;

    // 静默续期：verify refresh token -> 轮换并返回新令牌
    @PostMapping("/refresh")
    public Result<Map<String, String>> refresh(@RequestBody Map<String, String> body) {
        String refreshToken = body == null ? null : body.get("refreshToken");
        if (!StringUtils.hasText(refreshToken)) {
            return Result.error(ResultCode.PARAM_MISSING.getCode(), "缺少 refreshToken", null);
        }
        Map<String, String> tokens = authService.refresh(refreshToken);
        if (tokens == null) {
            return Result.error(ResultCode.TOKEN_INVALID.getCode(), ResultCode.TOKEN_INVALID.getMsg(), null);
        }
        return Result.ok(tokens);
    }
}
