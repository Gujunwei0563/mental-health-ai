package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

// 测评记录实体类
@Data
@TableName("assessment_record")
public class AssessmentRecord {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("scale_id")
    private Long scaleId;

    // 作答JSON
    private String answers;

    private Integer score;

    @TableField("max_score")
    private Integer maxScore;

    private String level;

    @TableField("level_name")
    private String levelName;

    private String advice;

    @TableField("risk_flag")
    private Integer riskFlag;

    @TableField("risk_message")
    private String riskMessage;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
