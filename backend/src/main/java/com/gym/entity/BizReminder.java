package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 业务提醒（表 biz_reminder）：uk(biz_type, member_no, remind_date) 保证重复触发不新增。 */
@Data
@TableName("biz_reminder")
public class BizReminder {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** EXPIRY_15 / EXPIRY_7 / INACTIVE_30 */
    private String bizType;

    private Long memberId;

    private String memberNo;

    private LocalDate remindDate;

    private String content;

    private Integer handled;

    private Long handleBy;

    private LocalDateTime handleAt;

    /** OBS 对象键，同时作为幂等键 */
    private String cloudKey;

    private LocalDateTime createdAt;
}
