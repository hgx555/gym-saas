package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.common.JwtUtil;
import com.gym.config.TimeService;
import com.gym.dto.ChangePasswordRequest;
import com.gym.dto.ChangeUsernameRequest;
import com.gym.dto.CoachCreateRequest;
import com.gym.dto.LoginRequest;
import com.gym.dto.LoginResult;
import com.gym.dto.MemberRegisterRequest;
import com.gym.entity.Coach;
import com.gym.entity.Member;
import com.gym.entity.SysUser;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.MemberMapper;
import com.gym.mapper.SysUserMapper;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 登录、会员注册、店长添加教练、账号设置（UNIT-03）。 */
@Service
public class AuthService {

    private static final String COACH_INITIAL_PASSWORD = "123456";

    private final SysUserMapper userMapper;
    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final TimeService timeService;

    public AuthService(SysUserMapper userMapper, MemberMapper memberMapper, CoachMapper coachMapper,
                       PasswordEncoder passwordEncoder, JwtUtil jwtUtil, TimeService timeService) {
        this.userMapper = userMapper;
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.timeService = timeService;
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
        return buildLoginResult(user);
    }

    /**
     * 登录页会员自助注册：只创建 MEMBER，绝不允许传入 COACH/MANAGER/RECEPTION。
     * 新会员没有会员卡、没有课时，后续由前台办卡/发放课时。
     */
    @Transactional
    public LoginResult registerMember(MemberRegisterRequest req) {
        String username = req.getUsername().trim();
        ensureUsernameAvailable(username);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setRealName(req.getRealName().trim());
        user.setPhone(req.getPhone());
        user.setRole("MEMBER");
        user.setStatus(1);
        user.setDeleted(0);
        user.setCreatedAt(timeService.now());
        userMapper.insert(user);

        Member member = new Member();
        member.setMemberNo(nextMemberNo());
        member.setUserId(user.getId());
        member.setName(req.getRealName().trim());
        member.setPhone(req.getPhone());
        member.setGender(req.getGender());
        member.setDeleted(0);
        member.setCreatedAt(timeService.now());
        memberMapper.insert(member);

        return buildLoginResult(user);
    }

    /** 店长添加教练账号：初始密码固定 123456，同时创建 coach 业务档案。 */
    @Transactional
    public Map<String, Object> createCoach(CoachCreateRequest req) {
        String username = req.getUsername().trim();
        ensureUsernameAvailable(username);

        String level = req.getLevel() == null || req.getLevel().isBlank()
                ? "JUNIOR" : req.getLevel().trim().toUpperCase();
        if (!"JUNIOR".equals(level) && !"SENIOR".equals(level)) {
            throw new BizException(40000, "教练等级只能是初级或高级");
        }
        BigDecimal hourlyFee = req.getHourlyFee();
        if (hourlyFee == null) hourlyFee = new BigDecimal("80.00");
        if (hourlyFee.signum() < 0) {
            throw new BizException(40000, "课时费不能为负数");
        }
        hourlyFee = hourlyFee.setScale(2, java.math.RoundingMode.HALF_UP);

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(COACH_INITIAL_PASSWORD));
        user.setRealName(req.getRealName().trim());
        user.setPhone(req.getPhone());
        user.setRole("COACH");
        user.setStatus(1);
        user.setDeleted(0);
        user.setCreatedAt(timeService.now());
        userMapper.insert(user);

        Coach coach = new Coach();
        coach.setUserId(user.getId());
        coach.setCoachNo(nextCoachNo());
        coach.setName(req.getRealName().trim());
        coach.setLevel(level);
        coach.setHourlyFee(hourlyFee);
        coach.setPhone(req.getPhone());
        coach.setDeleted(0);
        coach.setCreatedAt(timeService.now());
        coachMapper.insert(coach);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", coach.getId());
        data.put("coachNo", coach.getCoachNo());
        data.put("name", coach.getName());
        data.put("username", username);
        data.put("level", level);
        data.put("hourlyFee", hourlyFee.toPlainString());
        data.put("initialPassword", COACH_INITIAL_PASSWORD);
        return data;
    }

    /** 修改登录用户名：新用户名全局唯一。 */
    @Transactional
    public SysUser changeUsername(Long userId, ChangeUsernameRequest req) {
        SysUser user = requireById(userId);
        String username = req.getUsername().trim();
        if (username.equals(user.getUsername())) {
            return user;
        }
        Long exists = userMapper.selectCount(new QueryWrapper<SysUser>()
                .eq("username", username)
                .ne("id", userId));
        if (exists != null && exists > 0) {
            throw new BizException(40900, "用户名已存在，请换一个");
        }
        user.setUsername(username);
        user.setUpdatedAt(timeService.now());
        userMapper.updateById(user);
        return user;
    }

    /** 修改密码：必须校验旧密码，新密码 6~32 位。 */
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest req) {
        SysUser user = requireById(userId);
        if (!passwordEncoder.matches(req.getOldPassword(), user.getPasswordHash())) {
            throw new BizException(40900, "旧密码不正确");
        }
        if (req.getOldPassword().equals(req.getNewPassword())) {
            throw new BizException(40000, "新密码不能与旧密码相同");
        }
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        user.setUpdatedAt(timeService.now());
        userMapper.updateById(user);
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

    private void ensureUsernameAvailable(String username) {
        if (username == null || username.isBlank()) {
            throw new BizException(40000, "用户名不能为空");
        }
        Long exists = userMapper.selectCount(new QueryWrapper<SysUser>().eq("username", username));
        if (exists != null && exists > 0) {
            throw new BizException(40900, "用户名已存在，请换一个");
        }
    }

    /** 生成 M0001 形式的会员号：取现有最大数字 + 1。 */
    private String nextMemberNo() {
        List<Member> list = memberMapper.selectList(new QueryWrapper<Member>().select("member_no"));
        int max = 0;
        for (Member m : list) {
            String no = m.getMemberNo();
            if (no != null && no.length() > 1) {
                try {
                    max = Math.max(max, Integer.parseInt(no.substring(1)));
                } catch (NumberFormatException ignored) {
                    // 非标准编号不参与计算
                }
            }
        }
        return String.format("M%04d", max + 1);
    }

    /** 生成 C001 形式的教练号：取现有最大数字 + 1。 */
    private String nextCoachNo() {
        List<Coach> list = coachMapper.selectList(new QueryWrapper<Coach>().select("coach_no"));
        int max = 0;
        for (Coach c : list) {
            String no = c.getCoachNo();
            if (no != null && no.length() > 1) {
                try {
                    max = Math.max(max, Integer.parseInt(no.substring(1)));
                } catch (NumberFormatException ignored) {
                    // 非标准编号不参与计算
                }
            }
        }
        return String.format("C%03d", max + 1);
    }

    private LoginResult buildLoginResult(SysUser user) {
        String token = jwtUtil.issue(user.getId(), user.getUsername(), user.getRole());
        LoginResult result = new LoginResult(token, user.getId(), user.getUsername(),
                user.getRealName(), user.getRole(), jwtUtil.expireMinutes());
        result.setMemberId(memberIdOf(user.getId()));
        result.setCoachId(coachIdOf(user.getId()));
        return result;
    }
}
