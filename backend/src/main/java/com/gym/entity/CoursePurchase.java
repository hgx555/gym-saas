package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 付费课时购买记录（扩展功能，表 course_purchase）。
 *
 * 前台按会员实际购买的节数与手动输入的单价成交；金额计入门店营业额，
 * 但不参与教练销售提成（售课只由前台办理）。
 */
@Data
@TableName("course_purchase")
public class CoursePurchase {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    /** 购买节数（正整数） */
    private Integer lessons;

    /** 前台手动输入的课时单价 */
    private BigDecimal unitPrice;

    /** 成交金额 = unitPrice × lessons */
    private BigDecimal amount;

    /** CASH / WECHAT / ALIPAY / BANK_CARD / OTHER */
    private String paymentMethod;

    /** 经办前台 sys_user.id */
    private Long operatorId;

    private String remark;

    private String idempotencyKey;

    /** 业务时间（走 TimeService，便于按模拟日期统计营业额） */
    private LocalDateTime createdAt;

    /** 以下字段只用于接口回显，不落库 */
    @TableField(exist = false)
    private String memberName;

    @TableField(exist = false)
    private String memberNo;

    @TableField(exist = false)
    private String operatorName;

    @TableField(exist = false)
    private Integer creditBalanceAfter;
}
