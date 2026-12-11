package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 会员通知（表 member_notice）：教练请假取消课程等消息的站内通知。 */
@Data
@TableName("member_notice")
public class MemberNotice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long memberId;

    /** COACH_LEAVE 等 */
    private String type;

    private String title;

    private String content;

    private Long relatedId;

    private Integer isRead;

    private LocalDateTime createdAt;
}
