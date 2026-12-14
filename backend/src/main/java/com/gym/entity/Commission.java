package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 提成（表 commission）：只增不改，不提供手改入口（REQ-F-033）。
 *
 * type: SALE 销售提成 | TEACHING 上课提成
 * cloud_trace_id: 证明金额来自华为云函数（V10）
 */
@Data
@TableName("commission")
public class Commission {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long coachId;

    private String type;

    private BigDecimal baseAmount;

    private BigDecimal coefficient;

    private Integer sessions;

    private BigDecimal amount;

    private String period;

    private Long bookingId;

    /** 上课提成按班次记一次；销售提成为空 */
    private Long slotId;

    private Long memberCardId;

    private String source;

    private String cloudTraceId;

    private LocalDateTime createdAt;
}
