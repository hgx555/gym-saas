package com.gym.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import lombok.Data;

/** 前台售课请求（扩展功能）：手动输入单价与购买节数。 */
@Data
public class CoursePurchaseRequest {

    @NotNull(message = "memberId 不能为空")
    private Long memberId;

    @NotNull(message = "购买节数不能为空")
    @Min(value = 1, message = "购买节数至少 1 节")
    @Max(value = 200, message = "单次购买不能超过 200 节")
    private Integer lessons;

    @NotNull(message = "课时单价不能为空")
    @DecimalMin(value = "0.01", message = "课时单价必须大于 0")
    @DecimalMax(value = "100000.00", message = "课时单价不能超过 100000 元")
    private BigDecimal unitPrice;

    /** 收款方式：CASH / WECHAT / ALIPAY / BANK_CARD / OTHER */
    private String paymentMethod;

    private String remark;
}
