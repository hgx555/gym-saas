package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gym.entity.MemberCard;
import com.gym.mapper.MemberCardMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 卡状态落库（REQ-F-003 / REQ-F-005）。
 *
 * 核销失败要抛异常，外层事务会回滚；而“次数用尽置 USED_UP / 过期置 EXPIRED”必须落库，
 * 所以这里用 REQUIRES_NEW 独立事务先提交状态，再让调用方抛业务异常。
 */
@Service
public class CardStatusService {

    private final MemberCardMapper cardMapper;

    public CardStatusService(MemberCardMapper cardMapper) {
        this.cardMapper = cardMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void mark(Long cardId, String status) {
        cardMapper.update(null, new UpdateWrapper<MemberCard>()
                .eq("id", cardId)
                .set("status", status)
                .setSql("version = version + 1"));
    }
}
