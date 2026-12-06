package com.bilibili.backend.service;

import com.bilibili.backend.mapper.VideoMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 播放量批量入库事务边界：整批成功或整批回滚，避免部分视频已更新、部分丢失。
 */
@Service
@RequiredArgsConstructor
public class PlayCountTxService {

    private final VideoMapper videoMapper;

    /** 把一批 Redis 播放增量一次性写入 MySQL */
    @Transactional
    public void apply(Map<Object, Object> increments) {
        increments.forEach((key, value) -> {
            if ("__batch".equals(key.toString())) {
                return;
            }
            Long videoId = Long.valueOf(key.toString());
            Long delta = Long.valueOf(value.toString());
            videoMapper.incrementPlays(videoId, delta);
        });
    }
}
