package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.ChangePasswordRequest;
import com.gym.dto.ChangeUsernameRequest;
import com.gym.dto.LoginRequest;
import com.gym.dto.LoginResult;
import com.gym.dto.MemberRegisterRequest;
import com.gym.entity.SysUser;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AccountCancellationService;
import com.gym.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 登录与当前用户（UNIT-03）。 */
@Tag(name = "01-登录与鉴权")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AccountCancellationService accountCancellationService;

    public AuthController(AuthService authService,
                          AccountCancellationService accountCancellationService) {
        this.authService = authService;
        this.accountCancellationService = accountCancellationService;
    }

    @Operation(summary = "登录，返回 JWT（含 memberId / coachId）")
    @PostMapping("/login")
    public R<LoginResult> login(@Valid @RequestBody LoginRequest req) {
        return R.ok(authService.login(req));
    }

    @Operation(summary = "会员自助注册（公开，只允许 MEMBER）")
    @PostMapping("/register")
    public R<LoginResult> register(@Valid @RequestBody MemberRegisterRequest req) {
        return R.ok(authService.registerMember(req));
    }

    @Operation(summary = "修改当前账号用户名")
    @PutMapping("/username")
    public R<Map<String, Object>> changeUsername(@Valid @RequestBody ChangeUsernameRequest req,
                                                 HttpServletRequest request) {
        Long userId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        SysUser user = authService.changeUsername(userId, req);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("userId", user.getId());
        data.put("username", user.getUsername());
        data.put("realName", user.getRealName());
        data.put("role", user.getRole());
        return R.ok(data);
    }

    @Operation(summary = "修改当前账号密码（校验旧密码）")
    @PutMapping("/password")
    public R<Void> changePassword(@Valid @RequestBody ChangePasswordRequest req,
                                  HttpServletRequest request) {
        Long userId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        authService.changePassword(userId, req);
        return R.ok();
    }

    @Operation(summary = "注销账号预览（会员/教练）：返回剩余权益与未完成课程")
    @GetMapping("/cancel-preview")
    @RequireRole({"MEMBER", "COACH"})
    public R<Map<String, Object>> cancelPreview(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(accountCancellationService.preview(userId));
    }

    @Operation(summary = "注销账号（会员/教练）：清除个人资料，匿名保留财务与历史记录")
    @PostMapping("/cancel-account")
    @RequireRole({"MEMBER", "COACH"})
    public R<Map<String, Object>> cancelAccount(HttpServletRequest request) {
        Long userId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(accountCancellationService.cancel(userId));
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
