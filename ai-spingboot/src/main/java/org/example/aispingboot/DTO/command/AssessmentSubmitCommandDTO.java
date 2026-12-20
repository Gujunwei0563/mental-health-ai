package org.example.aispingboot.DTO.command;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

// 测评提交请求
@Data
public class AssessmentSubmitCommandDTO {
    @Valid
    @NotEmpty(message = "作答不能为空")
    private List<@NotNull(message = "作答项不能为空") Answer> answers;

    @Data
    public static class Answer {
        @NotNull(message = "题目ID不能为空")
        private Long itemId;

        @NotNull(message = "选项不能为空")
        private Integer option;

        // 保留可选兼容字段：服务端一律按数据库题库重新计分，不信任客户端分数
        private Integer score;
    }
}
