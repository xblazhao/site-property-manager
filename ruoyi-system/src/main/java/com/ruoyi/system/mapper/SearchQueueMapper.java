package com.ruoyi.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

public interface SearchQueueMapper {
    record Change(String module, String id, String revision) {}

    @Insert("""
        INSERT INTO wuye_search_queue (module,record_id,revision) VALUES(#{module},#{id},UUID())
        ON DUPLICATE KEY UPDATE revision=UUID(),changed_at=CURRENT_TIMESTAMP(6)
        """)
    void enqueue(String module, String id);

    @Select("SELECT module, record_id, revision FROM wuye_search_queue ORDER BY changed_at,module,record_id LIMIT 150")
    List<Change> pending();

    @Delete("DELETE FROM wuye_search_queue WHERE module=#{module} AND record_id=#{id} AND revision=#{revision}")
    void acknowledge(Change change);

    @Select("SELECT COUNT(*) FROM wuye_search_queue")
    int remaining();

    @Insert("""
        INSERT INTO wuye_search_queue(module,record_id,revision)
        SELECT module,record_id,UUID() FROM wuye_business_record
        WHERE module IN ('workOrders','inspections','propertyContracts','propertyFees','materialSuppliers','purchases',
                 'materialPayments','stocktakes','inventory','stockMovements','cashierRecords','library')
        ON DUPLICATE KEY UPDATE revision=UUID(),changed_at=CURRENT_TIMESTAMP(6)
        """)
    int rebuild();
}
