package org.example.aispingboot.controller;

import com.auth0.jwt.interfaces.DecodedJWT;
import jakarta.validation.Valid;
import org.example.aispingboot.DTO.command.AssessmentSubmitCommandDTO;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.service.AssessmentService;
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

// 心理测评接口
@RestController
@RequestMapping("/api/assessments")
public class AssessmentController {
    @Autowired
    private AssessmentService assessmentService;

    // 从当前请求的token中解析用户ID
    private Long currentUserId() {
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        return jwt.getClaim("userId").asLong();
    }

    // 量表分类
    @GetMapping("/categories")
    public Result<List<Map<String, Object>>> categories() {
        return Result.ok(assessmentService.categories());
    }

    // 量表列表（分页/分类/关键词/排序）
    @GetMapping
    public Result<Map<String, Object>> list(@RequestParam(defaultValue = "1") Integer page,
                                            @RequestParam(defaultValue = "6") Integer pageSize,
                                            @RequestParam(required = false) String category,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String sort) {
        return Result.ok(assessmentService.page(page, pageSize, category, keyword, sort));
    }

    // 量表详情（含题目）
    @GetMapping("/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.ok(assessmentService.detail(id));
    }

    // 提交作答并获取评分结果
    @PostMapping("/{id}/submit")
    public Result<Map<String, Object>> submit(@PathVariable Long id,
                                               @Valid @RequestBody AssessmentSubmitCommandDTO dto) {
        Long userId = currentUserId();
        return Result.ok(assessmentService.submit(userId, id, dto));
    }

    // 我的测评记录
    @GetMapping("/records")
    public Result<Map<String, Object>> records(@RequestParam(defaultValue = "1") Integer page,
                                               @RequestParam(defaultValue = "10") Integer pageSize) {
        Long userId = currentUserId();
        return Result.ok(assessmentService.records(userId, page, pageSize));
    }

    // 单条记录详情
    @GetMapping("/records/{id}")
    public Result<Map<String, Object>> record(@PathVariable Long id) {
        Long userId = currentUserId();
        return Result.ok(assessmentService.record(userId, id));
    }

    // 删除记录
    @DeleteMapping("/records/{id}")
    public Result<Void> deleteRecord(@PathVariable Long id) {
        Long userId = currentUserId();
        assessmentService.deleteRecord(userId, id);
        return Result.ok();
    }
}
