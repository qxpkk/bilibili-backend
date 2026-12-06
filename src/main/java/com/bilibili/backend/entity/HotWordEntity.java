package com.bilibili.backend.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 热搜词 hot_word */
@Data
@TableName("hot_word")
public class HotWordEntity {

    @TableId(value = "word_id", type = IdType.AUTO)
    private Long wordId;

    private String word;
    private Long searchCount;
}
