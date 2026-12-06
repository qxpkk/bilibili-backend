package com.bilibili.backend.service;

import com.bilibili.backend.dto.Dtos.UserBrief;
import com.bilibili.backend.dto.Dtos.UserProfile;
import com.bilibili.backend.dto.Dtos.VideoItem;
import com.bilibili.backend.entity.UserEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.util.AvatarUtil;
import com.bilibili.backend.util.CoverUtil;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 实体 -> 出参 VO 的转换器，统一处理占位图、时间格式、标签等展示逻辑。
 */
@Component
public class VideoAssembler {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

//    用户简要信息（id + 昵称 + 头像），头像为空时生成默认头像
    public UserBrief toBrief(UserEntity user) {
        if (user == null) {
            return new UserBrief(null, "已注销", "");
        }
        String avatar = user.getAvatar() == null || user.getAvatar().isBlank()
                ? AvatarUtil.generate(user.getNickname(), user.getUserId())
                : user.getAvatar();
        return new UserBrief(user.getUserId(), user.getNickname(), avatar);
    }
//    完整用户主页信息，包含横幅渐变色、等级、签名、统计数据等
    public UserProfile toProfile(UserEntity user, long videoCount, long favoriteCount, long follows, long fans) {
        String avatar = user.getAvatar() == null || user.getAvatar().isBlank()
                ? AvatarUtil.generate(user.getNickname(), user.getUserId())
                : user.getAvatar();
        return new UserProfile(
                user.getUserId(),
                user.getNickname(),
                avatar,
                List.of(value(user.getBannerStart(), "#7f7fd5"), value(user.getBannerEnd(), "#91eae4")),
                value(user.getLevel(), 1),
                value(user.getSignature(), ""),
                value(user.getIntro(), ""),
                follows,
                fans,
                value(user.getLikesCount(), 0L),
                user.getRegisterTime() == null ? "" : DATE.format(user.getRegisterTime()),
                value(user.getCity(), ""),
                videoCount,
                favoriteCount);
    }

    /**
     * 实体转视频 VO。
     *
     * @param tags       已批量查询好的标签
     * @param progress   播放进度（秒），无进度传 null
     * @param hasHistory 是否有观看记录
     */
    public VideoItem toVideoItem(VideoEntity video, UserEntity owner,
                                 List<String> tags, Integer progress, Boolean hasHistory) {
        String cover = video.getCover() == null || video.getCover().isBlank()
                ? CoverUtil.generate(video.getTitle(), video.getVideoId())
                : video.getCover();
        List<String> safeTags = tags == null ? List.of() : tags;

        return new VideoItem(
                video.getVideoId(),
                video.getTitle(),
                toBrief(owner),
                cover,
                video.getVideoUrl(),
                value(video.getPlays(), 0L),
                value(video.getDuration(), 0),
                video.getPublishTime() == null ? "" : DATE.format(video.getPublishTime()),
                video.getPublishTime() == null ? "" : DATE_TIME.format(video.getPublishTime()),
                safeTags,
                value(video.getDescription(), ""),
                value(video.getLikesCount(), 0L),
                value(video.getCoinsCount(), 0L),
                value(video.getFavoritesCount(), 0L),
                value(video.getSharesCount(), 0L),
                value(video.getDanmakuCount(), 0L),
                progress,
                hasHistory != null && hasHistory);
    }

    private static String value(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }

    private static int value(Integer v, int fallback) {
        return v == null ? fallback : v;
    }

    private static long value(Long v, long fallback) {
        return v == null ? fallback : v;
    }
}
