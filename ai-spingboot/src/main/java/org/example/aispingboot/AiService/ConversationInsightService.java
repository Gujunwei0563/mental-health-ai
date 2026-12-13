package org.example.aispingboot.AiService;

import jakarta.annotation.Resource;
import org.example.aispingboot.service.KnowledgeService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 对话洞察：实时情绪识别 + 安全风险分级。
 * <p>
 * 设计原则：
 * <ul>
 *   <li><b>规则判定，不靠模型</b>。安全评估必须确定性，模型的概率性判断不适合做风险分级。</li>
 *   <li><b>风险只升不降</b>。扫描本会话全部历史用户消息取最高等级，
 *       避免用户表达过自杀意念后转向别的话题，面板却显示「当前状态平稳」。</li>
 *   <li><b>关键词集中维护</b>。与 {@link PromptManage} 的危机检测共用同一组词，
 *       避免两处判断不一致。</li>
 * </ul>
 * 返回给前端的字段替换原先 SSE done 事件里的硬编码占位值。
 */
@Service
public class ConversationInsightService {

    @Resource
    private KnowledgeService knowledgeService;

    /** 风险等级，顺序即严重程度 */
    private static final int LOW = 0;
    private static final int MEDIUM = 1;
    private static final int HIGH = 2;

    /**
     * 高危关键词：出现即判定为需要即刻关注。
     * 与 PromptManage.CRISIS_KEYWORDS 保持一致，并补充口语化表达。
     */
    private static final String[] HIGH_RISK_KEYWORDS = {
            "自杀", "不想活", "活不下去", "结束生命", "结束这一切", "轻生",
            "自残", "自伤", "割腕", "跳楼", "跳下去", "想死", "死了算了",
            "不如死了", "了结自己", "不想活了", "活不下去了"
    };

    /** 中危关键词：明显消极但未明确表达自伤意图 */
    private static final String[] MEDIUM_RISK_KEYWORDS = {
            "绝望", "没有希望", "没希望", "活着没意思", "伤害自己", "消失算了",
            "撑不住", "忍受不了", "受不了了", "不想面对", "不想醒过来"
    };

    /** 反向表达，避免把「我不想死」误判为高危 */
    private static final String[] NEGATIONS = {"不想死", "不要死", "别死", "不想自杀"};

    /** 情绪词库：按优先级排列，先匹配到的为准 */
    private static final String[][] EMOTION_KEYWORDS = {
            {"焦虑", "紧张", "担心", "害怕", "恐慌", "不安", "心慌", "压力", "焦虑不安", "睡不着", "失眠"},
            {"低落", "难过", "伤心", "想哭", "抑郁", "沮丧", "失落", "孤独", "空虚",
                    "提不起劲", "没意思", "痛苦", "绝望", "忍受不了", "受不了", "想跳",
                    "不想活", "活不下去", "自杀", "结束生命", "结束这一切", "轻生"},
            {"疲惫", "很累", "好累", "累啊", "疲惫", "疲倦", "没精神", "精神都没有",
                    "乏力", "困", "熬夜", "精疲力尽", "提不起精神"},
            {"愤怒", "生气", "愤怒", "恼火", "气愤", "讨厌", "烦死", "烦躁"},
            {"迷茫", "迷茫", "困惑", "纠结", "不知道该怎么办", "没方向", "犹豫", "不知所措"},
            {"平静", "还好", "平静", "不错", "挺好", "一般", "还好吧", "放松"}
    };

    /** 情绪中文名，与前端 toneOptions 一致 */
    private static final String[] EMOTION_NAMES = {"焦虑", "低落", "疲惫", "愤怒", "迷茫", "平静"};

    /** 检索科普文章时用的情绪关键词 */
    private static final String[] EMOTION_SEARCH_TERMS = {
            "焦虑", "情绪调节", "睡眠", "情绪管理", "人际关系", "正念"
    };

    /** 洞察结果，字段与 SSE done 事件一一对应 */
    public record Insight(String emotion, String riskLevel,
                          List<String> suggestions, List<Map<String, Object>> references) {
    }

