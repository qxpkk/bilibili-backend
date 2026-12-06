package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户关注关系 user_follow */
@Data
@TableName("user_follow")
public class UserFollowEntity {

    @TableId(value = "follow_id", type = IdType.AUTO)
    private Long followId;

    /** 关注者 */
    private Long followerId;

    /** 被关注者 */
    private Long followingId;

    private LocalDateTime createTime;
}
