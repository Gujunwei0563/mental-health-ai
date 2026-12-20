package org.example.aispingboot.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.example.aispingboot.entity.KnowledgeArticle;
import org.example.aispingboot.entity.KnowledgeCategory;
import org.example.aispingboot.entity.KnowledgeViewHistory;
import org.example.aispingboot.entity.User;
import org.example.aispingboot.entity.UserFavorite;
import org.example.aispingboot.exception.BusinessException;
import org.example.aispingboot.mapper.KnowledgeArticleMapper;
import org.example.aispingboot.mapper.KnowledgeCategoryMapper;
import org.example.aispingboot.mapper.KnowledgeViewHistoryMapper;
import org.example.aispingboot.mapper.UserFavoriteMapper;
import org.example.aispingboot.mapper.UserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

// 知识科普服务
@Service
public class KnowledgeService {
    @Autowired
    private KnowledgeCategoryMapper categoryMapper;
    @Autowired
    private KnowledgeArticleMapper articleMapper;
    @Autowired
    private UserFavoriteMapper favoriteMapper;
    @Autowired
    private KnowledgeViewHistoryMapper historyMapper;
    @Autowired
    private UserMapper userMapper;

    @Autowired
    private CacheService cacheService;

    // 分类列表（含文章数，Redis 缓存 1 小时）
    public List<Map<String, Object>> categories() {
        return cacheService.getOrLoad(cacheService.knowledgeCategoriesKey(), Duration.ofHours(1), List.class, this::loadCategories);
    }

