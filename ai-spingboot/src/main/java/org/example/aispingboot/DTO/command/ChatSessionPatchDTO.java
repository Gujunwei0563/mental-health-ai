package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.Size;
import lombok.Data;

// 会话更新请求（重命名/置顶）
@Data
public class ChatSessionPatchDTO {
    @Size(max = 200, message = "会话标题不能超过200个字符")
    private String title;

    private Boolean pinned;
}
