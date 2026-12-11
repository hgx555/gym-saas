package com.gym.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Data;

/** 停业公告关闭了哪些时段（表 store_closure_slot），撤销停业时用于恢复。 */
@Data
@TableName("store_closure_slot")
public class StoreClosureSlot {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long closureId;

    private Long slotId;

    private LocalDateTime createdAt;
}
