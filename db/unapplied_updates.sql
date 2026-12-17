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
