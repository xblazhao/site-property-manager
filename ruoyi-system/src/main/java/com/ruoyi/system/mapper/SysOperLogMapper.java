package com.ruoyi.system.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Map;

public interface SysOperLogMapper {
    @Insert("""
        INSERT INTO sys_oper_log(title,business_type,method,request_method,operator_type,oper_name,oper_url,oper_ip,status,oper_time,cost_time)
        VALUES (#{title},#{type},#{method},#{verb},1,#{username},#{route},#{ip},#{status},NOW(),#{cost})
        """)
    void insertOperlog(String title, int type, String method, String verb, String username, String route, String ip, int status, long cost);

    @Insert("""
        INSERT INTO sys_logininfor(user_name,ipaddr,status,msg,login_time)
        VALUES (#{username},#{ip},#{status},#{message},NOW())
        """)
    void insertLogininfor(String username, String ip, String status, String message);

    @Select("""
        SELECT oper_id AS id,title AS moduleName,oper_name AS username,oper_url AS action,oper_ip AS ip,
               IF(status=0,'成功','失败') AS result,DATE_FORMAT(oper_time,'%Y-%m-%d %H:%i:%s') AS createdAt,cost_time AS cost
        FROM sys_oper_log ORDER BY oper_id DESC LIMIT #{offset},#{size}
        """)
    List<Map<String,Object>> selectOperLogList(int offset, int size);

    @Select("SELECT COUNT(*) FROM sys_oper_log") long countOperLog();

    @Select("""
        SELECT info_id AS id,user_name AS username,ipaddr AS ip,msg AS action,IF(status='0','成功','失败') AS result,
               DATE_FORMAT(login_time,'%Y-%m-%d %H:%i:%s') AS createdAt
        FROM sys_logininfor ORDER BY info_id DESC LIMIT #{offset},#{size}
        """)
    List<Map<String,Object>> selectLoginLogList(int offset, int size);

    @Select("SELECT COUNT(*) FROM sys_logininfor") long countLoginLog();
}
