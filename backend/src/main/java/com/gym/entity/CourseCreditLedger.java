package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 课时流水（表 course_credit_ledger）：只增不改，余额由流水汇总。 */
@Data
@TableName("course_credit_ledger")
public class CourseCreditLedger {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    private Long bookingId;

    /** 正数退回/发放，负数消耗 */
    private Integer changeAmount;

    private Integer balanceAfter;

    /** BOOKING / CANCEL_REFUND / ADMIN_GRANT */
    private String reason;

    private String remark;

    private LocalDateTime createdAt;
}
