package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 核销请求体（幂等键走请求头 Idempotency-Key）。 */
@Data
public class CheckinRequest {

    @NotBlank(message = "卡号不能为空")
    private String cardNo;
}
