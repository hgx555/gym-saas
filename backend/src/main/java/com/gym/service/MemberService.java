package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.dto.MemberCreateRequest;
import com.gym.entity.Member;
import com.gym.mapper.MemberMapper;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

/** 会员档案（UNIT-04，REQ-F-001）。 */
@Service
public class MemberService {

    private final MemberMapper memberMapper;
    private final TimeService timeService;

    public MemberService(MemberMapper memberMapper, TimeService timeService) {
        this.memberMapper = memberMapper;
        this.timeService = timeService;
    }

    public Member create(MemberCreateRequest req) {
        Long exists = memberMapper.selectCount(new QueryWrapper<Member>().eq("member_no", req.getMemberNo()));
        if (exists != null && exists > 0) {
            throw new BizException(40900, "会员号已存在");
        }
        Member member = new Member();
        member.setMemberNo(req.getMemberNo().trim());
        member.setName(req.getName().trim());
        member.setPhone(req.getPhone());
        member.setGender(req.getGender());
        if (req.getBirthday() != null && !req.getBirthday().isBlank()) {
            member.setBirthday(LocalDate.parse(req.getBirthday()));
        }
        member.setRemark(req.getRemark());
        member.setDeleted(0);
        // 看板按业务日期统计新增会员，不能依赖数据库真实 CURRENT_TIMESTAMP
        member.setCreatedAt(timeService.now());
        memberMapper.insert(member);
        return member;
    }

    public Member require(Long id) {
        Member member = memberMapper.selectById(id);
        if (member == null) {
            throw new BizException(40400, "会员不存在");
        }
        return member;
    }

    /** 业务操作前校验：已注销会员不能再办卡、充值、预约、售课、体测等。 */
    public Member requireActive(Long id) {
        Member member = require(id);
        if (member.getCancelledAt() != null) {
            throw new BizException(40900, "该会员账号已注销，不能继续操作");
        }
        return member;
    }

    public Member byMemberNo(String memberNo) {
        return memberMapper.selectOne(new QueryWrapper<Member>().eq("member_no", memberNo).last("limit 1"));
    }

    /** 关键字：会员号精确或姓名/手机号模糊。 */
    public List<Member> search(String keyword) {
        QueryWrapper<Member> qw = new QueryWrapper<Member>().isNull("cancelled_at");
        if (keyword != null && !keyword.isBlank()) {
            String k = keyword.trim();
            qw.and(w -> w.eq("member_no", k).or().like("name", k).or().like("phone", k));
        }
        qw.orderByDesc("id").last("limit 50");
        return memberMapper.selectList(qw);
    }
}
