package com.bilibili.backend.controller;

import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** 用户空间：资料、投稿、收藏、关注。 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    /** 用户空间资料 */
    @GetMapping("/{userId}")
    public Result<Dtos.UserProfile> profile(@PathVariable Long userId) {
        return Result.ok(userService.getProfile(userId));
    }

    /** 用户投稿列表（sort=latest/hot） */
    @GetMapping("/{userId}/videos")
    public Result<List<Dtos.VideoItem>> videos(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "latest") String sort) {
        return Result.ok(userService.listUserVideos(userId, sort));
    }

    /** 用户收藏列表 */
    @GetMapping("/{userId}/favorites")
    public Result<List<Dtos.VideoItem>> favorites(@PathVariable Long userId) {
        return Result.ok(userService.listFavorites(userId));
    }

    /** 关注状态（匿名返回未关注） */
    @GetMapping("/{userId}/follow")
    public Result<Dtos.FollowResult> followStatus(
            @PathVariable Long userId,
            HttpServletRequest request) {
        return Result.ok(userService.getFollowStatus(CurrentUser.get(request), userId));
    }

    /** 关注新用户 */
    @PostMapping("/{userId}/follow")
    public Result<Dtos.FollowResult> follow(@PathVariable Long userId, HttpServletRequest request) {
        return Result.ok(userService.follow(CurrentUser.require(request), userId, true));
    }

    /** 取消关注 */
    @DeleteMapping("/{userId}/follow")
    public Result<Dtos.FollowResult> unfollow(@PathVariable Long userId, HttpServletRequest request) {
        return Result.ok(userService.follow(CurrentUser.require(request), userId, false));
    }

    /** 修改头像 */
    @PostMapping("/avatar")
    public Result<String> uploadAvatar(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file) {
        return Result.ok(userService.avatarResult(request, file));
    }
}
