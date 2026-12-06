package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 视频交互 video_interaction：like / coin / favorite 三类共用。
 */
@Data
@TableName("video_interaction")
public class VideoInteractionEntity {

    @TableId(value = "interaction_id", type = IdType.AUTO)
    private Long interactionId;

    private Long videoId;
    private Long userId;

    /** like | coin | favorite */
    private String interactionType;

    private LocalDateTime createTime;
}
