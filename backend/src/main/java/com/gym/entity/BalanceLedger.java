package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 储值卡余额流水（表 balance_ledger）：充值正数、消费负数。 */
@Data
@TableName("balance_ledger")
public class BalanceLedger {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberCardId;

    private Long memberId;

    private BigDecimal changeAmount;

    private BigDecimal balanceBefore;

    private BigDecimal balanceAfter;

    /** RECHARGE / CONSUME */
    private String type;

    private Long operatorId;

    private String remark;

    private String idempotencyKey;

    private LocalDateTime createdAt;
}
