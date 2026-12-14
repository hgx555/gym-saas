package com.gym.dto;

import java.time.LocalDate;
import lombok.Data;

/** 冻结结果：前端展示“新到期日 2027-01-10”。 */
@Data
public class FreezeResult {

    private Long freezeId;

    private Integer days;

    private LocalDate oldExpireDate;

    private LocalDate newExpireDate;

    /** 本次影响的会员卡数量（会籍下所有 ACTIVE 卡） */
    private int affectedCards;

    /** 本年度已用次数（含本次） */
    private int usedThisYear;

    private int maxTimesPerYear;
}
