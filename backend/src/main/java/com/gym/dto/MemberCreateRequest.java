package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 建档请求。 */
@Data
public class MemberCreateRequest {

    @NotBlank(message = "会员号不能为空")
    private String memberNo;

    @NotBlank(message = "姓名不能为空")
    private String name;

    private String phone;

    private String gender;

    private String birthday;

    private String remark;
}
