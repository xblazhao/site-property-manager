package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

/**
 * Native RuoYi directory. business_id preserves references in existing orders and workflow snapshots.
 * Only extension fields are read from data_json when a normalized field is available.
 */
public interface SysDirectoryMapper {
    @Select("""
        SELECT 'users' AS module, business_id AS id,
               JSON_SET(data_json,'$.username',user_name,'$.name',nick_name,'$.phone',phonenumber,
                   '$.passwordHash',password,'$.status',IF(status='0','启用','停用')) AS payload
        FROM sys_user WHERE del_flag='0'
        UNION ALL
        SELECT 'organizations',business_id,JSON_SET(data_json,'$.name',dept_name,'$.status',IF(status='0','启用','停用'))
        FROM sys_dept WHERE del_flag='0'
        UNION ALL
        SELECT 'roles',business_id,JSON_SET(data_json,'$.name',role_name,'$.roleCode',IF(role_id=1,'ADMIN',role_key),
                   '$.status',IF(status='0','启用','停用'))
        FROM sys_role WHERE del_flag='0'
        UNION ALL
        SELECT 'positions',business_id,JSON_SET(data_json,'$.status',IF(status='0','启用','停用'))
        FROM sys_post
        """)
    List<Entry> loadDirectory();

    record Entry(String module, String id, String payload) {}
    record Grant(String role, String module) {}

    @Select("""
        SELECT r.business_id AS role_id, m.route_name AS module
        FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id
        JOIN sys_menu m ON m.menu_id=rm.menu_id WHERE m.menu_type='C' AND m.status='0'
        ORDER BY m.route_name
        """)
    List<Grant> loadGrants();

    @Update("UPDATE wuye_access_version SET generation=UUID() WHERE id=1")
    void invalidatePermissions();

    @Select("SELECT COUNT(*) FROM wuye_directory_migration WHERE id=1")
    int migrated();

    @Insert("INSERT INTO wuye_directory_migration(id) VALUES (1)")
    void completeMigration();

    @Insert("""
        INSERT INTO sys_user(user_id,business_id, user_name, nick_name, phonenumber, password, status, data_json)
        VALUES (#{key},#{id},#{username},#{name},#{phone},#{password},#{status},#{json})
        ON DUPLICATE KEY UPDATE user_name=VALUES(user_name),nick_name=VALUES(nick_name),phonenumber=VALUES(phonenumber),
            password=VALUES(password),status=VALUES(status),data_json=VALUES(data_json)
        """)
    void saveUser(Long key, String id, String username, String name, String phone, String password, String status, String json);

    @Insert("""
        INSERT INTO sys_role(role_id,business_id, role_name, role_key, role_sort, status, organization_type, data_scope, data_json)
        VALUES (#{key},#{id},#{name},#{code},1,#{status},#{level},#{scope},#{json})
        ON DUPLICATE KEY UPDATE role_name=VALUES(role_name),role_key=VALUES(role_key),status=VALUES(status),
            organization_type=VALUES(organization_type),data_scope=VALUES(data_scope),data_json=VALUES(data_json)
        """)
    void saveRole(Long key, String id, String name, String code, String status, String level, String scope, String json);

    @Insert("""
        INSERT INTO sys_dept(business_id,dept_name,status,data_json)
        VALUES (#{id},#{name},#{status},#{json})
        ON DUPLICATE KEY UPDATE dept_name=VALUES(dept_name),status=VALUES(status),data_json=VALUES(data_json)
        """)
    void saveDept(String id, String name, String status, String json);

    @Insert("""
        INSERT INTO sys_post(business_id,post_code,post_name,post_sort,status,data_json)
        VALUES (#{id},#{id},#{name},1,#{status},#{json})
        ON DUPLICATE KEY UPDATE post_name=VALUES(post_name),status=VALUES(status),data_json=VALUES(data_json)
        """)
    void savePost(String id, String name, String status, String json);

