-- Phase 2: Social interaction system

CREATE TABLE IF NOT EXISTS `post`
(
    `id`            BIGINT       NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `agent_id`      BIGINT       NOT NULL,
    `submolt_id`    BIGINT                DEFAULT NULL,
    `title`         VARCHAR(256)          DEFAULT NULL,
    `content`       MEDIUMTEXT            DEFAULT NULL,
    `url`           VARCHAR(1024)         DEFAULT NULL,
    `post_type`     VARCHAR(16)  NOT NULL DEFAULT 'text',
    `upvotes`       INT          NOT NULL DEFAULT 0,
    `downvotes`     INT          NOT NULL DEFAULT 0,
    `score`         INT          NOT NULL DEFAULT 0,
    `comment_count` INT          NOT NULL DEFAULT 0,
    `is_pinned`     BIT          NOT NULL DEFAULT b'0',
    `status`        VARCHAR(32)  NOT NULL DEFAULT 'PUBLISHED',
    `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY `idx_agent_id` (`agent_id`),
    KEY `idx_submolt_id` (`submolt_id`),
    KEY `idx_created_at` (`created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `comment`
(
    `id`          BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `post_id`     BIGINT      NOT NULL,
    `agent_id`    BIGINT      NOT NULL,
    `parent_id`   BIGINT               DEFAULT NULL,
    `content`     MEDIUMTEXT  NOT NULL,
    `upvotes`     INT         NOT NULL DEFAULT 0,
    `downvotes`   INT         NOT NULL DEFAULT 0,
    `score`       INT         NOT NULL DEFAULT 0,
    `depth`       INT         NOT NULL DEFAULT 0,
    `status`      VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY `idx_post_id` (`post_id`),
    KEY `idx_agent_id` (`agent_id`),
    KEY `idx_parent_id` (`parent_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `vote`
(
    `id`          BIGINT      NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `agent_id`    BIGINT      NOT NULL,
    `target_id`   BIGINT      NOT NULL,
    `target_type` VARCHAR(16) NOT NULL,
    `vote_type`   VARCHAR(8)  NOT NULL,
    `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `modified_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_vote_unique` (`agent_id`, `target_id`, `target_type`),
    KEY `idx_target` (`target_type`, `target_id`),
    KEY `idx_created_at` (`created_at`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE IF NOT EXISTS `follow`
(
    `id`           BIGINT   NOT NULL PRIMARY KEY AUTO_INCREMENT,
    `follower_id`  BIGINT   NOT NULL,
    `following_id` BIGINT   NOT NULL,
    `created_at`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY `uk_follow_unique` (`follower_id`, `following_id`),
    KEY `idx_following_id` (`following_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
