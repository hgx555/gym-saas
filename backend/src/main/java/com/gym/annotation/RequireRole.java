package com.gym.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 角色校验注解（ADR-04：不上 Spring Security，用自定义拦截器 + 该注解）。
 *
 * 用法：
 *   {@code @RequireRole({"RECEPTION", "MANAGER"})}
 *
 * 可标在方法或类上；方法上的优先。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireRole {

    /** 允许访问的角色：MEMBER / COACH / RECEPTION / MANAGER */
    String[] value();
}
