# InteropHub and Zoho CRM Synchronization Design

**Status:** Draft plan, December 15, 2026 (Dandelion action 799507). **On hold until January 2027:** no further steps until Nathan has Zoho API access (see "Meeting, 2026-12-15" below). This document records the direction and the decisions made so far. **No InteropHub code or schema work starts yet.** A related area of InteropHub (email templates and email preferences) is mid-change, and this work waits until that lands. The first real effects are likely to be data moved *into Zoho*, done by hand through reviewed rounds. Nothing changes inside InteropHub.

## Purpose

Zoho CRM is AIRA's official system of record and its single view of people and organizations. InteropHub is an edge system: it meets people directly through topic follows, meeting registration, attendance, comments and reviews. So it finds people Zoho doesn't have yet, and it learns things Zoho doesn't know. The two systems have never been connected. Today Zoho is kept current by hand (for example, Rebecca Sandtveit enters attendance), and InteropHub's people and organizations drift from Zoho's.

This design decides:

- which system is the authority for each kind of record;
- how the two systems are lined up now, through weekly human-reviewed rounds;
- what InteropHub's own data model needs, so it can be lined up reliably, most of all for people with more than one email address;
- what an automated sync would look like *later*, once the rounds have produced enough decisions.

## Approach: reviewed rounds first, automation later

The sync starts as a **weekly, human-reviewed round** that Nathan runs with Claude. It follows the same offline, review-first pattern as the topic-relationship rounds:

1. **Gather.** Export the Zoho modules (CSV from Chrome, or through the Zoho connector once access is granted). Read InteropHub from the local copy of the nightly production backup.
2. **Compare.** Match the records and produce a gap report: in both, InteropHub-only, Zoho-only, and fields that disagree.
3. **Propose.** List the changes for each system, each with a reason.
4. **Review.** Nathan approves, edits or rejects each proposed change.
5. **Apply.** Approved Zoho changes go in through the connector, or an import file. Approved InteropHub changes go into `db/unapplied_updates.sql` (see `docs/database-release-practice.md`).
6. **Record.** The round's inputs, decisions and results are kept in a dated folder (`C:\brain\private\zoho-sync\rounds\<date>\`). The next round then compares only what changed since.

The automated sync is designed only after the rounds have settled the matching rules, the field mappings and the conflict decisions. The automated design should then encode those decisions.

### Zoho access

The claude.ai Zoho CRM connector signs in as Nathan. On 2026-12-15 every call returned `NO_PERMISSION` (`Crm_Implied_RetriveFor_ZohoMcp`). Julie is requesting API/MCP access for Nathan (agreed at the 2026-12-15 meeting), with:

- **read and write** on Contacts and Orgs (Accounts);
- **create and edit** on Emerging Standards, Attendance and Partner Engagement.

Until then, rounds use CSV exports. In the Zoho export, choose the **All** records view. The default view exported only "locked" records: Orgs and Partner Engagement came out empty the first time.

## Authority by area

| Area | Authority | Direction | Notes |
|---|---|---|---|
| Organizations | **Zoho** | Zoho → InteropHub. New organizations found in InteropHub → Zoho | InteropHub lines its organizations up to Zoho's list. Organizations first entered in InteropHub are proposed for Zoho in a round. |
| Contacts (people) | **Zoho** for name, organization, title. **InteropHub** for sign-in, emails, preferences, follows | Both ways | New people and new email addresses found in InteropHub are proposed for Zoho. |
| Emerging Standards | **InteropHub** | InteropHub → Zoho | Every topic in InteropHub's **Emerging Standards** Topic Space is copied to Zoho. Zoho names are updated to InteropHub's names. |
| Attendance | **InteropHub**, for meetings it runs | InteropHub → Zoho | Replaces hand entry. Meetings InteropHub doesn't run (board, finance, etc.) stay hand-entered in Zoho. |
| Partner Engagement | **Mixed, not yet decided** | Not decided | Penciled in like Emerging Standards: the topics in its own InteropHub Topic Space would go to Zoho. But other records are created by staff (for example Mary Beth Kurilo) and have no topic. Needs more thought. |
| Emerging Standards Contacts | **Not decided** | Not decided | Added 2026-12-15. Meant to hold the current status of the engagement pipeline, but hasn't been kept up to date. Nathan wants to revive it; whether it lives in Zoho, InteropHub or both is still to discuss. |

