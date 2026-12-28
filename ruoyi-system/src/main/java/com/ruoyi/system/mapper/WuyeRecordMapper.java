package com.ruoyi.system.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Select;
import java.sql.Timestamp;
import java.util.List;

public interface WuyeRecordMapper {
    record Row(String module, String id, Timestamp created, Timestamp updated, String payload) {}

    @Select("""
        SELECT module,record_id,created_at,updated_at,data_json
        FROM wuye_business_record ORDER BY created_at DESC,module,record_id
        """)
    List<Row> load();

    @Insert("""
        INSERT INTO wuye_business_record
            (module,record_id,project_id,record_status,bill_no,business_month,created_at,updated_at,data_json)
        VALUES (#{module},#{id},#{project},#{status},#{bill},#{month},#{created},#{updated},#{payload})
        ON DUPLICATE KEY UPDATE project_id=VALUES(project_id),record_status=VALUES(record_status),
            bill_no=VALUES(bill_no),business_month=VALUES(business_month),created_at=VALUES(created_at),
            updated_at=VALUES(updated_at),data_json=VALUES(data_json)
        """)
    void save(String module, String id, String project, String status, String bill, String month,
              Timestamp created, Timestamp updated, String payload);

    @Delete("DELETE FROM wuye_business_record WHERE module=#{module} AND record_id=#{id}")
    int delete(String module, String id);
}
