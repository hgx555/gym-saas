package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 店长调整教练等级（JUNIOR / SENIOR）。 */
@Data
public class CoachLevelRequest {

    @NotBlank(message = "等级不能为空")
    private String level;
}
