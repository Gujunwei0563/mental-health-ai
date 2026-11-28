package org.example.aispingboot.controller;

import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.example.aispingboot.DTO.command.ProfileUpdateCommandDTO;
import org.example.aispingboot.DTO.command.SettingsUpdateCommandDTO;
import org.example.aispingboot.DTO.command.UserLoginCommandDTO;
import org.example.aispingboot.DTO.command.UserRegisterCommandDTO;
import org.example.aispingboot.DTO.response.UserLoginResponseDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.service.UserService;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/user")
public class User {
    @Resource
    private UserService userService;

    // 用户登录接口
    @PostMapping("/login")
    public Result<UserLoginResponseDTO> login(@Valid @RequestBody UserLoginCommandDTO commandDTO) {
        // 调用服务层登录方法
        UserLoginResponseDTO result = userService.login(commandDTO);
        return Result.ok(result);
    }

    // 用户注册接口
    @PostMapping("/add")
    public Result<UserLoginResponseDTO.UserDetailResponseDTO> register(@Valid @RequestBody UserRegisterCommandDTO commandDTO) {
        UserLoginResponseDTO.UserDetailResponseDTO result = userService.register(commandDTO);
        return Result.ok(result);
    }

    // 获取当前用户
    @GetMapping("/current")
    public Result<UserLoginResponseDTO.UserDetailResponseDTO> getCurrentUser() {
        // 如何从token中解析出用户的id
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        Long userId = jwt.getClaim("userId").asLong();
        // 调用service层获取用户详情
        UserLoginResponseDTO.UserDetailResponseDTO result = userService.getUserById(userId);
        return Result.ok(result);
    }

    // 用户登出
    @PostMapping("/logout")
    public Result<Void> logout(@RequestBody(required = false) Map<String, String> body) {
        String token = JwtTokenUtil.getCurrentToken();
        String refreshToken = body == null ? null : body.get("refreshToken");
        userService.logout(token, refreshToken);
        return Result.ok();
    }

    // 从当前请求的token中解析用户ID
    private Long currentUserId() {
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        return jwt.getClaim("userId").asLong();
    }

    // 个人中心仪表盘
    @GetMapping("/dashboard")
    public Result<Map<String, Object>> dashboard() {
        Long userId = currentUserId();
        return Result.ok(userService.dashboard(userId));
    }

    // 更新个人资料
    @PutMapping("/profile")
    public Result<UserLoginResponseDTO.UserDetailResponseDTO> updateProfile(@Valid @RequestBody ProfileUpdateCommandDTO dto) {
        Long userId = currentUserId();
        return Result.ok(userService.updateProfile(userId, dto));
    }

    // 获取偏好设置
    @GetMapping("/settings")
    public Result<Map<String, Object>> getSettings() {
        Long userId = currentUserId();
        return Result.ok(userService.getSettings(userId));
    }

    // 更新偏好设置
    @PutMapping("/settings")
    public Result<Map<String, Object>> updateSettings(@Valid @RequestBody SettingsUpdateCommandDTO dto) {
        Long userId = currentUserId();
        return Result.ok(userService.updateSettings(userId, dto));
    }

    // 清空该账号下的全部对话与记录
    @DeleteMapping("/data")
    public Result<Void> clearUserData() {
        Long userId = currentUserId();
        userService.clearUserData(userId);
        return Result.ok();
    }

}
