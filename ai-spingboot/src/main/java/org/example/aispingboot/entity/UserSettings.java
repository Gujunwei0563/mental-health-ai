package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

// 用户偏好设置实体类
@Data
@TableName("user_settings")
public class UserSettings {
    @TableId(type = IdType.INPUT)
    @TableField("user_id")
    private Long userId;

    // 主题 light/dark/system
    private String theme;

    // 提醒时间 HH:mm
    @TableField("reminder_time")
    private String reminderTime;

    // 打卡提醒开关
    @TableField("reminder_enabled")
    private Integer reminderEnabled;

    // 危机语句自动识别
    @TableField("crisis_auto_detect")
    private Integer crisisAutoDetect;

    // 匿名用于科研
    @TableField("share_for_research")
    private Integer shareForResearch;

    // 长期记忆开关
    @TableField("memory_enabled")
    private Integer memoryEnabled;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
