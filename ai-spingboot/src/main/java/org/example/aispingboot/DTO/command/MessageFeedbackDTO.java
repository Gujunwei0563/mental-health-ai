package org.example.aispingboot.DTO.command;

import lombok.Data;

// 消息反馈请求
@Data
public class MessageFeedbackDTO {
    // 反馈：up 点赞 / down 点踩 / null 取消
    private String feedback;
}
