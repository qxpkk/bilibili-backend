package com.bilibili.backend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;

/**
 * 播放进度服务：使用 Redis Hash 保存每个用户每个视频的播放位置。
 * 进度 7 天过期；播放到 95% 视为看完，自动清除进度。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class VideoPlayProgressService {

    private final RedisTemplate<String, Object> redisTemplate;

    /** Redis Key 前缀：video:progress:{userId}:{videoId} */
    private static final String PROGRESS_KEY_PREFIX = "video:progress:";
    /** 进度过期时间：7 天 */
    private static final Duration EXPIRE_TIME = Duration.ofDays(7);

    /**
     * 保存播放进度
     */
    public void saveProgress(Long userId, Long videoId, Integer progress, Integer duration) {
        if (userId == null || videoId == null) {
            return;
        }

        String key = buildKey(userId, videoId);

        // 使用 Hash 存储多个字段
        Map<String, Object> data = new HashMap<>();
        data.put("progress", progress != null ? progress : 0);
        data.put("duration", duration != null ? duration : 0);
        data.put("updateTime", System.currentTimeMillis());

        try {
            redisTemplate.opsForHash().putAll(key, data);
            redisTemplate.expire(key, EXPIRE_TIME);
        } catch (Exception e) {
            log.warn("保存播放进度失败，Redis 不可用: userId={}, videoId={}", userId, videoId, e);
            return;
        }

        log.debug("保存播放进度: userId={}, videoId={}, progress={}/{}",
                userId, videoId, progress, duration);
    }

    /**
     * 获取完整的播放进度信息（含时长）
     */
    public PlayProgress getFullProgress(Long userId, Long videoId) {
        if (userId == null || videoId == null) {
            return new PlayProgress(0, 0, false);
        }

        try {
            Map<Object, Object> data = redisTemplate.opsForHash().entries(buildKey(userId, videoId));
            PlayProgress progress = parseProgress(data);
            // 95% 以上视为已看完，清除进度
            if (progress.getDuration() != null && progress.getDuration() > 0
                    && progress.getProgress() != null
                    && progress.getProgress() >= progress.getDuration() * 0.95) {
                deleteProgress(userId, videoId);
                return new PlayProgress(0, progress.getDuration(), false);
            }
            return progress;
        } catch (Exception e) {
            // Redis 异常不影响视频列表/详情展示
            log.warn("读取播放进度失败，降级为无进度: userId={}, videoId={}", userId, videoId, e);
            return new PlayProgress(0, 0, false);
        }
    }

    /**
     * 批量读取多个视频的播放进度（Pipeline，避免列表 N+1 次 Redis 往返）。
     */
    @SuppressWarnings("unchecked")
    public Map<Long, PlayProgress> getProgressBatch(Long userId, Collection<Long> videoIds) {
        if (userId == null || videoIds == null || videoIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = new ArrayList<>(videoIds);
        try {
            List<Object> raw = redisTemplate.executePipelined(new SessionCallback<Object>() {
                @Override
                public Object execute(RedisOperations operations) {
                    for (Long videoId : ids) {
                        operations.opsForHash().entries(buildKey(userId, videoId));
                    }
                    return null;
                }
            });
            Map<Long, PlayProgress> result = new HashMap<>();
            for (int i = 0; i < ids.size() && i < raw.size(); i++) {
                Object value = raw.get(i);
                if (value instanceof Map<?, ?> map) {
                    result.put(ids.get(i), parseProgress((Map<Object, Object>) map));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("批量读取播放进度失败，降级为无进度: userId={}", userId, e);
            return Map.of();
        }
    }

    /** 解析 Redis Hash 为进度对象；>=95% 的进度按未观看处理 */
    private PlayProgress parseProgress(Map<Object, Object> data) {
        if (data == null || data.isEmpty()) {
            return new PlayProgress(0, 0, false);
        }
        Integer progress = data.containsKey("progress")
                ? Integer.parseInt(data.get("progress").toString()) : 0;
        Integer duration = data.containsKey("duration")
                ? Integer.parseInt(data.get("duration").toString()) : 0;
        if (duration > 0 && progress >= duration * 0.95) {
            return new PlayProgress(0, duration, false);
        }
        return new PlayProgress(progress, duration, progress > 0);
    }

    /** 删除播放进度（用户看完视频或主动清除） */
    public void deleteProgress(Long userId, Long videoId) {
        if (userId == null || videoId == null) {
            return;
        }

        String key = buildKey(userId, videoId);
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("删除播放进度失败，Redis 不可用: userId={}, videoId={}", userId, videoId, e);
        }
        log.debug("删除播放进度: userId={}, videoId={}", userId, videoId);
    }


    /** 构建 Redis Key */
    private String buildKey(Long userId, Long videoId) {
        return PROGRESS_KEY_PREFIX + userId + ":" + videoId;
    }

    /** 播放进度返回值 */
    @lombok.Data
    @lombok.AllArgsConstructor
    @lombok.NoArgsConstructor
    public static class PlayProgress {
        private Integer progress;      // 当前进度（秒）
        private Integer duration;      // 视频总时长（秒）
        private Boolean hasHistory;    // 是否有历史记录

        public boolean hasHistory() {
            return hasHistory != null && hasHistory;
        }

        public String getFormattedProgress() {
            if (progress == null || progress <= 0) {
                return "00:00";
            }
            int minutes = progress / 60;
            int seconds = progress % 60;
            return String.format("%02d:%02d", minutes, seconds);
        }
    }
}
