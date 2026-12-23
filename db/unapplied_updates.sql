-- Pending schema/data changes for the next production release.
-- Process, conventions, and how to fold local admin/UI edits (e.g. Topic
-- Board layout changes made in the running app) back into this file before
-- a refresh discards them: see docs/database-release-practice.md.
SET NAMES utf8mb4;
SET time_zone = '+00:00';


-- ---------------------------------------------------------------------------
-- Admin reorganization Phase 2 (part 2): a campaign belongs to one Topic Space
-- (docs/admin-reorganization-plan.md, decision 5.1). Each existing campaign
-- gets the space most of its topics are in; a campaign with no topics gets
-- Emerging Standards. Then the column becomes required.
-- ---------------------------------------------------------------------------
ALTER TABLE es_campaign
  ADD COLUMN es_topic_space_id BIGINT UNSIGNED NULL AFTER es_campaign_id;

UPDATE es_campaign c
SET c.es_topic_space_id = (
  SELECT t.es_topic_space_id
  FROM es_campaign_topic ct
  JOIN es_topic t ON t.es_topic_id = ct.es_topic_id
  WHERE ct.es_campaign_id = c.es_campaign_id
  GROUP BY t.es_topic_space_id
  ORDER BY COUNT(*) DESC, t.es_topic_space_id
  LIMIT 1
);

UPDATE es_campaign
SET es_topic_space_id = (SELECT es_topic_space_id FROM es_topic_space WHERE space_code = 'emerging-standards')
WHERE es_topic_space_id IS NULL;

ALTER TABLE es_campaign
  MODIFY COLUMN es_topic_space_id BIGINT UNSIGNED NOT NULL,
  ADD KEY ix_es_campaign_topic_space (es_topic_space_id),
  ADD CONSTRAINT fk_es_campaign_topic_space FOREIGN KEY (es_topic_space_id)
    REFERENCES es_topic_space (es_topic_space_id);


-- ---------------------------------------------------------------------------
-- Retire the legacy IG Topics and Workspaces feature
-- (docs/admin-reorganization-plan.md, decision 5.3). All nine tables are empty
-- in production; no acceptance ever carried a workspace. The two
-- workspace-only legal terms (never accepted) are retired, not deleted.
-- The unique key on legal_term_acceptance becomes (term_id, user_id): with
-- workspace_id always NULL it never enforced anything before.
-- ---------------------------------------------------------------------------
ALTER TABLE legal_term_acceptance
  DROP FOREIGN KEY fk_term_acceptance_workspace;

ALTER TABLE legal_term_acceptance
  DROP INDEX uq_term_acceptance_once,
  DROP INDEX ix_accept_workspace,
  DROP COLUMN workspace_id,
  ADD UNIQUE KEY uq_term_acceptance_once (term_id, user_id);

DROP TABLE workspace_progress;
DROP TABLE workspace_step;
DROP TABLE workspace_app;
DROP TABLE workspace_enrollment;
DROP TABLE workspace_endpoint;
DROP TABLE workspace_system_contact;
DROP TABLE workspace_system;
DROP TABLE connect_workspace;
DROP TABLE ig_topic;

UPDATE legal_term
SET is_active = 0, retired_at = NOW()
WHERE term_code IN ('WORKSPACE_COLLABORATION_SYSTEMS', 'WORKSPACE_CONTACT_SHARING')
  AND scope_type = 'WORKSPACE';


-- ---------------------------------------------------------------------------
-- Topic relationships: link the Building Bridges topic for MITRE and the
-- Vaccine Credential Initiative (VCI) to the SMART Health Cards, SMART Health
-- Links and IVC topics (2026-12-18, Dandelion action 796818; see
-- docs/topic-relationships/decisions-log.md).
-- ---------------------------------------------------------------------------
INSERT INTO es_topic_relationship
  (from_topic_id, to_topic_id, relationship_type, display_order, created_by_user_id, created_at)
SELECT ft.es_topic_id, tt.es_topic_id, x.rel_type, 0, 2, UTC_TIMESTAMP(6)
FROM (
  VALUES
    ROW('ORG-MITRE-VCI', 'Digital-Vaccine-Cards-SMART-Health-Cards', 'RELATED_TO'),
    ROW('ORG-MITRE-VCI', 'Digital-Vaccine-Cards-SMART-Health-Links', 'RELATED_TO'),
    ROW('ORG-MITRE-VCI', 'Vaccine-Coding', 'RELATED_TO')
) AS x (from_code, to_code, rel_type)
JOIN es_topic ft ON ft.topic_code = x.from_code
JOIN es_topic tt ON tt.topic_code = x.to_code
WHERE NOT EXISTS (
  SELECT 1 FROM es_topic_relationship r
  WHERE r.from_topic_id = ft.es_topic_id
    AND r.to_topic_id = tt.es_topic_id
    AND r.relationship_type = x.rel_type
);


