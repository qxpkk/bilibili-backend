package com.bilibili.backend.task;

import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.search.VideoSyncService;
import com.bilibili.backend.service.PlayCountTxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * 播放量定时回写：每 30 秒把 Redis 增量批量写回 MySQL。
 *
 * <p>可靠性设计：
 * <ul>
 *   <li>rename 出独立 processing 批次，失败保留批次下一轮重试，不丢增量；</li>
 *   <li>batchId + applied 标记保证重复执行不会重复累加；</li>
 *   <li>整批 DB 写入放在事务中，全部成功后才删除批次；</li>
 *   <li>MySQL 成功后再把最新播放量同步到 ES。</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PlayCountSyncTask {

    private final StringRedisTemplate redisTemplate;
    private final VideoMapper videoMapper;
    private final PlayCountTxService playCountTxService;
    private final VideoSyncService videoSyncService;

    private static final String PLAY_COUNT_KEY = "video:play:count";
    private static final String PROCESSING_KEY = PLAY_COUNT_KEY + ":processing";
    private static final String APPLIED_KEY_PREFIX = PLAY_COUNT_KEY + ":applied:";
    private static final String BATCH_FIELD = "__batch";

    /** 定时把 Redis 播放增量回写 MySQL，并在成功后同步 ES */
    @Scheduled(fixedDelay = 30_000)
    public void sync() {
        try {
        boolean hasMain = Boolean.TRUE.equals(redisTemplate.hasKey(PLAY_COUNT_KEY));
        boolean hasProcessing = Boolean.TRUE.equals(redisTemplate.hasKey(PROCESSING_KEY));
        if (!hasMain && !hasProcessing) {
            return;
        }

        // 没有待重试批次时，把主增量原子重命名为 processing 批次
        if (!hasProcessing) {
            Boolean renamed = redisTemplate.renameIfAbsent(PLAY_COUNT_KEY, PROCESSING_KEY);
            if (!Boolean.TRUE.equals(renamed)) {
                return;
            }
            redisTemplate.opsForHash().putIfAbsent(PROCESSING_KEY, BATCH_FIELD, UUID.randomUUID().toString());
            redisTemplate.expire(PROCESSING_KEY, Duration.ofDays(1));
        }

        Map<Object, Object> increments = redisTemplate.opsForHash().entries(PROCESSING_KEY);
        if (increments.isEmpty()) {
            redisTemplate.delete(PROCESSING_KEY);
            return;
        }

        String batchId = String.valueOf(increments.get(BATCH_FIELD));
        String appliedKey = APPLIED_KEY_PREFIX + batchId;
        Boolean firstApply = redisTemplate.opsForValue()
                .setIfAbsent(appliedKey, "1", Duration.ofDays(1));

        // 已成功写库但批次删除失败时，只清理批次，避免重复累加
        if (!Boolean.TRUE.equals(firstApply)) {
            redisTemplate.delete(PROCESSING_KEY);
            return;
        }

        try {
            playCountTxService.apply(increments);

            log.info("播放量回写完成: 共 {} 条", increments.size() - 1);
        } catch (Exception e) {
            // 撤销幂等标记，保留批次，下一轮重试
            redisTemplate.delete(appliedKey);
            log.error("播放量回写失败，保留批次等待重试: batchId={}", batchId, e);
            return;
        }
        try {
            increments.keySet().stream()
                    .filter(k -> !BATCH_FIELD.equals(k.toString()))
                    .map(k -> Long.valueOf(k.toString()))
                    .forEach(videoId -> {
                        VideoEntity video = videoMapper.selectById(videoId);
                        if (video != null) videoSyncService.sync(video);
                    });
        } catch (Exception e) {
            log.error("ES 同步失败，等待对账/补偿修复", e);   // 不重试 apply
        } finally {
            redisTemplate.delete(PROCESSING_KEY);
        }
        } catch (Exception e) {
            // Redis 不可用时跳过本轮，不影响应用运行
            log.warn("播放量同步跳过（Redis 不可用）: {}", e.getMessage());
        }
    }
}
