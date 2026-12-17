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
    private final com.gym.mapper.CoachLeaveMapper coachLeaveMapper;
    private final com.gym.mapper.StoreClosureMapper storeClosureMapper;
    private final com.gym.mapper.CoachMapper coachMapper;
    private final com.gym.config.TimeService timeService;

    public SlotService(CoachSlotMapper slotMapper,
                       com.gym.mapper.CoachLeaveMapper coachLeaveMapper,
                       com.gym.mapper.StoreClosureMapper storeClosureMapper,
                       com.gym.mapper.CoachMapper coachMapper,
                       com.gym.config.TimeService timeService) {
        this.slotMapper = slotMapper;
        this.coachLeaveMapper = coachLeaveMapper;
        this.storeClosureMapper = storeClosureMapper;
        this.coachMapper = coachMapper;
        this.timeService = timeService;
    }

    public CoachSlot publish(SlotPublishRequest req) {
        com.gym.entity.Coach coach = coachMapper.selectById(req.getCoachId());
        if (coach == null) {
            throw new BizException(40400, "教练不存在");
        }
        if (coach.getCancelledAt() != null) {
            throw new BizException(40900, "该教练账号已注销，不能发布时段");
        }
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
        if (!start.isAfter(timeService.now())) {
            throw new BizException(40000, "时段开始时间必须晚于当前时间，不能创建过去的时段");
        }
        // 门店停业期间不能发布时段
        Long closed = storeClosureMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.gym.entity.StoreClosure>()
                .eq("status", "ACTIVE")
                .le("start_date", start.toLocalDate())
                .ge("end_date", start.toLocalDate()));
        if (closed != null && closed > 0) {
            throw new BizException(40900, "门店在 " + start.toLocalDate() + " 停业，不能发布时段");
        }
        // 请假期间不能发布新时段
        Long onLeave = coachLeaveMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.gym.entity.CoachLeave>()
                .eq("coach_id", req.getCoachId())
                .eq("status", "APPROVED")
                .le("start_date", start.toLocalDate())
                .ge("end_date", start.toLocalDate()));
        if (onLeave != null && onLeave > 0) {
            throw new BizException(40900, "该教练在 " + start.toLocalDate() + " 已批准请假，不能发布时段");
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
        slot.setAttendanceStatus("PENDING");
        slot.setCoachName(coach.getName());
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
        List<CoachSlot> list = slotMapper.selectList(qw);
        if (!list.isEmpty()) {
            java.util.Set<Long> coachIds = new java.util.HashSet<>();
            for (CoachSlot slot : list) {
                if (slot.getCoachId() != null) coachIds.add(slot.getCoachId());
            }
            java.util.Map<Long, String> coachNames = new java.util.HashMap<>();
            if (!coachIds.isEmpty()) {
                for (com.gym.entity.Coach coach : coachMapper.selectBatchIds(coachIds)) {
                    coachNames.put(coach.getId(), coach.getName());
                }
            }
            for (CoachSlot slot : list) {
                slot.setCoachName(coachNames.getOrDefault(slot.getCoachId(), "未知教练"));
            }
        }
        LocalDateTime now = timeService.now();
        // 只影响接口展示，不落库：过去的 OPEN 时段显示为 EXPIRED，且不能预约
        for (CoachSlot slot : list) {
            if ("OPEN".equals(slot.getStatus()) && slot.getStartAt() != null
                    && slot.getStartAt().isBefore(now)) {
                slot.setStatus("EXPIRED");
            }
        }
        return list;
    }
}
