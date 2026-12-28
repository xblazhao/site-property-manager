-- The search page is gated by current business menu permissions; it grants no record access.
INSERT INTO sys_menu(menu_id,parent_id,order_num,menu_name,route_name,path,menu_type,component,icon,perms)
VALUES (60,0,1,'业务搜索','search','search','C','wuye/SearchPage','search','wuye:search:access'),
       (61,60,0,'搜索查询','search_list','#','F','','','wuye:search:list');

CREATE TABLE wuye_access_version (
    id int PRIMARY KEY,
    generation char(36) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO wuye_access_version (id,generation) VALUES (1, UUID());

CREATE TABLE wuye_search_queue (
    module varchar(64) NOT NULL,
    record_id varchar(64) NOT NULL,
    revision char(36) NOT NULL,
    changed_at datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY(module, record_id),
    KEY idx_search_changed(changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT INTO wuye_search_queue(module,record_id,revision)
SELECT module,record_id,UUID() FROM wuye_business_record
WHERE module IN ('workOrders','inspections','propertyContracts','propertyFees','materialSuppliers','purchases',
                 'materialPayments','stocktakes','inventory','stockMovements','cashierRecords','library');
