package com.gym.common;

import java.util.UUID;

/**
 * 请求级 traceId。用于把一次请求的日志、云函数调用串起来，
 * 演示"提成来自华为云"时页面上会显示这个 id。
 *
 * TODO(成员A): 改成由拦截器在请求入口写入、请求结束清理（ThreadLocal）。
 */
public final class TraceIdHolder {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceIdHolder() {
    }

    public static String get() {
        String id = HOLDER.get();
        if (id == null) {
            id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            HOLDER.set(id);
        }
        return id;
    }

    public static void set(String traceId) {
        HOLDER.set(traceId);
    }

    public static void clear() {
        HOLDER.remove();
    }
}
