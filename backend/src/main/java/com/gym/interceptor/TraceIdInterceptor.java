package com.gym.interceptor;

import com.gym.common.TraceIdHolder;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 请求级 traceId 的写入与清理。
 *
 * 修复点：原来 TraceIdHolder 只 set 不 clear，Tomcat 复用线程会串号（见详细设计 UNIT-01 3.13）。
 */
@Component
public class TraceIdInterceptor implements HandlerInterceptor {

    public static final String HEADER = "X-Trace-Id";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String incoming = request.getHeader(HEADER);
        String traceId = (incoming == null || incoming.isBlank())
                ? UUID.randomUUID().toString().replace("-", "").substring(0, 16)
                : incoming.trim();
        TraceIdHolder.set(traceId);
        response.setHeader(HEADER, traceId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        TraceIdHolder.clear();
    }
}
