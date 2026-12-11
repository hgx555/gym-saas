package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.common.BizException;
import com.gym.dto.SlotPublishRequest;
import com.gym.entity.CoachSlot;
import com.gym.mapper.CoachSlotMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.stereotype.Service;

/** 教练可约时段（UNIT-08，REQ-F-010）。 */
@Service
public class SlotService {

    private final CoachSlotMapper slotMapper;

    public SlotService(CoachSlotMapper slotMapper) {
        this.slotMapper = slotMapper;
    }

    public CoachSlot publish(SlotPublishRequest req) {
        LocalDateTime start;
        LocalDateTime end;
        try {
            start = LocalDateTime.parse(req.getStartAt().replace(' ', 'T'));
            end = LocalDateTime.parse(req.getEndAt().replace(' ', 'T'));
        } catch (Exception e) {
            throw new BizException(40000, "时间格式应为 yyyy-MM-dd HH:mm:ss");
        }
        if (!end.isAfter(start)) {
            throw new BizException(40000, "结束时间必须晚于开始时间");
        }
        // REQ-F-010：时长 30~180 分钟
        long minutes = java.time.Duration.between(start, end).toMinutes();
        if (minutes < 30 || minutes > 180) {
            throw new BizException(40000, "时段时长需在 30~180 分钟之间，当前 " + minutes + " 分钟");
        }

        Long overlap = slotMapper.selectCount(new QueryWrapper<CoachSlot>()
                .eq("coach_id", req.getCoachId())
                .eq("status", "OPEN")
                .lt("start_at", end)
                .gt("end_at", start));
        if (overlap != null && overlap > 0) {
            throw new BizException(40900, "与已有可约时段重叠");
        }

        CoachSlot slot = new CoachSlot();
        slot.setCoachId(req.getCoachId());
        slot.setStartAt(start);
        slot.setEndAt(end);
        slot.setCapacity(req.getCapacity() == null || req.getCapacity() < 1 ? 1 : req.getCapacity());
        slot.setBooked(0);
        slot.setStatus("OPEN");
        slotMapper.insert(slot);
        return slot;
    }

    public CoachSlot cancel(Long slotId) {
        CoachSlot slot = require(slotId);
        if (slot.getBooked() != null && slot.getBooked() > 0) {
            throw new BizException(40900, "该时段已有预约，请先联系会员取消");
        }
        slot.setStatus("CLOSED");
        slotMapper.updateById(slot);
        return slot;
    }

    public CoachSlot require(Long slotId) {
        CoachSlot slot = slotMapper.selectById(slotId);
        if (slot == null) {
            throw new BizException(40400, "时段不存在");
        }
        return slot;
    }

    public List<CoachSlot> list(Long coachId) {
        QueryWrapper<CoachSlot> qw = new QueryWrapper<>();
        if (coachId != null) {
            qw.eq("coach_id", coachId);
        }
        qw.orderByAsc("start_at").last("limit 100");
        return slotMapper.selectList(qw);
    }
}
