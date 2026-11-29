package org.example.aispingboot.controller;

import com.auth0.jwt.interfaces.DecodedJWT;
import org.example.aispingboot.common.Result;
import org.example.aispingboot.service.KnowledgeService;
import org.example.aispingboot.util.JwtTokenUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// 知识科普接口
@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {
    @Autowired
    private KnowledgeService knowledgeService;

    // 从当前请求的token中解析用户ID
    private Long currentUserId() {
        String token = JwtTokenUtil.getCurrentToken();
        DecodedJWT jwt = JwtTokenUtil.verifyToken(token);
        return jwt.getClaim("userId").asLong();
    }

    // 游客无 token 或 token 无效/过期时返回 null，供只读接口（文章列表/详情）使用；
    // 公开接口不应因无效 token 抛 500。写接口仍用 currentUserId()。
    private Long currentUserIdOrNull() {
        String token = JwtTokenUtil.getCurrentToken();
        if (token == null || token.isBlank()) return null;
        try {
            return JwtTokenUtil.verifyToken(token).getClaim("userId").asLong();
        } catch (com.auth0.jwt.exceptions.JWTVerificationException e) {
            return null;
        }
    }

    // 分类列表
    @GetMapping("/categories")
    public Result<List<Map<String, Object>>> categories() {
        return Result.ok(knowledgeService.categories());
    }

    // 热门关键词
    @GetMapping("/hot-keywords")
    public Result<List<String>> hotKeywords() {
        return Result.ok(knowledgeService.hotKeywords());
    }

    // 文章列表
    @GetMapping("/articles")
    public Result<Map<String, Object>> articles(@RequestParam(defaultValue = "1") Integer page,
                                                @RequestParam(defaultValue = "6") Integer pageSize,
                                                @RequestParam(required = false) String category,
                                                @RequestParam(required = false) String tag,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String sort) {
        Long userId = currentUserIdOrNull();
        return Result.ok(knowledgeService.articles(userId, page, pageSize, category, tag, keyword, sort));
    }

    // 文章详情（游客可读，userId 为 null 时跳过浏览历史埋点）
    @GetMapping("/articles/{id}")
    public Result<Map<String, Object>> article(@PathVariable String id) {
        Long userId = currentUserIdOrNull();
        return Result.ok(knowledgeService.detail(userId, id));
    }

    // 收藏/取消收藏
    @PostMapping("/articles/{id}/favorite")
    public Result<Map<String, Object>> toggleFavorite(@PathVariable String id) {
        Long userId = currentUserId();
        return Result.ok(knowledgeService.toggleFavorite(userId, id));
    }

    // 收藏列表
    @GetMapping("/favorites")
    public Result<Map<String, Object>> favorites(@RequestParam(defaultValue = "1") Integer page,
                                                 @RequestParam(defaultValue = "6") Integer pageSize) {
        Long userId = currentUserId();
        return Result.ok(knowledgeService.favorites(userId, page, pageSize));
    }

    // 浏览历史
    @GetMapping("/history")
    public Result<List<Map<String, Object>>> history() {
        Long userId = currentUserId();
        return Result.ok(knowledgeService.history(userId));
    }
}
