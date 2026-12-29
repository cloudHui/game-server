package com.cloud.hub.web.photo.model;

/**
 * 相册模块带 HTTP 状态码的业务异常（由 {@code PhotoExceptionHandler} 统一转换为 JSON 响应）。
 *
 * @author cloud
 */
public class PhotoException extends RuntimeException {

    /** 对应的 HTTP 响应状态码（如 400 / 401 / 403 / 404 / 409 / 413 / 429 / 500） */
    private final int status;

    /**
     * 构造不含底层异常原因的业务异常。
     *
     * @param status  HTTP 状态码
     * @param message 面向用户的中文错误提示
     */
    public PhotoException(int status, String message) {
        super(message);
        this.status = status;
    }

    /**
     * 构造包含底层异常原因的业务异常。
     *
     * @param status  HTTP 状态码
     * @param message 面向用户的中文错误提示
     * @param cause   底层原始异常
     */
    public PhotoException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /**
     * 获取对应的 HTTP 状态码。
     *
     * @return HTTP 状态码
     */
    public int getStatus() {
        return status;
    }
}
