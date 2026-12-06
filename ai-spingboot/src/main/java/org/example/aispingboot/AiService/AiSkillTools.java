package org.example.aispingboot.AiService;

import jakarta.annotation.Resource;
import org.example.aispingboot.common.CrisisHotlines;
import org.example.aispingboot.service.AssessmentService;
import org.example.aispingboot.service.EmotionService;
import org.example.aispingboot.service.KnowledgeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 可调用的工具集（Skill）。
 * <p>
 * 设计约束：
 * <ul>
 *   <li><b>全部只读</b>：不提交测评、不打卡、不删除任何数据，写操作仍由用户在 UI 完成。</li>
 *   <li><b>返回必须裁剪</b>：底层 Service 返回的是给前端用的完整结构（含封面图路径、正文、ID），
 *       直接喂模型会导致 token 浪费、模型拼出无效链接、模型照念原始数据。</li>
 *   <li><b>userId 只走 ToolContext</b>：绝不作为模型可见参数。工具执行发生在
 *       {@code Schedulers.boundedElastic()} 线程，Servlet 的 ThreadLocal 上下文已失效，
 *       因此不能用 {@code RequestContextHolder} 取用户身份。</li>
 *   <li><b>工具失败不抛异常</b>：返回友好描述让模型用自然语言解释，避免整轮对话中断。</li>
 * </ul>
 */
@Component
public class AiSkillTools {

    private static final Logger log = LoggerFactory.getLogger(AiSkillTools.class);

    /** 各工具的返回条数上限，防止模型一次拉太多数据 */
    private static final int MAX_ARTICLES = 5;
    private static final int MAX_SCALES = 5;
    private static final int MAX_RECORDS = 5;
    private static final int MAX_TREND_DAYS = 30;
    private static final int RECENT_DAYS = 7;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter SHORT_DATE_FMT = DateTimeFormatter.ofPattern("MM-dd");

    /** 情绪编码 -> 中文名，与 EmotionService 的情绪字典保持一致 */
    private static final Map<String, String> MOOD_LABELS = Map.of(
            "happy", "开心",
            "calm", "平静",
            "anxious", "焦虑",
            "sad", "低落",
            "angry", "烦躁",
            "tired", "疲惫");

    @Resource
    private KnowledgeService knowledgeService;

    @Resource
    private AssessmentService assessmentService;

    @Resource
    private EmotionService emotionService;

    /** 科普文章摘要（刻意不含 id 与 cover，避免模型拼出无效链接） */
    public record ArticleBrief(String title, String summary) {
    }

    /** 量表摘要 */
    public record ScaleBrief(String title, String brief, Integer duration, Integer questionCount) {
    }

    /** 测评记录摘要 */
    public record AssessmentBrief(String scaleTitle, Integer score, Integer maxScore,
                                  String levelName, boolean riskFlag, String date) {
    }

    /**
     * 情绪趋势摘要（把逐日序列压缩成统计值，避免 30 个对象撑爆 token）。
     * <p>
     * {@code notice} 承载"需要登录""查询失败"等说明，正常情况下为空串。
     * <p>
     * 注意：返回类型必须是具体类型。用 {@code Object} 会被 Spring AI 的
     * {@code MethodToolCallbackProvider.isFunctionalType()} 误判为函数式类型而直接忽略该工具。
     */
    public record EmotionTrendBrief(int days, int checkinDays, double avgScore,
                                    String mainMood, String recent7, String notice) {
    }

    /** 测评历史结果 */
    public record AssessmentHistoryBrief(int count, List<AssessmentBrief> records, String notice) {
    }

    // ==================== 公开工具 ====================

    @Tool(name = "search_articles",
            description = "按关键词检索站内心理健康科普文章，返回文章标题和摘要。"
                    + "当用户询问某类心理问题的知识、科普、资料，或想了解某个主题（如失眠、焦虑、人际关系）时使用。"
                    + "返回的每篇文章都真实存在于站内，可以放心引用标题。")
    public List<ArticleBrief> searchArticles(
            @ToolParam(description = "检索关键词，如'焦虑'、'失眠'、'人际关系'") String keyword,
            @ToolParam(description = "返回条数，1 到 5，默认 3", required = false) Integer limit) {

        int size = clamp(limit, 3, MAX_ARTICLES);
        long start = System.currentTimeMillis();
        try {
            // userId 传 null：这是公开工具，不需要也不应该带上用户的收藏状态
            Map<String, Object> page = knowledgeService.articles(null, 1, size, null, null, keyword, null);
            List<ArticleBrief> result = toArticleBriefs(page);
            log.info("tool=search_articles cost={}ms keyword_len={} hits={}",
                    System.currentTimeMillis() - start, keyword == null ? 0 : keyword.length(), result.size());
            return result;
        } catch (Exception e) {
            log.warn("tool=search_articles failed cost={}ms", System.currentTimeMillis() - start, e);
            return List.of();
        }
    }

