package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.elasticsearch.annotations.Document;
import org.springframework.data.elasticsearch.annotations.Field;
import org.springframework.data.elasticsearch.annotations.FieldType;

import java.time.LocalDateTime;

/** 视频表 videos（同时作为 ES 文档） */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("videos")
@Document(indexName = "video")
public class VideoEntity {

    /** MySQL 主键 + ES 文档 _id */
    @TableId(value = "video_id", type = IdType.AUTO)
    @Id
    private Long videoId;

    /** 作者 users.user_id，精确匹配用 */
    @Field(type = FieldType.Long)
    private Long userId;

    /** 标题：分词 + 高亮核心字段 */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String title;

    /** 封面；为空时由 CoverUtil 生成占位图。不分词，仅存储返回 */
    @Field(type = FieldType.Keyword, index = false)
    private String cover;

    /** 视频地址：不分词不索引 */
    @Field(type = FieldType.Keyword, index = false)
    private String videoUrl;

    /** 时长（秒），用于筛选 */
    @Field(type = FieldType.Integer)
    private Integer duration;

    /** 播放量：用于排序 */
    @Field(type = FieldType.Long)
    private Long plays;

    /** 点赞数：用于排序 */
    @Field(type = FieldType.Long)
    private Long likesCount;

    /** 投币数 */
    @Field(type = FieldType.Long)
    private Long coinsCount;

    /** 收藏数 */
    @Field(type = FieldType.Long)
    private Long favoritesCount;

    /** 分享数 */
    @Field(type = FieldType.Long)
    private Long sharesCount;

    /** 弹幕数 */
    @Field(type = FieldType.Long)
    private Long danmakuCount;

    /** 简介：分词 */
    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String description;

    /** 发布时间：用于排序/筛选 */
    @Field(type = FieldType.Date, format = {}, pattern = "uuuu-MM-dd HH:mm:ss||uuuu-MM-dd'T'HH:mm:ss")
    private LocalDateTime publishTime;

    /** 1 上架 / 0 下架，用于过滤 */
    @Field(type = FieldType.Integer)
    private Integer status;
}