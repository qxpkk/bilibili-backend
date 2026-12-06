package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.UserEntity;
import com.bilibili.backend.entity.UserFollowEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.entity.VideoInteractionEntity;
import com.bilibili.backend.entity.VideoTagEntity;
import com.bilibili.backend.mapper.UserFollowMapper;
import com.bilibili.backend.mapper.UserMapper;
import com.bilibili.backend.mapper.VideoInteractionMapper;
import com.bilibili.backend.mapper.VideoMapper;
import com.bilibili.backend.mapper.VideoTagMapper;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.util.OssUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

/** 用户空间：资料、投稿、收藏、关注。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final VideoMapper videoMapper;
    private final VideoInteractionMapper interactionMapper;
    private final UserFollowMapper followMapper;
    private final VideoTagMapper videoTagMapper;
    private final VideoPlayProgressService videoPlayProgressService;
    private final VideoAssembler assembler;
    private final OssUtil ossUtil;


//    获取用户个人主页信息，包括视频数、收藏数、关注数、粉丝数等
    public Dtos.UserProfile getProfile(Long userId) {
        UserEntity user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        long videoCount = videoMapper.selectCount(Wrappers.<VideoEntity>lambdaQuery()
                .eq(VideoEntity::getUserId, userId)
                .eq(VideoEntity::getStatus, 1));
        long favoriteCount = interactionMapper.selectCount(Wrappers.<VideoInteractionEntity>lambdaQuery()
                .eq(VideoInteractionEntity::getUserId, userId)
                .eq(VideoInteractionEntity::getInteractionType, "favorite"));
        // 冗余计数优先使用 users 表（种子数据里预置了演示粉丝量），
        // 关注关系变化时 follow() 会同步维护这两列
        long follows = user.getFollowsCount() == null ? 0 : user.getFollowsCount();
        long fans = user.getFansCount() == null ? 0 : user.getFansCount();
        return assembler.toProfile(user, videoCount, favoriteCount, follows, fans);
    }

//    获取用户发布的视频列表，支持按热度或时间排序
    public List<Dtos.VideoItem> listUserVideos(Long userId, String sort) {
        UserEntity owner = userMapper.selectById(userId);
        if (owner == null) {
            throw new BusinessException(404, "用户不存在");
        }
        List<VideoEntity> videos = videoMapper.selectList(Wrappers.<VideoEntity>lambdaQuery()
                .eq(VideoEntity::getUserId, userId)
//                .eq(VideoEntity::getStatus, 1)
                .orderByDesc("hot".equals(sort)
                        ? VideoEntity::getPlays
                        : VideoEntity::getPublishTime));
        return toVideoItems(videos);
    }


//    获取用户收藏的视频列表
    public List<Dtos.VideoItem> listFavorites(Long userId) {
        UserEntity owner = userMapper.selectById(userId);
        if (owner == null) {
            throw new BusinessException(404, "用户不存在");
        }
        List<VideoInteractionEntity> favorites = interactionMapper.selectList(
                Wrappers.<VideoInteractionEntity>lambdaQuery()
                        .eq(VideoInteractionEntity::getUserId, userId)
                        .eq(VideoInteractionEntity::getInteractionType, "favorite")
                        .orderByDesc(VideoInteractionEntity::getInteractionId));
        if (favorites.isEmpty()) {
            return List.of();
        }

        // 批量查询收藏视频，并按收藏时间顺序返回
        List<Long> videoIds = favorites.stream().map(VideoInteractionEntity::getVideoId).distinct().toList();
        Map<Long, VideoEntity> videoMap = videoMapper.selectBatchIds(videoIds).stream()
                .collect(java.util.stream.Collectors.toMap(VideoEntity::getVideoId, v -> v));
        List<VideoEntity> videos = favorites.stream()
                .map(favorite -> videoMap.get(favorite.getVideoId()))
                .filter(java.util.Objects::nonNull)
                .toList();
        return toVideoItems(videos);
    }

    /** 关注状态查询；followerId 为 null 表示匿名，返回未关注。 */
    public Dtos.FollowResult getFollowStatus(Long followerId, Long followingId) {
        boolean following = followerId != null && followMapper.selectCount(
                Wrappers.<UserFollowEntity>lambdaQuery()
                        .eq(UserFollowEntity::getFollowerId, followerId)
                        .eq(UserFollowEntity::getFollowingId, followingId)) > 0;
        UserEntity target = userMapper.selectById(followingId);
        long fans = target == null || target.getFansCount() == null
                ? 0
                : target.getFansCount();
        return new Dtos.FollowResult(following, fans);
    }


    /**
     * 关注/取消关注。
     *
     * <p>并发安全：以插入/删除的影响行数决定是否修改计数，
     * 唯一索引保证同一关系只有一条记录，避免重复加减。</p>
     */
    @Transactional
    public Dtos.FollowResult follow(Long followerId, Long followingId, boolean follow) {
        if (followerId.equals(followingId)) {
            throw new BusinessException(422, "不能关注自己");
        }
        if (userMapper.selectById(followingId) == null) {
            throw new BusinessException(404, "用户不存在");
        }

        if (follow) {
            UserFollowEntity record = new UserFollowEntity();
            record.setFollowerId(followerId);
            record.setFollowingId(followingId);
            record.setCreateTime(LocalDateTime.now());
            try {
                // 只有真正插入成功才增加计数，重复关注不会重复累加
                if (followMapper.insert(record) > 0) {
                    changeFansCount(followingId, 1);
                    changeFollowsCount(followerId, 1);
                }
            } catch (DuplicateKeyException ignored) {
                // 已关注，保持幂等
            }
        } else {
            // 只有真正删除成功才减少计数，避免并发取关重复递减
            int deleted = followMapper.delete(Wrappers.<UserFollowEntity>lambdaQuery()
                    .eq(UserFollowEntity::getFollowerId, followerId)
                    .eq(UserFollowEntity::getFollowingId, followingId));
            if (deleted > 0) {
                changeFansCount(followingId, -1);
                changeFollowsCount(followerId, -1);
            }
        }
        return getFollowStatus(followerId, followingId);
    }

    private void changeFansCount(Long userId, int delta) {
        userMapper.update(null, Wrappers.<UserEntity>lambdaUpdate()
                .eq(UserEntity::getUserId, userId)
                .setSql("fans_count = GREATEST(0, fans_count + " + delta + ")"));
    }

    private void changeFollowsCount(Long userId, int delta) {
        userMapper.update(null, Wrappers.<UserEntity>lambdaUpdate()
                .eq(UserEntity::getUserId, userId)
                .setSql("follows_count = GREATEST(0, follows_count + " + delta + ")"));
    }

    /**
     * 批量把视频实体转换为前端使用的 VO：
     * 作者、标签、播放进度都批量查询，避免列表 N+1。
     */
    public List<Dtos.VideoItem> toVideoItems(List<VideoEntity> videos) {
        if (videos == null || videos.isEmpty()) {
            return List.of();
        }
        // 一次性加载作者
        List<Long> ownerIds = videos.stream().map(VideoEntity::getUserId).distinct().toList();
        Map<Long, UserEntity> owners = new LinkedHashMap<>();
        if (!ownerIds.isEmpty()) {
            userMapper.selectBatchIds(ownerIds).forEach(user -> owners.put(user.getUserId(), user));
        }

        List<Long> videoIds = videos.stream().map(VideoEntity::getVideoId).distinct().toList();
        // 一次性加载标签
        Map<Long, List<String>> tagMap = videoTagMapper.selectList(
                        Wrappers.<VideoTagEntity>lambdaQuery()
                                .in(VideoTagEntity::getVideoId, videoIds)
                                .orderByAsc(VideoTagEntity::getTagId))
                .stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        VideoTagEntity::getVideoId,
                        java.util.stream.Collectors.mapping(VideoTagEntity::getTagName,
                                java.util.stream.Collectors.toList())));
        // 一次性读取当前用户播放进度（Redis 异常内部已降级为空）
        Map<Long, VideoPlayProgressService.PlayProgress> progressMap =
                videoPlayProgressService.getProgressBatch(CurrentUser.get(), videoIds);

        return videos.stream()
                .map(video -> {
                    VideoPlayProgressService.PlayProgress progress = progressMap.get(video.getVideoId());
                    return assembler.toVideoItem(
                            video,
                            owners.get(video.getUserId()),
                            tagMap.getOrDefault(video.getVideoId(), List.of()),
                            progress == null ? null : progress.getProgress(),
                            progress != null && progress.getHasHistory());
                })
                .toList();
    }

