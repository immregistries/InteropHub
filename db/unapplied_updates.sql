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

-- Small Group checklist template v2 (Small Group design, Section 6.4; piece 6-3):
-- adds [kickoff-round], "Open the kickoff review round on the group plan", with
-- the kickoff-review-round check. Generated by ChecklistTemplateSql.generateVersion
-- from docs/initiatives/templates/small-group-checklist-v2.md; regenerate this block
-- from that file instead of editing the rows. Existing Small Group checklists pick it
-- up when their organizer applies "Template v2 is available". If an admin uploads a
-- v2 in production first, this fails on the (template_kind, version_no) key: renumber.
UPDATE es_checklist_template SET is_current = 0 WHERE template_kind = 'SMALL_GROUP';
INSERT INTO es_checklist_template
  (template_kind, version_no, title, source_markdown, is_current, uploaded_by_user_id, uploaded_at)
VALUES ('SMALL_GROUP', 2, 'Small Group Checklist', '# Small Group Checklist
kind: SMALL_GROUP
version: 2

<!--
DRAFT. Based on the Small Group Roadmap''s Operating Checklist (06-operating-checklist.md),
plus the setup and teardown steps that come from InteropHub''s Initiative design.
See docs/initiatives/InteropHub_Initiatives_Design.md, section "Templates", for the format.
Keep item keys stable when rewording; give an item a new key only if its meaning changes.
v2 (16 December 2026): adds [kickoff-round] (Small Group self-service design, Section 6.4).
-->

## Qualify and charter
- [technical-question] State the specific technical problem and why a Small Group is appropriate. (due: cycle-start-42d)
- [community-need] Confirm the work reflects a community-driven need and includes meaningful participation beyond AIRA.
- [org-representation] Confirm participating organizations: normally at least three for unfunded work; for funded work, record how the funder, AIRA, IIS, vendors and partners provide enough representation. (check: org-representation)
- [iis-champion-sisc] Confirm an IIS perspective, a credible Champion, and a clear SISC decision path. (check: topic-champion)
- [primary-deliverables] Select no more than one or two primary deliverables and state the maturity expected of each.
- [product-areas] Select the areas of focus from guidance, tests and software (normally two) and explain how they complement each other.
  If only one area is primary, explain how another perspective will check the work.
- [third-area-support] Identify supporting work that may happen in the third area without becoming a primary commitment.
- [charter] Define completion, exclusions and future work in the Small Group charter, and add the charter link to this Small Group. (due: cycle-start-21d)

## Roles and recruitment
- [sisc-sponsor] Confirm the SISC sponsor and AIRA project support. (due: cycle-start-28d)
- [leadership] Select the Champion, facilitator and, where possible, a co-facilitator. (due: cycle-start-21d)
- [responsibilities] Assign administrative, documentation, review, publication and communication responsibilities.
- [recruit-perspectives] Recruit the perspectives needed for the question and both areas of focus. Start from the initiative roster and add prospects as needed.
- [confirm-commitment] Confirm working members can take part actively for four working weeks and reserve most of their normal working hours within the working-day window.
- [reviewers] Ask people with major scheduling conflicts, or who can''t make the commitment, to take part as reviewers instead.
- [kickoff-round] Open the kickoff review round on the group plan. (due: cycle-start-7d) (check: kickoff-review-round)
  Set it up on the group''s Topic Reference (the Recruiting version), add people from this Small Group with Both, and use the kickoff questions as the first homework. Keep it open into the first weeks so people who join late can do it.

## Calendar and workspace
- [small-group-topic] Choose the Small Group''s topic and confirm it has a meeting series. (check: series-exists)
- [cycle-dates] Choose exactly four working weeks, the working day, and any holiday or event break, and record the dates on this Small Group. (due: cycle-start-28d)
  The working day is a 25-hour window (1:00 p.m. Eastern to 1:00 p.m. Eastern the next day) containing about 6–8 hours of group work.
- [poll-schedule] Poll participants to set the kickoff and working-day times; these two matter most. (due: cycle-start-21d)
- [invite-to-series] Invite confirmed participants to register for the topic''s meeting series. (check: members-registered-for-series)
- [participants-follow] Confirm participants follow the Small Group topic. (check: members-follow-topic)
- [orientation-bundle] Review the topic''s Orientation Bundle so newcomers can get up to speed. (check: orientation-bundle)
- [technical-bundle] Prepare a dated Technical Bundle (Starter Packet) for this cycle. (due: cycle-start-7d) (check: technical-bundle)
- [schedule-meetings] Schedule kickoff, preparation, the working day, completion and the intended SISC review in InteropHub. (due: cycle-start-14d) (check: meetings-scheduled)
- [agendas] Create each meeting agenda and connect its items to topics. (check: agenda-topics-linked)
- [team-checkpoints] Reserve team sessions and checkpoints where the two teams reconcile assumptions and products.
- [tools] Set up Slack or similar, Zoom, shared drafting, project tracking and technical workspaces.
- [access-test] Test participant access to InteropHub and linked resources before kickoff. (due: cycle-start-3d)

## Run the cycle
- [send-charter] Send the charter and source material before kickoff. (due: cycle-start-7d)
- [kickoff-expectations] At kickoff, explain member and reviewer expectations, the six collaboration principles, and the group''s authority. (due: cycle-start)
- [capture-plan] Show participants how contributions and concerns will be captured. (due: cycle-start)
- [distribute-agendas] Use InteropHub communications to send agenda and topic information to followers and participants.
- [products-visible] Keep the promised products visible and editable to participants.
- [reconcile-teams] Reconcile the teams'' work into one coherent technical approach. (due: working-day+1d)
- [concerns-disposition] Record decisions, constraints, risks, and the outcome of every material concern.
- [notes-finalized] Review and finalize each meeting''s notes within seven days. (check: notes-finalized)
- [protect-scope] Protect scope: move additional ideas to future work instead of extending the cycle.

## Complete and hand off
- [product-maturity] Confirm each product meets the maturity promised in the charter. (due: closeout)
- [final-recommendation] Complete the Final Recommendation, including limitations and unresolved concerns. (due: closeout)
- [future-work] Separate the current recommendation from possible future work or another cycle.
- [sisc-decisions] State the decisions requested from SISC.
- [publication-checks] Complete technical, leadership, editorial, accessibility and publication checks.
- [sisc-review] Submit the material for SISC review and record how feedback was reconciled.
- [preserve-record] Preserve the final products and supporting record in the designated repository and in InteropHub.
- [topic-history] Add products, outcomes, rationale, unresolved concerns and proposed future work to the topic history. (due: closeout+14d)
- [review-series-registrants] Review the meeting series registrants and remove people who aren''t continuing into another cycle. (due: closeout+14d)
- [communicate-result] Communicate the result through current community channels.
- [close-small-group] Move this Small Group to Closed, with a note summarizing the outcome. (due: closeout+30d)
', 1, NULL, UTC_TIMESTAMP(6));
SET @template_id = LAST_INSERT_ID();
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'technical-question', 'Qualify and charter', 'State the specific technical problem and why a Small Group is appropriate.', NULL, 'cycle-start', -42, NULL, 1);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'community-need', 'Qualify and charter', 'Confirm the work reflects a community-driven need and includes meaningful participation beyond AIRA.', NULL, NULL, NULL, NULL, 2);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'org-representation', 'Qualify and charter', 'Confirm participating organizations: normally at least three for unfunded work; for funded work, record how the funder, AIRA, IIS, vendors and partners provide enough representation.', NULL, NULL, NULL, 'org-representation', 3);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'iis-champion-sisc', 'Qualify and charter', 'Confirm an IIS perspective, a credible Champion, and a clear SISC decision path.', NULL, NULL, NULL, 'topic-champion', 4);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'primary-deliverables', 'Qualify and charter', 'Select no more than one or two primary deliverables and state the maturity expected of each.', NULL, NULL, NULL, NULL, 5);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'product-areas', 'Qualify and charter', 'Select the areas of focus from guidance, tests and software (normally two) and explain how they complement each other.', 'If only one area is primary, explain how another perspective will check the work.', NULL, NULL, NULL, 6);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'third-area-support', 'Qualify and charter', 'Identify supporting work that may happen in the third area without becoming a primary commitment.', NULL, NULL, NULL, NULL, 7);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'charter', 'Qualify and charter', 'Define completion, exclusions and future work in the Small Group charter, and add the charter link to this Small Group.', NULL, 'cycle-start', -21, NULL, 8);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'sisc-sponsor', 'Roles and recruitment', 'Confirm the SISC sponsor and AIRA project support.', NULL, 'cycle-start', -28, NULL, 9);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'leadership', 'Roles and recruitment', 'Select the Champion, facilitator and, where possible, a co-facilitator.', NULL, 'cycle-start', -21, NULL, 10);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'responsibilities', 'Roles and recruitment', 'Assign administrative, documentation, review, publication and communication responsibilities.', NULL, NULL, NULL, NULL, 11);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'recruit-perspectives', 'Roles and recruitment', 'Recruit the perspectives needed for the question and both areas of focus. Start from the initiative roster and add prospects as needed.', NULL, NULL, NULL, NULL, 12);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'confirm-commitment', 'Roles and recruitment', 'Confirm working members can take part actively for four working weeks and reserve most of their normal working hours within the working-day window.', NULL, NULL, NULL, NULL, 13);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'reviewers', 'Roles and recruitment', 'Ask people with major scheduling conflicts, or who can''t make the commitment, to take part as reviewers instead.', NULL, NULL, NULL, NULL, 14);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'kickoff-round', 'Roles and recruitment', 'Open the kickoff review round on the group plan.', 'Set it up on the group''s Topic Reference (the Recruiting version), add people from this Small Group with Both, and use the kickoff questions as the first homework. Keep it open into the first weeks so people who join late can do it.', 'cycle-start', -7, 'kickoff-review-round', 15);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'small-group-topic', 'Calendar and workspace', 'Choose the Small Group''s topic and confirm it has a meeting series.', NULL, NULL, NULL, 'series-exists', 16);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'cycle-dates', 'Calendar and workspace', 'Choose exactly four working weeks, the working day, and any holiday or event break, and record the dates on this Small Group.', 'The working day is a 25-hour window (1:00 p.m. Eastern to 1:00 p.m. Eastern the next day) containing about 6–8 hours of group work.', 'cycle-start', -28, NULL, 17);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'poll-schedule', 'Calendar and workspace', 'Poll participants to set the kickoff and working-day times; these two matter most.', NULL, 'cycle-start', -21, NULL, 18);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'invite-to-series', 'Calendar and workspace', 'Invite confirmed participants to register for the topic''s meeting series.', NULL, NULL, NULL, 'members-registered-for-series', 19);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'participants-follow', 'Calendar and workspace', 'Confirm participants follow the Small Group topic.', NULL, NULL, NULL, 'members-follow-topic', 20);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'orientation-bundle', 'Calendar and workspace', 'Review the topic''s Orientation Bundle so newcomers can get up to speed.', NULL, NULL, NULL, 'orientation-bundle', 21);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'technical-bundle', 'Calendar and workspace', 'Prepare a dated Technical Bundle (Starter Packet) for this cycle.', NULL, 'cycle-start', -7, 'technical-bundle', 22);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'schedule-meetings', 'Calendar and workspace', 'Schedule kickoff, preparation, the working day, completion and the intended SISC review in InteropHub.', NULL, 'cycle-start', -14, 'meetings-scheduled', 23);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'agendas', 'Calendar and workspace', 'Create each meeting agenda and connect its items to topics.', NULL, NULL, NULL, 'agenda-topics-linked', 24);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'team-checkpoints', 'Calendar and workspace', 'Reserve team sessions and checkpoints where the two teams reconcile assumptions and products.', NULL, NULL, NULL, NULL, 25);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'tools', 'Calendar and workspace', 'Set up Slack or similar, Zoom, shared drafting, project tracking and technical workspaces.', NULL, NULL, NULL, NULL, 26);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'access-test', 'Calendar and workspace', 'Test participant access to InteropHub and linked resources before kickoff.', NULL, 'cycle-start', -3, NULL, 27);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'send-charter', 'Run the cycle', 'Send the charter and source material before kickoff.', NULL, 'cycle-start', -7, NULL, 28);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'kickoff-expectations', 'Run the cycle', 'At kickoff, explain member and reviewer expectations, the six collaboration principles, and the group''s authority.', NULL, 'cycle-start', 0, NULL, 29);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'capture-plan', 'Run the cycle', 'Show participants how contributions and concerns will be captured.', NULL, 'cycle-start', 0, NULL, 30);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'distribute-agendas', 'Run the cycle', 'Use InteropHub communications to send agenda and topic information to followers and participants.', NULL, NULL, NULL, NULL, 31);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'products-visible', 'Run the cycle', 'Keep the promised products visible and editable to participants.', NULL, NULL, NULL, NULL, 32);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'reconcile-teams', 'Run the cycle', 'Reconcile the teams'' work into one coherent technical approach.', NULL, 'working-day', 1, NULL, 33);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'concerns-disposition', 'Run the cycle', 'Record decisions, constraints, risks, and the outcome of every material concern.', NULL, NULL, NULL, NULL, 34);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'notes-finalized', 'Run the cycle', 'Review and finalize each meeting''s notes within seven days.', NULL, NULL, NULL, 'notes-finalized', 35);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'protect-scope', 'Run the cycle', 'Protect scope: move additional ideas to future work instead of extending the cycle.', NULL, NULL, NULL, NULL, 36);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'product-maturity', 'Complete and hand off', 'Confirm each product meets the maturity promised in the charter.', NULL, 'closeout', 0, NULL, 37);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'final-recommendation', 'Complete and hand off', 'Complete the Final Recommendation, including limitations and unresolved concerns.', NULL, 'closeout', 0, NULL, 38);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'future-work', 'Complete and hand off', 'Separate the current recommendation from possible future work or another cycle.', NULL, NULL, NULL, NULL, 39);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'sisc-decisions', 'Complete and hand off', 'State the decisions requested from SISC.', NULL, NULL, NULL, NULL, 40);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'publication-checks', 'Complete and hand off', 'Complete technical, leadership, editorial, accessibility and publication checks.', NULL, NULL, NULL, NULL, 41);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'sisc-review', 'Complete and hand off', 'Submit the material for SISC review and record how feedback was reconciled.', NULL, NULL, NULL, NULL, 42);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'preserve-record', 'Complete and hand off', 'Preserve the final products and supporting record in the designated repository and in InteropHub.', NULL, NULL, NULL, NULL, 43);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'topic-history', 'Complete and hand off', 'Add products, outcomes, rationale, unresolved concerns and proposed future work to the topic history.', NULL, 'closeout', 14, NULL, 44);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'review-series-registrants', 'Complete and hand off', 'Review the meeting series registrants and remove people who aren''t continuing into another cycle.', NULL, 'closeout', 14, NULL, 45);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'communicate-result', 'Complete and hand off', 'Communicate the result through current community channels.', NULL, NULL, NULL, NULL, 46);
INSERT INTO es_checklist_template_item
  (es_checklist_template_id, item_key, phase_label, title, guidance, due_anchor, due_offset_days, check_code, display_order)
