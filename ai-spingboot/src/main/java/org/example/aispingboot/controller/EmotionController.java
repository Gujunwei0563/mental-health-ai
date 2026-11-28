package org.example.aispingboot.controller;

import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.validation.Valid;
import org.example.aispingboot.DTO.command.EmotionCheckinCommandDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.service.EmotionService;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// 情绪打卡接口
@RestController
@RequestMapping("/api/emotions")
public class EmotionController {
    @Autowired
    private EmotionService emotionService;

    // 从当前请求的token中解析用户ID
    private Long currentUserId() {
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        return jwt.getClaim("userId").asLong();
    }

    // 情绪字典
    @GetMapping("/meta")
    public Result<Map<String, Object>> meta() {
        return Result.ok(emotionService.meta());
    }

    // 新增/更新当日打卡
    @PostMapping
    public Result<Map<String, Object>> checkIn(@Valid @RequestBody EmotionCheckinCommandDTO dto) {
        Long userId = currentUserId();
        return Result.ok(emotionService.checkIn(userId, dto));
    }

    // 打卡列表
    @GetMapping
    public Result<List<Map<String, Object>>> list(@RequestParam(required = false) String month) {
        Long userId = currentUserId();
        return Result.ok(emotionService.listByMonth(userId, month));
    }

    // 情绪趋势
    @GetMapping("/trend")
    public Result<Map<String, Object>> trend(@RequestParam(required = false) Integer days) {
        Long userId = currentUserId();
        return Result.ok(emotionService.trend(userId, days));
    }

    // 打卡统计
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        Long userId = currentUserId();
        return Result.ok(emotionService.stats(userId));
    }

    // 删除打卡记录
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        Long userId = currentUserId();
        emotionService.delete(userId, id);
        return Result.ok();
    }
}
