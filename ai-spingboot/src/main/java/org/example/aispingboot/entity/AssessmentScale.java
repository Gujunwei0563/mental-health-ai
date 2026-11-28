package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

// 测评量表实体类
@Data
@TableName("assessment_scale")
public class AssessmentScale {
    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String title;

    private String brief;

    private String instruction;

    private String cover;

    @TableField("category_id")
    private Long categoryId;

    // 预计用时(分钟)
    private Integer duration;

    @TableField("question_count")
    private Integer questionCount;

    @TableField("take_count")
    private Integer takeCount;

    private Integer status;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
