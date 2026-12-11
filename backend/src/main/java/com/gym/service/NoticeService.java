package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.common.BizException;
import com.gym.entity.MemberNotice;
import com.gym.mapper.MemberNoticeMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/** 会员站内通知（新增功能）：教练请假取消课程等消息。 */
@Service
public class NoticeService {

    private final MemberNoticeMapper noticeMapper;

    public NoticeService(MemberNoticeMapper noticeMapper) {
        this.noticeMapper = noticeMapper;
    }

    public List<MemberNotice> list(Long memberId) {
        return noticeMapper.selectList(new QueryWrapper<MemberNotice>()
                .eq("member_id", memberId).orderByDesc("id").last("limit 100"));
    }

    public long unread(Long memberId) {
        Long n = noticeMapper.selectCount(new QueryWrapper<MemberNotice>()
                .eq("member_id", memberId).eq("is_read", 0));
        return n == null ? 0 : n;
    }

    public MemberNotice markRead(Long noticeId, Long memberId) {
        MemberNotice notice = noticeMapper.selectById(noticeId);
        if (notice == null) {
            throw new BizException(40400, "通知不存在");
        }
        if (!notice.getMemberId().equals(memberId)) {
            throw new BizException(40300, "无权操作他人通知");
        }
        noticeMapper.update(null, new UpdateWrapper<MemberNotice>()
                .eq("id", noticeId).set("is_read", 1));
        return noticeMapper.selectById(noticeId);
    }
}
