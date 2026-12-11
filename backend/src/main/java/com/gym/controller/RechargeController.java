package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.BalanceLedger;
import com.gym.interceptor.AuthInterceptor;
import com.gym.mapper.MemberCardMapper;
import com.gym.entity.MemberCard;
import com.gym.service.CurrentUserService;
import com.gym.service.RechargeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 储值卡充值（新增功能）：前台/店长代充，会员可查本人卡的余额流水。 */
@Tag(name = "28-储值卡充值")
@RestController
@RequestMapping("/api/cards")
public class RechargeController {

    private final RechargeService rechargeService;
    private final MemberCardMapper cardMapper;
    private final CurrentUserService currentUser;

    public RechargeController(RechargeService rechargeService, MemberCardMapper cardMapper,
                              CurrentUserService currentUser) {
        this.rechargeService = rechargeService;
        this.cardMapper = cardMapper;
        this.currentUser = currentUser;
    }

    @Operation(summary = "储值卡充值（前台/店长）")
    @PostMapping("/{cardNo}/recharge")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<BalanceLedger> recharge(@PathVariable String cardNo,
                                     @RequestBody Map<String, Object> body,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                                     HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        Object raw = body == null ? null : body.get("amount");
        BigDecimal amount = raw == null ? null : new BigDecimal(String.valueOf(raw));
        String remark = body == null || body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        return R.ok(rechargeService.recharge(cardNo, amount, remark, operatorId, idempotencyKey));
    }

    @Operation(summary = "余额流水（前台/店长可查任意卡，会员只能查本人卡）")
    @GetMapping("/{cardNo}/ledger")
    @RequireRole({"MEMBER", "RECEPTION", "MANAGER"})
    public R<List<BalanceLedger>> ledger(@PathVariable String cardNo, HttpServletRequest request) {
        if ("MEMBER".equals(currentUser.role(request))) {
            MemberCard card = cardMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<MemberCard>()
                            .eq("card_no", cardNo).last("limit 1"));
            if (card == null) {
                throw new com.gym.common.BizException(40400, "卡号不存在");
            }
            if (!card.getMemberId().equals(currentUser.requireMemberId(request))) {
                throw new com.gym.common.BizException(40300, "无权查看他人卡的流水");
            }
        }
        return R.ok(rechargeService.ledger(cardNo));
    }
}
