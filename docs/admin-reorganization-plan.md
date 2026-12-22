# Admin screens: review and reorganization plan

Status: **complete** (2026-12-22). Phases 0-4 and the final cleanup are done; see section 6. Two small leftovers (space switcher, header Account link) are follow-ups, not part of this plan; space groups on the public picker were done 2026-12-22.
Dandelion action: 798408. Written 2026-12-16 from a read of every `Admin*Servlet`, the admin shell, and the management pages outside `/admin`.

## 1. How the admin area is built today

- **Shell:** every admin page calls `AdminShellRenderer`. It draws the AIRA header, a dark context row (**Platform | People | Content | Topic Spaces | Account**, from `AdminSection`), and a right-rail menu for the active section (`AdminSectionNavRenderer`).
- **About 40 admin pages**, in 4 sections:

| Section | Menu items |
|---|---|
| Platform | Admin Home, Hub Settings, App Registry, App Login Statistics, QR Generator |
| People | Registered Users, Admins, Emails, Email Preview, Workspaces |
| Content | IG Topics, Communication Bundle Templates |
| Topic Spaces | **Structure:** Topic Spaces, Neighborhoods, Stages, Advancement Paths, Topic Boards. **Topics & Campaigns:** ES Topics, Campaigns, ES Topic Import, Supporters, Guide Registrations, Artifact Storage Test. **Meetings:** Meeting Series, Meeting Polls, Meeting Surveys. **Feedback & Sync:** Surveys, Review Results, Registrations Display, Dandelion Sync |

- **Management outside `/admin`:**
  - The topic "Manage This Topic" rail (`/es/topic-manage/*`, `/es/topic-edit`, `/es/topic-guide*`, resources, starter packets).
  - Initiatives, with Small Groups, Checklist and checklist templates (`/es/initiatives/*`).
  - `/es/meeting-communications`, `/es/agenda/confluence` and `/workspace?mode=admin-enrollments`.

## 2. What's wrong

### A. There is no "inside a Topic Space"

This is the core problem you described.

1. **Topic Spaces takes two clicks.** The header's "Topic Spaces" opens `/admin/es`, which shows only two counts and the sentence "use the menu on the right". You then click "Topic Spaces" again in the rail (`AdminEsServlet.java`).
2. **The chosen space isn't remembered.** No admin page stores it in the session. It travels only as a link parameter, and that parameter has two names: `esTopicSpaceId` on the structure pages and `space` on topics. Clicking any rail item drops it, so Neighborhoods, Stages, Paths and Topics each open on an empty "pick a space" dropdown.
3. **Several lists ignore the space.** Topic Boards, Meeting Series, Meeting Polls (a dropdown of every meeting, shown as "name (id=N)"), Meeting Surveys, Guide Registrations and Campaigns are all global lists. The data can be filtered by space: every one of them reaches a space directly or through its topic.
4. **The space detail page is only half a hub.** It links to Neighborhoods, Stages, Paths, Topics and Dandelion Sync. It doesn't link to Boards, Meetings, Polls, Campaigns, Guides or Import. Space-level settings are spread around: the "concept descriptions" for stages and paths are edited on the Stages and Paths pages, not on the space.
5. **Space admins have nowhere to go.** Topic Space members with the ADMIN role can create and edit topics, but everything about the space itself (members, settings, structure) is global-admin only.

### B. The sections are mis-sorted

6. **Admin Home** is filed under Platform, but all it shows is a "Quick Campaign Access" list, which is Topic Spaces content. There is no overview of the admin area.
7. **People** holds Emails, Email Preview and Workspaces. The first two are messaging tools. Hub Settings, which has the email on/off switch and SMTP, is under Platform.
8. **Content** contains only the legacy IG Topics and Bundle Templates, and the Content link opens IG Topics. "IG Topics" and "ES Topics" are two different topic models with nearly the same name.
9. **Templates are split up.** Checklist templates live at `/es/initiatives/templates`, while Communication Bundle Templates live under `/admin/content`.

