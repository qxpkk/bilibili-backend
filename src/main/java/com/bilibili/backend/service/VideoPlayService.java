package com.bilibili.backend.service;

import com.bilibili.backend.entity.VideoEntity;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 播放相关 Redis 服务：
 * 播放量增量入队、热点排行记录、热点视频缓存读写。
 * 播放量由 PlayCountSyncTask 定时回写 MySQL。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoPlayService {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /** 播放量增量 Hash：videoId -> 增量 */
    private static final String PLAY_COUNT_KEY = "video:play:count";
    /** 一小时热点排行 ZSet：videoId -> 最近播放时间戳 */
    private static final String HOT_RANKING_KEY = "video:hot:ranking";
    /** 热点视频详情缓存 Hash：videoId -> JSON */
    private static final String HOT_CACHE_KEY = "video:hot:cache";


    /** 记录一次播放：播放量 +1，并刷新该视频热点排行时间 */
    public void recordPlay(Long videoId) {
        if (videoId == null) return;
        try {
            redisTemplate.opsForHash().increment(PLAY_COUNT_KEY, videoId.toString(), 1);
            redisTemplate.opsForZSet().add(
                    HOT_RANKING_KEY, videoId.toString(), System.currentTimeMillis());
        } catch (Exception e) {
            // Redis 不可用时只记录日志，播放本身不受影响
            log.warn("播放量记录失败，Redis 不可用: videoId={}", videoId, e);
        }
    }

    /** 把视频写入热点缓存 */
    public void cacheHotVideo(VideoEntity video) {
        try {
            String json = objectMapper.writeValueAsString(video);
            redisTemplate.opsForHash().put(HOT_CACHE_KEY, video.getVideoId().toString(), json);
            // 缓存整体 1 小时过期
            redisTemplate.expire(HOT_CACHE_KEY, Duration.ofHours(1));
        } catch (JsonProcessingException e) {
            log.warn("热点缓存写入失败: videoId={}", video.getVideoId(), e);
        }
    }

    /** 从热点缓存读取视频详情，未命中返回 null */
    public VideoEntity getHotVideoFromCache(Long videoId) {
        try {
            Object json = redisTemplate.opsForHash().get(HOT_CACHE_KEY, videoId.toString());
            if (json == null) return null;
            return objectMapper.readValue(json.toString(), VideoEntity.class);
        } catch (Exception e) {
            // Redis 不可用或缓存内容异常时直接回退数据库
            log.warn("热点缓存读取失败，回退数据库: videoId={}", videoId, e);
            return null;
        }
    }

    /** 删除热点缓存与排行记录（视频下架/删除时调用） */
    public void evictHotCache(Long videoId) {
        if (videoId == null) return;
        try {
            redisTemplate.opsForHash().delete(HOT_CACHE_KEY, videoId.toString());
            redisTemplate.opsForZSet().remove(HOT_RANKING_KEY, videoId.toString());
        } catch (Exception e) {
            log.warn("清除热点缓存失败: videoId={}", videoId, e);
        }
    }
}
