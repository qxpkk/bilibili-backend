package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 用户表 users */
@Data
@TableName("users")
public class UserEntity {

    @TableId(value = "user_id", type = IdType.AUTO)
    private Long userId;

    /** 登录名（演示 qxp） */
    private String username;

    private String phone;

    /** PasswordUtil.hash 生成的 SHA-256 摘要 */
    private String passwordHash;

    /** 展示昵称 */
    private String nickname;

    /** 头像；为空时由 AvatarUtil 生成占位图 */
    private String avatar;

    private Integer level;
    private String signature;
    private String intro;
    private String bannerStart;
    private String bannerEnd;

    /** 冗余统计字段，随关注/点赞操作更新 */
    private Integer followsCount;
    private Integer fansCount;
    private Long likesCount;

    private LocalDateTime registerTime;
    private String city;
}
