package com.gym.common;

/**
 * 统一响应体。全组所有接口必须返回这个结构，前端只认这一种格式。
 *
 * <pre>
 * { "code": 0, "message": "ok", "data": {...}, "traceId": "a1b2c3" }
 * </pre>
 *
 * code 约定：
 *  0     成功
 *  40000 参数错误
 *  40100 未登录 / token 失效
 *  40300 无权限
 *  40400 资源不存在
 *  40900 业务规则不满足（如课时不足、冻结次数超限）
 *  50000 服务器内部错误
 */
public class R<T> {

    private int code;
    private String message;
    private T data;
    private String traceId;

    public R() {
    }

    public R(int code, String message, T data, String traceId) {
        this.code = code;
        this.message = message;
        this.data = data;
        this.traceId = traceId;
    }

    public static <T> R<T> ok(T data) {
        return new R<>(0, "ok", data, TraceIdHolder.get());
    }

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> fail(int code, String message) {
        return new R<>(code, message, null, TraceIdHolder.get());
    }

    public int getCode() {
        return code;
    }

    public void setCode(int code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getTraceId() {
        return traceId;
    }

    public void setTraceId(String traceId) {
        this.traceId = traceId;
    }
}
