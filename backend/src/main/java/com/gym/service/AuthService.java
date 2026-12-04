package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.common.JwtUtil;
import com.gym.dto.LoginRequest;
import com.gym.dto.LoginResult;
import com.gym.entity.Coach;
import com.gym.entity.Member;
import com.gym.entity.SysUser;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.SysUserMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** 登录与当前用户查询（UNIT-03）。 */
@Service
public class AuthService {

    private final SysUserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public AuthService(SysUserMapper userMapper, MemberMapper memberMapper, CoachMapper coachMapper,
                       PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.userMapper = userMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    /** 登录：用户名 + 密码 → JWT。用户名不存在与密码错误返回同一提示，避免枚举账号。 */
    public LoginResult login(LoginRequest req) {
        SysUser user = userMapper.selectOne(new QueryWrapper<SysUser>()
                .eq("username", req.getUsername())
                .last("limit 1"));

        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new BizException(40100, "用户名或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(40100, "账号已停用，请联系店长");
        }

        String token = jwtUtil.issue(user.getId(), user.getUsername(), user.getRole());
        LoginResult result = new LoginResult(token, user.getId(), user.getUsername(),
                user.getRealName(), user.getRole(), jwtUtil.expireMinutes());
        result.setMemberId(memberIdOf(user.getId()));
        result.setCoachId(coachIdOf(user.getId()));
        return result;
    }

    /** 当前登录用户（不返回密码哈希）。 */
    public SysUser requireById(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(40100, "用户不存在或已删除");
        }
        return user;
    }

    /** 该账号绑定的会员档案 id（会员角色才有）。 */
    public Long memberIdOf(Long userId) {
        Member member = memberMapper.selectOne(new QueryWrapper<Member>()
                .eq("user_id", userId).last("limit 1"));
        return member == null ? null : member.getId();
    }

    /** 该账号绑定的教练档案 id（教练角色才有）。 */
    public Long coachIdOf(Long userId) {
        Coach coach = coachMapper.selectOne(new QueryWrapper<Coach>()
                .eq("user_id", userId).last("limit 1"));
        return coach == null ? null : coach.getId();
    }
}
