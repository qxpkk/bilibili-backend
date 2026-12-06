package com.bilibili.backend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bilibili.backend.entity.VideoEntity;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 视频 Mapper，包含关键词搜索分页与播放量更新 */
public interface VideoMapper extends BaseMapper<VideoEntity> {

    /**
     * 列表搜索：关键词（标题 / 简介 / UP 主昵称 / 标签），按发布时间倒序。
     *
     * <p>ES 不可用时视频列表会降级到这条 SQL，
     * 所以必须把标签也纳入匹配范围，
     * 否则点击详情页标签（如“科普”）搜索会得到 0 条结果。</p>
     */
    @Select("""
        <script>
        SELECT v.*
        FROM videos v
        LEFT JOIN users u ON u.user_id = v.user_id
        WHERE v.status = 1
        <if test="keyword != null and keyword != ''">
          AND (v.title LIKE CONCAT('%', #{keyword}, '%')
               OR v.description LIKE CONCAT('%', #{keyword}, '%')
               OR u.nickname LIKE CONCAT('%', #{keyword}, '%')
               OR EXISTS (SELECT 1 FROM video_tag t
                          WHERE t.video_id = v.video_id
                            AND t.tag_name LIKE CONCAT('%', #{keyword}, '%')))
        </if>
        ORDER BY v.publish_time DESC, v.video_id DESC
        </script>
        """)
    IPage<VideoEntity> searchPage(
            Page<VideoEntity> page,
            @Param("keyword") String keyword);

    @Update("UPDATE videos SET plays = plays + #{delta} WHERE video_id = #{videoId}")
    void incrementPlays(@Param("videoId") Long videoId, @Param("delta") Long delta);
}
