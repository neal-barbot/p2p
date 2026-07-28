CREATE TABLE IF NOT EXISTS pin2pin_handoff (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code_hash CHAR(64) NOT NULL,
    user_id INT NOT NULL,
    workspace_uuid VARCHAR(64) NULL,
    expires_at DATETIME NOT NULL,
    consumed_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_pin2pin_handoff_code_hash (code_hash),
    KEY idx_pin2pin_handoff_expires_at (expires_at)
);
