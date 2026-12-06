package com.bilibili.backend.controller;

import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.VideoPlayProgressService;
import com.bilibili.backend.service.VideoPlayService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 播放相关接口：
 * 播放进度上报/读取/清除（Redis）以及播放量上报（Redis 增量，定时回写 MySQL）。
 */
@RestController
@RequestMapping("/api/video")
@RequiredArgsConstructor
@Slf4j
public class VideoPlayController {

    private final VideoPlayProgressService playProgressService;
    private final VideoPlayService videoPlayService;

    /**
     * 上报播放进度（前端定时调用）
     * POST /api/video/progress
     */
    @PostMapping("/progress")
    public Result<Void> reportProgress(
            HttpServletRequest request,
            @Valid @RequestBody Dtos.ReportProgressRequest req
    ) {
        Long userId = CurrentUser.get(request);
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }

        // 校验参数
        if (req.videoId() == null) {
            throw new BusinessException(400, "视频ID不能为空");
        }
        if (req.progress() == null || req.progress() < 0) {
            throw new BusinessException(400, "播放进度无效");
        }
        if (req.duration() == null || req.duration() <= 0) {
            throw new BusinessException(400, "视频时长无效");
        }

        // 防止异常数据
        Integer finalProgress = req.progress();
        if (finalProgress > req.duration()) {
            finalProgress = req.duration();
            log.warn("播放进度超过视频时长，已修正: progress={}, duration={}",
                    req.progress(), req.duration());
        }

        // 保存进度到 Redis
        playProgressService.saveProgress(
                userId,
                req.videoId(),
                finalProgress,
                req.duration()
        );

        log.info("上报播放进度: userId={}, videoId={}, progress={}/{}",
                userId, req.videoId(), req.progress(), req.duration());

        return  Result.ok();
    }
    /**
     * 获取视频播放进度
     * GET /api/video/progress?videoId=xxx
     */
    @GetMapping("/progress")
    public Result<Dtos.ProgressResponse> getProgress(
            HttpServletRequest request,
            @RequestParam Long videoId
    ) {
        Long userId = CurrentUser.get(request);

        // 未登录用户返回空进度
        if (userId == null) {
            return Result.ok(new Dtos.ProgressResponse(0, false, "00:00"));
        }

        VideoPlayProgressService.PlayProgress progress =
                playProgressService.getFullProgress(userId, videoId);

        return Result.ok(new Dtos.ProgressResponse(
                progress.getProgress(),
                progress.hasHistory(),
                progress.getFormattedProgress()
        ));
    }

    /**
     * 清除播放进度（看完视频或手动清除）
     * DELETE /api/video/progress?videoId=xxx
     */
    @DeleteMapping("/progress")
    public Result<Void> clearProgress(
            HttpServletRequest request,
            @RequestParam Long videoId
    ) {
        Long userId = CurrentUser.require(request);
        playProgressService.deleteProgress(userId, videoId);
        log.info("清除播放进度: userId={}, videoId={}", userId, videoId);
        return Result.ok();
    }

    /**
     * 记录播放量
     * @param videoId
     * @return
     */
    @PostMapping("/play")
    public Result<Void> recordPlay(@RequestParam Long videoId) {
        videoPlayService.recordPlay(videoId);
        return Result.ok();
    }
}
