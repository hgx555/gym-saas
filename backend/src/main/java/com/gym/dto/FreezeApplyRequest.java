package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 冻结申请请求。 */
@Data
public class FreezeApplyRequest {

    @NotNull(message = "memberCardId 不能为空")
    private Long memberCardId;

    @NotBlank(message = "开始日期不能为空")
    private String startDate;

    @NotBlank(message = "结束日期不能为空")
    private String endDate;

    private String reason;
}
