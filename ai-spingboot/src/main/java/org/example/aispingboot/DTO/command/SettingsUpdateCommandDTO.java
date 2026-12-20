package org.example.aispingboot.DTO.command;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

// 用户偏好设置更新请求
@Data
public class SettingsUpdateCommandDTO {
    @Size(max = 20, message = "主题不能超过20个字符")
    private String theme;

    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "提醒时间格式为HH:mm")
    private String reminderTime;

    private Boolean reminderEnabled;

    private Boolean crisisAutoDetect;

    private Boolean shareForResearch;

    private Boolean memoryEnabled;
}
