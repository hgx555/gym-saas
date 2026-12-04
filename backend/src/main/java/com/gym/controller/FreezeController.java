package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.FreezeApplyRequest;
import com.gym.dto.FreezeResult;
import com.gym.entity.FreezeRequest;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CurrentUserService;
import com.gym.service.FreezeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 会籍冻结（UNIT-06）。会员只能操作本人会员卡。 */
@Tag(name = "13-会籍冻结")
@RestController
@RequestMapping("/api/freezes")
public class FreezeController {

    private final FreezeService freezeService;
    private final CurrentUserService currentUser;

    public FreezeController(FreezeService freezeService, CurrentUserService currentUser) {
        this.freezeService = freezeService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "申请冻结")
    @PostMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<FreezeResult> apply(@Valid @RequestBody FreezeApplyRequest req, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        Long actorMemberId = currentUser.memberIdOrNull(request);
        return R.ok(freezeService.apply(req, operatorId, actorMemberId));
    }

    @Operation(summary = "冻结记录")
    @GetMapping
    public R<List<FreezeRequest>> history(@RequestParam Long memberCardId, HttpServletRequest request) {
        return R.ok(freezeService.history(memberCardId, currentUser.memberIdOrNull(request)));
    }
}
