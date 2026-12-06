package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.entity.VideoInteractionEntity;
import com.bilibili.backend.mapper.VideoInteractionMapper;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.search.VideoSyncService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;

/**
 * 点赞 / 投币 / 收藏。
 *
 * <p>并发安全策略：以“插入/删除影响行数”作为状态真相，
 * 避免 check-then-act 导致重复计数；唯一索引兜底重复记录。</p>
 */
@Service
public class InteractionService {

    private static final String LIKE = "like";
    private static final String COIN = "coin";
    private static final String FAVORITE = "favorite";

    private final VideoMapper videoMapper;
    private final VideoInteractionMapper interactionMapper;
    private final VideoService videoService;
    private final VideoPlayService videoPlayService;
    private final VideoSyncService videoSyncService;

    public InteractionService(
            VideoMapper videoMapper,
            VideoInteractionMapper interactionMapper,
            VideoService videoService,
            VideoPlayService videoPlayService,
            VideoSyncService videoSyncService) {
        this.videoMapper = videoMapper;
        this.interactionMapper = interactionMapper;
        this.videoService = videoService;
        this.videoPlayService = videoPlayService;
        this.videoSyncService = videoSyncService;
    }

    /** 查询当前用户对视频的点赞/投币/收藏状态 */
    public Dtos.InteractionStatus status(Long userId, Long videoId) {
        return new Dtos.InteractionStatus(
                exists(userId, videoId, LIKE),
                exists(userId, videoId, COIN),
                exists(userId, videoId, FAVORITE));
    }

    /** 点赞或取消点赞；以插入/删除结果决定是否修改计数 */
    @Transactional
    public Dtos.LikeResult like(Long userId, Long videoId, boolean like) {
        videoService.requireVideo(videoId);
        if (like) {
            if (insertIfAbsent(userId, videoId, LIKE)) {
                changeCount(videoId, "likes_count", 1);
            }
        } else {
            int deleted = deleteInteraction(userId, videoId, LIKE);
            if (deleted > 0) {
                changeCount(videoId, "likes_count", -1);
            }
        }
        VideoEntity latest = videoMapper.selectById(videoId);
        long likes = latest == null || latest.getLikesCount() == null ? 0 : latest.getLikesCount();
        afterCommit(videoId);
        return new Dtos.LikeResult(like, likes);
    }

    /** 投币：每视频最多一次；重复投币返回 coined=false 且不重复计数 */
    @Transactional
    public Dtos.CoinResult coin(Long userId, Long videoId) {
        videoService.requireVideo(videoId);
        boolean inserted = insertIfAbsent(userId, videoId, COIN);
        if (inserted) {
            changeCount(videoId, "coins_count", 1);
        }
        VideoEntity latest = videoMapper.selectById(videoId);
        long coins = latest == null || latest.getCoinsCount() == null ? 0 : latest.getCoinsCount();
        afterCommit(videoId);
        return new Dtos.CoinResult(inserted, coins);
    }

    /** 收藏或取消收藏；以插入/删除结果决定是否修改计数 */
    @Transactional
    public Dtos.FavoriteResult favorite(Long userId, Long videoId, boolean favorite) {
        videoService.requireVideo(videoId);
        if (favorite) {
            if (insertIfAbsent(userId, videoId, FAVORITE)) {
                changeCount(videoId, "favorites_count", 1);
            }
        } else {
            int deleted = deleteInteraction(userId, videoId, FAVORITE);
            if (deleted > 0) {
                changeCount(videoId, "favorites_count", -1);
            }
        }
        VideoEntity latest = videoMapper.selectById(videoId);
        long favorites = latest == null || latest.getFavoritesCount() == null
                ? 0
                : latest.getFavoritesCount();
        afterCommit(videoId);
        return new Dtos.FavoriteResult(favorite, favorites);
    }

    private boolean exists(Long userId, Long videoId, String type) {
        return interactionMapper.selectCount(Wrappers.<VideoInteractionEntity>lambdaQuery()
                .eq(VideoInteractionEntity::getUserId, userId)
                .eq(VideoInteractionEntity::getVideoId, videoId)
                .eq(VideoInteractionEntity::getInteractionType, type)) > 0;
    }

    /**
     * 插入交互记录：唯一索引保证幂等。
     * 并发重复请求会命中 DuplicateKeyException，返回 false 表示本次没有新增。
     */
    private boolean insertIfAbsent(Long userId, Long videoId, String type) {
        VideoInteractionEntity entity = new VideoInteractionEntity();
        entity.setUserId(userId);
        entity.setVideoId(videoId);
        entity.setInteractionType(type);
        entity.setCreateTime(LocalDateTime.now());
        try {
            return interactionMapper.insert(entity) > 0;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** 返回实际删除行数，只有真正删除成功才允许递减计数 */
    private int deleteInteraction(Long userId, Long videoId, String type) {
        return interactionMapper.delete(Wrappers.<VideoInteractionEntity>lambdaQuery()
                .eq(VideoInteractionEntity::getUserId, userId)
                .eq(VideoInteractionEntity::getVideoId, videoId)
                .eq(VideoInteractionEntity::getInteractionType, type));
    }

    private void changeCount(Long videoId, String column, int delta) {
        videoMapper.update(null, Wrappers.<VideoEntity>lambdaUpdate()
                .eq(VideoEntity::getVideoId, videoId)
                .setSql(column + " = GREATEST(0, " + column + " + " + delta + ")"));
    }

    /** 事务提交后再清缓存、同步 ES，避免回滚后出现假数据 */
    private void afterCommit(Long videoId) {
        Runnable action = () -> {
            videoPlayService.evictHotCache(videoId);
            VideoEntity latest = videoMapper.selectById(videoId);
            if (latest != null) {
                videoSyncService.sync(latest);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