    private List<Map<String, Object>> loadCategories() {
        List<KnowledgeCategory> cats = categoryMapper.selectList(
                new LambdaQueryWrapper<KnowledgeCategory>()
                        .eq(KnowledgeCategory::getStatus, 1)
                        .orderByAsc(KnowledgeCategory::getSortOrder));
        List<KnowledgeArticle> articles = articleMapper.selectList(
                new LambdaQueryWrapper<KnowledgeArticle>().eq(KnowledgeArticle::getStatus, 1));
        Map<Long, Long> counts = new HashMap<>();
        for (KnowledgeArticle a : articles) {
            counts.merge(a.getCategoryId(), 1L, Long::sum);
        }
        return cats.stream().map(c -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("code", String.valueOf(c.getId()));
            map.put("name", c.getCategoryName());
            map.put("count", counts.getOrDefault(c.getId(), 0L));
            return map;
        }).collect(Collectors.toList());
    }

    // 热门关键词（标签词频Top8，Redis 缓存 1 小时）
    public List<String> hotKeywords() {
        return cacheService.getOrLoad(cacheService.hotKeywordsKey(), Duration.ofHours(1), List.class, this::loadHotKeywords);
    }

    private List<String> loadHotKeywords() {
        List<KnowledgeArticle> articles = articleMapper.selectList(
                new LambdaQueryWrapper<KnowledgeArticle>()
                        .eq(KnowledgeArticle::getStatus, 1)
                        .select(KnowledgeArticle::getTags));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (KnowledgeArticle a : articles) {
            if (a.getTags() == null || a.getTags().isBlank()) {
                continue;
            }
            for (String tag : Arrays.asList(a.getTags().split(","))) {
                String t = tag.trim();
                if (!t.isEmpty()) {
                    counts.merge(t, 1, Integer::sum);
                }
            }
        }
        return counts.entrySet().stream()
                .sorted((x, y) -> y.getValue() - x.getValue())
                .limit(8)
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }

    // 文章列表
    public Map<String, Object> articles(Long userId, Integer page, Integer pageSize,
                                         String category, String tag, String keyword, String sort) {
        LambdaQueryWrapper<KnowledgeArticle> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(KnowledgeArticle::getStatus, 1);
        if (category != null && !category.isBlank()) {
            Long categoryId;
            try {
                categoryId = Long.parseLong(category);
            } catch (NumberFormatException e) {
                categoryId = -1L;
            }
            wrapper.eq(KnowledgeArticle::getCategoryId, categoryId);
        }
        if (tag != null && !tag.isBlank()) {
            wrapper.like(KnowledgeArticle::getTags, tag.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(KnowledgeArticle::getTitle, kw)
                    .or().like(KnowledgeArticle::getSummary, kw)
                    .or().like(KnowledgeArticle::getTags, kw));
        }
        if ("latest".equals(sort)) {
            wrapper.orderByDesc(KnowledgeArticle::getPublishedAt);
        } else {
            // hot/默认：按阅读量
            wrapper.orderByDesc(KnowledgeArticle::getReadCount).orderByAsc(KnowledgeArticle::getId);
        }

        Page<KnowledgeArticle> p = articleMapper.selectPage(new Page<>(page, pageSize), wrapper);
        List<Map<String, Object>> list = buildArticleMaps(p.getRecords(), userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", p.getTotal());
        return result;
    }

    // 文章详情（含阅读量自增与浏览历史埋点）
    public Map<String, Object> detail(Long userId, String articleId) {
        KnowledgeArticle article = articleMapper.selectById(articleId);
        if (article == null || article.getStatus() == null || article.getStatus() != 1) {
            throw new BusinessException("文章不存在");
        }
        // 阅读量 +1（IFNULL 兜底历史数据为 NULL 的情况，否则 NULL + 1 永远为 NULL）
        articleMapper.update(null, new LambdaUpdateWrapper<KnowledgeArticle>()
                .eq(KnowledgeArticle::getId, articleId)
                .setSql("read_count = IFNULL(read_count, 0) + 1"));
        int viewCount = (article.getReadCount() == null ? 0 : article.getReadCount()) + 1;

        // 浏览历史 upsert（游客 userId 为 null 时跳过，避免写入空外键）
        if (userId != null) {
            LocalDateTime now = LocalDateTime.now();
            KnowledgeViewHistory history = historyMapper.selectOne(new LambdaQueryWrapper<KnowledgeViewHistory>()
                    .eq(KnowledgeViewHistory::getUserId, userId)
                    .eq(KnowledgeViewHistory::getArticleId, articleId));
            if (history == null) {
                KnowledgeViewHistory h = new KnowledgeViewHistory();
                h.setUserId(userId);
                h.setArticleId(articleId);
                h.setViewedAt(now);
                try {
                    historyMapper.insert(h);
                } catch (DuplicateKeyException e) {
                    // 并发首次浏览：另一请求已插入同一 (user_id, article_id)，改为更新浏览时间
                    updateViewHistory(userId, articleId, now);
                }
            } else {
                history.setViewedAt(now);
                historyMapper.updateById(history);
            }
        }

        Map<String, Object> map = buildArticleMaps(List.of(article), userId).get(0);
        map.put("body", normalizeContentToMarkdown(article.getContent()));
        map.put("publishedAt", article.getPublishedAt());
        map.put("viewCount", viewCount);
        return map;
    }

    private void updateViewHistory(Long userId, String articleId, LocalDateTime viewedAt) {
        historyMapper.update(null, new LambdaUpdateWrapper<KnowledgeViewHistory>()
                .eq(KnowledgeViewHistory::getUserId, userId)
                .eq(KnowledgeViewHistory::getArticleId, articleId)
                .set(KnowledgeViewHistory::getViewedAt, viewedAt));
    }

    // 收藏/取消收藏（幂等切换）
    public Map<String, Object> toggleFavorite(Long userId, String articleId) {
        KnowledgeArticle article = articleMapper.selectById(articleId);
        if (article == null || article.getStatus() == null || article.getStatus() != 1) {
            throw new BusinessException("文章不存在");
        }
        UserFavorite existing = favoriteMapper.selectOne(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .eq(UserFavorite::getArticleId, articleId));
        boolean favorited;
        if (existing != null) {
            favoriteMapper.deleteById(existing.getId());
            favorited = false;
        } else {
            UserFavorite fav = new UserFavorite();
            fav.setUserId(userId);
            fav.setArticleId(articleId);
            fav.setCreatedAt(LocalDateTime.now());
            try {
                favoriteMapper.insert(fav);
            } catch (DuplicateKeyException e) {
                // 并发收藏：另一请求已插入同一 (user_id, article_id)，结果仍为已收藏
            }
            favorited = true;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("favorited", favorited);
        return result;
    }

    // 收藏列表（保留按收藏时间倒序，并过滤已下架文章）
    public Map<String, Object> favorites(Long userId, Integer page, Integer pageSize) {
        Page<UserFavorite> p = favoriteMapper.selectPage(new Page<>(page, pageSize),
                new LambdaQueryWrapper<UserFavorite>()
                        .eq(UserFavorite::getUserId, userId)
                        .orderByDesc(UserFavorite::getCreatedAt));
        List<String> articleIds = p.getRecords().stream().map(UserFavorite::getArticleId).collect(Collectors.toList());
        List<KnowledgeArticle> articles = new ArrayList<>();
        if (!articleIds.isEmpty()) {
            Map<String, KnowledgeArticle> byId = articleMapper.selectBatchIds(articleIds).stream()
                    .filter(a -> a.getStatus() != null && a.getStatus() == 1)
                    .collect(Collectors.toMap(KnowledgeArticle::getId, a -> a, (a, b) -> a));
            for (String id : articleIds) {
                KnowledgeArticle article = byId.get(id);
                if (article != null) {
                    articles.add(article);
                }
            }
        }
        List<Map<String, Object>> list = buildArticleMaps(articles, userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        // total 与列表口径一致：只统计仍然上架的收藏文章（否则已下架文章会让总数虚高）
        result.put("total", countActiveFavorites(userId));
        return result;
    }

    // 统计用户收藏中仍为上架状态的文章数
    private long countActiveFavorites(Long userId) {
        List<UserFavorite> all = favoriteMapper.selectList(new LambdaQueryWrapper<UserFavorite>()
                .eq(UserFavorite::getUserId, userId)
                .select(UserFavorite::getArticleId));
        if (all.isEmpty()) {
            return 0L;
        }
        List<String> ids = all.stream().map(UserFavorite::getArticleId).distinct().collect(Collectors.toList());
        Set<String> activeIds = articleMapper.selectBatchIds(ids).stream()
                .filter(a -> a.getStatus() != null && a.getStatus() == 1)
                .map(KnowledgeArticle::getId)
                .collect(Collectors.toSet());
        return all.stream().filter(f -> activeIds.contains(f.getArticleId())).count();
    }

    // 浏览历史
    public List<Map<String, Object>> history(Long userId) {
        List<KnowledgeViewHistory> histories = historyMapper.selectList(
                new LambdaQueryWrapper<KnowledgeViewHistory>()
                        .eq(KnowledgeViewHistory::getUserId, userId)
                        .orderByDesc(KnowledgeViewHistory::getViewedAt)
                        .last("LIMIT 20"));
        if (histories.isEmpty()) {
            return List.of();
        }
        List<String> articleIds = histories.stream().map(KnowledgeViewHistory::getArticleId).collect(Collectors.toList());
        Map<String, String> titles = new HashMap<>();
        for (KnowledgeArticle a : articleMapper.selectBatchIds(articleIds)) {
            titles.put(a.getId(), a.getTitle());
        }
        return histories.stream().map(h -> {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", h.getArticleId());
            map.put("title", titles.getOrDefault(h.getArticleId(), "文章已下线"));
            map.put("viewedAt", h.getViewedAt());
            return map;
        }).collect(Collectors.toList());
    }

    // ---------- 私有工具 ----------

    // 批量构建文章卡片结构
    private List<Map<String, Object>> buildArticleMaps(List<KnowledgeArticle> articles, Long userId) {
        if (articles.isEmpty()) {
            return List.of();
        }
        Map<Long, KnowledgeCategory> catMap = new HashMap<>();
        for (KnowledgeCategory c : categoryMapper.selectList(null)) {
            catMap.put(c.getId(), c);
        }
        Map<Long, String> authorMap = new HashMap<>();
        Set<Long> authorIds = articles.stream().map(KnowledgeArticle::getAuthorId).collect(Collectors.toSet());
        if (!authorIds.isEmpty()) {
            for (User u : userMapper.selectBatchIds(authorIds)) {
                authorMap.put(u.getId(), u.getDisplayName());
            }
        }
        Set<String> favoritedIds = new HashSet<>();
        if (userId != null) {
            List<String> ids = articles.stream().map(KnowledgeArticle::getId).collect(Collectors.toList());
            for (UserFavorite f : favoriteMapper.selectList(new LambdaQueryWrapper<UserFavorite>()
                    .eq(UserFavorite::getUserId, userId)
                    .in(UserFavorite::getArticleId, ids))) {
                favoritedIds.add(f.getArticleId());
            }
        }

        return articles.stream().map(a -> {
            KnowledgeCategory cat = catMap.get(a.getCategoryId());
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("id", a.getId());
            map.put("title", a.getTitle());
            map.put("summary", a.getSummary());
            map.put("cover", a.getCoverImage());
            map.put("tags", a.getTags() == null ? List.of() : Arrays.asList(a.getTags().split(",")));
            map.put("author", authorMap.getOrDefault(a.getAuthorId(), "心理科普中心"));
            map.put("categoryName", cat == null ? "" : cat.getCategoryName());
            map.put("category", cat == null ? "" : String.valueOf(cat.getId()));
            int contentLen = a.getContent() == null ? 0 : a.getContent().length();
            map.put("readMinutes", Math.max(1, contentLen / 500));
            map.put("viewCount", a.getReadCount() == null ? 0 : a.getReadCount());
            map.put("favorited", favoritedIds.contains(a.getId()));
            return map;
        }).collect(Collectors.toList());
    }

    /** 将历史 SQL 导入的简单 HTML 正文兼容转换为 Markdown，保证目录与前端安全渲染一致 */
    private String normalizeContentToMarkdown(String content) {
        if (content == null || content.isBlank()) {
            return "";
        }
        String trimmed = content.trim();
        if (!trimmed.startsWith("<")) {
            return content;
        }
        return trimmed
                .replaceAll("(?i)<h2[^>]*>(.*?)</h2>", "\n\n## $1\n\n")
                .replaceAll("(?i)<h3[^>]*>(.*?)</h3>", "\n\n### $1\n\n")
                .replaceAll("(?i)<h4[^>]*>(.*?)</h4>", "\n\n#### $1\n\n")
                .replaceAll("(?i)<strong[^>]*>(.*?)</strong>", "**$1**")
                .replaceAll("(?i)<em[^>]*>(.*?)</em>", "*$1*")
                .replaceAll("(?i)<li[^>]*>(.*?)</li>", "\n- $1")
                .replaceAll("(?i)</?(ul|ol)[^>]*>", "\n")
                .replaceAll("(?i)<p[^>]*>", "\n\n")
                .replaceAll("(?i)</p>", "")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("<[^>]+>", "")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
