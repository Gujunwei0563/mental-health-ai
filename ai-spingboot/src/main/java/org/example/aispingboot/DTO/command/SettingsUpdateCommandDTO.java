package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.Size;
import lombok.Data;

// 用户偏好设置更新请求
@Data
public class SettingsUpdateCommandDTO {
    @Size(max = 20, message = "主题不能超过20个字符")
    private String theme;

    @Size(max = 10, message = "提醒时间格式为HH:mm")
    private String reminderTime;

    private Boolean reminderEnabled;

    private Boolean crisisAutoDetect;

    private Boolean shareForResearch;

    private Boolean memoryEnabled;
}
