package com.ruoyi.system.mapper;

import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Set;

public interface SysUserMapper {
    @Select("SELECT generation FROM wuye_access_version WHERE id=1")
    String permissionVersion();

    @Select("""
        SELECT user_id,dept_id,user_name,nick_name,status,del_flag FROM sys_user
        WHERE business_id=#{id} AND status='0' AND del_flag='0'
        """)
    SysUser selectUserByBusinessId(String id);

    @Select("""
        SELECT r.role_id,r.role_name,r.role_key,r.data_scope,r.status FROM sys_role r
        JOIN sys_user_role ur ON ur.role_id=r.role_id
        WHERE ur.user_id=#{id} AND r.status='0' AND r.del_flag='0'
        """)
    List<SysRole> selectRolesByUserId(Long id);

    @Select("""
        SELECT DISTINCT m.perms FROM sys_user_role ur JOIN sys_role r ON r.role_id=ur.role_id
        JOIN sys_role_menu rm ON rm.role_id=r.role_id JOIN sys_menu m ON m.menu_id=rm.menu_id
        WHERE ur.user_id=#{id} AND r.status='0' AND m.status='0' AND m.visible='0'
        """)
    Set<String> selectMenuPermsByUserId(Long id);

    @Select("""
        SELECT perms FROM sys_menu WHERE status='0' AND visible='0' AND menu_type IN ('C','F')
        """)
    Set<String> selectEnabledPermissions();
}
