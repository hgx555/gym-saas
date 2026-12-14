package com.gym.config;

import com.gym.interceptor.AuthInterceptor;
import com.gym.interceptor.TraceIdInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层装配：traceId 与鉴权两个拦截器，以及 BCrypt 编码器。
 *
 * 白名单（不鉴权）：健康检查、数据库自检、登录、错误页、Swagger。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final TraceIdInterceptor traceIdInterceptor;
    private final AuthInterceptor authInterceptor;

    public WebConfig(TraceIdInterceptor traceIdInterceptor, AuthInterceptor authInterceptor) {
        this.traceIdInterceptor = traceIdInterceptor;
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(traceIdInterceptor)
                .addPathPatterns("/api/**")
                .order(0);

        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/health",
                        "/api/system/db-check",
                        "/api/auth/login",
                        "/api/auth/register",
                        "/api/files/**",
                        "/error",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-ui.html")
                .order(1);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
