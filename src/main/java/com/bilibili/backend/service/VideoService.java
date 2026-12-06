package com.bilibili.backend.service;

import co.elastic.clients.elasticsearch._types.query_dsl.BoolQuery;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UploadSessionEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.UploadSessionMapper;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.search.VideoSyncService;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.util.OssUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.elasticsearch.client.elc.NativeQuery;
import org.springframework.data.elasticsearch.core.ElasticsearchOperations;
import org.springframework.data.elasticsearch.core.SearchHit;
import org.springframework.data.elasticsearch.core.SearchHits;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 视频服务：列表 / 详情 / 推荐 / 分片上传 / 合并 / 封面 / 元数据 / 删除。
 *
 * <p>分片上传方案：
 * <ul>
 *   <li>去重与进度：Redis Set（原子 SADD），不用 DB 的 uploadedChunks，避免读-改-写竞态</li>
 *   <li>文件完整性：tmp + 原子改名，避免半截文件被合并读取</li>
 *   <li>失败补偿：落盘失败 SREM 撤销占位，允许重试</li>
 *   <li>合并防重：状态机 uploading -> processing 抢占，避免并发重复合并</li>
 *   <li>事务边界：文件 IO 在事务外，DB 写入走独立事务 saveCompletedUpload（自注入 self 调用，保证代理生效）</li>
 *   <li>ES 同步：在独立事务的 afterCommit 回调里执行，保证 DB 提交后才写 ES</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VideoService {

    // ==================== 配置 ====================

    /** 分片临时目录 */
    @Value("${upload.temp-dir:./uploads/temp}")
    private String tempDir;

    /** 合并后视频目录 */
    @Value("${upload.video-dir:./uploads/videos}")
    private String videoDir;

    /** 视频 URL 前缀（与 videoDir 对应，避免硬编码） */
    @Value("${upload.video-url-prefix:/uploads/videos/}")
    private String videoUrlPrefix;

    // ==================== 依赖 ====================

    private final VideoMapper videoMapper;
    private final UserService userService;
    private final UploadSessionMapper uploadSessionMapper;
    private final ObjectMapper objectMapper;
    private final OssUtil ossUtil;
    private final ElasticsearchOperations esOps;
    private final VideoSyncService videoSyncService;
    private final VideoPlayService videoPlayService;
    private final RedisTemplate<String, String> redisTemplate;
    private final UploadTxService uploadTxService;



    private static final String CHUNK_KEY_PREFIX = "upload:chunks:";
    private static final Duration CHUNK_KEY_TTL = Duration.ofHours(24);
    /** 允许上传的视频扩展名 */
    private static final Set<String> ALLOWED_VIDEO_EXTENSIONS =
            Set.of("mp4", "avi", "mov", "webm", "mkv");
    /** 单次上传最大分片数，防止恶意构造超大 totalChunks */
    private static final int MAX_TOTAL_CHUNKS = 10_000;

    // ==================== 列表 / 详情 / 推荐 ====================

    /** 视频列表：关键词搜索 + 分页，按播放量倒序 */
    public Dtos.VideoListResult list(String keyword, int pageNum, int pageSize) {
        pageNum = Math.max(1, pageNum);
        pageSize = Math.min(100, Math.max(1, pageSize));

        String kw = (keyword == null) ? null : keyword.trim();
        boolean hasKeyword = kw != null && !kw.isEmpty();

        try {
            Dtos.VideoListResult esResult = searchFromEs(kw, hasKeyword, pageNum, pageSize);
            // ES 有结果直接用；无结果时也要考虑兜底（索引可能为空/未同步）
            if (esResult.total() > 0) {
                return esResult;
            }
            log.warn("ES 返回空结果，走 DB 兜底, keyword={}, pageNum={}, pageSize={}", kw, pageNum, pageSize);
        } catch (Exception e) {
            log.error("ES 查询失败，降级 DB 兜底, keyword={}", kw, e);
        }
        return searchFromDb(kw, hasKeyword, pageNum, pageSize);
    }

    //ES查询
    private Dtos.VideoListResult searchFromEs(String kw, boolean hasKeyword, int pageNum, int pageSize) {
        NativeQuery query = buildQuery(kw, hasKeyword, pageNum, pageSize);
        SearchHits<VideoEntity> hits = esOps.search(query, VideoEntity.class);

        List<VideoEntity> records = hits.stream()
                .map(hit -> {
                    VideoEntity entity = hit.getContent();
                    entity.setVideoId(Long.valueOf(hit.getId()));
                    return entity;
                })
                .collect(Collectors.toList());

        return new Dtos.VideoListResult(
                userService.toVideoItems(records),
                hits.getTotalHits(),
                pageNum,
                pageSize);
    }

    //DB查询兜底
    private Dtos.VideoListResult searchFromDb(String kw, boolean hasKeyword, int pageNum, int pageSize) {
        Page<VideoEntity> page = new Page<>(pageNum, pageSize);
        // 复用 Mapper 中的统一搜索：标题 / 简介 / UP 主昵称 / 标签，并按发布时间倒序
        Page<VideoEntity> result = (Page<VideoEntity>) videoMapper.searchPage(page, hasKeyword ? kw : null);

        return new Dtos.VideoListResult(
                userService.toVideoItems(result.getRecords()),
                result.getTotal(),
                pageNum,
                pageSize
        );
    }

    private NativeQuery buildQuery(String kw, boolean hasKeyword, int pageNum, int pageSize) {
        var builder = NativeQuery.builder();

        if (hasKeyword) {
            builder.withQuery(BoolQuery.of(b -> b
                    .must(m -> m.multiMatch(mm -> mm
                            .query(kw)
                            .fields("title^3", "description^1")))
                    .filter(f -> f.term(t -> t
                            .field("status")
                            .value(1)))
            )._toQuery());
        } else {
            builder.withQuery(BoolQuery.of(b -> b
                    .must(m -> m.matchAll(ma -> ma))
                    .filter(f -> f.term(t -> t
                            .field("status")
                            .value(1)))
            )._toQuery());
        }

        builder.withPageable(PageRequest.of(pageNum - 1, pageSize));

        if (!hasKeyword) {
            builder.withSort(s -> s.field(f -> f.field("plays").order(
                    co.elastic.clients.elasticsearch._types.SortOrder.Desc)));
        }
        return builder.build();
    }

    /** 视频详情：优先热点缓存，未命中查 DB */
    public Dtos.VideoItem detail(Long videoId) {
        VideoEntity video = videoPlayService.getHotVideoFromCache(videoId);
        if (video == null) {
            video = videoMapper.selectById(videoId);
        }
        if (video == null || video.getStatus() == null || video.getStatus() != 1) {
            throw new BusinessException(404, "视频不存在或已删除");
        }
        return userService.toVideoItems(List.of(video)).get(0);
    }

    /** 相关推荐：排除当前视频后按播放量取前 N 条 */
    public List<Dtos.VideoItem> related(Long videoId, int limit) {
        VideoEntity current = videoMapper.selectById(videoId);
        if (current == null) {
            throw new BusinessException(404, "视频不存在");
        }
        List<VideoEntity> candidates = videoMapper.selectList(Wrappers.<VideoEntity>lambdaQuery()
                .eq(VideoEntity::getStatus, 1)
                .ne(VideoEntity::getVideoId, videoId)
                .orderByDesc(VideoEntity::getPlays)
                .last("LIMIT 100"));
        return userService.toVideoItems(candidates.stream().limit(limit).toList());
    }

    /** 校验并返回上架中的视频 */
    public VideoEntity requireVideo(Long videoId) {
        VideoEntity video = videoMapper.selectById(videoId);
        if (video == null || video.getStatus() == null || video.getStatus() != 1) {
            throw new BusinessException(404, "视频不存在或已删除");
        }
        return video;
    }

    // ==================== 分片上传 ====================

    /** 初始化上传会话：生成 uploadId、计算分片数、写入 DB（状态 uploading） */
    public Dtos.InitUploadResponse initUpload(@Valid Dtos.InitUploadRequest request,
                                              HttpServletRequest httpRequest) {
        Long userId = CurrentUser.require(httpRequest);

        // 文件名校验（防止空名/非法扩展名进入合并流程）
        if (!request.fileName().contains(".")) {
            throw new BusinessException(422, "文件名缺少扩展名");
        }
        String extension = getFileExtension(request.fileName()).replace(".", "").toLowerCase();
        if (!ALLOWED_VIDEO_EXTENSIONS.contains(extension)) {
            throw new BusinessException(422, "仅支持 MP4/AVI/MOV/WEBM/MKV 视频");
        }

        // 纯 UUID，避免含 "_" 等特殊字符带来的路径/校验问题
        String uploadId = UUID.randomUUID().toString().replace("-", "");

        int chunkSize = 10 * 1024 * 1024;
        int totalChunks = (int) Math.ceil((double) request.fileSize() / chunkSize);
        if (totalChunks <= 0 || totalChunks > MAX_TOTAL_CHUNKS) {
            throw new BusinessException(422, "文件大小不合法，分片数需在 1-" + MAX_TOTAL_CHUNKS + " 之间");
        }

        UploadSessionEntity session = new UploadSessionEntity();
        session.setUploadId(uploadId);
        session.setUserId(userId);
        session.setFileName(request.fileName());
        session.setFileSize(request.fileSize());
        session.setTotalChunks(totalChunks);
        session.setUploadedChunks("[]");      // 仅作为最终快照，分片阶段不更新
        session.setStatus("uploading");
        session.setCreatedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        uploadSessionMapper.insert(session);

        return new Dtos.InitUploadResponse(uploadId, chunkSize, totalChunks);
    }

    /**
     * 上传单个分片。
     * 无事务：只做 Redis 原子去重 + 文件落盘，失败用 SREM 补偿。
     * 分片阶段不写 DB，进度真相在 Redis + 文件系统。
     */
    public void uploadChunk(String uploadId, Integer index, MultipartFile chunk, Long userId) {

        // 0. 参数校验
        if (uploadId == null || index == null || index < 0
                || chunk == null || chunk.isEmpty()) {
            throw new BusinessException(400, "参数不合法");
        }

        // 1. 会话与权限校验（只读）
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) {
            throw new BusinessException(404, "上传会话不存在");
        }
        if (!session.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权操作此上传任务");
        }
        if (!"uploading".equals(session.getStatus())) {
            throw new BusinessException(409, "当前状态不允许上传分片: " + session.getStatus());
        }
        if (index >= session.getTotalChunks()) {
            throw new BusinessException(400, "分片索引超出范围: " + index);
        }

        // 2. 先落盘：写独立临时文件后再原子改名。
        //    先文件后 Redis，避免“Redis 已标记但文件不存在”的崩溃窗口。
        Path sessionDir = resolveSessionDir(uploadId);
        Path chunkPath = sessionDir.resolve("chunk_" + index);
        Path tmpPath = sessionDir.resolve("chunk_" + index + "_" + UUID.randomUUID() + ".tmp");
        try {
            Files.createDirectories(sessionDir);
            chunk.transferTo(tmpPath.toFile());
            Files.move(tmpPath, chunkPath,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            log.info("分片 {} 保存成功: {}", index, chunkPath);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tmpPath);
            } catch (IOException ignored) {
                log.warn("清理临时分片失败: {}", tmpPath);
            }
            log.error("保存分片失败: uploadId={}, index={}", uploadId, index, e);
            throw new BusinessException(500, "保存分片失败: " + e.getMessage());
        }

        // 3. Redis 原子去重：文件写入成功后才标记，保证“有标记必有文件”
        String chunksKey = CHUNK_KEY_PREFIX + uploadId;
        try {
            Long added = redisTemplate.opsForSet().add(chunksKey, index.toString());
            redisTemplate.expire(chunksKey, CHUNK_KEY_TTL);
            if (added == null || added == 0L) {
                log.info("分片 {} 已处理，幂等跳过", index);
            }
        } catch (Exception e) {
            // Redis 异常时文件已落盘；合并阶段以文件系统为准，不影响上传
            log.warn("分片状态写入 Redis 失败，将以文件系统为准: uploadId={}, index={}", uploadId, index, e);
        }
    }

    // ==================== 合并 ====================

    /**
     * 完成上传：校验 + 合并文件 + 写 DB + 同步 ES。
     * 外层无事务；文件操作在事务外，DB 写入通过 self.saveCompletedUpload 走独立事务。
     */
    public void completeUpload(String uploadId, Long userId) {

        // 1. 会话与权限校验
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) {
            throw new BusinessException(404, "上传会话不存在");
        }
        if (!session.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权操作此上传任务");
        }
        // 已完成的重复消息直接确认，保证幂等
        if ("completed".equals(session.getStatus())) {
            log.info("上传已完成，忽略重复合并请求: uploadId={}", uploadId);
            return;
        }

        // 2. 抢占式状态流转：processing -> merging。
        //    controller 负责 uploading -> processing，只有拿到 merging 的线程才执行合并
        int updated = uploadSessionMapper.update(null,
                Wrappers.<UploadSessionEntity>lambdaUpdate()
                        .eq(UploadSessionEntity::getUploadId, uploadId)
                        .eq(UploadSessionEntity::getStatus, "processing")
                        .set(UploadSessionEntity::getStatus, "merging")
                        .set(UploadSessionEntity::getUpdatedAt, LocalDateTime.now()));
        if (updated == 0) {
            UploadSessionEntity latest = uploadSessionMapper.selectById(uploadId);
            if (latest != null && "completed".equals(latest.getStatus())) {
                return;
            }
            throw new BusinessException(409, "上传正在处理中，请勿重复提交");
        }

        String chunksKey = CHUNK_KEY_PREFIX + uploadId;
        Path finalPath = null;
        Path tmpFinal = null;
        try {
            // 3. 以文件系统为分片真相（Redis 仅用于上传阶段幂等，可能不可用）
            Set<Integer> uploaded = listChunkIndexes(uploadId);
            if (uploaded.size() != session.getTotalChunks()) {
                throw new BusinessException(400, String.format(
                        "文件不完整: 已上传 %d/%d 个分片",
                        uploaded.size(),
                        session.getTotalChunks()));
            }

            // 4. 生成最终文件名
            String fileId = UUID.randomUUID().toString().replace("-", "");
            String ext = getFileExtension(session.getFileName());
            String finalFileName = fileId + ext;
            Path videoRoot = resolveVideoDir();
            Files.createDirectories(videoRoot);
            finalPath = videoRoot.resolve(finalFileName);
            tmpFinal = videoRoot.resolve(finalFileName + ".tmp");

            // 5. 合并到 .tmp，成功后原子改名成 final
            mergeChunks(uploadId, tmpFinal, session.getTotalChunks());
            Files.move(tmpFinal, finalPath,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);

            // 6. 读取文件信息
            long fileSize = Files.size(finalPath);
            Integer duration = getVideoDuration(finalPath);

            // 7. 构造视频元数据（videoId 由 insert 回填）
            VideoEntity video = new VideoEntity();
            video.setUserId(userId);
            video.setVideoUrl(videoUrlPrefix + finalFileName);
            video.setDuration(duration == null ? 0 : duration);
            video.setPlays(0L);
            video.setLikesCount(0L);
            video.setCoinsCount(0L);
            video.setFavoritesCount(0L);
            video.setSharesCount(0L);
            video.setDanmakuCount(0L);
            video.setPublishTime(LocalDateTime.now());
            video.setStatus(1);
            video.setCover(session.getCoverUrl());
            video.setTitle(session.getTitle() != null ? session.getTitle() : session.getFileName());
            video.setDescription(session.getDescription());

            String uploadedJson = objectMapper.writeValueAsString(uploaded);

            // 8. DB 写入：走 self 代理，@Transactional 生效；afterCommit 里同步 ES
            uploadTxService.saveCompletedUpload(uploadId, video, finalPath, fileSize, uploadedJson);

            // 9. 事务已提交：清 Redis、删分片目录（失败只记录日志，不影响已提交结果）
            try {
                redisTemplate.delete(chunksKey);
            } catch (Exception e) {
                log.warn("清理 Redis 分片标记失败: uploadId={}", uploadId, e);
            }
            try {
                deleteTempDir(uploadId);
            } catch (IOException e) {
                log.warn("清理分片目录失败: uploadId={}", uploadId, e);
            }

        } catch (BusinessException e) {
            // 分片不完整属于可重试错误：恢复为 uploading 并清理 Redis 标记
            rollbackMerge(uploadId, finalPath, tmpFinal, true, chunksKey);
            throw e;
        } catch (Exception e) {
            rollbackMerge(uploadId, finalPath, tmpFinal, false, chunksKey);
            log.error("合并文件失败: uploadId={}", uploadId, e);
            throw new BusinessException(500, "合并文件失败: " + e.getMessage());
        }
    }


    /**
     * 合并失败回滚。
     *
     * @param retryable true 表示分片不完整等可恢复错误，状态回到 uploading 并清理 Redis 标记；
     *                  false 表示系统异常，状态标记 failed
     */
    private void rollbackMerge(String uploadId, Path finalPath, Path tmpFinal,
                               boolean retryable, String chunksKey) {
        try {
            if (retryable) {
                uploadSessionMapper.update(null,
                        Wrappers.<UploadSessionEntity>lambdaUpdate()
                                .eq(UploadSessionEntity::getUploadId, uploadId)
                                .in(UploadSessionEntity::getStatus, List.of("processing", "merging"))
                                .set(UploadSessionEntity::getStatus, "uploading")
                                .set(UploadSessionEntity::getUpdatedAt, LocalDateTime.now()));
            } else {
                uploadTxService.markFailed(uploadId);
            }
        } catch (Exception ex) {
            log.error("标记失败状态出错: uploadId={}", uploadId, ex);
        }
        if (retryable) {
            // 清理分片标记，客户端可以重新上传缺失分片
            try {
                redisTemplate.delete(chunksKey);
            } catch (Exception ex) {
                log.warn("清理分片标记失败: uploadId={}", uploadId, ex);
            }
        }
        if (finalPath != null) {
            try { Files.deleteIfExists(finalPath); } catch (IOException ignored) {}
        }
        if (tmpFinal != null) {
            try { Files.deleteIfExists(tmpFinal); } catch (IOException ignored) {}
        }
    }

    /** 流式合并所有分片到 target（不删分片；分片由 deleteTempDir 成功后统一删） */
    private void mergeChunks(String uploadId, Path targetPath, int totalChunks) throws IOException {
        Path sessionDir = resolveSessionDir(uploadId);
        try (OutputStream out = Files.newOutputStream(targetPath)) {
            for (int i = 0; i < totalChunks; i++) {
                Path chunkPath = sessionDir.resolve("chunk_" + i);
                if (!Files.exists(chunkPath)) {
                    throw new IOException("分片 " + i + " 不存在");
                }
                try (InputStream in = Files.newInputStream(chunkPath)) {
                    in.transferTo(out);   // 流式拷贝，避免 readAllBytes 占内存
                }
                log.info("合并分片 {}/{}", i + 1, totalChunks);
            }
        }
    }

    /** 扫描临时目录，返回已落盘的分片下标集合（文件系统为唯一真相） */
    private Set<Integer> listChunkIndexes(String uploadId) throws IOException {
        Path sessionDir = resolveSessionDir(uploadId);
        if (!Files.exists(sessionDir)) {
            return Set.of();
        }
        Set<Integer> indexes = new HashSet<>();
        try (Stream<Path> files = Files.list(sessionDir)) {
            files.forEach(path -> {
                String name = path.getFileName().toString();
                if (name.startsWith("chunk_") && !name.endsWith(".tmp")) {
                    try {
                        indexes.add(Integer.parseInt(name.substring("chunk_".length())));
                    } catch (NumberFormatException ignored) {
                        // 非标准文件名忽略
                    }
                }
            });
        }
        return indexes;
    }

    /** 递归删除分片临时目录 */
    private void deleteTempDir(String uploadId) throws IOException {
        Path sessionDir = resolveSessionDir(uploadId);
        if (Files.exists(sessionDir)) {
            try (var walk = Files.walk(sessionDir)) {
                walk.sorted((a, b) -> -a.compareTo(b))
                        .forEach(path -> {
                            try {
                                Files.delete(path);
                            } catch (IOException e) {
                                log.error("删除文件失败: {}", path, e);
                            }
                        });
            }
        }
    }

    /** 解析分片目录，带前缀校验防路径穿越 */
    private Path resolveSessionDir(String uploadId) {
        Path root = Paths.get(tempDir).toAbsolutePath().normalize();
        Path dir = root.resolve(uploadId).normalize();
        if (!dir.startsWith(root)) {
            throw new BusinessException(400, "非法的 uploadId");
        }
        return dir;
    }

    /** 视频根目录 */
    private Path resolveVideoDir() {
        return Paths.get(videoDir).toAbsolutePath().normalize();
    }

    /** 用 ffprobe 获取视频时长（秒），失败返回 0 */
    private Integer getVideoDuration(Path videoPath) {
        try {
            if (!Files.exists(videoPath)) {
                log.warn("视频文件不存在: {}", videoPath);
                return 0;
            }
            ProcessBuilder builder = new ProcessBuilder(
                    "ffprobe",
                    "-v", "error",
                    "-show_entries", "format=duration",
                    "-of", "default=noprint_wrappers=1:nokey=1",
                    videoPath.toString()
            );
            builder.redirectErrorStream(true);
            Process process = builder.start();

            // 完整读取输出，防止管道缓冲区写满导致 ffprobe 阻塞
            String output;
            try (InputStream in = process.getInputStream()) {
                output = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            }

            // 最长等待 30 秒，超时强制结束，避免线程/子进程泄漏
            boolean finished = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                log.warn("ffprobe 执行超时，已终止: {}", videoPath.getFileName());
                return 0;
            }
            int exitCode = process.exitValue();

            if (exitCode == 0 && output != null && !output.isEmpty()) {
                double seconds = Double.parseDouble(output.split("\\s+")[0]);
                int duration = (int) Math.ceil(seconds);
                log.info("获取视频时长成功: {} 秒, 文件: {}", duration, videoPath.getFileName());
                return duration;
            } else {
                log.warn("ffprobe 执行失败, exitCode: {}, output: {}", exitCode, output);
                return 0;
            }
        } catch (IOException e) {
            log.error("ffprobe 执行异常，请确保已安装 FFmpeg: {}", e.getMessage());
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("ffprobe 被中断", e);
            return 0;
        } catch (NumberFormatException e) {
            log.warn("解析时长失败: {}", e.getMessage());
            return 0;
        }
    }

    /** 取扩展名，默认 .mp4 */
    private String getFileExtension(String fileName) {
        if (fileName == null || fileName.isEmpty()) {
            return ".mp4";
        }
        int dotIndex = fileName.lastIndexOf(".");
        return dotIndex > 0 ? fileName.substring(dotIndex) : ".mp4";
    }

    // ==================== 封面 / 元数据 / 删除 ====================

    /**
     * 上传封面（by uploadId），写入 session.coverUrl。
     * OSS 属于外部 IO，不放进数据库事务；DB 更新失败时删除刚上传的对象做补偿。
     */
    public String uploadCoverByUploadId(String uploadId, MultipartFile cover, Long userId) {
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) throw new BusinessException(404, "上传会话不存在");
        if (!session.getUserId().equals(userId)) throw new BusinessException(403, "无权操作");
        if (!"uploading".equals(session.getStatus())) {
            throw new BusinessException(409, "当前状态不允许修改封面");
        }

        String contentType = cover.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException(400, "只支持图片文件");
        }

        String coverUrl = ossUtil.uploadCover(cover, userId);
        try {
            session.setCoverUrl(coverUrl);
            session.setUpdatedAt(LocalDateTime.now());
            uploadSessionMapper.updateById(session);
        } catch (Exception e) {
            // 补偿：数据库更新失败时删除刚上传的 OSS 对象，避免孤儿文件
            ossUtil.deleteFile(coverUrl);
            throw new BusinessException(500, "封面保存失败，请重试");
        }
        log.info("封面上传成功(by uploadId): uploadId={}, url={}", uploadId, coverUrl);
        return coverUrl;
    }

    /** 保存标题/简介到 upload_sessions */
    public void saveUploadMeta(String uploadId, String title, String description, Long userId) {
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) throw new BusinessException(404, "上传会话不存在");
        if (!session.getUserId().equals(userId)) throw new BusinessException(403, "无权操作");
        if (!"uploading".equals(session.getStatus())) {
            throw new BusinessException(409, "当前状态不允许修改投稿信息");
        }

        session.setTitle(title);
        session.setDescription(description);
        session.setUpdatedAt(LocalDateTime.now());
        uploadSessionMapper.updateById(session);
    }

    /**
     * 取消上传：删除上传会话，并清理 Redis 分片标记、临时分片目录和已上传的 OSS 封面。
     * 已完成的投稿不允许取消。
     */
    @Transactional
    public void cancelUpload(String uploadId, Long userId) {
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) {
            return;
        }
        if (!session.getUserId().equals(userId)) {
            throw new BusinessException(403, "无权操作此上传任务");
        }
        if ("completed".equals(session.getStatus())) {
            throw new BusinessException(409, "投稿已完成，无法取消");
        }

        String coverUrl = session.getCoverUrl();
        uploadSessionMapper.deleteById(uploadId);

        afterCommit(() -> {
            // Redis 只是上传阶段的幂等标记，清理失败不影响取消结果
            try {
                redisTemplate.delete(CHUNK_KEY_PREFIX + uploadId);
            } catch (Exception e) {
                log.warn("清理 Redis 分片标记失败: uploadId={}", uploadId, e);
            }
            try {
                deleteTempDir(uploadId);
            } catch (IOException e) {
                log.warn("清理上传临时目录失败: uploadId={}", uploadId, e);
            }
            if (coverUrl != null && !coverUrl.isBlank()) {
                try {
                    ossUtil.deleteFile(coverUrl);
                } catch (Exception e) {
                    log.warn("删除 OSS 封面失败: url={}", coverUrl, e);
                }
            }
        });
    }

    /**
     * 删除自己的视频：数据库删除在事务内，缓存/文件/OSS/ES 清理放到提交后。
     * 避免事务回滚时文件或缓存已被删除造成不一致。
     */
    @Transactional
    public void delete(Long videoId, Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "请登录");
        }
        VideoEntity video = videoMapper.selectById(videoId);
        if (video == null) {
            throw new BusinessException(404, "视频不存在");
        }
        if (!video.getUserId().equals(userId)) {
            throw new BusinessException(403, "只能删除自己的视频");
        }

        videoMapper.deleteById(videoId);

        String videoUrl = video.getVideoUrl();
        String coverUrl = video.getCover();
        afterCommit(() -> {
            // 缓存
            videoPlayService.evictHotCache(videoId);
            // 本地视频文件
            try {
                if (videoUrl != null && !videoUrl.isEmpty()) {
                    String fileName = videoUrl.substring(videoUrl.lastIndexOf("/") + 1);
                    Files.deleteIfExists(resolveVideoDir().resolve(fileName));
                }
            } catch (IOException e) {
                log.warn("删除视频文件失败: {}", videoUrl, e);
            }
            // OSS 封面
            if (coverUrl != null && !coverUrl.isBlank()) {
                ossUtil.deleteFile(coverUrl);
            }
            // ES
            videoSyncService.delete(videoId);
        });
    }

    /**
     * 有事务则提交后执行，否则立即执行。
     *
     * <p>提交后的清理（Redis / 本地文件 / OSS / ES）属于旁路操作，
     * 一旦抛异常会让“数据库已经改成功”的请求返回 500，
     * 因此统一在这里兜底吞掉异常并记录日志。</p>
     */
    private void afterCommit(Runnable action) {
        Runnable safeAction = () -> {
            try {
                action.run();
            } catch (Exception e) {
                log.error("事务提交后的清理任务执行失败（已忽略，不影响主流程）", e);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    safeAction.run();
                }
            });
        } else {
            safeAction.run();
        }
    }
}
