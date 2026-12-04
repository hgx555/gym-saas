package com.gym.interceptor;

import com.gym.annotation.RequireRole;
import com.gym.common.BizException;
import com.gym.common.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 鉴权拦截器：校验 JWT，并按 @RequireRole 做角色校验。
 *
 * 失败约定：
 *   40100 未登录 / token 失效
 *   40300 已登录但角色不符
 *
 * 注意：白名单在 WebConfig 里用 excludePathPatterns 配置，本拦截器只处理受保护路径。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String ATTR_USER_ID = "currentUserId";
    public static final String ATTR_ROLE = "currentRole";
    public static final String ATTR_USERNAME = "currentUsername";

    private final JwtUtil jwtUtil;

    public AuthInterceptor(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new BizException(40100, "未登录或登录已过期");
        }

        Claims claims;
        try {
            claims = jwtUtil.parse(header.substring(7).trim());
        } catch (Exception e) {
            throw new BizException(40100, "未登录或登录已过期");
        }

        String role = String.valueOf(claims.get("role"));
        request.setAttribute(ATTR_USER_ID, Long.valueOf(claims.getSubject()));
        request.setAttribute(ATTR_USERNAME, String.valueOf(claims.get("username")));
        request.setAttribute(ATTR_ROLE, role);

        RequireRole required = handlerMethod.getMethodAnnotation(RequireRole.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(RequireRole.class);
        }
        if (required != null && !Arrays.asList(required.value()).contains(role)) {
            throw new BizException(40300, "无权限访问该功能");
        }
        return true;
    }
}
