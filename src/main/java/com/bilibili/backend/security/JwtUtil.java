package com.bilibili.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * JWT工具类 - 精简版
 * 只做三件事：生成、解析、验证
 */
@Component
public class JwtUtil {

    private static final Logger log = LoggerFactory.getLogger(JwtUtil.class);
//    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
//    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final SecretKey secretKey;
    private final long expireSeconds;

    public JwtUtil(
            ObjectMapper objectMapper,
            @Value("${bilibili.jwt.secret}") String secret,
            @Value("${bilibili.jwt.expire-hours:2}") long expireHours){

//        log.info("===== JWT 构造函数执行: expireHours={} =====", expireHours);

        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            byte[] padded = new byte[32];
            System.arraycopy(keyBytes, 0, padded, 0, Math.min(keyBytes.length, 32));
            keyBytes = padded;
        }

        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.expireSeconds = expireHours * 3600;
//        this.expireSeconds = 60;
//        log.info("===== JWT 初始化完成: expireSeconds={} =====", expireSeconds);
    }

    /**
     * 生成Token
     */
    public String createToken(Long userId) {

//        log.error("!!!!!!!! createToken 被调用: userId={}, expireSeconds={} !!!!!!!!", userId, expireSeconds);

        if (userId == null) {
            throw new RuntimeException("userId不能为空");
        }

        try {
            Date now = new Date();
            Date expireDate = new Date(now.getTime() + expireSeconds * 1000L);

//            log.error("!!!!!!!! 签发: now={}, expireDate={}, 差值={}ms !!!!!!!!",
//                    now.getTime(), expireDate.getTime(), expireDate.getTime() - now.getTime());

            return Jwts.builder()
                    // 设置主题（通常是用户ID）
                    .setSubject(String.valueOf(userId))
                    // 签发时间
                    .setIssuedAt(now)
                    // 过期时间
                    .setExpiration(expireDate)
                    // 自定义Claims（等价于你自实现的payload）
                    .claim("uid", userId)
                    // 签名
                    .signWith(secretKey, SignatureAlgorithm.HS256)
                    // 生成Token
                    .compact();
        } catch (Exception e) {
            log.error("生成Token失败", e);
            throw new RuntimeException("生成Token失败", e);
        }
    }

    /**
     * 解析Token，返回用户ID（失败返回null）
     */
    public Long parseUserId(String token) {
        try {
            Claims claims = parseToken(token);
            // 从Subject获取用户ID
            return Long.parseLong(claims.getSubject());
        } catch (Exception e) {
            log.warn("解析Token失败: {}", e.getMessage());
            return null;
        }
    }


    /**
     * 解析Token，返回完整Claims
     */
    public Claims parseToken(String token) throws JwtException {
        return Jwts.parserBuilder()
                .setSigningKey(secretKey)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    /**
     * 验证Token是否有效
     */
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 获取Token中的自定义数据
     */
    public Long getUidFromToken(String token) {
        try {
            Claims claims = parseToken(token);
            return claims.get("uid", Long.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 判断Token是否过期
     */
    public boolean isTokenExpired(String token) {
        try {
            Claims claims = parseToken(token);
            Date expiration = claims.getExpiration();
            return expiration.before(new Date());
        } catch (Exception e) {
            return true;
        }
    }
}