### C. Dead ends, duplicates and leftovers

10. **Broken today:**
    - The rail's **Workspaces** item shows "workspaceId is required." (`AdminWorkspaceServlet.java:69`).
    - Recipient links in the **email log** go to `/admin/users/{id}`, which isn't mapped (`AdminEmailLogServlet.java:104`). The working page is `/admin/users/detail?userId=`.
11. **Menu items that bounce:**
    - "Review Results" sends you back to Campaigns when no campaign is given.
    - "Registrations Display" opens a page with its own shell and no menu; its back link says "Back to Emerging Standards".
    - Survey Results isn't in the menu.
12. **A debug page in the production menu:** "Artifact Storage Test" sits under Topics & Campaigns.
13. **Things done in two places:**
    - Meeting series can be created from Add Topic and from Meetings.
    - Survey assignments appear on both the Meetings page and the Meeting Surveys page.
    - Supporters can be managed at `/admin/es/supporters` and on the topic.
    - Guides can be managed at `/admin/es/guides` and on the topic.
    - Topics can be created from `/admin/es/topics` and `/es/topics/new`.
    - Hub Settings is mapped at both `/admin/settings` and `/settings`.
14. **ES topic admin is half there.** The admin page lists and creates topics, but editing moved to `/es/topic-edit`. The admin list links to the public topic page, and saving a new topic lands you there too.
15. **Words don't match:**
    - The topic page asks for a "Workspace (required)", which is a Topic Space, and clashes with People → Workspaces.
    - Back links say "Emerging Standards".
    - Campaign Create says "Select Project" where it means a topic.
    - The URL `/admin/es-topic-import` breaks the `/admin/es/...` pattern.
16. **The topic-management pages are inconsistent:**
    - The Manage rail shows only on the topic detail and manage pages, not on edit, guide, resources or starter packets.
    - The guide pages have no context row.
    - Review Rounds isn't in the rail.
    - The admin-only poll link drops you into the admin shell.
17. **Admins lose the Account link.** For admins, the header's "Account" link becomes "Admin".

## 3. Proposed structure

### 3.1 Top level

Change the admin context row to five sections:

**Overview · Topic Spaces · People · Messaging · Platform**

| Section | Holds |
|---|---|
| **Overview** (`/admin`) | A real admin home: a card per area with counts and "needs attention" items (draft campaigns, failed email sends, syncs with errors, open review rounds), plus recent spaces. |
| **Topic Spaces** (`/admin/spaces`) | Goes **straight to the space list**, grouped by space group (see 3.4). Clicking a space drills in (3.2). There is also a small "Across all spaces" group for things that really are global (3.3). |
| **People** | Registered Users, User detail/edit, Admins, and Space roles (a read-only list of who is an ADMIN or MEMBER of which space). |
| **Messaging** | Email log, Email Preview, Communication Bundle Templates, and Meeting Communications (moved in from `/es/meeting-communications`). |
| **Platform** | Hub Settings (one URL), App Registry, App Login Statistics, QR Generator, Diagnostics (Artifact Storage Test), and Legacy (IG Topics + Workspaces, until we decide to retire them). |

The header's "Admin" link stays. Admins also get "Account" back in the header's user menu.

### 3.2 Inside a Topic Space (the main change)

URL: `/admin/spaces/{spaceCode}/{tab}`. The space is in the path, so every link, redirect and rail item keeps it, and there is never a "pick a space" dropdown. The page shows a breadcrumb, **Admin › Topic Spaces › Emerging Standards › Neighborhoods**, plus a space switcher in the header of the drill-in.

Right-rail menu while inside a space:

