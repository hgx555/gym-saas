package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;
import java.math.BigDecimal;

/** 月度工资结算单（表 salary_slip） */
@Data
@TableName("salary_slip")
public class SalarySlip {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long coachId;
    private String period;
    private BigDecimal salesBase;
    private BigDecimal salesCommission;
    private BigDecimal teachingCommission;
    private BigDecimal deduction;
    /** 最近一次扣款调整原因，教练端可见 */
    private String deductionReason;
    private BigDecimal total;
    private String status;
    private Long lockedBy;
    private LocalDateTime lockedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