-- ---------------------------------------------------------------------------
-- Admin reorganization Phase 3 (part 3): Topic Space groups
-- (docs/admin-reorganization-plan.md, section 3.4 and decision 5.4). An
-- admin-editable list of groups (Topic Spaces > Space Groups), and a group on
-- each Topic Space; a space with no group is listed under "No group". Seeded
-- from the groups in the AIRA Topic Spaces reference (topic 222, chapter 02)
-- as a starting point only. Placement of cdc and interophub-testing decided by
-- Nathan 2026-12-18 (Dandelion action 799615).
-- ---------------------------------------------------------------------------
CREATE TABLE es_topic_space_group (
  es_topic_space_group_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  group_name VARCHAR(140) NOT NULL,
  description TEXT NULL,
  display_order INT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (es_topic_space_group_id),
  UNIQUE KEY uq_es_topic_space_group_name (group_name),
  KEY ix_es_topic_space_group_order (display_order, group_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE es_topic_space
  ADD COLUMN es_topic_space_group_id BIGINT UNSIGNED NULL AFTER space_name,
  ADD KEY ix_es_topic_space_group (es_topic_space_group_id),
  ADD CONSTRAINT fk_es_topic_space_group FOREIGN KEY (es_topic_space_group_id)
    REFERENCES es_topic_space_group (es_topic_space_group_id) ON DELETE SET NULL;

INSERT INTO es_topic_space_group (group_name, description, display_order) VALUES
  ('About AIRA', 'The root: who AIRA is and how it works. Every other space starts from it.', 10),
  ('Direction', 'How AIRA is governed and the positions it takes.', 20),
  ('Running AIRA', 'How AIRA runs day to day: operations, money, people and communications.', 30),
  ('Growing AIRA', 'Finding AIRA new work and funding.', 40),
  ('Community & Partners', 'AIRA''s members, events, training and relationships with other organizations.', 50),
  ('Programs & Services', 'AIRA''s programs, services and standards work.', 60),
  ('Engagements', 'Time-bound work with one jurisdiction or client. The engagement ends; its knowledge stays.', 70);

UPDATE es_topic_space s
JOIN (
  VALUES
    ROW('about-aira', 'About AIRA'),
    ROW('aira-business-operations', 'Running AIRA'),
    ROW('interophub-testing', 'Running AIRA'),
    ROW('aira-funding-diversification', 'Growing AIRA'),
    ROW('aira-opportunity-nursery', 'Growing AIRA'),
    ROW('funding-proposals', 'Growing AIRA'),
    ROW('emerging-standards', 'Programs & Services'),
    ROW('hl7-conformance', 'Programs & Services'),
    ROW('ivc', 'Programs & Services'),
    ROW('ivc-code-system-catalog', 'Programs & Services'),
    ROW('building-bridges', 'Programs & Services'),
    ROW('cdc', 'Engagements'),
    ROW('indiana-school', 'Engagements'),
    ROW('minnesota-iis-modernization', 'Engagements')
) AS x (space_code, group_name) ON x.space_code = s.space_code
JOIN es_topic_space_group g ON g.group_name = x.group_name
SET s.es_topic_space_group_id = g.es_topic_space_group_id;


-- ---------------------------------------------------------------------------
-- Admin reorganization Phase 4 (part 3): remove topic types
-- (docs/admin-reorganization-plan.md, section 3.4). es_topic.topic_type was
-- free text from the early Emerging Standards topic list; spaces reused it
-- inconsistently and nothing used it beyond display. Nathan decided
-- (2026-12-18) to drop the concept and its values rather than clean them up.
-- ---------------------------------------------------------------------------
ALTER TABLE es_topic DROP COLUMN topic_type;


-- ---------------------------------------------------------------------------
-- Emerging Standards is no longer the default Topic Space (2026-12-22,
-- Dandelion action 799778): replace its dated "Legacy default" description.
-- Leaves any description edited in the app alone.
-- ---------------------------------------------------------------------------
UPDATE es_topic_space
SET description = 'Interoperability topics that may be important to the immunization community, from early ideas through pilots to rollout. See what each topic is about, where it stands and how to take part.'
WHERE space_code = 'emerging-standards'
  AND description = 'Legacy default Topic Space for existing InteropHub behavior.';
