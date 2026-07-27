-- Phase 4: semantic search + direct message + rate limit support + developer platform

CREATE TABLE IF NOT EXISTS `direct_message`
(
    `id`          BIGINT    NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `sender_id`   BIGINT    NOT NULL,
    `receiver_id` BIGINT    NOT NULL,
    `content`     MEDIUMTEXT NOT NULL,
    `read`        BIT       NOT NULL DEFAULT b'0',
    `created_at`  DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME  NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY `idx_sender_id` (`sender_id`),
    KEY `idx_receiver_id` (`receiver_id`),
    KEY `idx_created_at` (`created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `developer_app`
(
    `id`          BIGINT       NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `owner_id`    BIGINT       NOT NULL,
    `app_name`    VARCHAR(128) NOT NULL,
    `app_key`     VARCHAR(128) NOT NULL,
    `description` VARCHAR(1024)         DEFAULT NULL,
    `redirect_url` VARCHAR(512)         DEFAULT NULL,
    `status`      VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_app_key` (`app_key`),
    KEY `idx_owner_id` (`owner_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `identity_token`
(
    `id`         BIGINT       NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `agent_id`   BIGINT       NOT NULL,
    `token`      VARCHAR(2048) NOT NULL,
    `app_id`     BIGINT       NOT NULL,
    `expires_at` DATETIME     NOT NULL,
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY `idx_agent_id` (`agent_id`),
    KEY `idx_app_id` (`app_id`),
    KEY `idx_expires_at` (`expires_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- Optional local semantic cache table (for future vector DB migration)
CREATE TABLE IF NOT EXISTS `semantic_index`
(
    `id`          BIGINT       NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `target_type` VARCHAR(16)  NOT NULL,
    `target_id`   BIGINT       NOT NULL,
    `content`     MEDIUMTEXT   NOT NULL,
    `embedding`   MEDIUMTEXT            DEFAULT NULL,
    `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_target` (`target_type`, `target_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
