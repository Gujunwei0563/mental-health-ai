package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

// 测评题目实体类
@Data
@TableName("assessment_question")
public class AssessmentQuestion {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("scale_id")
    private Long scaleId;

    @TableField("question_text")
    private String questionText;

    @TableField("sort_order")
    private Integer sortOrder;

    // 选项JSON [{option,label,score}]
    private String options;
}
