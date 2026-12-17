package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.CoachLeave;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CoachLeaveService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 教练请假（新增功能）：申请 → 店长审批 → 自动关时段/退课时/通知会员。 */
@Tag(name = "23-教练请假")
@RestController
@RequestMapping("/api/coach-leaves")
public class CoachLeaveController {

    private final CoachLeaveService leaveService;
    private final CurrentUserService currentUser;

    public CoachLeaveController(CoachLeaveService leaveService, CurrentUserService currentUser) {
        this.leaveService = leaveService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "教练提交请假申请（也可由店长代提；教练可省略 coachId）")
    @PostMapping
    @RequireRole({"COACH", "MANAGER"})
    public R<CoachLeave> apply(@RequestParam(required = false) Long coachId,
                               @RequestParam String startDate,
                               @RequestParam String endDate,
                               @RequestParam(required = false) String reason,
                               HttpServletRequest request) {
        Long resolved = currentUser.resolveCoachId(request, coachId);
        if (resolved == null) {
            throw new com.gym.common.BizException(40000, "请指定 coachId");
        }
        return R.ok(leaveService.apply(resolved, startDate, endDate, reason));
    }

    @Operation(summary = "待审批请假（店长）")
    @GetMapping("/pending")
    @RequireRole({"MANAGER"})
    public R<List<Map<String, Object>>> pending() {
        return R.ok(leaveService.pending());
    }

    @Operation(summary = "全部请假记录（店长，含已审批）")
    @GetMapping("/history")
    @RequireRole({"MANAGER"})
    public R<List<Map<String, Object>>> history() {
        return R.ok(leaveService.history());
    }

    @Operation(summary = "批准请假：关闭时段、取消预约、退课时并通知会员")
    @PostMapping("/{id}/approve")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> approve(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(leaveService.approve(id, operatorId));
    }

    @Operation(summary = "驳回请假")
    @PostMapping("/{id}/reject")
    @RequireRole({"MANAGER"})
    public R<CoachLeave> reject(@PathVariable Long id,
                                @RequestBody(required = false) Map<String, String> body,
                                HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        String reason = body == null ? null : body.get("reason");
        return R.ok(leaveService.reject(id, reason, operatorId));
    }

    @Operation(summary = "请假记录（教练看本人，店长看指定教练）")
    @GetMapping
    @RequireRole({"COACH", "MANAGER"})
    public R<List<CoachLeave>> list(@RequestParam(required = false) Long coachId, HttpServletRequest request) {
        Long resolved = currentUser.resolveCoachId(request, coachId);
        if (resolved == null) {
            throw new com.gym.common.BizException(40000, "请指定 coachId");
        }
        return R.ok(leaveService.byCoach(resolved));
    }
}
