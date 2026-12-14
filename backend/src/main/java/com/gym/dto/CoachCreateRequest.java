package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 店长添加教练账号；初始密码固定 123456。 */
public class CoachCreateRequest {

    @NotBlank(message = "用户名不能为空")
    @Size(max = 50, message = "用户名不能超过 50 个字符")
    private String username;

    @NotBlank(message = "教练姓名不能为空")
    @Size(max = 50, message = "姓名不能超过 50 个字符")
    private String realName;

    private String phone;

    /** JUNIOR / SENIOR，缺省 JUNIOR */
    private String level;

    /** 课时费，缺省 80.00 */
    private BigDecimal hourlyFee;

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getRealName() { return realName; }
    public void setRealName(String realName) { this.realName = realName; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public BigDecimal getHourlyFee() { return hourlyFee; }
    public void setHourlyFee(BigDecimal hourlyFee) { this.hourlyFee = hourlyFee; }
}
