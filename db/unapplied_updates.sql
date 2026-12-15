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
