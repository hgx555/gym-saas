package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 会员卡（表 member_card）。
 *
 * 折扣与单次标价在办卡时从 card_type 快照，之后改卡类型不影响老卡（REQ-F-060）。
 * version 用于核销的乐观锁。
 */
@Data
@TableName("member_card")
public class MemberCard {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String cardNo;

    private Long memberId;

    private Long cardTypeId;

    /** 冗余卡类型：PERIOD / COUNT / VALUE */
    private String category;

    /** ACTIVE / FROZEN / EXPIRED / USED_UP */
    private String status;

    private LocalDate startDate;

    private LocalDate expireDate;

    /** 首次办卡到期日，用于展示顺延 */
    private LocalDate originalExpireDate;

    private Integer remainTimes;

    private BigDecimal balance;

    /** 办卡时快照的折扣 */
    private BigDecimal discountRate;

    /** 办卡时快照的单次标价 */
    private BigDecimal singlePrice;

    /** 办卡时实际成交金额（营业额统计用；补卡/历史卡为空，不计营业额） */
    private BigDecimal saleAmount;

    private Integer version;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
