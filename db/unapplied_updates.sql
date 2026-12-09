-- Pending schema/data changes for the next production release.
-- Process, conventions, and how to fold local admin/UI edits (e.g. Topic
-- Board layout changes made in the running app) back into this file before
-- a refresh discards them: see docs/database-release-practice.md.
SET NAMES utf8mb4;
SET time_zone = '+00:00';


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
