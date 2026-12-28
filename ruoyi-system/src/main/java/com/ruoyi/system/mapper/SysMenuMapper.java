package com.ruoyi.system.mapper;

import com.ruoyi.common.core.domain.entity.SysMenu;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysMenuMapper {
    @Select("""
        SELECT menu_id, parent_id, menu_name, route_name, path, menu_type, component, icon, perms, visible
        FROM sys_menu WHERE status='0' AND visible='0' AND menu_type IN ('M','C') ORDER BY parent_id, order_num, menu_id
        """)
    List<SysMenu> selectMenuTreeAll();

    @Select("""
        SELECT m.menu_name AS label, m.perms AS code, p.route_name AS module
        FROM sys_menu m JOIN sys_menu p ON m.parent_id=p.menu_id
        WHERE m.menu_type='F' AND m.status='0' AND m.perms NOT LIKE '%:remove'
        AND m.perms NOT LIKE '%:list' AND
            (p.route_name NOT IN ('accounts','projects') OR m.perms LIKE '%:export')
        ORDER BY p.menu_id,m.order_num
        """)
    List<java.util.Map<String,String>> selectActions();
}
