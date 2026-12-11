package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;
import java.math.BigDecimal;

/** 退卡/退费申请（表 card_refund） */
@Data
@TableName("card_refund")
public class CardRefund {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberCardId;
    private Long memberId;
    private String type;
    private BigDecimal refundAmount;
    private Integer remainTimes;
    private String status;
    private String reason;
    private LocalDateTime appliedAt;
    private Long approvedBy;
    private LocalDateTime approvedAt;
    private String rejectReason;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
