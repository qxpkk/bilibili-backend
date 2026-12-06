package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 观看历史 user_video_history（同一用户+视频仅保留一条，重复观看更新时间） */
@Data
@TableName("user_video_history")
public class HistoryEntity {

    @TableId(value = "history_id", type = IdType.AUTO)
    private Long historyId;

    private Long userId;
    private Long videoId;
    private LocalDateTime watchTime;
}
