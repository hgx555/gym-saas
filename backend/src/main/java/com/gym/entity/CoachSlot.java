package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 教练可约时段（表 coach_slot）。 */
@Data
@TableName("coach_slot")
public class CoachSlot {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long coachId;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    private Integer capacity;

    private Integer booked;

    /** OPEN / CLOSED / FULL */
    private String status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
