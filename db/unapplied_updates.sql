-- Pending schema/data changes for the next production release.
-- Process, conventions, and how to fold local admin/UI edits (e.g. Topic
-- Board layout changes made in the running app) back into this file before
-- a refresh discards them: see docs/database-release-practice.md.
SET NAMES utf8mb4;
SET time_zone = '+00:00';


-- Email template wave 1 (docs/initiatives/InteropHub_Email_Template_Design.md).
-- email_link_secret: key for the signed email preference links that replace
--   /es/unsubscribe?email=; the app makes and saves one the first time it's
--   needed, so it is left empty here.
-- email_allowed_senders: other From addresses an email may use besides
--   smtp_from_email (comma separated), e.g. meetings@immregistries.org.
-- email_footer_address: AIRA's mailing address for the email footer
--   (from https://www.immregistries.org/contact-us).
ALTER TABLE hub_settings
  ADD COLUMN email_link_secret VARCHAR(128) NULL AFTER email_enabled,
  ADD COLUMN email_allowed_senders VARCHAR(1000) NULL AFTER email_link_secret,
  ADD COLUMN email_footer_address VARCHAR(300) NULL AFTER email_allowed_senders;

UPDATE hub_settings
SET email_footer_address = '1717 Pennsylvania Avenue NW, Suite 1025, Washington, DC 20006'
WHERE email_footer_address IS NULL;

-- Move the ivc-practices Topic Reference from topic 31 (Vaccine-Coding,
-- Immunization Vocabularies Collaborative) to topic 226 (IVC-PRACTICES,
-- IVC Practices), the topic created for it in the IVC space. Matched by
-- codes, and only while it is still on topic 31, so a rerun changes nothing.
UPDATE es_guide_document gd
JOIN es_topic from_topic ON from_topic.es_topic_id = gd.es_topic_id
JOIN es_topic to_topic ON to_topic.topic_code = 'IVC-PRACTICES'
SET gd.es_topic_id = to_topic.es_topic_id,
    gd.updated_at = CURRENT_TIMESTAMP(6)
WHERE gd.document_key = 'ivc-practices'
  AND from_topic.topic_code = 'Vaccine-Coding';

-- Small Group Topic Reference (docs/initiatives/InteropHub_Small_Group_Self_Service_Design.md,
-- Sections 3.2 and 3.5; piece 1). A Small Group links to the guide document
-- written for it, usually one of the Small Group type (topic-reference-kit
-- v0.31.0, referenceType "small-group"). The guide is on the group's own
-- topic. charter_url stays for groups that keep their charter elsewhere.
ALTER TABLE es_small_group
  ADD COLUMN guide_document_id BIGINT NULL AFTER charter_url,
  ADD CONSTRAINT fk_es_small_group_guide_document
    FOREIGN KEY (guide_document_id) REFERENCES es_guide_document (guide_document_id);

-- Group-only guide access (Small Group design, Section 3.3; piece 2). Who can
-- read a guide document and its comments: TOPIC (signed-in users who can view
-- the topic, as before) or SMALL_GROUP (active participants of the Small
-- Group linked through es_small_group.guide_document_id, the initiative's
-- managers, the topic's editors, and global admins). Applies only to guides
-- hosted on InteropHub.
ALTER TABLE es_guide_document
  ADD COLUMN audience VARCHAR(16) NOT NULL DEFAULT 'TOPIC' AFTER hosting;

-- Small Group participation levels (Small Group design, Sections 4.1-4.3;
-- piece 3). GROUP commits to the cycle's meetings and assignments; REVIEWER
-- reviews what the group produces without attending. Both are participants,
-- join the initiative and read a group-only guide. Existing participants
-- become GROUP through the default.
ALTER TABLE es_small_group_participant
  ADD COLUMN participation_level VARCHAR(16) NOT NULL DEFAULT 'GROUP' AFTER participant_role;

-- Small Group participation page, step 1 (Small Group design, Sections 5.1,
-- 5.4, 8.3 and 9; piece 4). participation_open: the organizer has opened the
-- participation page (set when recruiting starts). group_registration_closes_at:
-- after this time only the Group choice goes away; empty means it never closes.
-- Times are stored the way review round times are (the server's zone, UTC in
-- production).
ALTER TABLE es_small_group
  ADD COLUMN participation_open TINYINT(1) NOT NULL DEFAULT 0 AFTER guide_document_id,
  ADD COLUMN group_registration_closes_at DATETIME(6) NULL AFTER participation_open;

-- One row per person per Small Group: how they were reached and what they
-- answered (GROUP, REVIEWER, FOLLOWING, DECLINED, STOPPED_FOLLOWING, OPTED_OUT).
-- Group and Reviewer answers also make the person a participant; every answer
-- change goes on the initiative timeline, so the history is kept there. token is
-- for the per-person email links (piece 4b); the reach columns are filled by
-- campaigns (piece 5). es_initiative_member.member_source gains INVITATION
-- (a VARCHAR, so no change here).
CREATE TABLE es_small_group_invitation (
  es_small_group_invitation_id BIGINT NOT NULL AUTO_INCREMENT,
  es_small_group_id BIGINT NOT NULL,
  email VARCHAR(254) NOT NULL,
  email_normalized VARCHAR(254) NOT NULL,
  user_id BIGINT NULL,
  es_initiative_member_id BIGINT NULL,
  token VARCHAR(64) NULL,
  source VARCHAR(16) NOT NULL,
  invited_at DATETIME(6) NULL,
  reminded_at DATETIME(6) NULL,
  bounced_at DATETIME(6) NULL,
  first_seen_at DATETIME(6) NULL,
  answer VARCHAR(24) NULL,
  answered_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (es_small_group_invitation_id),
  UNIQUE KEY uq_es_small_group_invitation_email (es_small_group_id, email_normalized),
  UNIQUE KEY uq_es_small_group_invitation_token (token),
  KEY idx_es_small_group_invitation_user (user_id),
  KEY idx_es_small_group_invitation_member (es_initiative_member_id),
  CONSTRAINT fk_es_small_group_invitation_group FOREIGN KEY (es_small_group_id)
    REFERENCES es_small_group (es_small_group_id),
  CONSTRAINT fk_es_small_group_invitation_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id),
  CONSTRAINT fk_es_small_group_invitation_member FOREIGN KEY (es_initiative_member_id)
    REFERENCES es_initiative_member (es_initiative_member_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Small Group invitation campaigns (Small Group design, Sections 8.1 and 9;
-- piece 5a). One row per Invite people send: who was chosen (audience_json:
-- topic ids, roster statuses and individual emails, kept as chosen), the
-- organizer's note above the standard invitation, and when it goes. send_at is
-- when the emails are due (now, or later in piece 5b); sent_at is when the
-- first send finished. reminder_at and reminder_sent_at are for the one
-- reminder (piece 5b). The people are the invitations that name the campaign:
-- an invitation with invited_at still empty is waiting to be sent, which is
-- also how people added to a campaign later get the same email.
CREATE TABLE es_small_group_campaign (
  es_small_group_campaign_id BIGINT NOT NULL AUTO_INCREMENT,
  es_small_group_id BIGINT NOT NULL,
  audience_json TEXT NOT NULL,
  organizer_note TEXT NULL,
  send_at DATETIME(6) NOT NULL,
  reminder_at DATETIME(6) NULL,
  sent_at DATETIME(6) NULL,
  reminder_sent_at DATETIME(6) NULL,
  created_by_user_id BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (es_small_group_campaign_id),
  KEY idx_es_small_group_campaign_group (es_small_group_id),
  CONSTRAINT fk_es_small_group_campaign_group FOREIGN KEY (es_small_group_id)
    REFERENCES es_small_group (es_small_group_id),
  CONSTRAINT fk_es_small_group_campaign_user FOREIGN KEY (created_by_user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- The campaign that invited the person (the latest, if more than one did).
ALTER TABLE es_small_group_invitation
  ADD COLUMN es_small_group_campaign_id BIGINT NULL AFTER es_initiative_member_id,
  ADD KEY idx_es_small_group_invitation_campaign (es_small_group_campaign_id),
  ADD CONSTRAINT fk_es_small_group_invitation_campaign FOREIGN KEY (es_small_group_campaign_id)
    REFERENCES es_small_group_campaign (es_small_group_campaign_id);

-- Review rounds from a Small Group (Small Group design, Sections 6.1-6.3 and 9;
-- piece 6). Which Small Group audiences a review round was given: GROUP,
-- REVIEWER or BOTH of the group's active participants. People added this way
-- start Not started (es_guide_review_member.needs_confirmation = 0). While the
-- round is Planned, Open or Past due, people who later join the group at a
-- matching level are added to it too (piece 6, step 2).
CREATE TABLE es_guide_review_round_source (
  review_round_source_id BIGINT NOT NULL AUTO_INCREMENT,
  review_round_id BIGINT NOT NULL,
  es_small_group_id BIGINT NOT NULL,
  participation_level VARCHAR(16) NOT NULL,
  added_by_user_id BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  PRIMARY KEY (review_round_source_id),
  UNIQUE KEY uq_es_guide_review_round_source (review_round_id, es_small_group_id, participation_level),
  KEY idx_es_guide_review_round_source_group (es_small_group_id),
  CONSTRAINT fk_es_guide_review_round_source_round FOREIGN KEY (review_round_id)
    REFERENCES es_guide_review_round (review_round_id),
  CONSTRAINT fk_es_guide_review_round_source_group FOREIGN KEY (es_small_group_id)
    REFERENCES es_small_group (es_small_group_id),
  CONSTRAINT fk_es_guide_review_round_source_user FOREIGN KEY (added_by_user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
