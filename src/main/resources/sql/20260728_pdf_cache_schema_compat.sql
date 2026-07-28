-- Upgrade legacy PDF cache tables to the schema used by PdfParseCacheMapper
-- and PdfTextCacheMapper. Safe to run repeatedly on MySQL 8.

CREATE TABLE IF NOT EXISTS pdf_parse_cache (
    id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    file_md5 CHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    chip_part_number VARCHAR(256) NOT NULL,
    mineru_task_id VARCHAR(256) DEFAULT NULL,
    markdown_with_anchors MEDIUMTEXT,
    content_list_json LONGTEXT DEFAULT NULL,
    status TINYINT NOT NULL DEFAULT 0 COMMENT '0-ready 1-parsing 2-failed',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_file_md5 (file_md5),
    KEY idx_chip_part_number (chip_part_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DROP PROCEDURE IF EXISTS migrate_pdf_parse_cache_20260728;

DELIMITER $$

CREATE PROCEDURE migrate_pdf_parse_cache_20260728()
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'part_number'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'chip_part_number'
    ) THEN
        ALTER TABLE pdf_parse_cache
            CHANGE COLUMN part_number chip_part_number VARCHAR(256) NOT NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'file_name'
    ) THEN
        ALTER TABLE pdf_parse_cache
            ADD COLUMN file_name VARCHAR(255) NOT NULL DEFAULT '' AFTER file_md5;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'task_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'mineru_task_id'
    ) THEN
        ALTER TABLE pdf_parse_cache
            CHANGE COLUMN task_id mineru_task_id VARCHAR(256) DEFAULT NULL;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'full_md'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'markdown_with_anchors'
    ) THEN
        ALTER TABLE pdf_parse_cache
            CHANGE COLUMN full_md markdown_with_anchors MEDIUMTEXT;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'content_list'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'pdf_parse_cache'
          AND column_name = 'content_list_json'
    ) THEN
        ALTER TABLE pdf_parse_cache
            CHANGE COLUMN content_list content_list_json LONGTEXT DEFAULT NULL;
    END IF;
END$$

DELIMITER ;

CALL migrate_pdf_parse_cache_20260728();
DROP PROCEDURE migrate_pdf_parse_cache_20260728;

CREATE TABLE IF NOT EXISTS pdf_text_cache (
    id BIGINT NOT NULL PRIMARY KEY AUTO_INCREMENT,
    file_md5 CHAR(32) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    text_content MEDIUMTEXT,
    status TINYINT NOT NULL DEFAULT 1 COMMENT '0-success 1-parsing 2-failed',
    error_msg VARCHAR(512) DEFAULT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    modify_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_file_md5 (file_md5),
    KEY idx_file_name (file_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
