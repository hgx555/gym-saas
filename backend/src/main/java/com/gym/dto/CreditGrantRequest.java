package com.gym.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 课时发放（ADMIN_GRANT），仅店长用于演示初始化。 */
@Data
public class CreditGrantRequest {

    @NotNull
    private Long memberId;

    @NotNull
    @Min(value = 1, message = "发放数量必须大于 0")
    private Integer count;

    private String remark;
}
