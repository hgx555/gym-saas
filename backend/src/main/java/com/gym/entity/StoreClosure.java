package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 门店停业公告（表 store_closure）：发布后关闭区间内全部时段、取消预约并通知全体。 */
@Data
@TableName("store_closure")
public class StoreClosure {

    @TableId(type = IdType.AUTO)
    private Long id;

    private LocalDate startDate;

    private LocalDate endDate;

    private String reason;

    /** ACTIVE / CANCELLED */
    private String status;

    private Long createdBy;

    private LocalDateTime cancelledAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
