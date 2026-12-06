package com.bilibili.backend.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

/**
 * 接口出参集中定义（record 不可变，Jackson 可直接序列化）。
 */
public final class Dtos {

    private Dtos() {
    }

    /* ---------------- 请求体 ---------------- */

    public record LoginRequest(String account, String password) {
    }

    public record RegisterRequest(String name, String phone, String password) {
    }

    public record CommentRequest(String content, Long parentId) {
    }

    public record HistoryRequest(Long videoId) {
    }

    /** UP 主 / 评论者轻量信息 */
    public record UserBrief(Long id, String name, String avatar) {
    }

    /** 用户空间资料（/api/users/{id}、登录返回 user） */
    public record UserProfile(
            Long id,
            String name,
            String avatar,
            List<String> banner,
            int level,
            String signature,
            String intro,
            long follows,
            long fans,
            long likes,
            String registerAt,
            String city,
            long videoCount,
            long favoriteCount) {
    }

    /** 视频卡片 / 详情数据 */
    public record VideoItem(
            Long id,
            String title,
            UserBrief owner,
            String cover,
            String videoUrl,
            long plays,
            int duration,
            String pubDate,
            String pubTime,
            List<String> tags,
            String desc,
            long likes,
            long coins,
            long favorites,
            long shares,
            long danmakuCount,
            Integer progress,          // 当前播放进度（秒），null表示没有观看记录
            Boolean hasHistory) {
    }

    /** 视频列表接口返回 */
    public record VideoListResult(
            List<VideoItem> list,
            long total,
            int page,
            int pageSize) {
    }

    /** 评论项（回复嵌套在 replies 中） */
    public record CommentItem(
            Long id,
            UserBrief user,
            String content,
            long likes,
            String time,
            List<CommentItem> replies) {
    }

    /** 首页轮播 */
    public record BannerItem(
            Long id,
            String title,
            String subtitle,
            String tag,
            List<String> gradient,
            String url) {
    }

    /** 当前用户三连状态 */
    public record InteractionStatus(boolean liked, boolean coined, boolean favorited) {
    }

    /** 点赞/取消点赞返回 */
    public record LikeResult(boolean liked, long likes) {
    }

    /** 投币返回 */
    public record CoinResult(boolean coined, long coins) {
    }

    /** 收藏返回 */
    public record FavoriteResult(boolean favorited, long favorites) {
    }

    /** 关注状态/关注操作返回 */
    public record FollowResult(boolean following, long fans) {
    }

    /** 登录/注册返回 */
    public record AuthResult(String token, UserProfile user) {
    }

    /** 观看历史：{ at, video }，与前端 src/types/interaction.ts 对齐 */
    public record HistoryEntry(long at, VideoItem video) {
    }

    /** 初始化上传请求 */
    public record InitUploadRequest(
            @NotBlank(message = "文件名不能为空") String fileName,
            @NotNull(message = "文件大小不能为空")
            @Positive(message = "文件大小必须大于 0")
            @Max(value = 2L * 1024 * 1024 * 1024, message = "视频不能超过 2GB")
            Long fileSize,
            String mimeType) {
    }

    /** 初始化上传响应 */
    public record InitUploadResponse(String uploadId, Integer chunkSize, Integer totalChunks) {
    }

    /** 完成上传请求 */
    public record CompleteUploadRequest(String uploadId) {
    }

//    完成封面上传
    public record CoverResponse(String coverUrl) {
    }

    public record CompleteMessage (
        String uploadId,  // 上传任务ID
        Long userId      // 用户ID
    ){
    }


    /** 上报播放进度请求 */
    public record ReportProgressRequest(
            @NotNull(message = "视频ID不能为空")
            Long videoId,

//            @NotNull(message = "播放进度不能为空")
            @Min(value = 0, message = "播放进度不能小于0")
            Integer progress,

//            @NotNull(message = "视频时长不能为空")
            @Min(value = 1, message = "视频时长必须大于0")
            Integer duration
    ) {}

    /** 播放进度响应 */
    public record ProgressResponse(
            Integer progress,
            Boolean hasHistory,
            String progressText
    ) {}

//    前端提交标题和简介时用的请求体
    public record SaveUploadMetaRequest(
            @NotBlank String uploadId,
            @NotBlank String title,
            String description
    ) {}

}
