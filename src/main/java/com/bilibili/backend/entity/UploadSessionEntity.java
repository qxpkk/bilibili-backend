package com.bilibili.backend.entity;


import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDateTime;

/**
 * 分片上传会话（upload_sessions 表）。
 *
 * <p>状态流转：uploading（分片上传中）-> processing（合并中）
 * -> completed（成功）/ failed（失败）。</p>
 */
@Data
@TableName("upload_sessions")
public class UploadSessionEntity {
    @TableId
    private String uploadId;          // 上传任务ID

    private Long userId;              // 用户ID
    private String fileName;          // 原始文件名
    private Long fileSize;            // 文件总大小(字节)
    private Integer totalChunks;      // 总分片数
    private String uploadedChunks;    // 已上传分片索引(JSON数组)
    private String status;            // 状态: uploading/processing/completed/failed
    private LocalDateTime createdAt;  // 创建时间

    private String coverUrl;          // 封面图片的 URL
    private String title;             // 用户填的标题
    private String description;       // 用户填的简介

    // 上传完成后填充
    private String fileId;            // 最终文件ID
    private String filePath;          // 最终文件路径
    private Long actualFileSize;      // 实际文件大小(字节)
    private LocalDateTime completedAt;// 完成时间
    private LocalDateTime updatedAt;  // 更新时间
}
