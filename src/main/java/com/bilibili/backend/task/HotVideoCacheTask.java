package com.bilibili.backend.task;

import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.service.VideoPlayService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** 定时预热热门视频缓存：从播放热度 ZSet 取 Top100 写入 Redis 缓存 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HotVideoCacheTask {

    private final StringRedisTemplate redisTemplate;
    private final VideoMapper videoMapper;
    private final VideoPlayService videoPlayService;

    private static final String HOT_RANKING_KEY = "video:hot:ranking";
    private static final String HOT_CACHE_KEY = "video:hot:cache";
    private static final int HOT_SIZE = 100;   // 缓存 Top 100

    /**
     * 定时更新热门视频
     */
    /** 每 10 分钟预热一次热点缓存 */
    @Scheduled(fixedDelay = 10 * 60 * 1000)
    public void warmUp() {
        long now = System.currentTimeMillis();
        long oneHourAgo = now - 60 * 60 * 1000;

        // 1. 取最近 1 小时热度 Top 100
        Set<String> hotIds = redisTemplate.opsForZSet()
                .reverseRangeByScore(HOT_RANKING_KEY, oneHourAgo, now, 0, HOT_SIZE);

        if (hotIds == null || hotIds.isEmpty()) return;

        // 2. 批量查 MySQL
        List<Long> ids = hotIds.stream().map(Long::valueOf).toList();
        List<VideoEntity> videos = videoMapper.selectBatchIds(ids);

        redisTemplate.delete(HOT_CACHE_KEY);   // 清空
        // 3. 写入热点缓存
        videos.forEach(videoPlayService::cacheHotVideo);

        log.info("热点缓存预热完成，共 {} 条", videos.size());
    }
}
