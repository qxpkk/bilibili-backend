package com.bilibili.backend.controller;

import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.InteractionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 三连接口：点赞/投币/收藏。 */
@RestController
@RequestMapping("/api/videos/{videoId}")
public class InteractionController {

    private final InteractionService interactionService;

    public InteractionController(InteractionService interactionService) {
        this.interactionService = interactionService;
    }

    /** 点赞（幂等） */
    @PostMapping("/like")
    public Result<Dtos.LikeResult> like(@PathVariable Long videoId, HttpServletRequest request) {
        return Result.ok(interactionService.like(CurrentUser.require(request), videoId, true));
    }

    /** 取消点赞 */
    @DeleteMapping("/like")
    public Result<Dtos.LikeResult> unlike(@PathVariable Long videoId, HttpServletRequest request) {
        return Result.ok(interactionService.like(CurrentUser.require(request), videoId, false));
    }

    /** 投币（每视频仅一次） */
    @PostMapping("/coin")
    public Result<Dtos.CoinResult> coin(@PathVariable Long videoId, HttpServletRequest request) {
        return Result.ok(interactionService.coin(CurrentUser.require(request), videoId));
    }

    /** 收藏 */
    @PostMapping("/favorite")
    public Result<Dtos.FavoriteResult> favorite(@PathVariable Long videoId, HttpServletRequest request) {
        return Result.ok(interactionService.favorite(CurrentUser.require(request), videoId, true));
    }

    /** 取消收藏 */
    @DeleteMapping("/favorite")
    public Result<Dtos.FavoriteResult> unfavorite(@PathVariable Long videoId, HttpServletRequest request) {
        return Result.ok(interactionService.favorite(CurrentUser.require(request), videoId, false));
    }
}
