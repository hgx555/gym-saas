package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.CardRefund;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CurrentUserService;
import com.gym.service.RefundService;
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
import org.springframework.web.bind.annotation.RestController;

/** 退卡/退费（新增功能）。 */
@Tag(name = "29-退卡退费")
@RestController
@RequestMapping("/api/card-refunds")
public class RefundController {

    private final RefundService refundService;
    private final CurrentUserService currentUser;
    private final com.gym.mapper.MemberCardMapper cardMapper;

    public RefundController(RefundService refundService, CurrentUserService currentUser,
                            com.gym.mapper.MemberCardMapper cardMapper) {
        this.refundService = refundService;
        this.currentUser = currentUser;
        this.cardMapper = cardMapper;
    }

    @Operation(summary = "提交退卡申请（会员本人或前台代提）")
    @PostMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<CardRefund> apply(@RequestBody Map<String, String> body, HttpServletRequest request) {
        // 会员只能对自己的卡申请：controller 层先做归属校验
        String cardNo = body == null ? null : body.get("cardNo");
        if (cardNo == null || cardNo.isBlank()) {
            throw new com.gym.common.BizException(40000, "请填写卡号");
        }
        if ("MEMBER".equals(currentUser.role(request))) {
            com.gym.entity.MemberCard card = cardMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.gym.entity.MemberCard>()
                            .eq("card_no", cardNo).last("limit 1"));
            if (card == null) {
                throw new com.gym.common.BizException(40400, "卡号不存在");
            }
            if (!card.getMemberId().equals(currentUser.requireMemberId(request))) {
                throw new com.gym.common.BizException(40300, "无权为他人会员卡申请退费");
            }
        }
        return R.ok(refundService.apply(cardNo, body.get("reason")));
    }

    @Operation(summary = "待审批退卡（店长）")
    @GetMapping("/pending")
    @RequireRole({"MANAGER"})
    public R<List<Map<String, Object>>> pending() {
        return R.ok(refundService.pending());
    }

    @Operation(summary = "批准退卡：卡置 REFUNDED、清零、写退款流水")
    @PostMapping("/{id}/approve")
    @RequireRole({"MANAGER"})
    public R<Map<String, Object>> approve(@PathVariable Long id, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(refundService.approve(id, operatorId));
    }

    @Operation(summary = "驳回退卡")
    @PostMapping("/{id}/reject")
    @RequireRole({"MANAGER"})
    public R<CardRefund> reject(@PathVariable Long id,
                                @RequestBody(required = false) Map<String, String> body,
                                HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(refundService.reject(id, body == null ? null : body.get("reason"), operatorId));
    }

    @Operation(summary = "退卡记录（会员本人 / 店长全部）")
    @GetMapping
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<List<CardRefund>> list(HttpServletRequest request) {
        if ("MEMBER".equals(currentUser.role(request))) {
            return R.ok(refundService.byMember(currentUser.requireMemberId(request)));
        }
        return R.ok(refundService.listAll());
    }
}
