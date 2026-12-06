package com.bilibili.backend.common;

/**
 * 业务异常：由 GlobalExceptionHandler 统一转为 Result.error(code, message)。
 */
public class BusinessException extends RuntimeException {

    private final int code;

    /** 默认 400 业务异常 */
    public BusinessException(String message) {
        this(400, message);
    }

    /** 指定业务码的异常 */
    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
