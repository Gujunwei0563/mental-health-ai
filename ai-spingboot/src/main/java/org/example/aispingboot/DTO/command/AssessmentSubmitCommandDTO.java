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
    private List<Answer> answers;

    @Data
    public static class Answer {
        @NotNull(message = "题目ID不能为空")
        private Long itemId;

        @NotNull(message = "选项不能为空")
        private Integer option;

        @NotNull(message = "分数不能为空")
        private Integer score;
    }
}
