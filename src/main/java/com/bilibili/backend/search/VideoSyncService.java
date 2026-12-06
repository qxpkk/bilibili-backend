package com.bilibili.backend.search;

import com.bilibili.backend.entity.VideoEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.IndexOperations;
import org.springframework.stereotype.Service;

/**
 * 视频与 Elasticsearch 的同步服务。
 *
 * <p>改为使用 ElasticsearchOperations 懒加载：ES 未启动时应用仍可正常启动，
 * 索引在首次写入时创建；列表查询失败会自动降级到 MySQL。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VideoSyncService {

    private final ElasticsearchOperations esOps;

    private static final int MAX_RETRY = 3;

    /** 新增或更新（upsert），失败做有限重试；ES 不可用返回 false */
    public boolean sync(VideoEntity entity) {
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                ensureIndex();
                esOps.save(entity);
                return true;
            } catch (Exception e) {
                log.warn("ES 同步失败({}/{}), videoId={}", attempt, MAX_RETRY, entity.getVideoId(), e);
                sleepBackoff(attempt);
            }
        }
        log.error("ES 同步最终失败, videoId={}", entity.getVideoId());
        return false;
    }

    /** 删除，失败做有限重试 */
    public boolean delete(Long videoId) {
        for (int attempt = 1; attempt <= MAX_RETRY; attempt++) {
            try {
                esOps.delete(String.valueOf(videoId), VideoEntity.class);
                return true;
            } catch (Exception e) {
                log.warn("ES 删除失败({}/{}), videoId={}", attempt, MAX_RETRY, videoId, e);
                sleepBackoff(attempt);
            }
        }
        log.error("ES 删除最终失败, videoId={}", videoId);
        return false;
    }

    /** 索引不存在时按实体注解创建（含 IK 分词映射） */
    private void ensureIndex() {
        IndexOperations indexOps = esOps.indexOps(VideoEntity.class);
        if (!indexOps.exists()) {
            indexOps.create();
        }
    }

    private void sleepBackoff(int attempt) {
        try {
            Thread.sleep(200L * attempt);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
