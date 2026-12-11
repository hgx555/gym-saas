package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.BookingCreateRequest;
import com.gym.entity.Booking;
import com.gym.service.BookingService;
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

/** 私教预约与取消（UNIT-09）。 */
@Tag(name = "15-私教预约")
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final CurrentUserService currentUser;
    private final com.gym.service.AuditService auditService;

    public BookingController(BookingService bookingService, CurrentUserService currentUser,
                             com.gym.service.AuditService auditService) {
        this.bookingService = bookingService;
        this.currentUser = currentUser;
        this.auditService = auditService;
    }

    @Operation(summary = "预约（扣 1 课时；会员可省略 memberId）")
    @PostMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<Booking> book(@Valid @RequestBody BookingCreateRequest req, HttpServletRequest request) {
        Long memberId = currentUser.resolveMemberId(request, req.getMemberId());
        Booking booking = bookingService.book(memberId, req.getSlotId());
        auditService.record((Long) request.getAttribute(com.gym.interceptor.AuthInterceptor.ATTR_USER_ID),
                "BOOKING_CREATE", "booking", booking.getId(), "slotId=" + req.getSlotId());
        return R.ok(booking);
    }

    @Operation(summary = "取消（距开课 >2 小时退课时）")
    @PostMapping("/{id}/cancel")
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<Map<String, Object>> cancel(@PathVariable Long id,
                                         @RequestBody(required = false) Map<String, String> body,
                                         HttpServletRequest request) {
        Long actorMemberId = currentUser.memberIdOrNull(request);
        String note = body == null ? null : body.get("note");
        Map<String, Object> result = bookingService.cancel(id, note, actorMemberId);
        auditService.record((Long) request.getAttribute(com.gym.interceptor.AuthInterceptor.ATTR_USER_ID),
                "BOOKING_CANCEL", "booking", id, "refunded=" + result.get("refunded"));
        return R.ok(result);
    }

    @Operation(summary = "确认上课（教练只能确认自己的课）")
    @PostMapping("/{id}/complete")
    @RequireRole({"COACH", "MANAGER"})
    public R<Booking> complete(@PathVariable Long id, HttpServletRequest request) {
        // 教练角色传入自己的 coachId 做归属校验；店长传 null 表示不受限
        Long actorCoachId = "COACH".equals(currentUser.role(request))
                ? currentUser.requireCoachId(request) : null;
        return R.ok(bookingService.complete(id, actorCoachId));
    }

    @Operation(summary = "预约列表（会员看本人，教练看本人，店长看全部）")
    @GetMapping
    public R<List<Booking>> list(@RequestParam(required = false) Long memberId,
                                 @RequestParam(required = false) Long coachId,
                                 HttpServletRequest request) {
        Long targetMemberId = currentUser.memberIdOrNull(request);
        Long targetCoachId = currentUser.resolveCoachId(request, coachId);
        return R.ok(bookingService.list(targetMemberId != null ? targetMemberId : memberId, targetCoachId));
    }
}
