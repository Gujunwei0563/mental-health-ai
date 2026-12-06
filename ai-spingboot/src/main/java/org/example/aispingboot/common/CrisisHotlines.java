package org.example.aispingboot.common;

import java.util.List;
import java.util.Map;

/**
 * 心理援助热线（单一数据源）。
 * <p>
 * 危机热线属于安全关键信息，CrisisController 接口与 AI 工具 {@code get_crisis_hotlines}
 * 必须共用同一份数据，避免两处维护导致号码漂移。
 */
public final class CrisisHotlines {

    private CrisisHotlines() {
    }

    /** 全国及地区心理援助热线 */
    public static final List<Map<String, String>> HOTLINES = List.of(
            Map.of("label", "全国统一心理援助热线", "phone", "12356"),
            Map.of("label", "希望24热线", "phone", "400-161-9995"),
            Map.of("label", "教育部华中师大心理热线", "phone", "4009678920"),
            Map.of("label", "北京心理危机干预中心", "phone", "010-82951332"));

    /**
     * 供 AI 工具使用的自然语言版本。
     * 直接给模型可读的文本，避免模型把结构化数据原样念出来。
     */
    public static String asText() {
        StringBuilder sb = new StringBuilder("以下是国内可用的心理援助热线，用户可以直接拨打：");
        for (Map<String, String> h : HOTLINES) {
            sb.append("\n- ").append(h.get("label")).append("：").append(h.get("phone"));
        }
        sb.append("\n请把这些号码原样告诉用户，不要改写或省略。");
        return sb.toString();
    }
}
