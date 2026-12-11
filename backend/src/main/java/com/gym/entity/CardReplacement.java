package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 挂失补卡记录（表 card_replacement） */
@Data
@TableName("card_replacement")
public class CardReplacement {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long oldCardId;
    private Long newCardId;
    private Long memberId;
    private String reason;
    private Long operatorId;
    private LocalDateTime createdAt;
}