| Group | Tabs | Source today |
|---|---|---|
| — | **Overview**: name, visibility, description, counts, recent activity, "Open public view" | space detail page |
| — | **Settings**: core fields plus the stage and path concept descriptions, moved here | space edit, Stages/Paths pages |
| — | **Members & Roles** | space detail members table |
| Structure | Neighborhoods, Stages, Advancement Paths, Topic Boards | the four structure servlets, now scoped |
| Topics | Topics (list with admin *and* public links, filters by neighborhood, stage and path), Add Topic, Import | `/admin/es/topics`, `/admin/es-topic-import` |
| Meetings | Meeting Series, Polls, Survey assignments | the three meeting pages, filtered through the host topic |
| Reviews | Campaigns that touch this space, Review Results, Registrations Display | campaign pages, filtered |
| Guides | Topic References registered on this space's topics | `/admin/es/guides`, filtered |
| Integrations | Dandelion Sync | `/admin/es/dandelion-sync?esTopicSpaceId=` |
| — | Report (printable) | space `mode=report` |

Rules that follow from this:

- **A form inside a space never asks for the space.** Remove the second space dropdown on Add Topic, on the structure edit forms and on Import. Moving an item to another space becomes an explicit "Move to space…" action, if we keep it at all.
- **Every list inside a space is filtered to that space.**
- **Topic rows link to the topic's Manage pages** (`/es/topic-manage/...`). Topic editing stays where it lives now; the admin side doesn't duplicate it.
- **Space ADMIN members can open their own spaces.** Global admins see every space; a space ADMIN sees only theirs, with Settings and Members read-only, or editable if you prefer (open question Q2). This gives the role a home without making those people global admins.

### 3.3 Things that stay global ("Across all spaces")

- **Supporters:** a global organization list. Per-topic assignment stays on the topic.
- **Survey library:** survey definitions and questions. Assigning a survey to a meeting happens inside the space.
- ~~Campaigns~~: decided per space (see 5.1); not global.
- **All topics:** a cross-space topic search for admins.

### 3.4 Space groups and topic types (Topic Map note)

- **Space groups.** Add an admin-editable `space_group` lookup table (name and order) and link each topic space to a group. Seed it from the Topic Map note as a starting point only: About AIRA, Direction, Running, Growing, Community & Partners, Programs & Services, Engagements. Many more spaces are coming (see 5.4).
  - The admin space list groups by it.
  - The public space picker on `/welcome` shows them as a card map (done 2026-12-22). `/es/topics` without a space goes there.
  - It is the data the Topic Map needs when it moves into InteropHub.
  - Nothing like this exists yet.
- **Topic types: removed (Nathan, 2026-12-18).** `es_topic.topic_type` was free text from the early Emerging Standards topic list. Other spaces reused it inconsistently, and nothing used it beyond a display chip. Rather than make it a managed list, it was dropped with its values. What a Topic Reference holds is set by its Topic Reference type (`referenceType` in `guide.json`), which is a separate concept in the Topic Reference kit. `policy_status` stays for now.

## 4. Phased plan

Each phase ships on its own and leaves the admin area usable. Database changes go through `db/unapplied_updates.sql` per `docs/database-release-practice.md`.

**Phase 0: quick fixes (code only, about half a day)**
- Workspaces menu item: make it a list page, or remove it from the menu.
- Fix the email-log recipient links to use `/admin/users/detail?userId=`.
- Move Artifact Storage Test under Platform → Diagnostics.
- Drop "Review Results" from the menu; it is reached from a campaign. Add Survey Results as a link from survey assignments.
- Make the header's "Topic Spaces" open the space list directly, ending the double click.
- Fix the wording: "Workspace (required)" → "Topic Space", "Select Project" → "Source topic", and "Back to Emerging Standards" back links.

**Phase 1: the space drill-in shell**
- Add `/admin/spaces` (grouped list, no grouping until Phase 3) and `/admin/spaces/{code}` (Overview, Settings, Members & Roles, Report) with the space rail and breadcrumb.
- Old URLs redirect to the new ones.

