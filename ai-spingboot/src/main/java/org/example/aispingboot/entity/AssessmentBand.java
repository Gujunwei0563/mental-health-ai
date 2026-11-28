package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

// 测评评分区间实体类
@Data
@TableName("assessment_band")
public class AssessmentBand {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("scale_id")
    private Long scaleId;

    // 等级编码 normal/mild/moderate/moderately-severe/severe
    private String level;

    private String name;

    @TableField("min_score")
    private Integer minScore;

    @TableField("max_score")
    private Integer maxScore;

    // 建议(Markdown)
    private String advice;

    @TableField("risk_flag")
    private Integer riskFlag;

    @TableField("risk_message")
    private String riskMessage;

    @TableField("sort_order")
    private Integer sortOrder;
}
