package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 视频标签 video_tag */
@Data
@TableName("video_tag")
public class VideoTagEntity {

    @TableId(value = "tag_id", type = IdType.AUTO)
    private Long tagId;

    private Long videoId;
    private String tagName;
}
