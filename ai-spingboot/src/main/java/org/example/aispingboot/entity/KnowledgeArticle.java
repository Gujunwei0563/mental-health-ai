package org.example.aispingboot.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

// 知识文章实体类
@Data
@TableName("knowledge_article")
public class KnowledgeArticle {
    // 文章ID（UUID字符串）
    @TableId
    private String id;

    @TableField("category_id")
    private Long categoryId;

    private String title;

    private String summary;

    // 正文内容
    private String content;

    @TableField("cover_image")
    private String coverImage;

    // 标签，逗号分隔
    private String tags;

    @TableField("author_id")
    private Long authorId;

    @TableField("read_count")
    private Integer readCount;

    private Integer status;

    @TableField("published_at")
    private LocalDateTime publishedAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
