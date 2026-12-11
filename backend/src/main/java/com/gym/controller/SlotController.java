package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.BizException;
import com.gym.common.R;
import com.gym.dto.SlotPublishRequest;
import com.gym.entity.CoachSlot;
import com.gym.service.CurrentUserService;
import com.gym.service.SlotService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 教练可约时段（UNIT-08）。 */
@Tag(name = "14-私教时段")
@RestController
@RequestMapping("/api/slots")
public class SlotController {

    private final SlotService slotService;
    private final CurrentUserService currentUser;
    private final com.gym.service.AuditService auditService;

    public SlotController(SlotService slotService, CurrentUserService currentUser,
                          com.gym.service.AuditService auditService) {
        this.slotService = slotService;
        this.currentUser = currentUser;
        this.auditService = auditService;
    }

    /** 教练只能发布自己的时段（REQ-F-015）；店长可代任意教练发布。 */
    @Operation(summary = "发布可约时段（教练只能发布自己的）")
    @PostMapping
    @RequireRole({"COACH", "MANAGER"})
    public R<CoachSlot> publish(@Valid @RequestBody SlotPublishRequest req, HttpServletRequest request) {
        if ("COACH".equals(currentUser.role(request))) {
            Long selfCoachId = currentUser.requireCoachId(request);
            if (req.getCoachId() != null && !req.getCoachId().equals(selfCoachId)) {
                throw new BizException(40300, "只能发布自己的可约时段");
            }
            req.setCoachId(selfCoachId);
        }
        CoachSlot slot = slotService.publish(req);
        auditService.record((Long) request.getAttribute(com.gym.interceptor.AuthInterceptor.ATTR_USER_ID),
                "SLOT_PUBLISH", "coach_slot", slot.getId(),
                "coachId=" + slot.getCoachId() + ",startAt=" + slot.getStartAt());
        return R.ok(slot);
    }

    @Operation(summary = "撤销时段")
    @DeleteMapping("/{id}")
    @RequireRole({"COACH", "MANAGER"})
    public R<CoachSlot> cancel(@PathVariable Long id, HttpServletRequest request) {
        CoachSlot slot = slotService.require(id);
        if ("COACH".equals(currentUser.role(request))
                && !currentUser.requireCoachId(request).equals(slot.getCoachId())) {
            throw new BizException(40300, "只能撤销自己的可约时段");
        }
        CoachSlot cancelled = slotService.cancel(id);
        auditService.record((Long) request.getAttribute(com.gym.interceptor.AuthInterceptor.ATTR_USER_ID),
                "SLOT_CANCEL", "coach_slot", id, "coachId=" + slot.getCoachId());
        return R.ok(cancelled);
    }

    @Operation(summary = "时段列表")
    @GetMapping
    public R<List<CoachSlot>> list(@RequestParam(required = false) Long coachId) {
        return R.ok(slotService.list(coachId));
    }
}
