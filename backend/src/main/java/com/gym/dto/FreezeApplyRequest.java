package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 会籍冻结申请请求：冻结会员，不再指定某一张卡。 */
@Data
public class FreezeApplyRequest {

    /** 会员本人申请时可空；前台/店长代申请时必填。 */
    private Long memberId;

    @NotBlank(message = "开始日期不能为空")
    private String startDate;

    @NotBlank(message = "结束日期不能为空")
    private String endDate;

    private String reason;
}
