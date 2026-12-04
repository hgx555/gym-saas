package com.gym.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 预约请求：memberId 显式传入（sys_user 与 member 暂无关联，见详细设计遗留问题）。 */
@Data
public class BookingCreateRequest {

    @NotNull(message = "slotId 不能为空")
    private Long slotId;

    /** 会员角色可不传（按登录态取本人）；前台/店长代约时必须传 */
    private Long memberId;
}
