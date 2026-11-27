package com.gym.common;

/**
 * 业务异常。业务规则不满足时抛这个，由 GlobalExceptionHandler 统一转成 R.fail。
 *
 * 用法：throw new BizException(40900, "课时不足，无法预约");
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(40900, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
