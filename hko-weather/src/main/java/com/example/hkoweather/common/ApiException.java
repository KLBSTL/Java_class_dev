package com.example.hkoweather.common;

import org.springframework.http.HttpStatus;

/** 带 HTTP 语义的业务异常，由全局异常处理器统一转成 ApiResponse。 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public ApiException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
