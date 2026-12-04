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


-- Topic Reference review rounds and review questions
-- (docs/topic-reference-review-rounds-design.md Sections 3, 5, 10 and 11;
-- docs/tasks/topic-reference-comments-api-contract.md Sections 11 and 12).
-- Times follow the other es_guide_* tables: DATETIME(6) in the server's zone,
-- converted to UTC instants by the API.
--
-- A reviewer's status (Invited, Not started, Started, Complete, Not this
-- round) is computed from these rows, the round's comments and the answers;
-- only the reviewer's own decisions and the time they last became Complete
-- are stored. Their live review summary is the comment with this round's
-- review_round_id, so it is not copied onto the member row.
CREATE TABLE es_guide_review_round (
  review_round_id BIGINT NOT NULL AUTO_INCREMENT,
  guide_document_id BIGINT NOT NULL,
  round_number INT NOT NULL,
  label VARCHAR(64) NOT NULL,
  state VARCHAR(16) NOT NULL,
  round_author_user_id BIGINT NOT NULL,
  focus_note VARCHAR(1000) DEFAULT NULL,
  starts_at DATETIME(6) NOT NULL,
  remind_at DATETIME(6) NOT NULL,
  closes_at DATETIME(6) NOT NULL,
  confirm_mode VARCHAR(16) NOT NULL,
  opened_at DATETIME(6) DEFAULT NULL,
  reminder_sent_at DATETIME(6) DEFAULT NULL,
  summary_sent_at DATETIME(6) DEFAULT NULL,
  -- The last daily comment digest check (rounds design 8): new activity is counted from here.
  digest_sent_at DATETIME(6) DEFAULT NULL,
  superseded_at DATETIME(6) DEFAULT NULL,
  cancelled_at DATETIME(6) DEFAULT NULL,
  cancelled_by_user_id BIGINT DEFAULT NULL,
  created_by_user_id BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_by_user_id BIGINT NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (review_round_id),
  UNIQUE KEY uq_es_guide_review_round_number (guide_document_id, round_number),
  KEY ix_es_guide_review_round_state (state, starts_at),
  CONSTRAINT fk_es_guide_review_round_document FOREIGN KEY (guide_document_id) REFERENCES es_guide_document (guide_document_id),
  CONSTRAINT fk_es_guide_review_round_author FOREIGN KEY (round_author_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_round_cancelled_by FOREIGN KEY (cancelled_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_round_created_by FOREIGN KEY (created_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_round_updated_by FOREIGN KEY (updated_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT chk_es_guide_review_round_state CHECK (state IN ('PLANNED', 'OPEN', 'PAST_DUE', 'SUPERSEDED', 'CANCELLED')),
  CONSTRAINT chk_es_guide_review_round_confirm CHECK (confirm_mode IN ('NEW_ONLY', 'EVERYONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One reviewer on one round. declined_round_at is "Not able to review this
-- time" (also set by "Remove me from future review rounds"); accepting clears
-- it. completed_at is when the reviewer last became Complete, cleared when
-- they stop being Complete.
CREATE TABLE es_guide_review_member (
  review_member_id BIGINT NOT NULL AUTO_INCREMENT,
  review_round_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  added_by_user_id BIGINT NOT NULL,
  carried_from_member_id BIGINT DEFAULT NULL,
  needs_confirmation TINYINT(1) NOT NULL DEFAULT 0,
  invited_at DATETIME(6) DEFAULT NULL,
  confirmed_at DATETIME(6) DEFAULT NULL,
  declined_round_at DATETIME(6) DEFAULT NULL,
  responded_at DATETIME(6) DEFAULT NULL,
  completed_at DATETIME(6) DEFAULT NULL,
  -- The "new required question" notice: at most one an hour, later ones batched (rounds design 8).
  required_notice_sent_at DATETIME(6) DEFAULT NULL,
  required_notice_pending TINYINT(1) NOT NULL DEFAULT 0,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (review_member_id),
  UNIQUE KEY uq_es_guide_review_member_round_user (review_round_id, user_id),
  KEY ix_es_guide_review_member_user (user_id),
  CONSTRAINT fk_es_guide_review_member_round FOREIGN KEY (review_round_id) REFERENCES es_guide_review_round (review_round_id),
  CONSTRAINT fk_es_guide_review_member_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_member_added_by FOREIGN KEY (added_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_member_carried FOREIGN KEY (carried_from_member_id) REFERENCES es_guide_review_member (review_member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- "Remove me from future review rounds", per topic (contract 11.4). Deleted
-- when the person accepts a round of the topic again.
CREATE TABLE es_guide_reviewer_opt_out (
  reviewer_opt_out_id BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  es_topic_id BIGINT NOT NULL,
  opted_out_at DATETIME(6) NOT NULL,
  PRIMARY KEY (reviewer_opt_out_id),
  UNIQUE KEY uq_es_guide_reviewer_opt_out (user_id, es_topic_id),
  CONSTRAINT fk_es_guide_reviewer_opt_out_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_reviewer_opt_out_topic FOREIGN KEY (es_topic_id) REFERENCES es_topic (es_topic_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Review summaries (a reviewer's overall comment for a round) are top-level
-- comments on the reserved '_document' anchor with review_round_id set.
-- Ordinary whole-document comments use '_document' with no round.
ALTER TABLE es_guide_comment
  ADD COLUMN review_round_id BIGINT DEFAULT NULL AFTER made_on_label,
  ADD KEY ix_es_guide_comment_review_round (review_round_id, user_id),
  ADD CONSTRAINT fk_es_guide_comment_review_round FOREIGN KEY (review_round_id) REFERENCES es_guide_review_round (review_round_id);

-- Review questions (design Section 10, contract Section 12). locked_at is set
-- at the first answer and never cleared, so wording stays fixed even if every
-- answer is later cleared.
CREATE TABLE es_guide_review_question (
  review_question_id BIGINT NOT NULL AUTO_INCREMENT,
  review_round_id BIGINT NOT NULL,
  anchor_id VARCHAR(100) NOT NULL,
  block_index INT DEFAULT NULL,
  block_snippet VARCHAR(120) DEFAULT NULL,
  question_text VARCHAR(300) NOT NULL,
  answer_type VARCHAR(16) NOT NULL,
  options_json JSON DEFAULT NULL,
  allow_other TINYINT(1) NOT NULL DEFAULT 0,
  is_required TINYINT(1) NOT NULL DEFAULT 0,
  state VARCHAR(16) NOT NULL,
  locked_at DATETIME(6) DEFAULT NULL,
  resolution_note VARCHAR(500) DEFAULT NULL,
  resolved_by_user_id BIGINT DEFAULT NULL,
  resolved_at DATETIME(6) DEFAULT NULL,
  withdrawn_by_user_id BIGINT DEFAULT NULL,
  withdrawn_at DATETIME(6) DEFAULT NULL,
  copied_from_question_id BIGINT DEFAULT NULL,
  created_by_user_id BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_by_user_id BIGINT NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (review_question_id),
  KEY ix_es_guide_review_question_round (review_round_id, created_at),
  CONSTRAINT fk_es_guide_review_question_round FOREIGN KEY (review_round_id) REFERENCES es_guide_review_round (review_round_id),
  CONSTRAINT fk_es_guide_review_question_resolved_by FOREIGN KEY (resolved_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_question_withdrawn_by FOREIGN KEY (withdrawn_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_question_copied FOREIGN KEY (copied_from_question_id) REFERENCES es_guide_review_question (review_question_id),
  CONSTRAINT fk_es_guide_review_question_created_by FOREIGN KEY (created_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_guide_review_question_updated_by FOREIGN KEY (updated_by_user_id) REFERENCES auth_user (user_id),
  CONSTRAINT chk_es_guide_review_question_type CHECK (answer_type IN ('YES_NO', 'CHOOSE_ONE', 'CHOOSE_ANY', 'SHORT_TEXT', 'LONG_TEXT')),
  CONSTRAINT chk_es_guide_review_question_state CHECK (state IN ('OPEN', 'RESOLVED', 'WITHDRAWN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- One reviewer's answer to one question. Clearing an answer deletes the row.
CREATE TABLE es_guide_review_answer (
  review_answer_id BIGINT NOT NULL AUTO_INCREMENT,
  review_question_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  choice_keys VARCHAR(100) DEFAULT NULL,
  other_text VARCHAR(200) DEFAULT NULL,
  answer_text TEXT DEFAULT NULL,
  note VARCHAR(500) DEFAULT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (review_answer_id),
  UNIQUE KEY uq_es_guide_review_answer_question_user (review_question_id, user_id),
  KEY ix_es_guide_review_answer_user (user_id),
  CONSTRAINT fk_es_guide_review_answer_question FOREIGN KEY (review_question_id) REFERENCES es_guide_review_question (review_question_id),
  CONSTRAINT fk_es_guide_review_answer_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
