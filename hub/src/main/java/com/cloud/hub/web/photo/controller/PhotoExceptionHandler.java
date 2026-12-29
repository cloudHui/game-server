package com.cloud.hub.web.photo.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.cloud.hub.web.photo.model.PhotoException;

/**
 * 家庭相册模块统一异常处理器。
 * 拦截相册控制器抛出的业务异常、超限上传异常与未预期系统异常，统一输出 `{code, msg}` JSON 结构。
 */
@RestControllerAdvice(basePackages = "com.cloud.hub.web.photo")
public class PhotoExceptionHandler {
    /** 相册异常处理日志器 */
    private static final Logger log = LoggerFactory.getLogger(PhotoExceptionHandler.class);

    /**
     * 处理相册业务异常，原样透传 HTTP 状态码与业务提示文案。
     */
    @ExceptionHandler(PhotoException.class)
    ResponseEntity<Map<String, Object>> photo(PhotoException e) {
        return response(e.getStatus(), e.getMessage());
    }

    /**
     * 处理 Spring Multipart 超过单次上传体积上限的异常。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> large() {
        return response(413, "上传请求超过大小限制");
    }

    /**
     * 兜底处理未预期异常并记录完整错误堆栈，避免直接向前端暴露内部信息。
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, Object>> other(Exception e) {
        log.error("图片库请求失败", e);
        return response(500, "图片库处理失败");
    }

    /**
     * 构造统一的错误 JSON 响应体。
     */
    private ResponseEntity<Map<String, Object>> response(int status, String msg) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", status);
        body.put("msg", msg);
        return ResponseEntity.status(status).body(body);
    }
}
