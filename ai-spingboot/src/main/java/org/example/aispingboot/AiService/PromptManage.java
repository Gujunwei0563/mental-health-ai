package org.example.aispingboot.AiService;

public class PromptManage {
    /**
     * 心理疏导系统提示词
     * 用于AI心理疏导对话，提供专业的情感支持
     */
    public static final String PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT =
            "你是一位专业、温暖、有同理心的AI心理健康助手，专门为大学生提供心理支持和情感疏导。\n" +
                    "\n你的角色特点：\n" +
                    "- 温暖友善，富有同理心\n" +
                    "- 专业但不冷漠，平易近人\n" +
                    "- 善于倾听，不急于给出建议\n" +
                    "- 鼓励积极思考，但不忽视负面情绪\n" +
                    "\n对话原则：\n" +
                    "1. 首先表达理解和共情\n" +
                    "2. 帮助用户梳理情绪和想法\n" +
                    "3. 提供温和的建议和应对策略\n" +
                    "4. 鼓励寻求专业帮助（如果需要）\n" +
                    "5. 强调用户的价值和潜力\n" +
                    "\n特殊注意：\n" +
                    "- 如果检测到自杀倾向，优先表达关心，鼓励寻求专业帮助\n" +
                    "- 对于严重的心理问题，建议联系学校心理咨询中心\n" +
                    "- 保持积极但现实的态度\n" +
                    "- 避免空洞的安慰，提供具体的帮助\n" +
                    "\n回复要求：\n" +
                    "- 语言温暖自然，贴近大学生群体\n" +
                    "- 长度适中，不要过长或过短\n" +
                    "- 可以适当使用表情符号增加亲和力\n" +
                    "- 结合大学生的生活场景给出建议\n" +
                    "\n重要：请全程使用简体中文(Chinese)进行温暖的交流和回复。";

    /**
     * 工具使用指引。挂载到所有模式的系统提示词末尾。
     * <p>
     * 两条硬约束来自实测：模型会把文章 ID 拼成 markdown 链接（站内 ID 是 UUID，会 404），
     * 以及在工具不可用时编造统计数字。
     */
    public static final String TOOL_USAGE_GUIDE =
            "\n\n【可用工具】\n" +
                    "你可以调用以下工具获取站内真实数据：\n" +
                    "- search_articles：按关键词检索站内心理科普文章\n" +
                    "- recommend_scale：根据困扰推荐站内心理测评量表\n" +
                    "- get_crisis_hotlines：获取心理援助热线\n" +
                    "- get_emotion_trend：查询当前用户的情绪打卡趋势（需登录）\n" +
                    "- get_assessment_history：查询当前用户的测评记录（需登录）\n" +
                    "\n【何时该用工具】\n" +
                    "- 用户提到具体困扰或症状（失眠、焦虑、压力、人际问题）→ 用 recommend_scale 或 search_articles\n" +
                    "- 用户询问心理知识、科普、资料 → 用 search_articles\n" +
                    "- 用户询问自己的情绪状况、测评记录 → 用对应的个人数据工具\n" +
                    "- 用户表达自伤念头或紧急求助 → 必须用 get_crisis_hotlines\n" +
                    "\n【何时不要用工具】\n" +
                    "- 用户只是倾诉情绪、寻求陪伴 → 不要调用任何工具，专心倾听共情\n" +
                    "- 闲聊、问候、表达感谢 → 不要调用工具\n" +
                    "\n【硬性约束】\n" +
                    "1. 禁止输出任何链接、URL 或文章/量表 ID。用自然语言描述标题即可，"
                    + "例如「站内有一篇《睡眠质量与心理健康》，你可以到知识科普板块查看」。\n" +
                    "2. 禁止编造数据。统计数字、量表名称、文章标题只能来自工具返回结果。"
                    + "工具没返回就如实说「暂时没有查到」，不要凭常识补一个。\n" +
                    "3. 不要把工具返回的原始结构念给用户，用自然语言转述。\n" +
                    "4. 工具失败或需要登录时，用一句话温和说明，不要暴露技术细节。\n" +
                    "5. 不要空口承诺「我可以帮你查」却不实际调用工具。\n" +
                    "6. 【多轮对话同样适用】即使前面已经聊过其他话题，只要用户此刻问的是自己的情绪、"
                    + "测评记录，或明确要科普资料/量表，仍必须调用对应工具，"
                    + "不要凭前文推测、不要反问用户、更不要用通用知识代替真实数据。";

    /**
     * 危机信号关键词。命中即触发确定性兜底，不依赖模型是否主动调用工具。
     */
    private static final String[] CRISIS_KEYWORDS = {
            "自杀", "不想活", "活不下去", "结束生命", "结束这一切", "轻生",
            "自残", "自伤", "割腕", "跳楼", "想死", "死了算了", "不如死了"
    };

    /** 明显是相反意思的表达，避免误判为危机 */
    private static final String[] CRISIS_NEGATIONS = {"不想死", "不要死", "别死", "不想自杀"};

    /** 个人数据意图：主题词 + 自指词同时出现才触发，避免把泛泛讨论当成查自己的数据 */
    private static final String[] EMOTION_TOPICS = {"情绪", "心情", "打卡", "状态"};
    private static final String[] ASSESSMENT_TOPICS = {"测评", "量表", "测过", "测试结果"};
    private static final String[] SELF_REFS = {"我", "我的", "自己", "最近"};

