package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 游客 AI 对话请求：游客无 token，用客户端生成的 guestId 做限流与记忆隔离。
 */
@Data
public class GuestChatDTO {
    @NotBlank(message = "guestId不能为空")
    @Size(max = 128, message = "guestId长度不能超过128")
    private String guestId;

    @NotBlank(message = "消息不能为空")
    @Size(max = 2000, message = "消息长度不能超过2000个字符")
    private String userMessage;

    /** 对话模式：supportive / guide / cbt，空值回退默认 */
    private String mode;
}
