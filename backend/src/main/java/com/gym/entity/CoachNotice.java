package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 教练通知（表 coach_notice）：门店停业等消息。 */
@Data
@TableName("coach_notice")
public class CoachNotice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long coachId;

    private String type;

    private String title;

    private String content;

    private Long relatedId;

    private Integer isRead;

    private LocalDateTime createdAt;
}
