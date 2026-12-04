package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 冻结申请（表 freeze_request）：一次申请一行，被拒的也留痕（status=REJECTED）。 */
@Data
@TableName("freeze_request")
public class FreezeRequest {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberCardId;

    private Long memberId;

    private LocalDate startDate;

    private LocalDate endDate;

    /** 实际冻结天数 = end - start + 1，到期日按此顺延 */
    private Integer days;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    private String reason;

    private String rejectReason;

    private LocalDateTime appliedAt;

    private Long approvedBy;

    private LocalDateTime approvedAt;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
