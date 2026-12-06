package com.bilibili.backend.util;

import com.aliyun.oss.OSS;
import com.bilibili.backend.common.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 阿里云 OSS 工具：上传头像/封面、删除文件。
 * 图片格式与大小校验在此统一处理，业务层只传 MultipartFile。
 */
@Slf4j
@Component
public class OssUtil {

    @Autowired
    private OSS ossClient;

    @Value("${oss.bucket-name}")
    private String bucketName;

    @Value("${oss.endpoint}")
    private String endpoint;

    /** 自定义访问域名（CDN/自定义域名），为空时按 bucket.endpoint 拼接 */
    @Value("${oss.domain:}")
    private String domain;

    // 允许的图片格式
    private static final List<String> ALLOWED_EXTENSIONS = Arrays.asList("jpg", "jpeg", "png", "gif", "webp", "bmp");
    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5MB

    /**
     * 上传封面到OSS（新增方法）
     */
    public String uploadCover(MultipartFile file, Long videoId) {
        validateImage(file);

        String extension = getFileExtension(file.getOriginalFilename());
        String fileName = String.format("cover/%d/%s.%s",
                videoId,
                UUID.randomUUID().toString().replace("-", ""),
                extension.toLowerCase());

        return uploadToOss(file, fileName);
    }

    /**
     * 上传头像到OSS
     */
    public String uploadAvatar(MultipartFile file, Long userId) {
        validateImage(file);

        String extension = getFileExtension(file.getOriginalFilename());
        String fileName = String.format("avatar/%d/%s.%s",
                userId,
                UUID.randomUUID().toString().replace("-", ""),
                extension.toLowerCase());

        return uploadToOss(file, fileName);
    }

    /**
     * 通用上传OSS
     */
    public String uploadToOss(MultipartFile file, String fileName) {
        try (InputStream inputStream = file.getInputStream()) {
            ossClient.putObject(bucketName, fileName, inputStream);
            log.info("文件上传成功: {}", fileName);
            String baseUrl = (domain == null || domain.isBlank())
                    ? String.format("https://%s.%s", bucketName, endpoint)
                    : domain.replaceAll("/+$", "");
            return baseUrl + "/" + fileName;
        } catch (IOException e) {
            log.error("文件上传失败: {}", fileName, e);
            throw new BusinessException(500, "文件上传失败，请稍后重试");
        } catch (Exception e) {
            // OSS SDK 异常：网络不可达、AccessKey 错误、Bucket 不存在等
            log.error("OSS 上传失败（网络或配置问题）: {}", fileName, e);
            throw new BusinessException(503, "文件存储服务暂时不可用，请检查 OSS 配置或网络后重试");
        }
    }

    /**
     * 校验图片
     */
    private void validateImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的图片");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException(400, "图片大小不能超过5MB");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isEmpty()) {
            throw new BusinessException(400, "文件名不能为空");
        }

        String extension = getFileExtension(originalFilename);
        if (extension == null || !ALLOWED_EXTENSIONS.contains(extension.toLowerCase())) {
            throw new BusinessException(400, "仅支持 JPG、PNG、GIF、WEBP、BMP 格式的图片");
        }
    }

    /**
     * 删除文件
     * @param fileUrl 文件完整URL
     */
    public void deleteFile(String fileUrl) {
        if (fileUrl == null || fileUrl.isEmpty()) {
            log.warn("文件URL为空，跳过删除");
            return;
        }

        try {
            String fileName = extractFileNameFromUrl(fileUrl);
            if (fileName == null || fileName.isEmpty()) {
                log.warn("无法从URL提取文件名: {}", fileUrl);
                return;
            }

            ossClient.deleteObject(bucketName, fileName);
            log.info("文件删除成功: {}", fileName);
        } catch (Exception e) {
            // 删除失败不影响主流程，只记录日志
            log.error("删除文件失败: {}", fileUrl, e);
        }
    }

    /**
     * 从URL中提取OSS文件名
     */
    private String extractFileNameFromUrl(String fileUrl) {
        // 方式1：标准格式 https://{bucket}.{endpoint}/{fileName}
        String prefix = String.format("https://%s.%s/", bucketName, endpoint);
        if (fileUrl.startsWith(prefix)) {
            return fileUrl.substring(prefix.length());
        }

        // 方式2：兼容格式，通过 bucketName 定位
        int index = fileUrl.indexOf(bucketName);
        if (index >= 0) {
            String path = fileUrl.substring(index + bucketName.length());
            if (path.startsWith("/")) {
                return path.substring(1);
            }
        }

        return null;
    }

    /**
     * 获取文件扩展名
     */
    private String getFileExtension(String filename) {
        if (filename == null || filename.isEmpty() || !filename.contains(".")) {
            return null;
        }
        return filename.substring(filename.lastIndexOf(".") + 1);
    }
}