    @Delete("DELETE FROM sys_user WHERE business_id=#{id}") void deleteUser(String id);
    @Delete("DELETE FROM sys_post WHERE business_id=#{id}") void deletePost(String id);
    @Delete("DELETE FROM sys_dept WHERE business_id=#{id}") void deleteDept(String id);
    @Delete("DELETE FROM sys_role WHERE business_id=#{id}") void deleteRole(String id);

    @Delete("DELETE FROM sys_role_menu WHERE role_id=(SELECT role_id FROM sys_role WHERE business_id=#{id})")
    void clearPermissions(String id);

    @Insert("""
        INSERT INTO sys_role_menu(role_id,menu_id)
        SELECT r.role_id,m.menu_id
        FROM sys_role r CROSS JOIN sys_menu page
        JOIN sys_menu m ON m.menu_id=page.menu_id OR (m.parent_id=page.menu_id AND m.menu_type='F')
        WHERE r.business_id=#{id} AND page.route_name=#{module} AND page.menu_type='C'
          AND m.perms NOT LIKE '%:remove'
          AND (m.menu_type='C' OR page.route_name NOT IN ('projects','accounts')
               OR m.perms LIKE '%:list' OR m.perms LIKE '%:export')
        """)
    void grantModule(String id, String module);

    @Delete("""
        DELETE rm FROM sys_role_menu rm JOIN sys_role r ON r.role_id=rm.role_id JOIN sys_menu m ON m.menu_id=rm.menu_id
        WHERE r.business_id=#{id} AND m.menu_type='F' AND m.perms=#{permission}
        """)
    void excludeAction(String id, String permission);

    @Insert("""
        INSERT INTO sys_role_menu(role_id,menu_id)
        SELECT 1,menu_id FROM sys_menu
        """)
    void grantAdmin();

    @Update("""
        UPDATE sys_dept d LEFT JOIN sys_dept parent
          ON parent.business_id=JSON_UNQUOTE(JSON_EXTRACT(d.data_json,'$.parentId'))
        SET d.parent_id=COALESCE(parent.dept_id,0)
        """)
    void linkDepartments();

    @Update("""
        UPDATE sys_dept d LEFT JOIN sys_dept p ON d.parent_id=p.dept_id
        SET d.ancestors=IF(p.dept_id IS NULL,'0',IF(p.parent_id=0,CONCAT('0,',p.dept_id),CONCAT('0,',p.parent_id,',',p.dept_id)))
        """)
    void updateAncestors();

    @Update("""
        UPDATE sys_user u LEFT JOIN sys_dept d
          ON d.business_id=JSON_UNQUOTE(COALESCE(JSON_EXTRACT(u.data_json,'$.organizationId'),JSON_EXTRACT(u.data_json,'$.projectId')))
        SET u.dept_id=d.dept_id
        """)
    void linkUsers();

    @Update("""
        UPDATE sys_post p LEFT JOIN sys_dept d ON d.business_id=JSON_UNQUOTE(JSON_EXTRACT(p.data_json,'$.organizationId'))
         LEFT JOIN sys_role r ON r.business_id=JSON_UNQUOTE(JSON_EXTRACT(p.data_json,'$.roleId'))
        SET p.dept_id=d.dept_id,p.role_id=r.role_id,p.post_name=COALESCE(r.role_name,p.post_name)
        """)
    void linkPosts();

    @Delete("DELETE FROM sys_user_post") void clearUserPosts();
    @Delete("DELETE FROM sys_user_role") void clearUserRoles();

    @Insert("""
        INSERT INTO sys_user_post(user_id,post_id)
        SELECT u.user_id,p.post_id FROM sys_user u JOIN sys_post p
        ON u.business_id=JSON_UNQUOTE(JSON_EXTRACT(p.data_json,'$.userId')) WHERE p.status='0'
        """)
    void bindUserPosts();

    @Insert("""
        INSERT INTO sys_user_role(user_id,role_id)
        SELECT DISTINCT up.user_id,p.role_id FROM sys_user_post up JOIN sys_post p ON p.post_id=up.post_id
        WHERE p.role_id IS NOT NULL
        UNION SELECT user_id,1 FROM sys_user WHERE user_id=1
        """)
    void bindUserRoles();
}
