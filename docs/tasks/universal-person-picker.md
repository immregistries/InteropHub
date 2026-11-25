# Task: One Way to Pick or Invite a Person

**Status:** Proposed task, not yet scheduled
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