## What the first round found (2026-12-15)

The InteropHub side was read from the local copy of production; the Zoho side from CSV exports.

### People

- InteropHub knows **207 distinct email addresses** (203 after removing 4 `example.invalid` test addresses).
  - Signed-in users: 120.
  - The other 87 have never signed in. InteropHub knows them only from topic follows (1,584 rows, 153 emails), meeting attendance (465 rows, 105 emails), campaign registrations (108 rows, 92 emails) and meeting series membership (112 rows, 78 emails).
  - The existing view `v_email_prospect` lists these non-user emails.
- Zoho has **4,373 contacts** (3,128 Active, 1,245 Inactive). Each contact has one main email and an optional "Secondary Email" (1,044 have one).
- Matching the 203 InteropHub people to Zoho:

| Result | People |
|---|---|
| Matched on Zoho's main email | 153 |
| Matched on Zoho's secondary email | 2 |
| Name matches, but the email doesn't (needs review) | 26 |
| Not in Zoho | 22, including 11 people who have signed in. Mostly personal addresses and international participants |

- All 155 email matches are **Active** in Zoho.
- **19 people have more than one email in InteropHub**. The list is in the round folder, not here.
  - In 18 of them, only one of their emails is in Zoho.
  - Erin Roche is the exception: Zoho has her as **two contacts**, one at HLN and one at AIRA.

### Organizations

- InteropHub stores organization as **free text**: 117 different spellings. 23 people have used more than one spelling. The `organization` table (Initiatives design), which has the column for a Zoho ID, is empty.
- Zoho has **804 Orgs**, typed (IT org, Healthcare provider, IIS (Health Dept), EHR co., etc.). 26 have a parent org.
- For 97 of the 155 email-matched people, the organization differs between the two systems. In the samples checked, every difference was a spelling of the same organization: "AZ DHS" vs "Arizona Department of Health Services (AZ ASIIS)", "AIRA" vs "American Immunization Registry Association (AIRA)", "Texas DSHS" vs "Texas Department of State Health Services (TX ImmTrac)".
- Every Zoho org that a matched contact points to is in the Orgs export.

### Emerging Standards

- Zoho has **66** Emerging Standards records. InteropHub's **Emerging Standards Topic Space** has **117** topics (115 active), out of 237 topics across all spaces. Only that space is in scope.
- **None of the names match exactly.** InteropHub has renamed many topics: "Serology" is now "Serology Reporting", "SOGI" is now "Sexual Orientation & Gender Identity (SOGI)", "ImmDS + HALO" is now "Immunization CDS (ImmDS + HALO)". So the first pairing has to be done by hand. A rough word match finds at least one likely InteropHub candidate for 63 of the 66 Zoho records. About 50 InteropHub topics would be new records in Zoho.
- Both sides already carry the same kinds of fields: neighborhood, CDC, IIS and EHR priority, and status. InteropHub has more of them (stage, path, summary, Topic Space).

### Attendance

- Zoho has **390** Attendance records, March 2024 to December 2026. There's **one record per meeting**:
  - meeting date, attendance type, workgroup, a "Meeting" category, number of participants and a description;
  - types: AIRA Workgroup 226, AIRA Board 90, AIRA Meeting 58, other 16;
  - the export has no per-person column.
- InteropHub records **one row per person per meeting**: 465 rows across 31 of its 124 meetings.

### Partner Engagement

- Zoho has **147** records, September 2022 to December 2026.
  - Main types: information gathering 66, meeting/workgroup 30, conference 18.
  - Created mostly by Alexandra Hayes, Mary Beth Kurilo, Nathan Bunker and Eric Larson.
- 111 have a Primary Contact; 17 link to a Funding Opportunity; none use "Connected To".

## People with more than one email

### Problem

InteropHub treats each email address as a separate person and a separate login (`auth_user.email_normalized` is unique). Someone with a work address and a personal address, or with two jobs, has two accounts. Their follows, attendance and access are split between them, and they have to remember which address they used. AIRA doesn't need that separation for security, and it confuses people.

### Decision: merge into one person who can sign in with any of their emails

