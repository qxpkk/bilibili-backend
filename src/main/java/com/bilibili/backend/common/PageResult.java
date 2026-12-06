package com.bilibili.backend.common;

import java.util.List;

/** 通用分页结果（评论等接口使用） */
public record PageResult<T>(List<T> list, long total, int page, int pageSize) {
}
