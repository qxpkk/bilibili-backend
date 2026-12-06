package com.bilibili.backend.controller;

import com.bilibili.backend.common.Result;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.service.HomeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 首页公开数据：轮播、热搜。 */
@RestController
@RequestMapping("/api")
public class
HomeController {

    private final HomeService homeService;

    public HomeController(HomeService homeService) {
        this.homeService = homeService;
    }

    /** 首页轮播列表 */
    @GetMapping("/banners")
    public Result<List<Dtos.BannerItem>> banners() {
        return Result.ok(homeService.banners());
    }

    /** 热搜词列表 */
    @GetMapping("/search/hot")
    public Result<List<String>> hotWords() {
        return Result.ok(homeService.hotWords());
    }
}
