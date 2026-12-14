package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.AttendanceSettleRequest;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.AttendanceService;
import com.gym.service.CurrentUserService;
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

/**
 * 上课确认与到课记录（扩展）。
 *
 * 权限边界：
 * - 教练：查看/结算自己的班次；
 * - 前台/店长：查看到课记录、处理异常班次；不能代替教练确认学员到课；
 * - 会员：只能查看自己的到课记录。
 */
@Tag(name = "34-上课确认与到课记录")
@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final CurrentUserService currentUser;

    public AttendanceController(AttendanceService attendanceService,
                                CurrentUserService currentUser) {
        this.attendanceService = attendanceService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "到课记录（前台/店长全部；教练本人；会员本人）")
    @GetMapping("/records")
    @RequireRole({"MEMBER", "COACH", "RECEPTION", "MANAGER"})
    public R<Map<String, Object>> records(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) Long coachId,
            @RequestParam(required = false) String status,
            HttpServletRequest request) {
        String role = currentUser.role(request);
        Long effectiveMember = "MEMBER".equals(role)
                ? currentUser.requireMemberId(request) : memberId;
        Long effectiveCoach = "COACH".equals(role)
                ? currentUser.requireCoachId(request) : coachId;
        return R.ok(attendanceService.records(from, to, effectiveMember, effectiveCoach, status));
    }

    @Operation(summary = "待前台处理的超时/异常课程")
    @GetMapping("/pending")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<List<Map<String, Object>>> pending() {
        return R.ok(attendanceService.pending());
    }

    @Operation(summary = "班次名单（教练本人；前台/店长可查看）")
    @GetMapping("/slots/{slotId}")
    @RequireRole({"COACH", "RECEPTION", "MANAGER"})
    public R<Map<String, Object>> roster(@PathVariable Long slotId, HttpServletRequest request) {
        Long actorCoachId = "COACH".equals(currentUser.role(request))
                ? currentUser.requireCoachId(request) : null;
        return R.ok(attendanceService.roster(slotId, actorCoachId));
    }

    @Operation(summary = "整班结算：教练到课逐个确认；教练未到/不可抗力整班退课时")
    @PostMapping("/slots/{slotId}/settle")
    @RequireRole({"COACH", "RECEPTION", "MANAGER"})
    public R<Map<String, Object>> settle(
            @PathVariable Long slotId,
            @Valid @RequestBody AttendanceSettleRequest req,
            HttpServletRequest request) {
        String role = currentUser.role(request);
        Long actorCoachId = "COACH".equals(role)
                ? currentUser.requireCoachId(request) : null;
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(attendanceService.settle(slotId, req, operatorId, role, actorCoachId));
    }
}
