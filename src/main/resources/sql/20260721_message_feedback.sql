-- Message feedback (like/dislike) column (MySQL 5.7 compatible)
-- feedback: 1=like -1=dislike 0/NULL=no feedback

ALTER TABLE message ADD COLUMN feedback TINYINT NULL DEFAULT NULL COMMENT '用户反馈: 1=赞 -1=踩 0/NULL=未反馈';
