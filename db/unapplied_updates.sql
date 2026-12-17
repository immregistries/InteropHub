-- Pending schema/data changes for the next production release.
-- Process, conventions, and how to fold local admin/UI edits (e.g. Topic
-- Board layout changes made in the running app) back into this file before
-- a refresh discards them: see docs/database-release-practice.md.
SET NAMES utf8mb4;
SET time_zone = '+00:00';


-- The join link in InteropHub's calendar invites (Small Group dry-run fixes).
-- Invites now put the meeting's join link (es_meeting.online_meeting_url) in the
-- calendar event's location and its join details first in the text.
-- last_join_sent is a SHA-256 fingerprint of the link and details in the last
-- REQUEST, so changing them sends an update; empty for invites sent before.
ALTER TABLE es_meeting_calendar_invite
  ADD COLUMN last_join_sent VARCHAR(64) NULL AFTER last_timezone_sent;
