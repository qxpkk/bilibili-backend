package com.bilibili.backend.task;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定时清理热点排行 ZSet 中超过 1 小时的历史数据 */
@Component
@RequiredArgsConstructor
@Slf4j
public class HotRankingCleanTask {

    private final StringRedisTemplate redisTemplate;

    private static final String HOT_RANKING_KEY = "video:hot:ranking";
    // 保留最近 1 小时
    private static final long KEEP_WINDOW_MS = 60 * 60 * 1000;

    /**
     * ZSet 只保留「最近 1 小时被播放过」的视频
     */
    /** 每小时清理一次 */
    @Scheduled(fixedDelay = 60 * 60 * 1000)
    public void clean() {
        long threshold = System.currentTimeMillis() - KEEP_WINDOW_MS;

        Long removed = redisTemplate.opsForZSet()
                .removeRangeByScore(HOT_RANKING_KEY, 0, threshold);

        log.info("清理热点排行旧数据: 删除 {} 条", removed);
    }
}
