package com.gym.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gym.entity.CheckinRecord;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface CheckinRecordMapper extends BaseMapper<CheckinRecord> {

    /** 看板用：按天聚合核销人次，避免“7 天 7 次查询”。 */
    @Select("SELECT DATE(checkin_at) AS d, COUNT(*) AS c FROM checkin_record "
            + "WHERE checkin_at >= #{from} GROUP BY DATE(checkin_at)")
    List<Map<String, Object>> countByDay(@Param("from") LocalDateTime from);
}
