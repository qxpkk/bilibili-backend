package com.bilibili.backend.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bilibili.backend.dto.Dtos;
import com.bilibili.backend.entity.BannerEntity;
import com.bilibili.backend.entity.HotWordEntity;
import com.bilibili.backend.mapper.BannerMapper;
import com.bilibili.backend.mapper.HotWordMapper;
import org.springframework.stereotype.Service;

import java.util.List;

/** 首页内容：轮播、热搜。 */
@Service
public class HomeService {

    private final BannerMapper bannerMapper;
    private final HotWordMapper hotWordMapper;

    public HomeService(BannerMapper bannerMapper, HotWordMapper hotWordMapper) {
        this.bannerMapper = bannerMapper;
        this.hotWordMapper = hotWordMapper;
    }

    /** 查询启用中的首页轮播 */
    public List<Dtos.BannerItem> banners() {
        return bannerMapper.selectList(Wrappers.<BannerEntity>lambdaQuery()
                        .eq(BannerEntity::getEnabled, 1)
                        .orderByAsc(BannerEntity::getSortOrder))
                .stream()
                .map(banner -> new Dtos.BannerItem(
                        banner.getBannerId(),
                        banner.getTitle(),
                        banner.getSubtitle(),
                        banner.getTag(),
                        List.of(banner.getGradientStart(), banner.getGradientEnd()),
                        banner.getUrl()))
                .toList();
    }

    /** 按搜索热度返回热搜词 */
    public List<String> hotWords() {
        return hotWordMapper.selectList(Wrappers.<HotWordEntity>lambdaQuery()
                        .orderByDesc(HotWordEntity::getSearchCount)
                        .last("LIMIT 10"))
                .stream()
                .map(HotWordEntity::getWord)
                .toList();
    }
}