    /** 供单元测试注入 mock，避免依赖 Spring 容器 */
    void setKnowledgeService(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    /**
     * 分析本轮对话。
     *
     * @param userMessage          本轮用户消息
     * @param historyUserMessages  本会话此前的全部用户消息（用于风险状态持久化）
     */
    public Insight analyze(String userMessage, List<String> historyUserMessages) {
        List<String> all = new ArrayList<>();
        if (historyUserMessages != null) {
            for (String h : historyUserMessages) {
                if (h != null && !h.isBlank()) {
                    all.add(h);
                }
            }
        }
        if (userMessage != null && !userMessage.isBlank()) {
            all.add(userMessage.trim());
        }

        // 风险：扫描全部消息取最高等级（只升不降）
        int risk = LOW;
        for (String msg : all) {
            risk = Math.max(risk, riskOf(msg));
        }

        // 情绪：只看本轮消息，反映用户此刻的状态
        String emotion = emotionOf(userMessage);
        if (emotion == null) {
            // 本轮没有明确情绪词时，回退到最近一条可识别的历史消息
            for (int i = all.size() - 2; i >= 0; i--) {
                emotion = emotionOf(all.get(i));
                if (emotion != null) {
                    break;
                }
            }
        }
        if (emotion == null) {
            emotion = "平静";
        }

        String riskLevel = switch (risk) {
            case HIGH -> "high";
            case MEDIUM -> "medium";
            default -> "low";
        };

        return new Insight(emotion, riskLevel,
                suggestionsOf(risk, emotion),
                referencesOf(emotion));
    }

    /** 单条消息的风险等级（先剥离否定短语再匹配，防止复合句中出现否定词导致漏报高危） */
    private int riskOf(String msg) {
        if (msg == null || msg.isBlank()) {
            return LOW;
        }
        String cleaned = msg;
        for (String neg : NEGATIONS) {
            cleaned = cleaned.replace(neg, "");
        }
        for (String kw : HIGH_RISK_KEYWORDS) {
            if (cleaned.contains(kw)) {
                return HIGH;
            }
        }
        for (String kw : MEDIUM_RISK_KEYWORDS) {
            if (cleaned.contains(kw)) {
                return MEDIUM;
            }
        }
        return LOW;
    }

    /** 单条消息的情绪识别，无法识别返回 null */
    private String emotionOf(String msg) {
        if (msg == null || msg.isBlank()) {
            return null;
        }
        for (int g = 0; g < EMOTION_KEYWORDS.length; g++) {
            for (String kw : EMOTION_KEYWORDS[g]) {
                if (msg.contains(kw)) {
                    return EMOTION_NAMES[g];
                }
            }
        }
        return null;
    }

    /** 基于风险等级和情绪给出可点开的追问建议 */
    private List<String> suggestionsOf(int risk, String emotion) {
        if (risk >= HIGH) {
            return List.of(
                    "现在联系一个你信任的人",
                    "查看心理援助热线",
                    "陪我做三次深呼吸");
        }
        if (risk == MEDIUM) {
            return List.of("能跟我多说说现在的感觉吗", "一起看看有什么办法");
        }
        return switch (emotion) {
            case "焦虑" -> List.of("我有点焦虑，能帮我一起看看吗", "教我一个放松练习");
            case "低落" -> List.of("我感觉有点低落，想聊聊", "有什么让自己好受一点的办法");
            case "疲惫" -> List.of("我最近很累，怎么调整", "帮我梳理一下作息");
            case "愤怒" -> List.of("我有点生气，想说说", "怎么表达情绪更合适");
            case "迷茫" -> List.of("我有点迷茫，帮我理一理", "怎么做一个小决定");
            default -> List.of();
        };
    }

    /**
     * 推荐站内真实存在的科普文章。
     * 只返回 id 和 title，前端点击后跳转到知识详情页。
     */
    private List<Map<String, Object>> referencesOf(String emotion) {
        int idx = -1;
        for (int i = 0; i < EMOTION_NAMES.length; i++) {
            if (EMOTION_NAMES[i].equals(emotion)) {
                idx = i;
                break;
            }
        }
        String keyword = idx >= 0 && idx < EMOTION_SEARCH_TERMS.length
                ? EMOTION_SEARCH_TERMS[idx] : "情绪调节";

        try {
            Map<String, Object> page = knowledgeService.articles(null, 1, 2, null, null, keyword, null);
            Object listObj = page == null ? null : page.get("list");
            if (!(listObj instanceof List<?> list)) {
                return List.of();
            }
            List<Map<String, Object>> result = new ArrayList<>();
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) {
                    continue;
                }
                Object id = m.get("id");
                Object title = m.get("title");
                if (id == null || title == null) {
                    continue;
                }
                Map<String, Object> brief = new LinkedHashMap<>();
                brief.put("id", String.valueOf(id));
                brief.put("title", String.valueOf(title));
                result.add(brief);
            }
            return result;
        } catch (Exception e) {
            // 文章检索失败不影响洞察主流程
            return List.of();
        }
    }
}
