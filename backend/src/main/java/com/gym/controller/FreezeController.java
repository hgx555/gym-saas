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
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 会籍冻结（UNIT-06）：申请 → 审批 → 可提前解冻。 */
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

    @Operation(summary = "提交会籍冻结申请（会员本人；前台/店长可代申请）")
    @PostMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<FreezeResult> apply(@Valid @RequestBody FreezeApplyRequest req, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        Long actorMemberId = currentUser.memberIdOrNull(request);
        Long targetMemberId = actorMemberId != null ? actorMemberId : req.getMemberId();
        if (targetMemberId == null) {
            throw new com.gym.common.BizException(40000, "请指定会员");
        }
        return R.ok(freezeService.apply(req, operatorId, targetMemberId));
    }

    @Operation(summary = "我的会籍冻结记录（会员）")
    @GetMapping("/mine")
    @RequireRole({"MEMBER"})
    public R<List<FreezeRequest>> mine(HttpServletRequest request) {
        return R.ok(freezeService.historyByMember(currentUser.requireMemberId(request)));
    }

    @Operation(summary = "待审批列表（店长）")
    @GetMapping("/pending")
    @RequireRole({"MANAGER"})
    public R<List<FreezeRequest>> pending() {
        return R.ok(freezeService.pending());
    }

    @Operation(summary = "已批准且未结束的冻结（店长，用于提前解冻）")
    @GetMapping("/active")
    @RequireRole({"MANAGER"})
    public R<List<FreezeRequest>> active() {
        return R.ok(freezeService.active());
    }

    @Operation(summary = "批准冻结（店长）：顺延到期日")
    @PostMapping("/{id}/approve")
    @RequireRole({"MANAGER"})
    public R<FreezeResult> approve(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(freezeService.approve(id, operatorId));
    }

    @Operation(summary = "驳回冻结（店长）")
    @PostMapping("/{id}/reject")
    @RequireRole({"MANAGER"})
    public R<FreezeRequest> reject(@PathVariable Long id,
                                   @RequestBody(required = false) Map<String, String> body,
                                   HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        String reason = body == null ? null : body.get("reason");
        return R.ok(freezeService.reject(id, reason, operatorId));
    }

    @Operation(summary = "提前解冻（店长）：只顺延实际天数，剩余退回")
    @PostMapping("/{id}/unfreeze")
    @RequireRole({"MANAGER"})
    public R<FreezeResult> unfreeze(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(freezeService.unfreeze(id, operatorId));
    }

    @Operation(summary = "冻结记录")
    @GetMapping
    public R<List<FreezeRequest>> history(@RequestParam Long memberCardId, HttpServletRequest request) {
        return R.ok(freezeService.history(memberCardId, currentUser.memberIdOrNull(request)));
    }
}
