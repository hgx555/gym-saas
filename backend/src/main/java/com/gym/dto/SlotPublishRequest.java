package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 发布可约时段。 */
@Data
public class SlotPublishRequest {

    @NotNull(message = "coachId 不能为空")
    private Long coachId;

    @NotNull(message = "开始时间不能为空")
    private String startAt;

    @NotNull(message = "结束时间不能为空")
    private String endAt;

    private Integer capacity;
}
