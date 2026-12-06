package com.bilibili.backend.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 演示用密码工具：SHA-256(password + ":" + salt)。
 * 生产环境应替换为 BCrypt/Argon2，这里保持“零额外依赖、可运行”的原则。
 */
public final class PasswordUtil {

    private static final String SALT = "bilibili_salt";

    private PasswordUtil() {
    }

    /** 生成密码摘要 */
    public static String hash(String rawPassword) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((rawPassword + ":" + SALT).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 校验明文密码与摘要是否匹配 */
    public static boolean matches(String rawPassword, String hashed) {
        return hash(rawPassword).equalsIgnoreCase(hashed);
    }
}
