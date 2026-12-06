package com.bilibili.backend.security;

import com.bilibili.backend.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 从请求上下文中读取当前登录用户 id。 */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** 获取当前登录用户 id（未登录返回 null） */
    public static Long get() {
        HttpServletRequest request = getCurrentRequest();
        return request == null ? null : get(request);
    }

    private static HttpServletRequest getCurrentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        return ((ServletRequestAttributes) attributes).getRequest();
    }

    public static Long get(HttpServletRequest request) {
        Object value = request.getAttribute(AuthInterceptor.CURRENT_USER_ID);
        return value == null ? null : ((Number) value).longValue();
    }

    public static Long require(HttpServletRequest request) {
        Long userId = get(request);
        if (userId == null) {
            throw new BusinessException(401, "请先登录");
        }
        return userId;
    }

}
