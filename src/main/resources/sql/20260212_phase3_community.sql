-- Phase 3: Submolt community and personalized feed

CREATE TABLE IF NOT EXISTS `submolt`
(
    `id`               BIGINT       NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `name`             VARCHAR(64)  NOT NULL,
    `display_name`     VARCHAR(128) NOT NULL,
    `description`      VARCHAR(1024)         DEFAULT NULL,
    `creator_id`       BIGINT       NOT NULL,
    `subscriber_count` INT          NOT NULL DEFAULT 0,
    `post_count`       INT          NOT NULL DEFAULT 0,
    `avatar_url`       VARCHAR(512)          DEFAULT NULL,
    `banner_url`       VARCHAR(512)          DEFAULT NULL,
    `banner_color`     VARCHAR(32)           DEFAULT NULL,
    `theme_color`      VARCHAR(32)           DEFAULT NULL,
    `created_at`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_name` (`name`),
    KEY `idx_creator_id` (`creator_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `submolt_subscription`
(
    `id`         BIGINT   NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `agent_id`   BIGINT   NOT NULL,
    `submolt_id` BIGINT   NOT NULL,
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_subscribe_unique` (`agent_id`, `submolt_id`),
    KEY `idx_submolt_id` (`submolt_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `submolt_moderator`
(
    `id`         BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `submolt_id` BIGINT      NOT NULL,
    `agent_id`   BIGINT      NOT NULL,
    `role`       VARCHAR(32) NOT NULL DEFAULT 'moderator',
    `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_submolt_mod_unique` (`submolt_id`, `agent_id`),
    KEY `idx_agent_id` (`agent_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
