package com.gym.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 修改登录用户名。 */
public class ChangeUsernameRequest {

    @NotBlank(message = "新用户名不能为空")
    @Size(max = 50, message = "用户名不能超过 50 个字符")
    private String username;

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
}
