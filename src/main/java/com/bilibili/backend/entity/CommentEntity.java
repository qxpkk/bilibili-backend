package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 评论 comments（parent_id=0 表示一级评论） */
@Data
@TableName("comments")
public class CommentEntity {

    @TableId(value = "comment_id", type = IdType.AUTO)
    private Long commentId;

    private Long videoId;
    private Long userId;
    private Long parentId;
    private String content;
    private Integer likes;
    private Integer status;
    private LocalDateTime createTime;
}