    @Tool(name = "recommend_scale",
            description = "根据用户描述的困扰，从站内心理测评量表目录中推荐合适的量表。"
                    + "当用户提到具体症状或困扰（如睡不着、情绪低落、压力很大），"
                    + "或主动询问'我该做什么测评''有没有量表可以测'时使用。"
                    + "返回的量表都真实存在于站内，可以建议用户去'心理测评'板块完成。")
    public List<ScaleBrief> recommendScale(
            @ToolParam(description = "用户的困扰描述，如'失眠'、'焦虑'、'学业压力'") String concern) {

        long start = System.currentTimeMillis();
        try {
            Map<String, Object> page = assessmentService.page(1, MAX_SCALES, null, concern, null);
            List<ScaleBrief> result = toScaleBriefs(page);
            if (result.isEmpty()) {
                // 关键词没命中时退回全量目录，让模型仍能基于真实量表给出建议，而不是凭空推荐
                page = assessmentService.page(1, MAX_SCALES, null, null, null);
                result = toScaleBriefs(page);
                log.info("tool=recommend_scale keyword_miss fallback_to_all hits={}", result.size());
            } else {
                log.info("tool=recommend_scale cost={}ms hits={}",
                        System.currentTimeMillis() - start, result.size());
            }
            return result;
        } catch (Exception e) {
            log.warn("tool=recommend_scale failed cost={}ms", System.currentTimeMillis() - start, e);
            return List.of();
        }
    }

    @Tool(name = "get_crisis_hotlines",
            description = "获取国内心理援助热线列表。"
                    + "当用户表达自伤、自杀念头，或明确表示需要紧急求助时使用。"
                    + "返回的号码必须原样告知用户。")
    public String getCrisisHotlines() {
        log.info("tool=get_crisis_hotlines invoked");
        return CrisisHotlines.asText();
    }

    // ==================== 需登录工具 ====================

