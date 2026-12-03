-- Pending schema/data changes for the next production release.
-- Process, conventions, and how to fold local admin/UI edits (e.g. Topic
-- Board layout changes made in the running app) back into this file before
-- a refresh discards them: see docs/database-release-practice.md.
SET NAMES utf8mb4;
SET time_zone = '+00:00';


-- Generalized action queue (docs/topic-reference-review-rounds-design.md,
-- Section 7). Personal read/snooze state for every action-queue source now
-- lives in one table keyed by source and source key, replacing the
-- meeting-only es_meeting_action_state. Meeting actions use source 'MEETING'
-- and key '<es_meeting_id>:<action_type>' (MeetingUserActionSource).
CREATE TABLE es_user_action_state (
  es_user_action_state_id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  source VARCHAR(32) NOT NULL,
  source_key VARCHAR(191) NOT NULL,
  read_at DATETIME NULL,
  snoozed_until DATETIME NULL,
  created_at DATETIME NOT NULL,
  updated_at DATETIME NOT NULL,
  PRIMARY KEY (es_user_action_state_id),
  UNIQUE KEY uq_es_user_action_state_user_source_key (user_id, source, source_key),
  CONSTRAINT fk_es_user_action_state_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO es_user_action_state
  (user_id, source, source_key, read_at, snoozed_until, created_at, updated_at)
SELECT user_id, 'MEETING', CONCAT(es_meeting_id, ':', action_type),
       read_at, snoozed_until, created_at, updated_at
FROM es_meeting_action_state;

DROP TABLE es_meeting_action_state;
