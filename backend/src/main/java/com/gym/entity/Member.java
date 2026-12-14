package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Data;

/** 会员（表 member）。 */
@Data
@TableName("member")
public class Member {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String memberNo;

    /** 关联登录用户 sys_user.id；会员角色据此定位本人档案 */
    private Long userId;

    private String name;

    private String phone;

    private String gender;

    private LocalDate birthday;

    private String remark;

    /** 非空表示账号已注销（资料已匿名化，历史记录保留） */
    private LocalDateTime cancelledAt;

    @TableLogic
    private Integer deleted;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
