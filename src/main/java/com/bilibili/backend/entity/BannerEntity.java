package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 首页轮播 banners */
@Data
@TableName("banners")
public class BannerEntity {

    @TableId(value = "banner_id", type = IdType.AUTO)
    private Long bannerId;

    private String title;
    private String subtitle;
    private String tag;
    private String gradientStart;
    private String gradientEnd;
    private String url;
    private Integer sortOrder;
    private Integer enabled;
}
