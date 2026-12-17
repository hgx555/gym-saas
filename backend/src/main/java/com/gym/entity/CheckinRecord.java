package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 入场核销流水（表 checkin_record）：只追加，idempotency_key 唯一。 */
@Data
@TableName("checkin_record")
public class CheckinRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    private Long memberCardId;

    private LocalDateTime checkinAt;

    /** TIMES / BALANCE / UNLIMITED */
    private String consumeType;

    private BigDecimal consumeAmount;

    private Integer timesBefore;

    private Integer timesAfter;

    private BigDecimal balanceBefore;

    private BigDecimal balanceAfter;

    private Long operatorId;

    private String idempotencyKey;

    private LocalDateTime createdAt;

    /** 列表回显用（不落库） */
    @TableField(exist = false)
    private String cardNo;
}
