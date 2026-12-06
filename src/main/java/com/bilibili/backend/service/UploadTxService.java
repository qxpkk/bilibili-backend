package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.entity.UploadSessionEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.UploadSessionMapper;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.search.VideoSyncService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * 上传完成后的 DB 写入事务边界。
 * 单独成 Bean，保证 @Transactional 通过代理生效，且避免 VideoService 自引用循环依赖。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class UploadTxService {

    private final VideoMapper videoMapper;
    private final UploadSessionMapper uploadSessionMapper;
    private final VideoSyncService videoSyncService;

    /** 独立事务：插入 video + 更新 session 为 completed，提交后同步 ES */
    @Transactional
    public void saveCompletedUpload(String uploadId,
                                    VideoEntity video,
                                    Path finalPath,
                                    long fileSize,
                                    String uploadedChunksJson) {
        videoMapper.insert(video);

        UploadSessionEntity session = new UploadSessionEntity();
        session.setUploadId(uploadId);
        session.setStatus("completed");
        session.setFileId(video.getVideoId() == null ? null : String.valueOf(video.getVideoId()));
        session.setFilePath(finalPath.toString());
        session.setActualFileSize(fileSize);
        session.setCompletedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        session.setUploadedChunks(uploadedChunksJson);
        uploadSessionMapper.updateById(session);

        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            videoSyncService.sync(video);
                        } catch (Exception e) {
                            log.error("同步 ES 失败: videoId={}", video.getVideoId(), e);
                        }
                    }
                });
    }

    /** 独立事务：把 processing/merging 的会话标记为 failed（不覆盖已完成） */
    @Transactional
    public void markFailed(String uploadId) {
        uploadSessionMapper.update(null,
                Wrappers.<UploadSessionEntity>lambdaUpdate()
                        .eq(UploadSessionEntity::getUploadId, uploadId)
                        .in(UploadSessionEntity::getStatus, java.util.List.of("processing", "merging"))
                        .set(UploadSessionEntity::getStatus, "failed")
                        .set(UploadSessionEntity::getUpdatedAt, LocalDateTime.now()));
    }
}
