package com.ruoyi.system.mapper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface ProcurementEventMapper {
    @Insert("""
        INSERT INTO wuye_event_outbox(event_id,module,record_id,project_id,bill_no,action_name)
        VALUES (#{id},#{module},#{record},#{project},#{bill},#{action})
        """)
    void enqueue(String id, String module, String record, String project, String bill, String action);

    @Select("""
        SELECT event_id FROM wuye_event_outbox WHERE sent_at IS NULL AND next_try <= NOW()
        ORDER BY event_time,event_id LIMIT 50
        """)
    List<String> pending();

    @Select("SELECT COUNT(*) FROM wuye_event_outbox WHERE sent_at IS NULL")
    int unsent();

    @Select("""
        SELECT COUNT(*) FROM wuye_event_outbox o LEFT JOIN wuye_notice n ON n.event_id=o.event_id
        WHERE o.sent_at IS NOT NULL AND o.sent_at < TIMESTAMPADD(MINUTE,-5,NOW()) AND n.event_id IS NULL
        """)
    int unconfirmed();

    @Update("""
        UPDATE wuye_event_outbox o LEFT JOIN wuye_notice n ON n.event_id=o.event_id
        SET o.sent_at=NULL, o.next_try=NOW(),o.attempts=0
        WHERE o.sent_at IS NOT NULL AND o.sent_at < TIMESTAMPADD(MINUTE,-5,NOW()) AND n.event_id IS NULL
        """)
    int requeueMissing();

    @Delete("""
        DELETE FROM wuye_event_outbox WHERE sent_at < TIMESTAMPADD(DAY,-30,NOW())
        AND event_id IN (SELECT event_id FROM wuye_notice) LIMIT 500
        """)
    int cleanSent();

    @Delete("""
        DELETE FROM wuye_notice WHERE event_time < TIMESTAMPADD(DAY,-90,NOW())
        AND event_id NOT IN (SELECT event_id FROM wuye_event_outbox) LIMIT 500
        """)
    int cleanOldNotices();

    @Update("UPDATE wuye_event_outbox SET sent_at=NOW() WHERE event_id=#{id}")
    void sent(String id);

    @Update("""
        UPDATE wuye_event_outbox SET next_try=TIMESTAMPADD(SECOND,LEAST(300,POW(2,LEAST(9,attempts))),NOW()),
        attempts=attempts+1 WHERE event_id=#{id} AND sent_at IS NULL
        """)
    void retry(String id);

    @Insert("""
        INSERT INTO wuye_notice(event_id,module,record_id,project_id,bill_no,action_name,event_time)
        SELECT event_id,module,record_id,project_id,bill_no,action_name,event_time
        FROM wuye_event_outbox WHERE event_id=#{id}
        ON DUPLICATE KEY UPDATE event_id=wuye_notice.event_id
        """)
    void deliver(String id);

    @Select("""
        <script>
        SELECT event_id AS id,module,record_id AS recordId,project_id AS projectId,bill_no AS billNo,
               action_name AS action,DATE_FORMAT(event_time,'%Y-%m-%d %H:%i:%s') AS createdAt
        FROM wuye_notice
        WHERE module=#{module}
        <if test="projects != null">
          AND project_id IN
          <foreach collection="projects" item="project" separator="," open="(" close=")">#{project}</foreach>
        </if>
        ORDER BY event_time DESC,event_id LIMIT 50
        </script>
        """)
    List<Map<String,Object>> latest(String module, Collection<String> projects);
}
