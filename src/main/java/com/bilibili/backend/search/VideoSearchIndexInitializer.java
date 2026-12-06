package com.bilibili.backend.search;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.VideoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时把 MySQL 中已上架的视频补齐到 Elasticsearch。
 *
 * <p>解决“数据库有数据但 ES 索引为空导致首页为空”的问题；
 * 可通过 bilibili.search.init-on-startup=false 关闭。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VideoSearchIndexInitializer implements ApplicationRunner {

    private final VideoMapper videoMapper;
    private final VideoSyncService videoSyncService;

    @Value("${bilibili.search.init-on-startup:true}")
    private boolean initOnStartup;

    @Override
    public void run(ApplicationArguments args) {
        if (!initOnStartup) {
            return;
        }
        try {
            List<VideoEntity> videos = videoMapper.selectList(
                    Wrappers.<VideoEntity>lambdaQuery().eq(VideoEntity::getStatus, 1));
            int failed = 0;
            for (VideoEntity video : videos) {
                if (videoSyncService.sync(video)) {
                    failed = 0;
                } else if (++failed >= 5) {
                    log.warn("ES 连续同步失败，跳过本次启动索引补齐");
                    return;
                }
            }
            log.info("ES 启动索引补齐完成，共 {} 条", videos.size());
        } catch (Exception e) {
            log.warn("ES 启动索引补齐失败，将使用 MySQL 降级查询: {}", e.getMessage());
        }
    }
}
