package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 私教预约（表 booking）：uk(slot_id, member_id) 防重复预约。 */
@Data
@TableName("booking")
public class Booking {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String bookingNo;

    private Long memberId;

    private Long coachId;

    private Long slotId;

    /** BOOKED / CANCELLED / COMPLETED / NO_SHOW / COACH_CANCELLED / FORCE_CANCELLED */
    private String status;

    /** 开课时间，2 小时取消规则的基准 */
    private LocalDateTime classStartAt;

    private Integer creditsUsed;

    private LocalDateTime bookedAt;

    private LocalDateTime cancelledAt;

    private String cancelNote;

    /** 本次异常取消是否已退课时 */
    private Integer refunded;

    /** 班次结算时该学员状态的确认时间 */
    private LocalDateTime settledAt;

    private String settleNote;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /** 列表回显用（不落库）；已注销教练显示为“已注销教练” */
    @TableField(exist = false)
    private String coachName;
}