    @Tool(name = "get_emotion_trend",
            description = "查询当前用户最近 N 天的情绪打卡趋势，包括打卡天数、平均分、主要情绪和最近 7 天明细。"
                    + "仅当用户询问自己的情绪状况（如'我最近情绪怎么样''我状态如何'）时使用。"
                    + "未登录时 notice 字段会提示需要登录。")
    public EmotionTrendBrief getEmotionTrend(
            @ToolParam(description = "查询天数，1 到 30，默认 7", required = false) Integer days,
            ToolContext toolContext) {

        Long userId = currentUserId(toolContext);
        if (userId == null) {
            return new EmotionTrendBrief(0, 0, 0, "", "",
                    "该能力需要登录后才能查看你的个人情绪记录。可以先请用户登录，或改为提供通用的情绪调节建议。");
        }
        int safeDays = clamp(days, 7, MAX_TREND_DAYS);
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> trend = emotionService.trend(userId, safeDays);
            EmotionTrendBrief brief = summarizeTrend(trend, safeDays);
            log.info("tool=get_emotion_trend cost={}ms days={} checkinDays={}",
                    System.currentTimeMillis() - start, safeDays, brief.checkinDays());
            return brief;
        } catch (Exception e) {
            log.warn("tool=get_emotion_trend failed cost={}ms", System.currentTimeMillis() - start, e);
            return new EmotionTrendBrief(safeDays, 0, 0, "", "",
                    "暂时查不到你的情绪打卡记录，可能是服务繁忙，请稍后再试。");
        }
    }

    @Tool(name = "get_assessment_history",
            description = "查询当前用户最近做过的心理测评记录，包括量表名、得分、结果等级和日期。"
                    + "仅当用户询问自己的测评情况（如'我之前测过什么''我的测评结果是什么'）时使用。"
                    + "未登录时 notice 字段会提示需要登录。")
    public AssessmentHistoryBrief getAssessmentHistory(
            @ToolParam(description = "返回条数，1 到 5，默认 3", required = false) Integer limit,
            ToolContext toolContext) {

        Long userId = currentUserId(toolContext);
        if (userId == null) {
            return new AssessmentHistoryBrief(0, List.of(),
                    "该能力需要登录后才能查看你的测评记录。可以先请用户登录，或改为介绍站内有哪些量表。");
        }
        int size = clamp(limit, 3, MAX_RECORDS);
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> page = assessmentService.records(userId, 1, size);
            List<AssessmentBrief> records = toAssessmentBriefs(page);
            log.info("tool=get_assessment_history cost={}ms hits={}",
                    System.currentTimeMillis() - start, records.size());
            if (records.isEmpty()) {
                return new AssessmentHistoryBrief(0, List.of(),
                        "该用户还没有做过任何心理测评，可以建议他到'心理测评'板块做一次。");
            }
            return new AssessmentHistoryBrief(records.size(), records, "");
        } catch (Exception e) {
            log.warn("tool=get_assessment_history failed cost={}ms", System.currentTimeMillis() - start, e);
            return new AssessmentHistoryBrief(0, List.of(),
                    "暂时查不到你的测评记录，可能是服务繁忙，请稍后再试。");
        }
    }

    // ==================== 内部辅助 ====================

    /**
     * 从 ToolContext 取当前用户 ID。
     * <p>
     * userId 由服务端在 Servlet 线程注入，模型无法看到也无法伪造，
     * 这是防止越权查询他人数据的结构性保证。
     */
    private Long currentUserId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object v = toolContext.getContext().get("userId");
        if (v instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    /** 参数裁剪：null 用默认值，越界收敛到 [1, max] */
    private int clamp(Integer value, int defaultValue, int max) {
        if (value == null) {
            return defaultValue;
        }
        return Math.max(1, Math.min(value, max));
    }

    @SuppressWarnings("unchecked")
    private List<ArticleBrief> toArticleBriefs(Map<String, Object> page) {
        Object listObj = page == null ? null : page.get("list");
        if (!(listObj instanceof List<?> list)) {
            return List.of();
        }
        List<ArticleBrief> result = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            String title = str(m.get("title"));
            String summary = str(m.get("summary"));
            if (title.isEmpty()) {
                continue;
            }
            result.add(new ArticleBrief(title, summary));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<ScaleBrief> toScaleBriefs(Map<String, Object> page) {
        Object listObj = page == null ? null : page.get("list");
        if (!(listObj instanceof List<?> list)) {
            return List.of();
        }
        List<ScaleBrief> result = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            String title = str(m.get("title"));
            if (title.isEmpty()) {
                continue;
            }
            result.add(new ScaleBrief(title, str(m.get("brief")),
                    intOrNull(m.get("duration")), intOrNull(m.get("questionCount"))));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<AssessmentBrief> toAssessmentBriefs(Map<String, Object> page) {
        Object listObj = page == null ? null : page.get("list");
        if (!(listObj instanceof List<?> list)) {
            return List.of();
        }
        List<AssessmentBrief> result = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            String scaleTitle = str(m.get("scaleTitle"));
            if (scaleTitle.isEmpty()) {
                continue;
            }
            result.add(new AssessmentBrief(
                    scaleTitle,
                    intOrNull(m.get("score")),
                    intOrNull(m.get("maxScore")),
                    str(m.get("levelName")),
                    Boolean.TRUE.equals(m.get("riskFlag")),
                    formatDate(m.get("createdAt"))));
        }
        return result;
    }

    /**
     * 把逐日序列压缩成统计摘要。
     * 原始 series 是 N 个 {date, score, mood} 对象，大部分天为 null，直接喂模型既费 token 又容易被念成流水账。
     */
    @SuppressWarnings("unchecked")
    private EmotionTrendBrief summarizeTrend(Map<String, Object> trend, int days) {
        Object seriesObj = trend == null ? null : trend.get("series");
        List<?> series = seriesObj instanceof List<?> l ? l : List.of();

        int checkinDays = 0;
        int scoreSum = 0;
        Map<String, Integer> moodCount = new HashMap<>();
        List<String> recent = new ArrayList<>();

        int total = series.size();
        int recentFrom = Math.max(0, total - RECENT_DAYS);

        for (int i = 0; i < total; i++) {
            Object o = series.get(i);
            if (!(o instanceof Map<?, ?> point)) {
                continue;
            }
            String date = str(point.get("date"));
            Object scoreObj = point.get("score");
            String moodCode = str(point.get("mood"));
            boolean hasCheckin = scoreObj != null;

            if (hasCheckin) {
                checkinDays++;
                scoreSum += intOrNull(scoreObj) == null ? 0 : intOrNull(scoreObj);
                if (!moodCode.isEmpty()) {
                    moodCount.merge(moodCode, 1, Integer::sum);
                }
            }
            if (i >= recentFrom) {
                String shortDate = date.length() >= 10 ? date.substring(5) : date;
                recent.add(hasCheckin
                        ? shortDate + ":" + scoreObj + "(" + moodLabel(moodCode) + ")"
                        : shortDate + ":未打卡");
            }
        }

        double avg = checkinDays == 0 ? 0 : Math.round(scoreSum * 10.0 / checkinDays) / 10.0;
        String mainMood = moodCount.entrySet().stream()
                .max(Comparator.comparingInt(Map.Entry::getValue))
                .map(e -> moodLabel(e.getKey()))
                .orElse("暂无记录");

        return new EmotionTrendBrief(days, checkinDays, avg, mainMood, String.join("，", recent), "");
    }

    private String moodLabel(String code) {
        if (code == null || code.isEmpty()) {
            return "未知";
        }
        return MOOD_LABELS.getOrDefault(code, code);
    }

    private String formatDate(Object v) {
        if (v instanceof LocalDateTime dt) {
            return dt.format(DATE_FMT);
        }
        if (v instanceof java.time.LocalDate d) {
            return d.format(DATE_FMT);
        }
        return str(v);
    }

    private String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private Integer intOrNull(Object v) {
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /** 供单元测试注入 mock，避免依赖 Spring 容器 */
    void setServices(KnowledgeService knowledgeService,
                     AssessmentService assessmentService,
                     EmotionService emotionService) {
        this.knowledgeService = knowledgeService;
        this.assessmentService = assessmentService;
        this.emotionService = emotionService;
    }

    /** 供单元测试直接构造 ToolContext */
    static ToolContext contextOf(String key, Object value) {
        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put(key, value);
        return new ToolContext(ctx);
    }
}
