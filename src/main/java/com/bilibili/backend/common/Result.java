package com.bilibili.backend.common;

/**
 * 统一响应体：{ code, message, data }
 * code=0 表示成功；非 0 表示业务失败（前端 request.js 会据此抛出 ApiError）。
 */
public record Result<T>(int code, String message, T data) {

    /** 成功并返回业务数据 */
    public static <T> Result<T> ok(T data) {
        return new Result<>(0, "success", data);
    }

    /** 成功且无返回数据 */
    public static <T> Result<T> ok() {
        return new Result<>(0, "success", null);
    }

    /** 业务失败：code 供前端判断，message 可直接展示 */
    public static <T> Result<T> error(int code, String message) {
        return new Result<>(code, message, null);
    }
}
