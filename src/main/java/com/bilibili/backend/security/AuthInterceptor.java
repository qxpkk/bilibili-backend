package com.bilibili.backend.security;

import com.bilibili.backend.common.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;

/**
 * 登录拦截器：
 * - 解析 Authorization: Bearer <token>，把 userId 放入 request attribute；
 * - 状态变更类接口（POST/DELETE、/api/me、interaction）要求登录；
 * - 公开 GET 接口允许匿名访问，控制器拿到 userId 为 null 时按匿名处理。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String CURRENT_USER_ID = "CURRENT_USER_ID";

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;

    public AuthInterceptor(JwtUtil jwtUtil, ObjectMapper objectMapper) {
        this.jwtUtil = jwtUtil;
        this.objectMapper = objectMapper;
    }

    /** 解析 token，并在写操作/私有接口上强制要求登录 */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            Long userId = jwtUtil.parseUserId(authorization.substring(7));
            if (userId != null) {
                request.setAttribute(CURRENT_USER_ID, userId);
            }
        }

        if (requiresAuth(request.getMethod(), request.getRequestURI())) {
            Object uid = request.getAttribute(CURRENT_USER_ID);
            if (uid == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getOutputStream().write(
                        objectMapper.writeValueAsString(Result.error(401, "请先登录")).getBytes(StandardCharsets.UTF_8));
                return false;
            }
        }
        return true;
    }

    private boolean requiresAuth(String method, String path) {
        // 登录/注册为公开接口
        if (path.endsWith("/api/auth/login") || path.endsWith("/api/auth/register")) {
            return false;
        }
        // 跨域预检请求直接放行
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return false;
        }
        // 匿名可浏览的 GET（首页/视频/用户/评论等）
        if ("GET".equalsIgnoreCase(method)) {
            return path.startsWith("/api/me/") || path.contains("/interaction");
        }
        // 其余写操作（评论、三连、关注、历史、投稿）必须登录
        return true;
    }
}
