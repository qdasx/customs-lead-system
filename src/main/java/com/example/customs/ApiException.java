package com.example.customs;

/**
 * 业务异常：统一携带 HTTP 状态码，由 GlobalExceptionHandler 转成标准错误体。
 * 以前每个方法手动 return ResponseEntity.status(...).body(Map.of("message", ...))，
 * 现在只抛异常，控制器回归"只写正常流程"。
 */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, message);
    }

    public static ApiException notFound(String message) {
        return new ApiException(404, message);
    }

    public static ApiException badGateway(String message) {
        return new ApiException(502, message);
    }

    public static ApiException tooManyRequests(String message) {
        return new ApiException(429, message);
    }
}
