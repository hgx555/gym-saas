package com.gym.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gym.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/** 登录用户 Mapper（MyBatis-Plus）。 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
