package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/** 卡类型（表 card_type）：期限卡 PERIOD / 次卡 COUNT / 储值卡 VALUE。 */
@Data
@TableName("card_type")
public class CardType {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String code;

    private String name;

    /** PERIOD / COUNT / VALUE */
    private String category;

    private BigDecimal price;

    private Integer validDays;

    private Integer totalTimes;

    private BigDecimal discountRate;

    private BigDecimal singlePrice;

    private Integer status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
