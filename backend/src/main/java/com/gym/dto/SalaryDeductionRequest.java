package com.gym.dto;

import java.math.BigDecimal;

/** 店长调整工资单扣款。 */
public class SalaryDeductionRequest {

    private BigDecimal amount;
    private String reason;

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
