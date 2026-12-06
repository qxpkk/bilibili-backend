package com.bilibili.backend.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bilibili.backend.entity.UploadSessionEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** 分片上传会话 Mapper，含 CAS 状态流转更新 */
@Mapper
public interface UploadSessionMapper extends BaseMapper<UploadSessionEntity> {
    /** 仅当当前状态等于 expectStatus 时才更新，避免并发重复触发合并 */
    @Update("UPDATE upload_sessions SET status = #{newStatus} " +
            "WHERE upload_id = #{uploadId} AND status = #{expectStatus}")
    int casStatus(@Param("uploadId") String uploadId,
                  @Param("newStatus") String newStatus,
                  @Param("expectStatus") String expectStatus);
}
