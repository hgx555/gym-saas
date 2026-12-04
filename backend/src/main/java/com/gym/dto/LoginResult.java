package com.gym.dto;

/** 登录结果：前端存 token，其余字段用于渲染菜单。 */
public class LoginResult {

    private String token;
    private Long userId;
    private String username;
    private String realName;
    private String role;
    private long expiresInMinutes;
    /** 会员角色对应的会员档案 id（没有则 null） */
    private Long memberId;
    /** 教练角色对应的教练档案 id（没有则 null） */
    private Long coachId;

    public LoginResult(String token, Long userId, String username, String realName, String role,
                       long expiresInMinutes) {
        this.token = token;
        this.userId = userId;
        this.username = username;
        this.realName = realName;
        this.role = role;
        this.expiresInMinutes = expiresInMinutes;
    }

    public String getToken() {
        return token;
    }

    public Long getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getRealName() {
        return realName;
    }

    public String getRole() {
        return role;
    }

    public long getExpiresInMinutes() {
        return expiresInMinutes;
    }

    public Long getMemberId() {
        return memberId;
    }

    public void setMemberId(Long memberId) {
        this.memberId = memberId;
    }

    public Long getCoachId() {
        return coachId;
    }

    public void setCoachId(Long coachId) {
        this.coachId = coachId;
    }
}
