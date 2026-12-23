# Topic Relationship Review — Decisions Log

Append-only, reverse-chronological. One entry per round. Add new entries at
the top. Don't edit or delete past entries — if a later round reverses an
earlier call, log that as a new entry that says so, and note it in the
relevant topic's history rather than rewriting the old one.

See `README.md` for the process this log is part of, and `state.md` for the
current watermark. Full per-topic rationale for each round lives in that
round's file under `rounds/`.

---

## 2026-12-18 — Ad hoc addition (MITRE and VCI)

**Scope:** One topic, not a round: *MITRE and the Vaccine Credential
Initiative* (166, Building Bridges), after its Topic Reference was written
from the October 2026 exchange on VCI's status. No round file.
**Result:** 3 relationships added, applied in `db/unapplied_updates.sql`
(pending release). Approved by Nathan in conversation.

- 166 `RELATED_TO` *Digital Vaccine Cards (SMART Health Cards)* (19): VCI
  produced the standard.
- 166 `RELATED_TO` *Digital Vaccine Cards (SMART Health Links)* (43): the
  follow-on standard, now kept by CARIN Alliance.
- 166 `RELATED_TO` *Immunization Vocabularies Collaborative (IVC)* (31):
  the relationship is kept for IVC.

The watermark in `state.md` is unchanged.

---

## 2026-11-11 — Round 2 (Immunization CDS cluster)

**Scope:** Focused review of topics 1, 7, 13, 137, 140, and 141, after the
topic 1 and topic 7 Topic References were rebaselined and the topic 1
overview was rewritten. Not a full watermark diff.
**Round file:** `rounds/2026-11-11-round-2-immunization-cds-cluster.md`
**Result:** 2 relationships added, 1 removed, applied in
`db/unapplied_updates.sql` (pending release).

**Notable decisions:**

- Removed *CDS Contextual Conditions* `FEEDS_INTO` *Immunization Decision
  Support (ImmDS)*. ImmDS 1.0.0 is a frozen R4 guide; Contextual Conditions
  reach FHIR through its successor, *Immunization CDS (ImmDS + HALO)*. This
  reverses one round 1 link.
- Added *CDS Contextual Conditions* `FEEDS_INTO` *HL7 v2 Contextual
  Conditions Exchange*, matching its existing link to the FHIR side.
- Added *Immunization CDS* `RELATED_TO` *HL7 v2 Contextual Conditions
  Exchange* at the parent, not the queries child, as parallel FHIR and v2
  routes to condition-aware forecasts.

## 2026-08-24 — Round 1 (initial baseline)

**Scope:** All 110 active topics in Topic Space #1.
**Round file:** `rounds/2026-08-24-round-1-initial-baseline.md`
**Result:** 107 relationships proposed and accepted, applied in
`db/unapplied_updates.sql` (pending release in InteropHub v0.5 as of this
writing).

**Notable decisions:**

- *Immunization CDS (ImmDS + HALO)* vs. *Immunization Decision Support
  (ImmDS)* — looked like possible duplicates. Nathan clarified ImmDS + HALO
  is the successor to ImmDS; ImmDS stays as its own topic because it's a
  published, implementable-today standard. Modeled as `SUPERSEDES`, not
  `DUPLICATE_OF` or a merge.
- *Data Export Format (DAR-Based)* vs. *Flat File Data Export* — also
  looked like possible duplicates (both propose a common flat-file export
  standard). Nathan's call: keep both, DAR-Based is a legitimate competing
  proposal worth tracking separately. Modeled as `OVERLAPS`.
- A handful of topics (*Machine Learning* beyond one link, *NITAG* beyond
  one link, *Space Health*, others) were read and considered but got no
  new relationship — the topic text didn't give a concrete-enough hook to
  a specific other topic. Treated as "reviewed, no link found," not a gap
  — see `state.md` trigger #3 for how future rounds should treat this.
- Chose to key the SQL insert by `topic_code` rather than raw
  `es_topic_id`, and wrapped it in a `WHERE NOT EXISTS` guard, so the block
  is safe to re-run and independent of ID drift between environments.

**Process decisions made in this round (apply going forward):**

- Review happens against the local dev database (refreshed daily from
  production) — no need for anything more real-time. A day of staleness
  doesn't matter for a review cadence measured in weeks/months.
- Cadence is trigger-based, not calendar-based: review when there's a
  meaningful batch of new/changed topics, not on a fixed schedule.
- Each round only needs to look at topics that are new, changed, or linked
  to something changed since the last round's watermark — not re-scan
  everything every time. (Round 1 was a necessary full sweep since nothing
  had a watermark yet.)
- Keep AI/LLM involvement entirely outside the running app — this is an
  offline, human-reviewed process. Proposals get reviewed and edited in
  conversation before anything becomes SQL.
- Keep every round's proposal file instead of deleting it after use, for
  the audit trail this log indexes.