//修改头像阿里云Oss
    public String avatarResult(HttpServletRequest request,
                                          MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的图片");
        }

        Long userId = CurrentUser.require(request);

        UserEntity user = userMapper.selectById(userId);

        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        // 旧头像
        String oldAvatar = user.getAvatar();

        String avatarUrl = null;
        try {
            // 先上传 OSS，再更新数据库；DB 失败时补偿删除新头像
            avatarUrl = ossUtil.uploadAvatar(file, userId);
            UserEntity updateUser = new UserEntity();
            updateUser.setUserId(userId);
            updateUser.setAvatar(avatarUrl);
            try {
                userMapper.updateById(updateUser);
            } catch (Exception e) {
                ossUtil.deleteFile(avatarUrl);
                throw e;
            }

            if (oldAvatar != null && !oldAvatar.isEmpty()) {
                try {
                    ossUtil.deleteFile(oldAvatar);
                } catch (Exception e) {
                    log.warn("删除旧头像失败，不影响主流程: {}", oldAvatar, e);
                }
            }

//            return new Dtos.AvatarResult(avatarUrl);
            return avatarUrl;
        } catch (BusinessException e) {
            // OSS 不可用等业务异常原样抛出（例如 503），保留可读错误信息
            throw e;
        } catch (Exception e) {
            log.error("头像上传失败，userId: {}", userId, e);
            throw new BusinessException(500, "头像上传失败，请稍后重试");
        }

    }

}
