package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.bilibili.backend.common.BusinessException;
import com.bilibili.backend.common.PageResult;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.CommentEntity;
import com.bilibili.backend.entity.UserEntity;
import com.bilibili.backend.entity.VideoEntity;
import com.bilibili.backend.mapper.CommentMapper;
import com.bilibili.backend.mapper.UserMapper;
import com.bilibili.backend.mapper.VideoMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 评论：分页查询（含楼中楼）、发布、回复、删除。 */
@Service
public class CommentService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final CommentMapper commentMapper;
    private final UserMapper userMapper;
    private final VideoMapper videoMapper;
    private final VideoAssembler assembler;

    public CommentService(
            CommentMapper commentMapper,
            UserMapper userMapper,
            VideoMapper videoMapper,
            VideoAssembler assembler) {
        this.commentMapper = commentMapper;
        this.userMapper = userMapper;
        this.videoMapper = videoMapper;
        this.assembler = assembler;
    }

    /** 分页查询一级评论，并批量填充楼中楼回复 */
    public PageResult<Dtos.CommentItem> list(Long videoId, int pageNum, int pageSize) {
        if (videoMapper.selectById(videoId) == null) {
            throw new BusinessException(404, "视频不存在");
        }
        pageNum = Math.max(1, pageNum);
        pageSize = Math.min(100, Math.max(1, pageSize));
        IPage<CommentEntity> page = commentMapper.selectPage(new Page<>(pageNum, pageSize),
                Wrappers.<CommentEntity>lambdaQuery()
                        .eq(CommentEntity::getVideoId, videoId)
                        .eq(CommentEntity::getParentId, 0L)
                        .eq(CommentEntity::getStatus, 1)
                        .orderByDesc(CommentEntity::getCreateTime));

        List<CommentEntity> roots = page.getRecords();
        Map<Long, UserEntity> users = loadUsers(roots);
        List<Dtos.CommentItem> items = roots.stream()
                .map(root -> toItem(root, users.get(root.getUserId())))
                .collect(Collectors.toCollection(ArrayList::new));
        fillReplies(items);
        return new PageResult<>(items, page.getTotal(), pageNum, pageSize);
    }

    /** 发布评论或回复；回复统一挂在其所属一级评论下 */
    public Dtos.CommentItem post(Long userId, Long videoId, String content, Long parentId) {
        if (content == null || content.trim().isEmpty()) {
            throw new BusinessException(422, "评论内容不能为空");
        }
        if (content.length() > 500) {
            throw new BusinessException(422, "评论不能超过 500 字");
        }
        VideoEntity video = videoMapper.selectById(videoId);
        if (video == null) {
            throw new BusinessException(404, "视频不存在");
        }
        Long rootParent = 0L;
        if (parentId != null && parentId != 0) {
            CommentEntity parent = commentMapper.selectById(parentId);
            if (parent == null || !parent.getVideoId().equals(videoId)) {
                throw new BusinessException(422, "回复的评论不存在");
            }
            // 统一挂在被回复的评论下（楼中楼展示规则）
            rootParent = parent.getParentId() == null || parent.getParentId() == 0
                    ? parent.getCommentId()
                    : parent.getParentId();
        }
        CommentEntity comment = new CommentEntity();
        comment.setVideoId(videoId);
        comment.setUserId(userId);
        comment.setParentId(rootParent);
        comment.setContent(content.trim());
        comment.setLikes(0);
        comment.setStatus(1);
        comment.setCreateTime(LocalDateTime.now());
        commentMapper.insert(comment);

        UserEntity user = userMapper.selectById(userId);
        return new Dtos.CommentItem(
                comment.getCommentId(),
                assembler.toBrief(user),
                comment.getContent(),
                0,
                FORMATTER.format(comment.getCreateTime()),
                List.of());
    }

    private void fillReplies(List<Dtos.CommentItem> roots) {
        List<Long> rootIds = roots.stream().map(Dtos.CommentItem::id).toList();
        if (rootIds.isEmpty()) {
            return;
        }
        List<CommentEntity> replies = commentMapper.selectList(Wrappers.<CommentEntity>lambdaQuery()
                .in(CommentEntity::getParentId, rootIds)
                .eq(CommentEntity::getStatus, 1)
                .orderByAsc(CommentEntity::getCreateTime));
        Map<Long, UserEntity> users = loadUsers(replies);
        Map<Long, List<Dtos.CommentItem>> byParent = replies.stream()
                .collect(Collectors.groupingBy(
                        CommentEntity::getParentId,
                        Collectors.mapping(reply -> toItem(reply, users.get(reply.getUserId())),
                                Collectors.toList())));
        for (Dtos.CommentItem root : roots) {
            if (byParent.containsKey(root.id())) {
                // CommentItem 是不可变 record，需要重建
                int index = roots.indexOf(root);
                roots.set(index, new Dtos.CommentItem(
                        root.id(), root.user(), root.content(), root.likes(),
                        root.time(), byParent.get(root.id())));
            }
        }
    }

    private Dtos.CommentItem toItem(CommentEntity comment, UserEntity user) {
        return new Dtos.CommentItem(
                comment.getCommentId(),
                assembler.toBrief(user),
                comment.getContent(),
                comment.getLikes() == null ? 0 : comment.getLikes(),
                comment.getCreateTime() == null ? "" : FORMATTER.format(comment.getCreateTime()),
                List.of());
    }

    private Map<Long, UserEntity> loadUsers(List<CommentEntity> comments) {
        List<Long> ids = comments.stream().map(CommentEntity::getUserId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(UserEntity::getUserId, user -> user));
    }
}
