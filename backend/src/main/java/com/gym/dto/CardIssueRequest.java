package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 办卡请求。 */
@Data
public class CardIssueRequest {

    @NotNull(message = "memberId 不能为空")
    private Long memberId;

    @NotNull(message = "cardTypeId 不能为空")
    private Long cardTypeId;

    /** 起始日，缺省取 TimeService.today() */
    private String startDate;

    /** 售卡归属教练（可选）：填了就按售卡金额给该教练记销售提成 */
    private Long coachId;
}
