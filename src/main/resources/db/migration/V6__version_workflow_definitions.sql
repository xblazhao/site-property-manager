-- Published instances keep their original definition ID. There is at most one live version per module.
ALTER TABLE wuye_wf_definition
    DROP INDEX flow_code,
    DROP INDEX module,
    ADD COLUMN page VARCHAR(255) NOT NULL DEFAULT '',
    ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    ADD COLUMN published_at DATETIME NULL,
    ADD COLUMN active_module VARCHAR(64) GENERATED ALWAYS AS (IF(enabled = 1, module, NULL)) STORED,
    ADD UNIQUE KEY uk_wf_active_module (active_module),
    ADD UNIQUE KEY uk_wf_module_version (module, version),
    ADD UNIQUE KEY uk_wf_code_version (flow_code, version);

UPDATE wuye_wf_definition SET published_at = created_at, updated_at = created_at WHERE enabled = 1;
ALTER TABLE wuye_wf_node ADD COLUMN condition_text VARCHAR(500) NOT NULL DEFAULT '';