**Phase 2: move the space-scoped pages inside**
- Structure (four pages; worth merging the three near-identical neighborhood/stage/path servlets into one shared renderer while doing it), Topics + Import, Meetings + Polls + Survey assignments, Guides, Dandelion Sync, and filtered Campaigns.
- Remove the duplicate entry points:
  - meeting-series creation on Add Topic, or keep it there only;
  - the survey-assignment section on the Meetings page.
- Retire the old `/admin/es/*` rail.

**Phase 3: top-level re-sort and space groups (database change)**
- New context row: Overview · Topic Spaces · People · Messaging · Platform.
- Real Overview dashboard.
- `space_group` table and column; group the space list.

**Phase 4: delegated space admin and topic types**
- Let space ADMIN members into their own spaces' drill-in.
- ~~Managed topic-type list.~~ Topic types removed instead (see 3.4).
- Make the "Manage This Topic" rail appear on every topic-management page, including edit, guides, resources, starter packets and review rounds.

**Later / decide separately**
- ~~Retire the legacy IG Topics and Workspaces, or keep them under Platform → Legacy.~~ Retired 2026-12-17.
- ~~Move checklist templates next to Communication Bundle Templates.~~ Done 2026-12-22.
- Leftovers noted in Progress: ~~stage/path meaning text still edited on the Stages/Paths pages, not Settings (3.2)~~ (done 2026-12-22); no space switcher in the drill-in (3.2); ~~the public space picker and `/es/topics` don't use space groups yet (3.4)~~ (done 2026-12-22); outside admin the header shows "Admin" instead of "Account" for admins (needs an aira-web header change).

## 5. Decisions (Nathan, 2026-12-16)

1. **Campaigns belong to one Topic Space.** Campaigns have been used only once, so assume this for now. In Phase 2, add `es_topic_space_id` to campaigns, set it from the existing campaign's topics, and move Campaigns, Review Results and Registrations Display fully inside the space. This replaces the "Across all spaces" Campaigns entry in 3.3.
2. **Space admins get their own space page.** This is confirmed for Phase 4.
   - Space ADMIN members open `/admin/spaces/{code}` for their own spaces only.
   - Settled 2026-12-18: they edit Settings (not Active or visibility, which stay with InteropHub admins) and the Members list, including making other members ADMIN.
3. **Retire IG Topics and Workspaces.** Before removing anything, check what still uses `IgTopic` and `ConnectWorkspace` outside admin (for example the `/workspace` pages). This is a separate step after Phase 2; in Phase 0, only remove the broken Workspaces menu item.
4. **Space groups are not a fixed list.** Many more Topic Spaces are coming. So:
   - Groups must be **admin-editable** (a `space_group` table with name and order), not an enum.
   - The space list must work with many spaces: grouped, with a search filter.
   - Seed the groups from the Topic Map note as a starting point only.
5. **How the work runs.** The plan is done in steps, one Dandelion action at a time:
   - An agent session does one step.
   - Nathan reviews the result.
   - The step's close-out updates this plan (the "Progress" section below) and schedules the next step, usually the same day.
   - Only one step's action is open at a time.

## 6. Progress

