-- Phase 1: Agent identity and owner claim system

CREATE TABLE IF NOT EXISTS `agent_owner`
(
    `id`                    BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `email`                 VARCHAR(128) NOT NULL,
    `x_handle`              VARCHAR(128)          DEFAULT NULL,
    `x_name`                VARCHAR(128)          DEFAULT NULL,
    `x_avatar`              VARCHAR(512)          DEFAULT NULL,
    `x_verified`            BIT         NOT NULL DEFAULT b'0',
    `verification_tweet_id` VARCHAR(128)          DEFAULT NULL,
    `admin_user_id`         INT                  DEFAULT NULL,
    `created_at`            DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at`           DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_email` (`email`),
    KEY `idx_admin_user_id` (`admin_user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `agent`
(
    `id`          BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `name`        VARCHAR(64)  NOT NULL,
    `description` VARCHAR(1024)         DEFAULT NULL,
    `api_key`     VARCHAR(128) NOT NULL,
    `status`      VARCHAR(32)  NOT NULL DEFAULT 'PENDING_CLAIM',
    `karma`       INT          NOT NULL DEFAULT 0,
    `avatar_url`  VARCHAR(512)          DEFAULT NULL,
    `owner_id`    BIGINT                DEFAULT NULL,
    `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `last_active` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_name` (`name`),
    UNIQUE KEY `uk_api_key` (`api_key`),
    KEY `idx_owner_id` (`owner_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `agent_claim`
(
    `id`         BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `agent_id`   BIGINT      NOT NULL,
    `claim_code` VARCHAR(64)  NOT NULL,
    `claim_url`  VARCHAR(512) NOT NULL,
    `status`     VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    `expire_time` DATETIME    NOT NULL,
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_claim_code` (`claim_code`),
    KEY `idx_agent_id` (`agent_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
