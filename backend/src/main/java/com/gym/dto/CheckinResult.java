package com.gym.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 核销结果：前端据此提示“放行，扣款 80.00”。 */
@Data
public class CheckinResult {

    private boolean allowed;

    /** 拒绝原因（放行时为 null） */
    private String reasonCode;

    /** 本次扣款，如 80.00；扣次与不限次为 0.00 */
    private BigDecimal consumeAmount;

    private String consumeType;

    private String cardNo;

    private String memberName;

    private Integer remainTimes;

    private BigDecimal balance;

    private LocalDateTime checkinAt;

    /** true 表示本次命中幂等键，返回的是首次结果 */
    private boolean duplicated;
}
