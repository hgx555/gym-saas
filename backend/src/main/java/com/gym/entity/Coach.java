package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 教练（表 coach）：等级决定上课提成系数，课时费作为计算基数。 */
@Data
@TableName("coach")
public class Coach {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String coachNo;

    private String name;

    /** JUNIOR / SENIOR */
    private String level;

    private BigDecimal hourlyFee;

    private String phone;

    /** 非空表示账号已注销（资料已匿名化，历史记录保留） */
    private LocalDateTime cancelledAt;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
