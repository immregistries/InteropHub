# Task: One Way to Pick or Invite a Person

**Status:** Steps 1-3 done 2026-11-30 (Dandelion action 798397). Next: step 4 (initiatives, meeting attendance).
**Needed by:** Topic Reference review rounds (`docs/topic-reference-review-rounds-design.md`, Section 4), and every screen below
**Goal:** Make it quick to pull people into InteropHub. Anywhere a person is added to something, the user picks an existing person in a few keystrokes, or, when the person is not found, enters them and invites them in the same flow, without leaving the page.

## 1. The problem

InteropHub adds people to things on many screens, each in its own way. It is often hard to pick someone who is already in InteropHub, and the fallback for someone who is not differs from screen to screen or does not exist.

| Screen | How it works today | Code |
|---|---|---|
| Topic followers (champion's "manage followers") | Type an email address, name, and organization into a form. No search, so picking a current user means knowing their exact email. Unknown emails get a registration invite. | `EsTopicFollowerManageServlet` (`action=add`), `TopicFollowerManagementService.addManagedFollower` |
| Topic space members (admin) | Type an exact email address. Fails with "No user was found for that email address" when the person has no account. No invite path. | `AdminEsTopicSpaceServlet.handleAddMember` |
| Meeting attendance console | Search-as-you-type over every registered user, JSON endpoint and its own widget. | `EsMeetingAttendanceSearchServlet` (`/es/meeting-attendance/search-people`), `js/meeting-attendance-search.js` |
| Initiative members | Search-as-you-type with ranked sources ("On this initiative", "InteropHub account", "Known by email"). The most complete of the four. | `PeopleSearch`, `PeopleDirectory`, `js/initiative-people-search.js` |
| Review round reviewers (new) | Needs pick-or-invite, plus negative signals and space-access checks. | Review rounds design, Section 4 |

The task should also look for other places that take a person by email or user ID (admin screens, roles, meeting role assignments, communication recipients) and decide which of them adopt the picker.

## 2. What the universal picker does

1. **Quick pick.** One search field. After two characters it searches names, emails, and organizations and shows ranked matches, with the context's own people first ("Already follows this topic", "Member of this space", "On this initiative"), then other InteropHub accounts, then people known only by email (for example from subscriptions or meeting attendance). Keyboard friendly: arrows, Enter, Esc.
2. **Already there.** People already in the target (a current follower, member, or reviewer) are shown but marked and not selectable, so the user does not wonder whether they were missed.
3. **Signals.** A context can attach notes to a match: the review round's negative signals ("Asked not to be included in future review rounds"), "Not in this private topic space", "Account not yet verified".
4. **Fallback: enter and invite.** When nothing matches, or the user chooses "Someone else", the field turns into a short form: email (pre-filled if the search text looks like one), first and last name, organization. Submitting creates or reuses the pending account by normalized email, adds them to the target, and sends the context's invitation email. The existing registration-invite and verify-email paths are reused, not duplicated.
5. **Several at once.** The picker can collect multiple people before submitting, for the reviewer roster and attendance, and can also be used for one person.
6. **Same behavior everywhere.** One server-side search service with a context parameter, one JSON endpoint, one script, and one component. Each screen supplies only its context: which roster comes first, what "already there" means, what signals to show, and what happens on add (follow, join space, mark attended, add reviewer).

## 3. Design points to settle in the task

- **Search service.** Generalize `PeopleSearch` and `PeopleDirectory` (already source-ranked) into a context-driven service, and retire the attendance-specific endpoint. Decide on the context interface, for example `PeopleContext` with `rosterCandidates(query)`, `alreadyIn(userId)`, `signals(userId)`, and `add(person, actor)`.
- **Who can search whom, and what is shown.** Decided (2026-11-25): champions, staff, and admins can search all InteropHub users and see names, emails, and organizations. The projects are mostly public, the private ones involve the same people, and this contact information is already shared to a degree, so it does not warrant a finer model yet. Keep the rule in one place in the service so it can be tightened later.
- **Private topic spaces.** When the target is inside a private topic space and the person is not a member: a non-admin is blocked, with a message to ask a space admin. A space admin or global admin can continue, after confirming "This gives *name* access to the entire *space name* topic space, not just this topic." On confirmation they become a space member (approved), then are added to the target. There are no per-topic permissions.
- **Pending accounts.** Confirm one rule for creating a user from an invited email, so followers, space members, attendees, and reviewers all produce the same kind of pending account and the same sign-in experience.
- **Invitation emails.** Each context has its own wording ("You've been asked to review...", "You've been added to the ... topic space") but shares the sending, throttling, and resend logic that follower invites already have (`lastSentAt` per reason).
- **Shared CSS.** A person picker is a general-purpose component. Before adding CSS for it, read `docs/aira-web/README.md`, check what `aira-web` already provides (the attendance widget uses `.aira-people-search`), and propose any gap upstream instead of styling it locally.

## 4. Steps

1. Inventory every screen that adds a person, with its current mechanism and its permission rule.
2. Write the short design (service, endpoint, component, permissions, private-space confirmation, pending accounts, emails) and agree it.
3. Build the service, endpoint, and component, and adopt them first in the two weakest screens: topic followers and admin topic space members.
4. Move initiatives and meeting attendance onto it, keeping their current behavior.
5. Use it for review round reviewers.

Steps 1 to 3 should be done before the review round champion UI (workstream 2 in the review rounds design), so that the reviewer picker is built on it rather than as a fifth variant.

## 5. Inventory (step 1, 2026-11-30)

Every screen that adds a person to something. "Adopt" is when it moves onto the picker.

| # | Screen | Today | Who may do it | Adopt |
|---|---|---|---|---|
| 1 | Topic followers (`EsTopicManageServlet.renderAddFollowerForm` → `EsTopicFollowerManageServlet` `action=add`) | Free-text email, name, org, reason, "notify" box. Unknown email: subscription row only, no `User`. | App admin, space admin, champion/support for the topic (`TopicSpaceAccessService.canEditTopic`) | Step 3 |
| 2 | Topic space members (`AdminEsTopicSpaceServlet.handleAddMember`) | Exact email + role. Fails if there is no `User`. No email sent. | App admin | Step 3 |
| 3 | Initiative members / participants (`InitiativePageRenderer` + `PeopleDirectory`, `js/initiative-people-search.js`; "People to bring in" Add buttons in `SmallGroupPageRenderer`) | Ranked search, "Add new" falls back to name + email | Initiative managers | Step 4 |
| 4 | Initiative managers (`InitiativePageRenderer` "add-manager") | Exact email of an existing account | Initiative owner | Step 4 (accounts only, no invite) |
| 5 | Meeting attendance console (`EsMeetingAttendanceConsoleServlet`, `EsMeetingAttendanceSearchServlet`, `js/meeting-attendance-search.js`) | Search over all users, flags expected/checked-in; walk-in form with optional email | Meeting controllers (`MeetingAuthorizationService.canControlMeeting`) | Step 4 |
| 6 | Agenda item presenters (`EsAgendaServlet` `addPresenter`) | `<datalist>` over all users, plus a separate "add by name & email" form | Agenda editors | Later (after step 4) |
| 7 | Meeting chair / scribe (`EsAgendaServlet` `updateMeetingRoles`) | `<select>` of every user (`findAllOrderByName`) | Agenda editors | Later; the select grows with every new user |
| 8 | Live meeting role assignment (`EsMeetingWorkspaceServlet` `assignRole`) | `<select>` of every user | Live-role assigners | Later, same reason as 7 |
| 9 | Review round reviewers | New | Round author (champion/staff/admin) | Step 5 |
| — | Checklist assignee (`ChecklistPageRenderer`), workspace system contacts (`WorkspaceSystemServlet`), app admins (`AdminAdminsServlet`) | Short bounded selects, or an admin-only search that already works | — | Keep as is |

Not in scope: self-service forms (sign-in, registration, meeting registration, unsubscribe, campaign registration) and the admin email-log filter.

Two findings that shape the design:

- **Only one place creates accounts**, `AuthService.registerUser` (status ACTIVE, `emailVerified=false`). Attendance and the registration page use it; followers do not create a `User` at all. Accounts created by attendance never accept the registration legal terms, because sign-in skips the profile/terms form once a `User` exists.
- **Private spaces are not checked when adding followers.** A champion can add anyone as a follower of a topic in a private space today.

## 6. Design (step 2, proposed 2026-11-30)

### Server side

- **`PersonPickerContext`** (interface, one implementation per screen): `key()` (`topic-followers`, `space-members`, later `initiative-members`, `meeting-attendance`, `review-reviewers`); `canUse(actor, targetId)`; `rosterLabel()` ("Follows this topic", "Member of this space"); `roster(targetId, needle)` returning candidates; `alreadyIn(targetId, person)` returning a label or null; `signals(targetId, person, actor)`; `privateSpaceId(targetId)` (null when the target is not in a private space); `add(targetId, person, actor, options)`.
- **`PersonDirectory`** (generalizes `PeopleDirectory`): searches the global sources once (accounts via `UserDao.searchUsers`, people known by email from subscriptions and meeting registrants), adds the context's roster, and ranks with `PeopleSearch.rank` (roster, then accounts, then known by email; deduped by normalized email). `PeopleSearch.Source.ROSTER` takes its label from the context. `PeopleDirectory` stays as is until step 4, when it becomes the initiative context.
- **Who can search whom: `PersonVisibility.canSearchAll(actor)`**, the one place the rule lives: app admin, any space admin, or champion/support on any topic. Everyone allowed to use either step-3 screen already qualifies.
- **Endpoint: `GET /people/picker?context=…&targetId=…&q=…`** returns `{ok, results:[{source, sourceLabel, userId, email, name, firstName, lastName, organization, alreadyIn, signals:[], spaceAccess}]}`, where `spaceAccess` is `MEMBER`, `CONFIRM` (not a member; this actor may grant it) or `BLOCKED` (not a member; this actor may not). It returns 403 unless `context.canUse(actor, targetId)`. Adding stays on each screen's own POST, so redirects, messages and options (role, reason, notify) stay where they are.
- **`PersonPickerService.add(context, targetId, people, actor, confirmSpaceAccess)`** is shared by the screens' POST handlers. For each person: resolve or create the pending account; apply the private-space rule; call `context.add`; collect a per-person result ("added", "already there", "blocked") for the page message.
- **Pending accounts: `PendingAccountService.findOrCreate(email, first, last, org)`**: reuse the non-deleted `User` with that normalized email, otherwise `AuthService.registerUser`. Every context uses it, so followers, members, attendees and reviewers all get the same kind of account. *(Decision needed, see below.)*
- **Private spaces.** When `privateSpaceId` is set and the person is not an active member: a non-admin's result is `BLOCKED`, shown but not selectable, with "Not in this private topic space; ask a space admin". A space admin or app admin sees `CONFIRM`; choosing them shows "This gives *name* access to the entire *space* topic space, not just this topic," and the form must carry `confirmSpaceAccess=1`. The server checks again and adds an ACTIVE `MANUAL` space membership before calling `context.add`. A new invited person in a private space follows the same rule.
- **Emails: `PersonInviteMailer`**, built from the follower code: checks the general unsubscribe, sends, writes `EmailSendLog` with the context's reason code, and keeps the `lastSentAt` cooldown. Followers keep their current "added as a follower" email. Space members get a new `TOPIC_SPACE_MEMBER_ADDED` email ("You've been added to the *space* topic space", with a sign-in link), sent when "Notify them" is checked (on by default).

### Component

- **`PersonPickerRenderer.render(out, config)`** writes the markup and **`js/person-picker.js`** drives it. Config: context, targetId, search URL, single or multiple, input name prefix.
- Markup uses only what `aira-web` 0.1.17 already ships: `aira-search-input`, `aira-search-popover`, `aira-search-listbox`, `aira-search-option` (with `__title` and `__meta`), `aira-search-option--action` for "Someone else…", `aira-search-group__label` for source headings, `aira-chip-list` / `aira-chip` for the people chosen so far, and `aira-dialog-search` when inside a dialog.
- Keyboard: combobox with `aria-activedescendant`; Up/Down move, Enter picks, Esc closes; Backspace on an empty field removes the last chip.
- Already-there and blocked rows render with `aria-disabled="true"` and their label. `aira.css` has no disabled state for `aira-search-option`, so I'll propose `.aira-search-option[aria-disabled="true"]` in `aira-css-proposed-changes.md` and carry a small, marked temporary rule locally until it ships.
- Each chosen person becomes a hidden group of inputs (`person.N.userId`, `.email`, `.firstName`, `.lastName`, `.organization`, `.spaceConfirm`), parsed by one helper, `PersonPickerInput.parse(request)`.
- "Someone else…", or no match, opens the inline form: email (filled in when the query looks like an email), first name, last name, organization.

### Adoption in step 3

- **Followers:** the "+ Add a follower" form becomes the picker (multiple), keeping the reason field and the "notify" box. Already-following people show "Follows this topic".
- **Space members:** the "Add Member" form becomes the picker (multiple), plus the role select and "Notify them". People without an account are invited instead of getting "No user was found".
- **Tests:** unit tests for ranking with a context roster, the visibility rule, the private-space decision (`MEMBER` / `CONFIRM` / `BLOCKED`), the pending-account rule and input parsing. Then a local run of both screens.
- Not in step 3: retiring the attendance endpoint and moving initiatives (step 4).

### Decisions (agreed with Nathan 2026-11-30)

1. **Pending accounts for followers.** Today an unknown follower is only a subscription row (status "Not registered"; the invite is a registration invite). With one rule, adding them creates an unverified `User`, so they show as "Unverified" and the invite becomes the verify-email magic link. **Agreed: yes, one rule.**
2. **Legal terms for pending accounts.** People whose account was created for them (attendance today, the picker next) never see the registration terms. **Agreed: separate task, `docs/tasks/pending-account-legal-terms.md`.**
3. **Private-space check for followers.** This tightens today's behavior: champions in private spaces can no longer add non-members as followers. **Agreed: yes; private spaces need special consideration before anyone is added.**

## 7. Step 3 as built (2026-11-30)

- `service/PersonPicker` (pure rules, unit tested in `PersonPickerTest`), `PersonPickerContext`, `PersonPickerContexts`, `PersonDirectory`, `PersonPickerService`, `PersonInviteMailer`, `TopicFollowerPickerContext`, `TopicSpaceMemberPickerContext`.
- `servlet/PersonPickerSearchServlet` at `/people/picker`, `servlet/PersonPickerRenderer`, `webapp/js/person-picker.js`. Disabled matches use the shared `aira-search-option[aria-disabled="true"]` style from aira-web 0.1.18 (the temporary local `css/person-picker.css` was removed).
- Followers (`EsTopicManageServlet`, `EsTopicFollowerManageServlet`) and admin space members (`AdminEsTopicSpaceServlet`) use it. `AdminShellRenderer.render` gained an overload for a page stylesheet and script.
- Differences from Section 6: the context has no `add` method; each screen's POST handler calls `PersonPickerService.prepare` and then does its own add for each READY person. Follower emails still go through `TopicFollowerManagementService`; only the new space-member email uses `PersonInviteMailer`. Step 4 can move follower emails onto it.
- Search now matches every word of the query ("jenn jub"), which the attendance and initiative searches don't.
- The "added as a follower" email now includes the finish-registering link for unverified accounts too, since invited followers now get a pending account.
- Verified locally: admin and non-admin (support) on a private-space topic, forged confirm rejected, no account created for blocked people, space-member add with pending account and email log entry, keyboard flow in the browser.
