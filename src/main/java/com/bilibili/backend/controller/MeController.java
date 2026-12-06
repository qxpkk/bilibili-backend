package com.bilibili.backend.controller;

import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.security.CurrentUser;
import com.bilibili.backend.service.HistoryService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 登录用户私有数据：观看历史。 */
@RestController
@RequestMapping("/api/me")
public class MeController {

    private final HistoryService historyService;

    public MeController(HistoryService historyService) {
        this.historyService = historyService;
    }

    /** 查询当前用户观看历史 */
    @GetMapping("/history")
    public Result<List<Dtos.HistoryEntry>> history(HttpServletRequest request) {
        return Result.ok(historyService.list(CurrentUser.require(request)));
    }

    /** 上报一条观看历史 */
    @PostMapping("/history")
    public Result<Void> add(@RequestBody Dtos.HistoryRequest body, HttpServletRequest request) {
        historyService.add(CurrentUser.require(request), body.videoId());
        return Result.ok();
    }

    /** 删除单条观看历史 */
    @DeleteMapping("/history/{videoId}")
    public Result<Void> deleteItem(@PathVariable Long videoId, HttpServletRequest request) {
        historyService.deleteItem(CurrentUser.require(request), videoId);
        return Result.ok();
    }

    /** 清空观看历史 */
    @DeleteMapping("/history")
    public Result<Void> clear(HttpServletRequest request) {
        historyService.clear(CurrentUser.require(request));
        return Result.ok();
    }
}
