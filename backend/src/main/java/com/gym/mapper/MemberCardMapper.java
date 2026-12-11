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

    /** 看板用：按天聚合售卡金额（card_type.price 求和），一条 SQL 代替逐日查询。 */
    @Select("SELECT DATE(mc.created_at) AS d, COALESCE(SUM(ct.price), 0) AS s "
            + "FROM member_card mc JOIN card_type ct ON ct.id = mc.card_type_id "
            + "WHERE mc.created_at >= #{from} GROUP BY DATE(mc.created_at)")
    List<Map<String, Object>> salesByDay(@Param("from") LocalDateTime from);
}
