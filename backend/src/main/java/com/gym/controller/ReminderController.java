package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.BizReminder;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CurrentUserService;
import com.gym.service.ReminderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 每日提醒（UNIT-12）。 */
@Tag(name = "18-提醒")
@RestController
@RequestMapping("/api/reminders")
public class ReminderController {

    private final ReminderService reminderService;
    private final CurrentUserService currentUser;

    public ReminderController(ReminderService reminderService, CurrentUserService currentUser) {
        this.reminderService = reminderService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "手动触发每日提醒（仅店长；与定时触发同一入口）")
    @PostMapping("/run")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> run(HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(reminderService.run(operatorId));
    }

    @Operation(summary = "同步 FunctionGraph 定时提醒结果（仅店长；幂等，结果缺失时回退实时计算）")
    @PostMapping("/sync-timer")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> syncTimer() {
        return R.ok(reminderService.syncTimerResult());
    }

    @Operation(summary = "提醒列表（会员只看本人，前台/店长看全部）")
    @GetMapping
    @RequireRole({"RECEPTION", "MANAGER", "MEMBER"})
    public R<List<BizReminder>> list(@RequestParam(required = false) String date,
                                     @RequestParam(required = false) Boolean handled,
                                     HttpServletRequest request) {
        Long memberId = currentUser.memberIdOrNull(request);
        return R.ok(reminderService.list(date, handled, memberId));
    }

    @Operation(summary = "标记已处理")
    @PutMapping("/{id}/handled")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<BizReminder> handled(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(reminderService.markHandled(id, operatorId));
    }
}
