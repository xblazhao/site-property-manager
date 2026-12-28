-- One event per committed procurement transition. The queue carries only the event ID.
CREATE TABLE wuye_event_outbox (
  event_id varchar(64) PRIMARY KEY,
  module varchar(64) NOT NULL,
  record_id varchar(64) NOT NULL,
  project_id varchar(64) NOT NULL,
  bill_no varchar(96) NOT NULL,
  action_name varchar(32) NOT NULL,
  event_time datetime(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  attempts int NOT NULL DEFAULT 0,
  next_try datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  sent_at datetime NULL,
  KEY idx_outbox_delivery (sent_at, next_try)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE wuye_notice (
  event_id varchar(64) PRIMARY KEY,
  module varchar(64) NOT NULL,
  record_id varchar(64) NOT NULL,
  project_id varchar(64) NOT NULL,
  bill_no varchar(96) NOT NULL,
  action_name varchar(32) NOT NULL,
  event_time datetime(6) NOT NULL,
  KEY idx_notice_project (project_id,event_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
