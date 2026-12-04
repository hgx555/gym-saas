package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 修改参数请求。 */
@Data
public class ConfigUpdateRequest {

    @NotBlank(message = "configKey 不能为空")
    private String configKey;

    @NotBlank(message = "configValue 不能为空")
    private String configValue;

    private String remark;
}
