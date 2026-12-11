package com.gym.controller;

import com.gym.annotation.RequireRole;
import com.gym.common.R;
import com.gym.entity.CardReplacement;
import com.gym.entity.MemberCard;
import com.gym.interceptor.AuthInterceptor;
import com.gym.service.CardLossService;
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

/** 会员卡挂失与补卡（新增功能）。 */
@Tag(name = "30-挂失补卡")
@RestController
@RequestMapping("/api/cards")
public class CardLossController {

    private final CardLossService lossService;

    public CardLossController(CardLossService lossService) {
        this.lossService = lossService;
    }

    @Operation(summary = "挂失：卡置 LOST")
    @PostMapping("/{cardNo}/report-loss")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<MemberCard> reportLoss(@PathVariable String cardNo,
                                    @RequestBody(required = false) Map<String, String> body,
                                    HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(lossService.reportLoss(cardNo, body == null ? null : body.get("reason"), operatorId));
    }

    @Operation(summary = "补卡：签发新卡并继承余额/次数/到期日，原卡置 REPLACED")
    @PostMapping("/{cardNo}/replace")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<MemberCard> replace(@PathVariable String cardNo,
                                 @RequestBody(required = false) Map<String, String> body,
                                 HttpServletRequest request) {
        Long operatorId = (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
        return R.ok(lossService.replace(cardNo, body == null ? null : body.get("reason"), operatorId));
    }

    @Operation(summary = "补卡记录")
    @GetMapping("/replacements")
    @RequireRole({"RECEPTION", "MANAGER"})
    public R<List<CardReplacement>> replacements() {
        return R.ok(lossService.list());
    }
}
