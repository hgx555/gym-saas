package com.gym.controller;

import com.gym.common.R;
import com.gym.dto.LoginRequest;
import com.gym.dto.LoginResult;
import com.gym.entity.SysUser;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 登录与当前用户（UNIT-03）。 */
@Tag(name = "01-登录与鉴权")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "登录，返回 JWT（含 memberId / coachId）")
    @PostMapping("/login")
    public R<LoginResult> login(@Valid @RequestBody LoginRequest req) {
        return R.ok(authService.login(req));
    }

    @Operation(summary = "当前登录用户（含 memberId / coachId，没有则为 null）")
    @GetMapping("/me")
    public R<Map<String, Object>> me(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        SysUser user = authService.requireById(userId);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", user.getId());
        data.put("username", user.getUsername());
        data.put("realName", user.getRealName());
        data.put("role", user.getRole());
        data.put("memberId", authService.memberIdOf(user.getId()));
        data.put("coachId", authService.coachIdOf(user.getId()));
        return R.ok(data);
    }
}