- One person, one account. Any of the person's verified emails signs in to the same account.
- One email is the **primary**. Notifications go there.
- When two accounts are merged, the person gets the **combined access** of both. Example: admin if either was an admin, plus every Topic Space membership either had.
- The accepted risk: whoever controls *either* mailbox gets the combined access. That's fine for InteropHub. Admin accounts are the only ones that need care.

### Proposed model (not built yet)

- `auth_user` stays the **person**.
- A new `auth_user_email` table holds the **addresses**:
  - user ID, email, normalized email (unique across the table);
  - whether it's the primary, and when it was verified;
  - an optional `zoho_contact_id`, and an optional organization ID (see below).
- Signing in looks up the email in `auth_user_email`. The sign-in link goes to the address the person typed.
- Records that hold only an email (follows, attendance or registrations from people who haven't signed in) are attached to a person through the same lookup. Once that address is added to an account, they belong to that person.

### Each email is a role, linked to its own Zoho contact

Zoho models a *person at an organization*: Erin Roche is one contact at HLN and another at AIRA. InteropHub should **not** force Zoho to merge those. Instead:

- **InteropHub:** Erin is one person with one login.
- **Her hln.com address** links to her HLN Zoho contact; **her immregistries.org address** links to her AIRA contact.
- **Attendance and activity** are recorded with the email used, so they land on the right Zoho contact and organization.
- **Personal addresses** (a gmail alongside a work address) don't become separate Zoho contacts. They're proposed as the Zoho contact's Secondary Email.

### Merging and preventing duplicates

- **Admin merge tool.** Pick the account that survives. Move the other account's emails to it. Repoint everything that refers to the other account's user ID: follows, attendance, RSVPs, memberships, comments, guide reviews, action states and so on. Combine access. Write an audit record. The 19 people found in round one are the first run.
- **"Add another email"** in Settings, confirmed by a sign-in link sent to that address. People can join their own addresses without an admin.
- **No automatic merges.** A new address whose name matches an existing person is flagged in the next round, not merged.

## Organizations

- Zoho's Orgs are the official list. InteropHub's `organization` table becomes a copy of the Orgs InteropHub uses, with `external_system = 'ZOHO'` and `external_id` set to the Zoho Org record ID.
- Each free-text organization spelling in InteropHub is mapped once to a Zoho Org. Every round adds any new spellings to that list.
- Wherever someone picks an organization in InteropHub, they should pick from this list. "+ Add new organization" stays (Initiatives design), and the new organization is marked **pending Zoho** until a round adds it to Zoho and records its ID.
- Zoho's Org Type and parent org can fill InteropHub's organization type later. The two type lists differ, so they need a mapping.

## Contacts

- Zoho owns name, organization, title and active/inactive status. InteropHub owns sign-in, emails, preferences, follows and memberships.
- Each round proposes the following:
  - new people to add to Zoho, with the organization and the reason, such as "attended IVC on 2026-11-04";
  - new secondary emails for existing Zoho contacts;
  - name and title corrections in either direction, for Nathan to decide;
  - contacts InteropHub sees as active but Zoho has marked Inactive.
- Zoho's many participation checkboxes (IVC, SISC, MACAW, HL7, IIS Managers Meeting, Security Guidance Considerations '26, etc.) may later be set from InteropHub meeting-series membership. This is penciled in, not decided.

## Emerging Standards

- InteropHub is the source of truth. **Every topic in the Emerging Standards Topic Space is copied to Zoho**: no other Topic Space, and no filtering by topic type. Existing Zoho records are updated to InteropHub's names, never the other way.
- A topic that moves into or out of the space should be picked up by the next round: a new Zoho record, or a flag for Nathan to decide.
- A one-time pairing list links each of the 66 Zoho records to its InteropHub topic. InteropHub topics with no Zoho record get a new one. A Zoho record with no InteropHub topic is shown to Nathan to decide.
- The InteropHub topic needs to remember its Zoho record ID. Until a column exists, the pairing list in the round folder holds it.
- Fields to copy: name, description or summary, neighborhood, the three priorities, status. InteropHub's stage maps to Zoho's status values: Idea Parking Lot, Gather Information, Draft, Start Development, Pilot, Roll-out, Monitor. That mapping is still to be written.
- Zoho's "AIRA Team Lead" and "Related Workgroups" have no InteropHub counterpart yet.

## Attendance

