package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.dto.CardIssueRequest;
import com.gym.entity.CardType;
import com.gym.entity.MemberCard;
import com.gym.service.CardService;
import com.gym.service.CurrentUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 卡类型与办卡（UNIT-05）。 */
@Tag(name = "11-会员卡")
@RestController
@RequestMapping("/api/cards")
public class CardController {

    private final CardService cardService;
    private final CurrentUserService currentUser;

    public CardController(CardService cardService, CurrentUserService currentUser) {
        this.cardService = cardService;
        this.currentUser = currentUser;
    }

    @Operation(summary = "卡类型列表")
    @GetMapping("/types")
    public R<List<CardType>> types() {
        return R.ok(cardService.types());
    }

    @Operation(summary = "办卡")
    @PostMapping
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<MemberCard> issue(@Valid @RequestBody CardIssueRequest req, HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(com.gym.interceptor.AuthInterceptor.ATTR_USER_ID);
        return R.ok(cardService.issue(req, operatorId));
    }

    @Operation(summary = "按卡号查卡")
    @GetMapping("/{cardNo}")
    public R<MemberCard> byCardNo(@PathVariable String cardNo, HttpServletRequest request) {
        MemberCard card = cardService.requireByCardNo(cardNo);
        Long actorMemberId = currentUser.memberIdOrNull(request);
        if (actorMemberId != null && !actorMemberId.equals(card.getMemberId())) {
            throw new com.gym.common.BizException(40300, "无权查看他人的会员卡");
        }
        cardService.applyEffectiveFreezeStatus(card);
        return R.ok(card);
    }

    @Operation(summary = "某会员的卡（会员不传 memberId，只返回本人）")
    @GetMapping
    public R<List<MemberCard>> byMember(@RequestParam(required = false) Long memberId,
                                        HttpServletRequest request) {
        Long target = currentUser.resolveMemberId(request, memberId);
        return R.ok(cardService.byMember(target));
    }
}