VALUES (@template_id, 'close-small-group', 'Complete and hand off', 'Move this Small Group to Closed, with a note summarizing the outcome.', NULL, 'closeout', 30, NULL, 47);

-- Small Group meeting availability (Small Group design, Sections 5.3 and 9;
-- piece 8). One answer per person per meeting: can they attend? answered_start
-- is the meeting's scheduled_start when they answered, so a meeting that has
-- moved since asks them again. group_kept_at: when a Group member who can't
-- attend two or more meetings chose Keep me in the group (the organizer sees
-- them flagged).
CREATE TABLE es_meeting_availability (
  es_meeting_availability_id BIGINT NOT NULL AUTO_INCREMENT,
  es_meeting_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  can_attend TINYINT(1) NOT NULL,
  answered_start DATETIME(6) NULL,
  answered_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (es_meeting_availability_id),
  UNIQUE KEY uq_es_meeting_availability (es_meeting_id, user_id),
  KEY idx_es_meeting_availability_user (user_id),
  CONSTRAINT fk_es_meeting_availability_meeting FOREIGN KEY (es_meeting_id)
    REFERENCES es_meeting (es_meeting_id),
  CONSTRAINT fk_es_meeting_availability_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE es_small_group_participant
  ADD COLUMN group_kept_at DATETIME(6) NULL AFTER participation_level;

-- Calendar management (Small Group design, Sections 7.1 and 9; piece 9).
-- Who sends a meeting's calendar invites: EXTERNAL (someone's Outlook or
-- another tool, as today; the default for every existing meeting and series)
-- or INTEROPHUB (InteropHub is the only source of invites). A series'
-- default_calendar_managed_by is what its new meetings take.
ALTER TABLE es_meeting
  ADD COLUMN calendar_managed_by VARCHAR(16) NOT NULL DEFAULT 'EXTERNAL' AFTER timezone_id;

