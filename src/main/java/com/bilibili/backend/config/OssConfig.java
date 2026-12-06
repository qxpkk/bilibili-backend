package com.bilibili.backend.config;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 阿里云 OSS 客户端配置，供头像、视频封面上传使用。
 */
@Configuration
public class OssConfig {

    /** OSS 接入域名，例如 oss-cn-chengdu.aliyuncs.com */
    @Value("${oss.endpoint}")
    private String endpoint;

    /** 访问密钥，通过环境变量 OSS_ACCESS_KEY_ID 注入 */
    @Value("${oss.access-key-id}")
    private String accessKeyId;

    /** 访问密钥，通过环境变量 OSS_ACCESS_KEY_SECRET 注入 */
    @Value("${oss.access-key-secret}")
    private String accessKeySecret;

    /** 全局单例 OSS 客户端 */
    @Bean
    public OSS ossClient() {
        return new OSSClientBuilder()
                .build(endpoint, accessKeyId, accessKeySecret);
    }
}