- Goal: replace hand entry of attendance for meetings InteropHub runs.
- Each InteropHub meeting with attendance becomes one Zoho Attendance record:
  - meeting date; type "AIRA Workgroup", or another type to be mapped;
  - workgroup, from the meeting series;
  - number of participants, counted from InteropHub check-ins;
  - a description.
- **Who attended:** Nathan may offer to record the individual attendees in Zoho, as well as the count. InteropHub already has them, one row per person per meeting. Each attendee is linked through the Zoho contact of the email they checked in with. Attendees who aren't in Zoho yet are proposed as new contacts in the same round.
- **To confirm with Rebecca or the Zoho admin:** whether the Attendance module already has a way to link contacts (a related list or a linking module). If not, one would need to be added in Zoho.
- Meetings InteropHub doesn't run (board, finance, national meeting) stay as they are.
- The first round should check the overlap: Zoho records that already exist for meetings InteropHub also ran, so they aren't entered twice.

## Partner Engagement

Not decided. What's known:

- Some engagements come out of InteropHub activity (Small Groups, initiatives, discovery sessions). Others are created by staff and have nothing to do with InteropHub.
- Partner Engagement is also a Topic Space in InteropHub. Like Emerging Standards, the topics in that space could become Zoho Partner Engagement records, with InteropHub as their source.
- Possible direction: InteropHub *proposes* engagement records from its own activity, and staff-created records stay staff-owned in Zoho. If this goes ahead, InteropHub would also need to show Zoho's engagements (read-only) on an organization or initiative.
- Needs a conversation with Mary Beth Kurilo about how she uses the module.

## Emerging Standards Contacts

Added at the 2026-12-15 meeting, when Julie pointed out that it hasn't been updated. What's known:

- The module was meant to hold the current status of the engagement pipeline: who is engaged with which emerging standard, and how far along.
- Nathan wants to revive it. It may stay in Zoho, move to InteropHub (which already knows who follows, attends and comments on each topic), or be fed from InteropHub into Zoho.
- To discuss in January: what the pipeline stages are, who keeps it current, and where it lives.

## Meeting, 2026-12-15

Dandelion action 799484, with Julie.

- **Zoho access:** Julie will request Zoho API/MCP access for Nathan.
- **InteropHub account:** Julie will get an InteropHub account.
- **Emerging Standards Contacts:** Julie pointed out that this module hasn't been updated. It's now part of this plan (see above); where it should live is still open.
- **On hold:** Nathan takes no further steps on the sync until January 2027, and starts once he has Zoho API access.
- **Next meeting:** January 12, 2027, with Julie and Shelby, to continue this discussion.
- Not covered at this meeting: the Attendance question for Rebecca, Partner Engagement.

## Later: automated sync

Penciled in only. To be designed once the rounds have settled the rules:

- A server-side Zoho OAuth client in InteropHub, with the credentials kept in hub settings, or
- a scheduled job that runs the same comparison as the rounds and queues proposed changes for an admin to approve inside InteropHub.

Either way, changes InteropHub is the authority for (Emerging Standards, Attendance) could flow automatically. Changes Zoho is the authority for should keep a review step.

## Next steps

1. Get Zoho API/MCP access (Julie is requesting it; agreed 2026-12-15). Nothing else starts before January 2027.
2. Round 1 follow-ups, data only, no InteropHub changes:
   - pair the Zoho Emerging Standards with InteropHub topics, and propose the renames and new records;
   - review the 26 name-only contact matches and the 22 people not in Zoho;
   - map the 117 organization spellings to Zoho Orgs.
3. Ask Rebecca how Attendance is entered and whether contacts are linked.
4. Talk with Mary Beth about Partner Engagement.
5. When the email-template work has landed, decide when to start the InteropHub changes. The likely order is the email table and merge tool first, then the organization link.

## Open questions

- Can Zoho Attendance link individual contacts, and does Rebecca want the attendees recorded there?
- How should Partner Engagement records be split between InteropHub-proposed and staff-owned? Which InteropHub Topic Space is the Partner Engagement space? There's no space by that name today. Probably Building Bridges, and the Zoho module may need changes to fit. Not settled yet; to discuss.
- Should InteropHub meeting-series membership set Zoho's participation checkboxes?
- Emerging Standards Contacts: what are the pipeline stages, who keeps them current, and should the module live in Zoho, InteropHub or both?