ALTER TABLE es_topic_meeting
  ADD COLUMN default_calendar_managed_by VARCHAR(16) NOT NULL DEFAULT 'EXTERNAL' AFTER join_requires_approval;

-- InteropHub-managed calendar invites (Small Group design, Sections 7.4, 7.5
-- and 9; piece 9). es_meeting_invite_request: one row per person per series,
-- "email me the calendar invites"; withdrawn_at is set when they ask to stop.
-- es_meeting_calendar_invite: what InteropHub has sent one person for one
-- meeting. The UID is the meeting's (the same as the Add to my calendar
-- download), and stays the same across cancel and resend; sequence goes up
-- with each send. last_start_sent, last_end_sent and last_timezone_sent are
-- the times in the last REQUEST, to notice a reschedule (piece 10). organizer_email is the address it was sent from, which must
-- stay the same for later updates to match.
CREATE TABLE es_meeting_invite_request (
  es_meeting_invite_request_id BIGINT NOT NULL AUTO_INCREMENT,
  es_topic_meeting_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  requested_at DATETIME(6) NOT NULL,
  withdrawn_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (es_meeting_invite_request_id),
  UNIQUE KEY uq_es_meeting_invite_request (es_topic_meeting_id, user_id),
  KEY idx_es_meeting_invite_request_user (user_id),
  CONSTRAINT fk_es_meeting_invite_request_series FOREIGN KEY (es_topic_meeting_id)
    REFERENCES es_topic_meeting (es_topic_meeting_id),
  CONSTRAINT fk_es_meeting_invite_request_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE es_meeting_calendar_invite (
  es_meeting_calendar_invite_id BIGINT NOT NULL AUTO_INCREMENT,
  es_meeting_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  email VARCHAR(254) NOT NULL,
  uid VARCHAR(255) NOT NULL,
  sequence INT NOT NULL DEFAULT 0,
  state VARCHAR(16) NOT NULL,
  last_method VARCHAR(16) NOT NULL,
  last_reason VARCHAR(32) NULL,
  last_sent_at DATETIME(6) NOT NULL,
  last_start_sent DATETIME(6) NULL,
  last_end_sent DATETIME(6) NULL,
  last_timezone_sent VARCHAR(64) NULL,
  organizer_email VARCHAR(254) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  PRIMARY KEY (es_meeting_calendar_invite_id),
  UNIQUE KEY uq_es_meeting_calendar_invite (es_meeting_id, user_id),
  KEY idx_es_meeting_calendar_invite_user (user_id),
  CONSTRAINT fk_es_meeting_calendar_invite_meeting FOREIGN KEY (es_meeting_id)
    REFERENCES es_meeting (es_meeting_id),
  CONSTRAINT fk_es_meeting_calendar_invite_user FOREIGN KEY (user_id) REFERENCES auth_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- ---------------------------------------------------------------------------
-- InteropHub Testing: the space for a dry run of the Small Group flow in
-- production (Small Group design, Section 12, piece 10-3; the test script and
-- cleanup notes are in docs/tasks/small-group-production-test.md).
--
-- Kept afterwards: Sabrina's admin flag and the space with its members.
-- Removed in a later release (see the cleanup notes): the test topic, the
-- initiative, the meeting series and its meetings, and everything the dry run
-- adds to them. Rows are found by code and email, not by id, because the
-- production ids aren't known when this is written.
-- ---------------------------------------------------------------------------

-- Sabrina runs Small Groups, including their meetings (decided 16 December 2026).
UPDATE auth_user SET is_admin = 1 WHERE email_normalized = 'smatlock@immregistries.org';

INSERT INTO es_topic_space
  (space_code, space_name, description, visibility, auto_member_email_domains, display_order, is_active,
   created_at, updated_at)
VALUES
  ('interophub-testing', 'InteropHub Testing',
   'Private space for AIRA staff and invited partners to try out new InteropHub features with test topics, groups and meetings before they are used for real work.',
   'PRIVATE', 'immregistries.org', 99, 1, NOW(), NOW());

-- AIRA staff already registered, by the same rule the app applies on sign-in.
INSERT INTO es_topic_space_member
  (es_topic_space_id, user_id, role, member_status, member_source, created_at, updated_at)
SELECT s.es_topic_space_id, u.user_id, 'MEMBER', 'ACTIVE', 'AUTO_DOMAIN', NOW(), NOW()
FROM es_topic_space s
JOIN auth_user u
  ON u.status = 'ACTIVE'
 AND u.email_verified = 1
 AND SUBSTRING_INDEX(u.email_normalized, '@', -1) = 'immregistries.org'
WHERE s.space_code = 'interophub-testing';

-- Testers outside the domain: Nick MacDonald (HLN, on the Indiana project) and
-- Nathan's Gmail account, to see the invites in Gmail and Google Calendar.
INSERT INTO es_topic_space_member
  (es_topic_space_id, user_id, role, member_status, member_source, created_at, updated_at)
SELECT s.es_topic_space_id, u.user_id, 'MEMBER', 'ACTIVE', 'MANUAL', NOW(), NOW()
FROM es_topic_space s
JOIN auth_user u ON u.email_normalized IN ('nmacdonald@hln.com', 'nathan.bunker@gmail.com')
WHERE s.space_code = 'interophub-testing'
  AND NOT EXISTS (
    SELECT 1 FROM es_topic_space_member m
    WHERE m.es_topic_space_id = s.es_topic_space_id AND m.user_id = u.user_id
  );

-- The test work group's topic (its Topic Reference is a copy of the Indiana
-- work group's, uploaded after the release).
INSERT INTO es_topic
  (topic_code, topic_name, topic_summary, description, status, priority_cdc, priority_ehr, priority_iis,
   es_topic_space_id, created_by_user_id, created_at, updated_at)
SELECT 'interophub-test-work-group', 'Test Work Group (dry run)',
  'A test Small Group for trying out invitations, meeting availability, calendar invites and review rounds. Not real work.',
  'A dry run of the Small Group self-service flow, modelled on the Indiana School Roster Technical Work Group. Everything here is test data and will be removed.',
  'ACTIVE', 0, 0, 0, s.es_topic_space_id, u.user_id, NOW(6), NOW(6)
FROM es_topic_space s
JOIN auth_user u ON u.email_normalized = 'nbunker@immregistries.org'
WHERE s.space_code = 'interophub-testing';

INSERT INTO es_initiative
  (initiative_code, initiative_name, primary_es_topic_id, status, visibility, join_policy, created_at, updated_at)
SELECT 'interophub-test-work-group', 'InteropHub Test Work Group (dry run)', t.es_topic_id, 'PLANNING', 'PRIVATE',
  'APPLY', NOW(6), NOW(6)
FROM es_topic t
WHERE t.topic_code = 'interophub-test-work-group';

INSERT INTO es_initiative_manager (es_initiative_id, user_id, manager_role, created_by_user_id, created_at)
SELECT i.es_initiative_id, u.user_id, 'ADMIN', n.user_id, NOW(6)
FROM es_initiative i
JOIN auth_user u ON u.email_normalized IN ('smatlock@immregistries.org', 'nbunker@immregistries.org')
JOIN auth_user n ON n.email_normalized = 'nbunker@immregistries.org'
WHERE i.initiative_code = 'interophub-test-work-group';

-- The group's meeting series, managed by InteropHub, with four draft meetings
-- at 1:00 PM Eastern for half an hour: the Tuesday at least a week after this
-- is applied, the Thursday after, and the same two days a week later.
INSERT INTO es_topic_meeting
  (es_topic_id, meeting_name, meeting_description, status, join_requires_approval, default_calendar_managed_by,
   created_at, updated_at)
SELECT t.es_topic_id, 'Test Work Group meetings (dry run)',
  'Test meetings for the Small Group dry run. Nobody needs to attend.', 'ACTIVE', 0, 'INTEROPHUB', NOW(6), NOW(6)
FROM es_topic t
WHERE t.topic_code = 'interophub-test-work-group';

SET @test_first_tuesday = DATE_ADD(CURDATE(), INTERVAL ((3 - DAYOFWEEK(CURDATE()) + 7) % 7) + 7 DAY);

INSERT INTO es_meeting
  (es_topic_meeting_id, es_topic_space_id, meeting_name, status, scheduled_start, scheduled_end, timezone_id,
   calendar_managed_by, created_by_user_id, created_at, updated_at)
SELECT tm.es_topic_meeting_id, t.es_topic_space_id, d.meeting_name, 'DRAFT',
  TIMESTAMP(DATE_ADD(@test_first_tuesday, INTERVAL d.day_offset DAY), '13:00:00'),
  TIMESTAMP(DATE_ADD(@test_first_tuesday, INTERVAL d.day_offset DAY), '13:30:00'),
  'America/New_York', 'INTEROPHUB', u.user_id, NOW(6), NOW(6)
FROM es_topic_meeting tm
JOIN es_topic t ON t.es_topic_id = tm.es_topic_id
JOIN auth_user u ON u.email_normalized = 'nbunker@immregistries.org'
JOIN (
  SELECT 'Test meeting 1' AS meeting_name, 0 AS day_offset
  UNION ALL SELECT 'Test meeting 2', 2
  UNION ALL SELECT 'Test meeting 3', 7
  UNION ALL SELECT 'Test meeting 4', 9
) d
WHERE t.topic_code = 'interophub-test-work-group';
