package com.gym.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gym.entity.MemberCard;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface MemberCardMapper extends BaseMapper<MemberCard> {

    /**
     * 看板用：按天聚合售卡金额。
     * 只统计有成交金额快照的卡；补卡/夹具卡 sale_amount 为空，不能算成新售卡。
     */
    @Select("SELECT DATE(created_at) AS d, COALESCE(SUM(sale_amount), 0) AS s "
            + "FROM member_card WHERE sale_amount IS NOT NULL AND deleted = 0 "
            + "AND created_at >= #{from} GROUP BY DATE(created_at)")
    List<Map<String, Object>> salesByDay(@Param("from") LocalDateTime from);
}
