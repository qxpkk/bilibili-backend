package com.bilibili.backend.controller;

import com.bilibili.backend.common.PageResult;
import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.CommentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 评论接口。 */
@RestController
@RequestMapping("/api")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    /** 评论分页：一级评论 + 楼中楼回复 */
    @GetMapping("/videos/{videoId}/comments")
    public Result<PageResult<Dtos.CommentItem>> list(
            @PathVariable Long videoId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize) {
        return Result.ok(commentService.list(videoId, page, pageSize));
    }

    /** 发表评论或回复（parentId 为空表示一级评论） */
    @PostMapping("/videos/{videoId}/comments")
    public Result<Dtos.CommentItem> post(
            @PathVariable Long videoId,
            @RequestBody Dtos.CommentRequest request,
            HttpServletRequest http) {
        return Result.ok(commentService.post(
                CurrentUser.require(http),
                videoId,
                request.content(),
                request.parentId()));
    }

}