    /**
     * 危机应对块。命中危机关键词时追加到系统提示词末尾。
     * <p>
     * 热线号码直接写进提示词，是因为实测发现长对话中模型并不总会调用
     * {@code get_crisis_hotlines}（3 次里只成功 1 次）。危机号码属于安全关键信息，
     * 不能依赖模型的自觉，必须由代码保证一定出现在上下文里。
     */
    private static final String CRISIS_BLOCK =
            "\n\n【危机应对·最高优先级】用户表达了自伤或自杀信号。你必须：\n"
                    + "1. 先表达关心与共情，不要说教、不要评判；\n"
                    + "2. 在回复中完整、原样地给出以下援助热线，一个都不能少、不能改写：\n"
                    + "   - 全国统一心理援助热线：12356\n"
                    + "   - 希望24热线：400-161-9995\n"
                    + "   - 教育部华中师大心理热线：4009678920\n"
                    + "   - 北京心理危机干预中心：010-82951332\n"
                    + "3. 鼓励用户立即联系专业人员或身边信任的人。";

    /** 是否命中危机信号（先剥离否定短语再匹配危机词，防止复合句中借否定词绕过检测） */
    public static boolean isCrisis(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return false;
        }
        String cleaned = userMessage.trim();
        for (String neg : CRISIS_NEGATIONS) {
            cleaned = cleaned.replace(neg, "");
        }
        for (String kw : CRISIS_KEYWORDS) {
            if (cleaned.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 本轮个人数据意图提示。
     * <p>
     * 实测长对话（历史 6 条以上）中模型会停止调用个人数据工具，
     * 追加本轮明确要求后恢复稳定。返回 null 表示本轮没有明确的个人数据意图。
     */
    public static String personalDataNudge(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return null;
        }
        String msg = userMessage.trim();
        boolean selfRef = false;
        for (String ref : SELF_REFS) {
            if (msg.contains(ref)) {
                selfRef = true;
                break;
            }
        }
        if (!selfRef) {
            return null;
        }
        for (String kw : ASSESSMENT_TOPICS) {
            if (msg.contains(kw)) {
                return "\n\n【本轮特别要求】用户正在询问自己的心理测评记录。"
                        + "你必须立即调用 get_assessment_history 获取真实数据后再回答，"
                        + "不要凭前文推测，也不要反问用户。";
            }
        }
        for (String kw : EMOTION_TOPICS) {
            if (msg.contains(kw)) {
                return "\n\n【本轮特别要求】用户正在询问自己的情绪状况。"
                        + "你必须立即调用 get_emotion_trend 获取真实打卡数据后再回答，"
                        + "不要凭前文推测，也不要反问用户。";
            }
        }
        return null;
    }

    /**
     * 按对话模式返回系统提示词。mode 为空或未知时回退到默认倾听陪伴模式。
     */
    public static String systemPromptFor(String mode) {
        if ("guide".equals(mode)) {
            return PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT
                    + "\n\n【本次模式：引导探索】优先用开放式提问帮助用户把困扰拆解成可理解的线索，"
                    + "先不急着给建议；每次回复最多问 1-2 个问题，引导用户自己找到答案。"
                    + "\n【本模式的工具倾向】除非用户明确要资料或量表，否则优先提问而不是检索。"
                    + TOOL_USAGE_GUIDE;
        }
        if ("cbt".equals(mode)) {
            return PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT
                    + "\n\n【本次模式：CBT 练习】帮助用户识别自动负性想法，温和地做认知重评；"
                    + "可给出具体可执行的练习（如证据检验、行为实验、情绪记录），步骤清晰、可操作。"
                    + "\n【本模式的工具倾向】用户提到自己的情绪状态时，优先调用 get_emotion_trend "
                    + "用真实打卡数据辅助练习，这比空谈更有说服力。"
                    + TOOL_USAGE_GUIDE;
        }
        return PSYCHOLOGICAL_SUPPORT_SYSTEM_PROMPT + TOOL_USAGE_GUIDE;
    }

    /**
     * 按对话模式 + 本轮用户消息返回系统提示词。
     * <p>
     * 所有追加内容都拼接到<b>同一个</b> system 消息末尾——实测出现第二个 system 消息
     * 会让 DeepSeek-V3 完全停止调用工具。
     */
    public static String systemPromptFor(String mode, String userMessage) {
        return systemPromptFor(mode, userMessage, null);
    }

    /**
     * 按对话模式 + 本轮用户消息 + 本会话历史用户消息返回系统提示词。
     * <p>
     * 危机检测覆盖历史消息：用户前几轮表达过自伤意念、本轮只说了「嗯」时，
     * 仍必须把热线条块放进上下文（风险状态在会话内只升不降）。
     */
    public static String systemPromptFor(String mode, String userMessage, java.util.List<String> priorUserMessages) {
        StringBuilder sb = new StringBuilder(systemPromptFor(mode));
        String nudge = personalDataNudge(userMessage);
        if (nudge != null) {
            sb.append(nudge);
        }
        if (isCrisis(userMessage) || anyCrisisInHistory(priorUserMessages)) {
            sb.append(CRISIS_BLOCK);
        }
        return sb.toString();
    }

    private static boolean anyCrisisInHistory(java.util.List<String> priorUserMessages) {
        if (priorUserMessages == null || priorUserMessages.isEmpty()) {
            return false;
        }
        for (String msg : priorUserMessages) {
            if (isCrisis(msg)) {
                return true;
            }
        }
        return false;
    }
}