| Step | Status | Notes |
|---|---|---|
| Plan written and reviewed | done 2026-12-16 | action 798408 |
| Phase 0: quick fixes | done 2026-12-17 | action 799546, commit 9e373ca. Survey Results was already linked from survey assignments; `/admin/es` now redirects to the space list; the `/admin/workspaces` page stays (IG Topics links to it) until the retire step. |
| Phase 1: space drill-in shell | done 2026-12-17 | action 799593, commit bc2267d. `/admin/spaces` (list with search filter, `js/table-filter.js`) and `/admin/spaces/{code}` with Overview, Settings, Members & Roles, Report, space rail and breadcrumb; `/admin/spaces/new` creates (code "new" reserved). Old `/admin/es` and `/admin/es/topic-spaces` URLs redirect. Overview links to the old Topics/Neighborhoods/Stages/Paths/Dandelion Sync pages until Phase 2. Breadcrumb uses `aira-meta` (no shared breadcrumb component yet). Space switcher not built. |
| Phase 2, part 1: structure, topics, import, Dandelion Sync inside the space | done 2026-12-17 | action 799596, commit 51c0d9e. `/admin/spaces/{code}/` neighborhoods, stages, paths (one shared renderer: `AdminSpaceStructurePages` + `SpaceStructureKind`), boards, topics (filters by neighborhood, stage, path, status; Manage/Edit/Public links), add-topic, import, dandelion-sync. Old URLs redirect via `AdminEsLegacyRedirectServlet`; `/admin/es/dandelion-sync` keeps the cross-space status list. Those items left the old `/admin/es` rail. Stage/path meaning text still edited on the Stages/Paths pages (not yet moved to Settings). Add Topic now lands on the space's Topics list. |
| Phase 2, part 2: meetings, polls, survey assignments, campaigns per space, guides, old rail retired | done 2026-12-17 | action 799600, commit 2250bce. `/admin/spaces/{code}/` meetings (list, new, `{id}`), polls (`?series=` filter, `{id}`), survey-assignments (`new`, `{id}`, `{id}/results`), campaigns (`new`, `{code}`, `{code}/edit`, `{code}/results`, `{code}/display`) and guides (status of guides on the space's topics). DB: `es_campaign.es_topic_space_id` NOT NULL + FK, set from each campaign's topics (both existing campaigns -> Emerging Standards), in `db/unapplied_updates.sql`. Import lists and creates campaigns only in its space. Decision (Nathan): meeting series start from the Meeting Series tab or the topic's edit page; Add Topic's series block removed. Old `/admin/es` meeting/poll/survey/campaign/review-results/registrations URLs redirect into the space; Topic Spaces menu keeps only "Across all spaces" (Supporters, Survey Library, Guide Prefixes and Status, Dandelion Sync). Guides tab shows active guides only; inactive registrations and URL prefixes stay on `/admin/es/guides`. Stage/path meaning text still on Stages/Paths pages. |
| Retire IG Topics + Workspaces | done 2026-12-17 | action 799604, commit 9e060f2. Nothing outside the feature used it and all nine tables (`ig_topic`, `connect_workspace`, `workspace_*`) were empty in production. Removed 5 servlets, 9 models and DAOs; Content menu keeps only Communication Bundle Templates (Content opens it). `/admin/topics` and `/admin/workspaces` redirect to `/admin/spaces`; `/workspace` pages return 404. DB in `db/unapplied_updates.sql`: tables dropped, `legal_term_acceptance.workspace_id` dropped (unique key now term + user), workspace-only terms 4 and 5 retired (kept). `WORKSPACE` enum values left in `legal_term`/`admin_note`. |
| Phase 3, part 1: top-level re-sort | done 2026-12-17 | action 799609, commit 35fe15a. Context row is Overview · Topic Spaces · People · Messaging · Platform (Content removed). Overview (`/admin`) is the old Admin Home until part 2. People: Registered Users, Admins. Messaging (opens `/admin/emails`): Email Log, Email Preview, Communication Bundle Templates, Meeting Communications (now in the Messaging menu, URL unchanged at `/es/meeting-communications`). Platform (opens `/admin/settings`): Hub Settings, App Registry, App Login Statistics, QR Generator, Diagnostics. No URLs moved; no DB changes. The Account link was already in the admin context row; outside admin the header still says "Admin" for admins (showing both needs an aira-web header change). Phase 3 split agreed with Nathan: part 1 re-sort, part 2 Overview dashboard (+ People > Space roles), part 3 space groups (DB). |
| Phase 3, part 2: real Overview dashboard, People > Space roles | done 2026-12-17 | action 799610, commit 43ff971. `/admin` is a dashboard (`AdminDashboardDao` native-SQL reads): Needs attention (draft campaigns; Dandelion sync items FAILED or PENDING over 1 hour, per space; meeting communications FAILED or DRAFT/SCHEDULED past send time; sign-in emails `SMTP_SEND_FAILED` in 7 days; calendar invites FAILED for upcoming meetings; review rounds OPEN or PAST_DUE), a card per area (Topic Spaces, People, Messaging, Platform) with linked `aira-stat` counts in `aira-card-grid`, and the 5 most recently updated spaces. Quick Campaign Access removed. `email_send_log` records only sent mail, so "failed email sends" uses those three failure sources. People > Space Roles (`/admin/space-roles`, `?role=ADMIN|MEMBER`, text filter): read-only active memberships. Shared aira-web classes only; no DB or URL changes. |
| Phase 3, part 3: admin-editable `space_group` table, grouped space list (DB) | done 2026-12-18 | action 799615, commit 9d7e80c. Table `es_topic_space_group` (name unique, description, display order) and `es_topic_space.es_topic_space_group_id` (NULL = "No group", FK ON DELETE SET NULL), in `db/unapplied_updates.sql` (rehearsed on a scratch copy of a fresh production restore). Seeded from AIRA Topic Spaces (topic 222) chapter 02: About AIRA, Direction, Running AIRA, Growing AIRA, Community & Partners, Programs & Services, Engagements; spaces mapped from its `spaces.json`, plus (Nathan) `cdc` -> Engagements, `interophub-testing` -> Running AIRA. `/admin/space-groups` (Topic Spaces menu, under "Topic Spaces"): list with space counts, add, edit (rename, order, description), remove via a confirm page (its spaces move to No group). Group dropdown on space Settings and Add Topic Space; group shown on the space Overview. `/admin/spaces` lists spaces under a heading row per group (empty groups hidden, No group last); the search matches group names and `js/table-filter.js` hides headings with no matches (`data-filter-group`). No new CSS. Public space picker and `/es/topics` don't use groups yet. |
| Phase 4, part 1: space ADMINs in their own spaces | done 2026-12-18 | action 799643, commit 6dfa1f5. Split agreed with Nathan: part 1 space ADMINs into Overview/Settings/Members/Report; part 2 open more tabs to space ADMINs; part 3 managed topic types (DB; per space, since each space uses its own type words, e.g. Emerging Standards Exploratory/Capability/Standard, Building Bridges Organization/Country/Initiative); part 4 "Manage This Topic" rail on every topic-management page. Decision 5.2 settled (Nathan): space ADMINs edit Settings except Active and visibility (InteropHub admins only), and manage members including making ADMINs; a space ADMIN removing themselves is allowed (an InteropHub admin restores them). `/admin/spaces` lists only their spaces; other tabs, other spaces, `/admin/spaces/new`, Space Groups and global admin pages are Access Denied (`AdminSpacesServlet.SPACE_ADMIN_TABS`, `mayOpen`). Their header row is Topic Spaces + Account (`InteropAiraPageFactory.spaceAdminContext`); breadcrumb starts at Topic Spaces. Public topics page has an "Admin this space" button for the space's admins. Code only, no DB change. |
| Phase 4, part 2: open more tabs to space ADMINs (Structure, Topics, Add Topic, Meetings, Polls, Survey assignments) | done 2026-12-18 | action 799649, commit 7b8701e. `SPACE_ADMIN_TABS` now also has Neighborhoods, Stages, Advancement Paths, Topic Boards, Topics, Add Topic, Meeting Series, Polls and Survey Assignments; Import, Campaigns, Guides and Dandelion Sync stay InteropHub-admin only. `AdminSpacePage.globalAdmin` passes the viewer's kind to every tab page, which hides links to admin-only pages for space ADMINs (Import Topics, the attendance `/admin/qr` link, the `/admin/es/surveys` survey library link). Decision (Nathan): a space's ADMINs edit the agendas of that space's meetings (`EsAgendaServlet.isEditor`; the Meeting Admin card's admin-only links stay hidden). Code only, no DB change. |
| Phase 4, part 3: remove topic types (DB) | done 2026-12-18 | action 799650. Planned as a managed topic-type list per space; after looking at what used it, Nathan decided to drop the concept instead: `es_topic.topic_type` was free text from the early Emerging Standards list, reused inconsistently by other spaces, and used only for display. DB: `ALTER TABLE es_topic DROP COLUMN topic_type` in `db/unapplied_updates.sql` (rehearsed on a scratch copy of a fresh production restore; values not kept). Removed from the model, topic list queries, topic page (chip and tag, including the "Capability" default), campaign/review/table-vote/CDC review topic details, admin Edit Topic, space Add Topic, member Create topic, API/MCP (`topicType`, `topicTypesInUse`; an API edit that sends `topicType` is refused as not editable) and import (an old `topicType` key is ignored). `policy_status` stays (Nathan). What a Topic Reference holds is its Topic Reference type (`referenceType` in `guide.json`), a separate concept in the kit, whose `type.json` `topicTypes` field is now stale. |
| Phase 4, part 4: "Manage This Topic" rail on every topic-management page | done 2026-12-21 | action 799657, commit 8c9d084. The rail (`TopicManageNavRenderer`, placed by the new `TopicManageRail`) is on the topic page, the manage views, Edit Topic, Topic Reference, Topic Reference comments, Review rounds (new rail item), Orientation Resources and Starter Packet, with the current page marked (`TopicManagePage`). The other pages show only the Manage card, not Recently Viewed Topics. The three Topic Reference pages got the Topics/Meetings context row; their back links, and Starter Packet's, were dropped (the rail has View Topic Page); Starter Packet uses the standard page header. Decisions (Nathan): space ADMINs see the rail on the topic page and may open Starter Packets for their space's topics (`StarterPacketService.canAccess`); Meeting Polls links straight to `/admin/spaces/{code}/polls?series=` for the space's admins, InteropHub admins included. Orientation Resources now shows to everyone who can open it (was space admins only on the manage pages). Supporters stays InteropHub-admin only. Code only, no DB or CSS change. **Phase 4 done.** |
| Final cleanup: checklist templates to Messaging, stage/path meanings to Settings | done 2026-12-22 | action 799748, commit dfac4ff. Checklist templates moved from `/es/initiatives/templates` to `/admin/checklist-templates` (`AdminChecklistTemplatesServlet`, admin shell): Messaging menu now has a "Templates" group with Communication Bundle Templates and Checklist Templates; old URLs redirect (`EsInitiativeServlet.redirectToAdminTemplates`); the Initiatives and checklist "Templates" buttons point there; InteropHub admins only. Stage and path meaning text is edited on the space's Settings tab (and Add Topic Space) under "What stages and paths mean"; the Stages/Paths tabs show it read-only with an "Edit on Settings" link. Code only, no DB or CSS change. Plan complete; leftovers (space switcher, public picker groups, header Account link via aira-web) left for separate actions. |
| Follow-up: space groups on the public space picker; no default space | done 2026-12-22 | action 799778. `/welcome` shows Topic Spaces as a card map (`TopicSpaceMapRenderer`, aira-web 0.1.20 `aira-map`): a colored region per space group, a card per space the viewer can see, the full description on hover or focus. Empty groups are hidden, spaces with no group come last under "Other", and there are no regions when everything is in one group (signed-out visitors today). Emerging Standards is no longer the default anywhere: `/es/topics` and `/es/meetings` without a space go to that list, and the Initiatives bar links to it until the person has been in a space. New Emerging Standards description in `db/unapplied_updates.sql`. |
