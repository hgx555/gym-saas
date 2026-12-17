package com.gym.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gym.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 登录用户 Mapper（MyBatis-Plus）。 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /** 审计等场景需要读取已注销/逻辑删除用户的角色，绕过 @TableLogic 过滤。 */
    @Select("SELECT id, username, real_name, phone, role, status, deleted FROM sys_user WHERE id = #{id}")
    SysUser selectAnyById(@Param("id") Long id);
}
