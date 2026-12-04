package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.entity.Coach;
import com.gym.entity.Member;
import com.gym.interceptor.AuthInterceptor;
import com.gym.mapper.CoachMapper;
import com.gym.mapper.MemberMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

/**
 * 从登录态解析"当前是谁"（REQ-F-014/015：只能操作本人数据）。
 *
 * 关联关系：sys_user.id ← member.user_id（会员）、sys_user.id ← coach.user_id（教练）。
 * 未绑定档案时拒绝，避免出现"登录成功但查到别人数据"。
 */
@Service
public class CurrentUserService {

    private final MemberMapper memberMapper;
    private final CoachMapper coachMapper;

    public CurrentUserService(MemberMapper memberMapper, CoachMapper coachMapper) {
        this.memberMapper = memberMapper;
        this.coachMapper = coachMapper;
    }

    public Long userId(HttpServletRequest request) {
        return (Long) request.getAttribute(AuthInterceptor.ATTR_USER_ID);
    }

    public String role(HttpServletRequest request) {
        return (String) request.getAttribute(AuthInterceptor.ATTR_ROLE);
    }

    /** 会员角色 → 本人会员档案 id；未绑定则拒绝。 */
    public Long requireMemberId(HttpServletRequest request) {
        Long userId = userId(request);
        Member member = memberMapper.selectOne(new QueryWrapper<Member>()
                .eq("user_id", userId).last("limit 1"));
        if (member == null) {
            throw new BizException(40900, "当前账号未绑定会员档案，请联系前台");
        }
        return member.getId();
    }

    /** 非会员角色返回 null（表示“不受本人限制”）。 */
    public Long memberIdOrNull(HttpServletRequest request) {
        return "MEMBER".equals(role(request)) ? requireMemberId(request) : null;
    }

    /** 员工（前台/店长）可以代操作；会员必须操作本人。 */
    public Long resolveMemberId(HttpServletRequest request, Long explicitMemberId) {
        if ("MEMBER".equals(role(request))) {
            return requireMemberId(request);
        }
        if (explicitMemberId == null) {
            throw new BizException(40000, "请指定 memberId");
        }
        return explicitMemberId;
    }

    /** 教练角色 → 本人教练档案 id。 */
    public Long requireCoachId(HttpServletRequest request) {
        Long userId = userId(request);
        Coach coach = coachMapper.selectOne(new QueryWrapper<Coach>()
                .eq("user_id", userId).last("limit 1"));
        if (coach == null) {
            throw new BizException(40900, "当前账号未绑定教练档案");
        }
        return coach.getId();
    }

    /** 教练只看本人；店长/前台可指定，未指定则返回 null 表示全部。 */
    public Long resolveCoachId(HttpServletRequest request, Long explicitCoachId) {
        if ("COACH".equals(role(request))) {
            return requireCoachId(request);
        }
        return explicitCoachId;
    }
}
