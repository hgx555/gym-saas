package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 教练请假（表 coach_leave）：申请 → 店长审批 → 批准后关闭时段并取消受影响预约。 */
@Data
@TableName("coach_leave")
public class CoachLeave {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long coachId;

    private LocalDate startDate;

    private LocalDate endDate;

    private String reason;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    private LocalDateTime appliedAt;

    private Long approvedBy;

    private LocalDateTime approvedAt;

    private String rejectReason;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
