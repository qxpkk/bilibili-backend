package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.HistoryEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.HistoryMapper;
import com.bilibili.backend.mapper.VideoMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 观看历史：上报（重复观看只更新时间）、列表、单条删除、清空。 */
@Service
public class HistoryService {

    private final HistoryMapper historyMapper;
    private final VideoMapper videoMapper;
    private final UserService userService;

    public HistoryService(HistoryMapper historyMapper, VideoMapper videoMapper, UserService userService) {
        this.historyMapper = historyMapper;
        this.videoMapper = videoMapper;
        this.userService = userService;
    }

    /** 新增或更新观看历史（同一用户+视频只保留一条） */
    @Transactional
    public void add(Long userId, Long videoId) {
        if (videoId == null || videoMapper.selectById(videoId) == null) {
            throw new BusinessException(404, "视频不存在");
        }
        LocalDateTime now = LocalDateTime.now();

        // 先尝试更新：并发重复上报时不会产生重复记录
        int updated = historyMapper.update(null, Wrappers.<HistoryEntity>lambdaUpdate()
                .eq(HistoryEntity::getUserId, userId)
                .eq(HistoryEntity::getVideoId, videoId)
                .set(HistoryEntity::getWatchTime, now));
        if (updated > 0) {
            return;
        }

        HistoryEntity history = new HistoryEntity();
        history.setUserId(userId);
        history.setVideoId(videoId);
        history.setWatchTime(now);
        try {
            historyMapper.insert(history);
        } catch (DuplicateKeyException e) {
            // 另一个并发请求已插入，改为更新时间即可（幂等）
            historyMapper.update(null, Wrappers.<HistoryEntity>lambdaUpdate()
                    .eq(HistoryEntity::getUserId, userId)
                    .eq(HistoryEntity::getVideoId, videoId)
                    .set(HistoryEntity::getWatchTime, LocalDateTime.now()));
        }
    }

    /** 查询当前用户观看历史（按最近观看时间倒序） */
    public List<Dtos.HistoryEntry> list(Long userId) {
        List<HistoryEntity> histories = historyMapper.selectList(Wrappers.<HistoryEntity>lambdaQuery()
                .eq(HistoryEntity::getUserId, userId)
                .orderByDesc(HistoryEntity::getWatchTime));
        if (histories.isEmpty()) {
            return List.of();
        }

        // 批量加载视频，避免逐条 selectById
        List<Long> videoIds = histories.stream().map(HistoryEntity::getVideoId).distinct().toList();
        Map<Long, VideoEntity> videoMap = videoMapper.selectBatchIds(videoIds).stream()
                .collect(Collectors.toMap(VideoEntity::getVideoId, Function.identity()));

        List<HistoryEntity> validHistories = new ArrayList<>();
        List<VideoEntity> validVideos = new ArrayList<>();
        for (HistoryEntity history : histories) {
            VideoEntity video = videoMap.get(history.getVideoId());
            if (video != null) {
                validHistories.add(history);
                validVideos.add(video);
            }
        }

        List<Dtos.VideoItem> items = userService.toVideoItems(validVideos);
        List<Dtos.HistoryEntry> result = new ArrayList<>();
        for (int i = 0; i < validHistories.size(); i++) {
            HistoryEntity history = validHistories.get(i);
            long at = history.getWatchTime() == null
                    ? System.currentTimeMillis()
                    : history.getWatchTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            result.add(new Dtos.HistoryEntry(at, items.get(i)));
        }
        return result;
    }

    /** 删除单条观看历史 */
    public void deleteItem(Long userId, Long videoId) {
        historyMapper.delete(Wrappers.<HistoryEntity>lambdaQuery()
                .eq(HistoryEntity::getUserId, userId)
                .eq(HistoryEntity::getVideoId, videoId));
    }

    /** 清空当前用户全部观看历史 */
    public void clear(Long userId) {
        historyMapper.delete(Wrappers.<HistoryEntity>lambdaQuery()
                .eq(HistoryEntity::getUserId, userId));
    }
}
