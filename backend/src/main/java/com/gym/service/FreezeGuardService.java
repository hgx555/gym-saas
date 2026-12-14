package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.config.TimeService;
import com.gym.entity.FreezeRequest;
import com.gym.mapper.FreezeRequestMapper;
import java.time.LocalDate;
import org.springframework.stereotype.Service;

/** 会籍冻结期间禁止卡/课时相关写操作的统一入口。 */
@Service
public class FreezeGuardService {

    private final FreezeRequestMapper freezeMapper;
    private final TimeService timeService;

    public FreezeGuardService(FreezeRequestMapper freezeMapper, TimeService timeService) {
        this.freezeMapper = freezeMapper;
        this.timeService = timeService;
    }

    /** 会员当天处于已批准的冻结区间内时抛 40900。 */
    public void ensureNotFrozen(Long memberId, String action) {
        if (memberId == null) return;
        LocalDate today = timeService.today();
        Long count = freezeMapper.selectCount(new QueryWrapper<FreezeRequest>()
                .eq("member_id", memberId)
                .eq("status", "APPROVED")
                .le("start_date", today)
                .ge("end_date", today));
        if (count != null && count > 0) {
            throw new BizException(40900, "会籍冻结中，暂不能" + action);
        }
    }
}
