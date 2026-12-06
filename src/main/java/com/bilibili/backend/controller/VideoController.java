package com.bilibili.backend.controller;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UploadSessionEntity;
import com.bilibili.backend.mapper.UploadSessionMapper;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.InteractionService;
import com.bilibili.backend.service.VideoService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.bilibili.backend.config.RabbitMQConfig.*;

/**
 * 视频接口：列表搜索、详情、相关推荐、三连状态，
 * 以及投稿相关的初始化/分片/合并/封面/信息保存/删除。
 */
@RestController
@RequestMapping("/api/videos")
@RequiredArgsConstructor
@Slf4j
public class VideoController {

    private final VideoService videoService;
    private final InteractionService interactionService;
    private final RabbitTemplate rabbitTemplate;
    private final UploadSessionMapper uploadSessionMapper;


    /**
     * 视频列表（支持关键词搜索 + 分页）
     *
     * @param keyword  搜索关键词，可选；不传则查询全部视频
     * @param page     页码，默认第 1 页
     * @param pageSize 每页条数，默认 12 条
     * @return 分页后的视频列表结果（含视频列表和分页信息）
     */
    @GetMapping
    public Result<Dtos.VideoListResult> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int pageSize) {
        return Result.ok(videoService.list(keyword, page, pageSize));
    }

    /**
     * 视频详情
     *
     * @param videoId 视频 ID（路径参数）
     * @return 单个视频的详细信息
     */
    @GetMapping("/{videoId}")
    public Result<Dtos.VideoItem> detail(@PathVariable Long videoId) {
        return Result.ok(videoService.detail(videoId));
    }

    /**
     * 相关推荐视频
     *
     * @param videoId 当前视频 ID（路径参数）
     * @param limit   返回条数，默认 12 条
     * @return 与当前视频相关的推荐视频列表
     */
    @GetMapping("/{videoId}/related")
    public Result<List<Dtos.VideoItem>> related(
            @PathVariable Long videoId,
            @RequestParam(defaultValue = "12") int limit) {
        return Result.ok(videoService.related(videoId, limit));
    }

    /**
     * 当前用户对该视频的点赞/投币/收藏状态（需登录，拦截器已保证）
     *
     * @param videoId 视频 ID（路径参数）
     * @param request HTTP 请求，用于获取当前登录用户
     * @return 互动状态（是否已点赞、投币、收藏等）
     */
    @GetMapping("/{videoId}/interaction")
    public Result<Dtos.InteractionStatus> interaction(
            @PathVariable Long videoId,
            HttpServletRequest request) {
        return Result.ok(interactionService.status(CurrentUser.require(request), videoId));
    }

    /**
     * 视频上传初始化
     * 上传第一步：客户端提交视频元信息，服务端返回上传凭证
     * （如 uploadId、预签名 URL、分片信息等），后续再进行分片上传。
     *
     * @param request     上传初始化请求体（含文件名、大小、标题等元信息，带参数校验）
     * @param httpRequest HTTP 请求，用于获取当前登录用户
     * @return 上传初始化响应（上传所需凭证/信息）
     */
    @PostMapping("/upload/init")
    public Result<Dtos.InitUploadResponse> init(@Valid @RequestBody Dtos.InitUploadRequest request,
                                                HttpServletRequest httpRequest) {
        return Result.ok(videoService.initUpload(request, httpRequest));
    }


    /**
     * 上传分片
     */
    @PostMapping("/upload/chunk")
    public Result<Void> uploadChunk(
            @RequestParam("uploadId") String uploadId,
            @RequestParam("index") Integer index,
            @RequestParam("chunk") MultipartFile chunk,
            HttpServletRequest httpRequest) {

        Long userId = CurrentUser.require(httpRequest);
        videoService.uploadChunk(uploadId, index, chunk, userId);
        return Result.ok();
    }

    /**
     * 完成上传（合并分片）
     * POST /api/video/upload/complete
     */
    @PostMapping("/upload/complete")
    public Result<String> completeUpload(
            @Valid @RequestBody Dtos.CompleteUploadRequest request,
            HttpServletRequest httpRequest) {

        Long userId = CurrentUser.require(httpRequest);
        String uploadId = request.uploadId();

        // 1. 检查上传会话是否存在
        UploadSessionEntity session = uploadSessionMapper.selectById(uploadId);
        if (session == null) {
            return Result.error(404,"上传会话不存在");
        }

        // 2. 检查用户权限
        if (!session.getUserId().equals(userId)) {
            return Result.error(404,"无权操作此上传任务");
        }

        // 3. 检查是否已完成
        if ("completed".equals(session.getStatus())) {
            return Result.error(404,"视频已完成合并");
        }

        // 抢占 uploading -> processing，保证同一个 uploadId 只会入队/合并一次
        int rows = uploadSessionMapper.casStatus(uploadId, "processing", "uploading");
        if (rows == 0) {
            return Result.error(409, "任务正在处理中或已完成");
        }


        // 5. 发送 MQ 消息；若 RabbitMQ 暂不可用则退回本地异步合并（仍为异步，不阻塞请求）
        Dtos.CompleteMessage message = new Dtos.CompleteMessage(uploadId, userId);
        try {
            rabbitTemplate.convertAndSend(
                    VIDEO_EXCHANGE,          // 交换机
                    COMPLETE_ROUTING_KEY,    // 路由键
                    message
            );
        } catch (Exception e) {
            log.warn("RabbitMQ 暂不可用，切换为本地异步合并任务: uploadId={}", uploadId, e);
            CompletableFuture.runAsync(() -> mergeUploadSafely(uploadId, userId));
        }
        log.info("合并任务已提交: uploadId={}", uploadId);
        return Result.ok("正在上传");
    }

    /** RabbitMQ 不可用时的本地异步合并（异常时把会话标记为 failed） */
    private void mergeUploadSafely(String uploadId, Long userId) {
        try {
            videoService.completeUpload(uploadId, userId);
            log.info("本地异步合并成功: uploadId={}", uploadId);
        } catch (Exception e) {
            log.error("本地异步合并失败: uploadId={}", uploadId, e);
            // 条件更新，避免覆盖已经完成的状态
            uploadSessionMapper.update(null,
                    Wrappers.<UploadSessionEntity>lambdaUpdate()
                            .eq(UploadSessionEntity::getUploadId, uploadId)
                            .in(UploadSessionEntity::getStatus,
                                    java.util.List.of("processing", "merging"))
                            .set(UploadSessionEntity::getStatus, "failed"));
        }
    }

    /** 用 uploadId 传封面（合并前就能传） */
    @PostMapping("/cover/by-upload")
    public Result<Dtos.CoverResponse> uploadCoverByUploadId(
            @RequestParam("uploadId") String uploadId,
            @RequestParam("cover") MultipartFile cover,
            HttpServletRequest httpRequest) {

        Long userId = CurrentUser.require(httpRequest);
        String coverUrl = videoService.uploadCoverByUploadId(uploadId, cover, userId);
        return Result.ok(new Dtos.CoverResponse(coverUrl));
    }

    @PostMapping("/upload/meta")
    public Result<Void> saveUploadMeta(
            @Valid @RequestBody Dtos.SaveUploadMetaRequest request,
            HttpServletRequest httpRequest) {

        Long userId = CurrentUser.require(httpRequest);
        videoService.saveUploadMeta(
                request.uploadId(),
                request.title(),
                request.description(),
                userId
        );
        return Result.ok();
    }

    /** 取消未完成的上传，清理分片、临时文件与封面 */
    @DeleteMapping("/upload/{uploadId}")
    public Result<Void> cancelUpload(@PathVariable String uploadId, HttpServletRequest httpRequest) {
        videoService.cancelUpload(uploadId, CurrentUser.require(httpRequest));
        return Result.ok();
    }

    @DeleteMapping("/{videoId}")
    public Result<Void> deleteVideo(
        @PathVariable Long videoId,
        HttpServletRequest httpRequest){

        Long  userId = CurrentUser.require(httpRequest);
        videoService.delete(videoId,userId);
        return Result.ok();
    }

}
