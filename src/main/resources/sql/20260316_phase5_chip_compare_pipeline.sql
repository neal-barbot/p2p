-- Phase 5: chip compare pipeline (cache + multi-chip trace + preheat + export template)

ALTER TABLE chip_compare_record
    ADD COLUMN IF NOT EXISTS cache_key VARCHAR(64) NOT NULL DEFAULT '' COMMENT 'MD5(sorted chip_part_numbers + model + language)',
    ADD COLUMN IF NOT EXISTS chip_part_numbers JSON NULL COMMENT 'chip part number list',
    ADD COLUMN IF NOT EXISTS language VARCHAR(8) NOT NULL DEFAULT 'zh' COMMENT 'report language';

CREATE INDEX IF NOT EXISTS idx_cache_key_status ON chip_compare_record(cache_key, status);

CREATE TABLE IF NOT EXISTS pdf_parse_cache (
    id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    file_md5 CHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    chip_part_number VARCHAR(256) NOT NULL,
    mineru_task_id VARCHAR(128) DEFAULT NULL,
    markdown_with_anchors MEDIUMTEXT NOT NULL,
    content_list_json LONGTEXT DEFAULT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0-success 1-failed',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_file_md5 (file_md5),
    KEY idx_chip_part_number (chip_part_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS chip_compare_trace (
    id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    record_id INT NOT NULL,
    param_name VARCHAR(256) NOT NULL,
    param_category VARCHAR(64) DEFAULT NULL,
    chips_trace JSON NOT NULL COMMENT '[{\"chip\":\"STM32F103\",\"value\":\"2.0~3.6V\",\"page\":15,\"block_id\":42,\"raw_text\":\"...\",\"confidence\":\"high\"}]',
    diff_level VARCHAR(16) DEFAULT NULL COMMENT 'none/minor/significant/critical',
    diff_note TEXT DEFAULT NULL,
    verify_status TINYINT DEFAULT 0,
    confidence DECIMAL(3,2) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_record_id (record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS compare_export_template (
    id INT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    template_name VARCHAR(128) NOT NULL,
    user_id INT DEFAULT NULL COMMENT 'NULL 为系统默认模板',
    columns_config JSON NOT NULL COMMENT '[\"param_name\",\"value\",\"source_page\",\"diff_level\",\"note\"]',
    include_trace TINYINT DEFAULT 1,
    include_notes TINYINT DEFAULT 1,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS chip_compare_preheat_task (
    id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    task_id VARCHAR(64) NOT NULL,
    user_id INT NOT NULL,
    request_json LONGTEXT NOT NULL,
    status VARCHAR(16) NOT NULL COMMENT 'PENDING/RUNNING/SUCCESS/FAILED',
    message VARCHAR(512) DEFAULT NULL,
    record_id INT DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_task_id (task_id),
    KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
