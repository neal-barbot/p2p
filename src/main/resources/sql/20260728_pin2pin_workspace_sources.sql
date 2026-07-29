CREATE TABLE IF NOT EXISTS pin2pin_source (
    id VARCHAR(40) PRIMARY KEY,
    workspace_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    storage_key VARCHAR(255) NOT NULL,
    file_md5 CHAR(32) NOT NULL,
    chip_part_number VARCHAR(128) NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    parse_revision_id VARCHAR(80) NULL,
    evidence_usable TINYINT(1) NOT NULL DEFAULT 0,
    warning_code VARCHAR(64) NULL,
    error_code VARCHAR(64) NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_pin2pin_source_storage_key (storage_key),
    KEY idx_pin2pin_source_workspace_owner (workspace_id, user_id, create_time)
);

CREATE TABLE IF NOT EXISTS pin2pin_agent_request (
    request_id VARCHAR(80) NOT NULL,
    workspace_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    request_type VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    error_code VARCHAR(80) NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, request_id),
    KEY idx_pin2pin_agent_request_workspace (workspace_id, create_time)
);
