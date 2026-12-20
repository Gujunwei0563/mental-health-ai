package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

// 情绪打卡请求
@Data
public class EmotionCheckinCommandDTO {
    @NotBlank(message = "情绪不能为空")
    @Pattern(regexp = "^(happy|calm|anxious|sad|angry|tired)$", message = "情绪编码无效")
    private String mood;

    @NotNull(message = "能量水平不能为空")
    @Min(value = 1, message = "能量水平最低1分")
    @Max(value = 5, message = "能量水平最高5分")
    private Integer score;

    @Size(max = 10, message = "标签最多选择10个")
    private List<@Size(max = 20, message = "单个标签不能超过20个字符") String> tags;

    @Size(max = 500, message = "笔记不能超过500字")
    private String note;

    // 打卡日期 yyyy-MM-dd
    @NotBlank(message = "日期不能为空")
    private String date;
}
