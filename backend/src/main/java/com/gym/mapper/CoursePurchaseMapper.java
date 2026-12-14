package com.gym.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gym.entity.CoursePurchase;
import org.apache.ibatis.annotations.Mapper;

/** 付费课时购买记录（扩展功能）。 */
@Mapper
public interface CoursePurchaseMapper extends BaseMapper<CoursePurchase> {
}
