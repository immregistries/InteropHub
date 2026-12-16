# Small Group Self-Service: Design Addendum

**Status:** Approved without changes at the 14 December 2026 afternoon meeting. The email template work (piece 0) is under way: wave 1 is built. Piece 1, the Small Group Topic Reference type, is built (15 December 2026). The rest isn't built yet. Work goes ahead one Dandelion action at a time, in the order in Section 12.
**Adds to:** `InteropHub_Initiatives_Design.md` (Phases 1–3 built; Phase 4 not built), `../topic-reference-review-rounds-design.md` (released in 0.13.0) and `../tasks/topic-reference-private-hosting.md`.
**Sources:** the 3 December 2026 meeting with Melissa, Sabrina and Nick, and Nathan's follow-up decisions on 14 December 2026 (Dandelion action 798807).
**Pilots:** the Pfizer Risk-Based Forecasting proof of concept (primary topic #141) and the Indiana School Immunization Interoperability Project (primary topic #77). Indiana goes first: its first Small Group meets for the first time on Tuesday, 12 January 2027 (the full schedule is in Section 13). Risk-Based Forecasting follows; its dates aren't set yet.

## 1. Purpose

Today, AIRA staff recruit people into a Small Group by hand. Sabrina sends emails, chases answers, and sends and tracks meeting invites, while the project tracking lives in Smartsheet. InteropHub already holds the initiative, its roster and its Small Groups, but nobody uses them yet, because they save staff no work.

The goal is that **after staff market a Small Group, everything else is self-service**:

- Anyone who follows the right topics, or who is handed a link, can say what they want to do and change their mind later.
- People who commit to the group say which meetings they can attend, get their meeting invites and see their first assignments, without anyone sending them.
- Staff can see at a glance who has been contacted, who has answered, and what each person chose. They chase only the gaps.
- The work group's plan, decisions and meeting record live in one Topic Reference written for the group, which stays readable for years.

### 1.1 The principle behind the Group level

A Small Group is **focused and asks everyone to commit their time and be present**. It works because the same people are in the room each time. Someone who can't attend most of the meetings, or who joins partway through, slows the group down: the others re-cover ground that was already settled. Missing one meeting is fine. Missing more than that means the person is better placed as a **Reviewer**, where their expertise still counts and nobody has to wait for them. The design below is built to steer people to the right level honestly and early, not to police them.

## 2. Decision Summary

1. **A new Small Group type of Topic Reference.** Each Small Group gets a Topic Reference written from a standard Small Group template, on its own public topic in the Emerging Standards Topic Space. The Topic Reference itself is **private to the group**: Group and Reviewer participants, the initiative's managers and the topic's team. It is kept current while the group runs and frozen when the group closes, then kept as the record (Section 3).
2. **The kickoff is a review round on the group's plan.** It orients participants, holds their first homework as review questions, and informs next steps. Reviewers who join late start the current round right away (Section 6).
3. **Three participation levels:** **Group** (commits to attend the cycle's meetings), **Reviewer** (doesn't attend, but reviews the outputs), and **Following** (stays informed, answer left open). **Declined** is kept for someone who actively says no (Section 4).
4. **A three-step self-service flow**: *say what you want*, *say which meetings you can attend and get the invites*, *see your assignments*. It can be done at any time, in pieces, resumed and changed. A Group member who can't attend more than one meeting is offered the Reviewer level (Section 5).
5. **Group registration closes at a date and time the Small Group sets.** Nothing closes by default. After that time only the Group option goes away: people who still want to be in the Group are told to contact the organizer, and anyone can still sign up as a Reviewer until the Small Group is finished (Section 5.4).
6. **Agreeing to a level is agreeing to review.** Group and Reviewer people are added to review rounds already confirmed. They are not asked again, and they can still step out of any round (Section 6).
7. **"Everyone who is a reviewer" is one choice when setting up a round.** A round can draw on a Small Group's Group people, its Reviewers, or both, and people who join later are added automatically (Section 6).
8. **Calendar invites are a general meeting feature, not a Small Group one.** Each meeting's calendar is either **managed outside InteropHub** (how all meetings work today, and the default) or **managed by InteropHub**, never both. Existing meetings and series are unchanged. InteropHub-managed meetings send each person their own invite, track what was sent, and send updates and cancellations. Every meeting page offers an "Add to my calendar" download (Section 7).
9. **For Small Groups, only Group participants get meeting invites,** and only for the meetings they said they can attend (Sections 5.3 and 7.5). For now, invites come from `informatics-noreply@immregistries.org`, today's sender. `meetings@immregistries.org` may replace it later (Section 7.6).
9a. **The viewer's time zone is visible on every meeting page and can be changed in place.** The change is saved to their profile, and the meetings are relisted in the new time zone (Section 7A).
10. **An invitation campaign with a coverage view**, so staff know everyone has been reached and what they chose (Section 8).
11. **A separate task makes InteropHub's emails look better overall,** with one template and a coherent strategy. The emails in this design are written to that template once it exists (Section 11).
12. **Deferred:** the Small Group chat, a separate pre-meeting checklist, reading invite replies, and the request for mailbox access. Each can be added just in time if it turns out to be needed (Section 10).

## 3. The Small Group Topic Reference

### 3.1 A topic for each Small Group

Each Small Group gets its **own topic** in the Emerging Standards Topic Space, for example "Risk-Based Forecasting: Cycle 1 Work Group." It becomes the Small Group's topic, separate from the initiative's primary topic (#141 for Risk-Based Forecasting, #77 for Indiana). The existing design already allows this: a Small Group has exactly one topic, which may or may not be the primary topic.

- **The topic is public.** Anyone can see that the group exists, what it is for, when it meets, and how to take part. It is the natural landing place for the invitation (Section 5).
- The group topic is **related to** the primary topic and to the lasting topics the group works on (through `es_topic_relationship`). The group's meeting agendas bring those topics in as usual.
- The group's deliverables end up in the lasting topics' Topic References. The group's own Topic Reference points to them.
- When the Small Group closes, its topic stays public and its Topic Reference stays readable to the same people. Neither is edited any more, but both are kept as the record of the cycle. Looking back at a record like this, even years later, has proved valuable.

The group's meeting series sits on the group topic, so the series, its registrations and the "People to bring in" list all work as built in Phase 3.

### 3.2 A new Topic Reference type

This is the main new concept on the content side: a **Small Group** type of Topic Reference, with standard sections a work group always needs. The type is a starter template in `content-publishing-templates` plus a marker that InteropHub can read (in `guide.json`), so InteropHub knows the guide is a Small Group guide and can link it to the Small Group.

Proposed standard sections:

| Section | Contents | When it's filled in |
|---|---|---|
| **About this work group** | Why the group exists, the initiative it belongs to, the cycle dates and working day, and the commitment asked of Group members | Before recruiting |
| **Scope** | What is in and out of scope, and the question the group is answering | Before recruiting; refined in the kickoff round |
| **Planned deliverables** | What the group intends to produce (guidance, tests, software) and where each will live | Before recruiting |
| **How the work is divided** | Teams or sub-groups, who leads each, and what each owns | After the kickoff round |
| **Participants and roles** | The Group and Reviewer participants, with names, organizations and roles. Generated from the Small Group in InteropHub, not typed by hand. | Throughout |
| **Starting information and open questions** | What the group already knows, the questions it starts with, and answers as they come in | Kickoff, then throughout |
| **Resources** | Links: Smartsheet plan, prior work, specifications, test tools, the lasting topics | Throughout |
| **Meeting record** | One short entry per meeting: decisions, assignments, and a link to the meeting's notes in InteropHub | Throughout |
| **Actual deliverables** | What was produced, with links into the lasting Topic References, and what changed from the plan | At closeout |
| **Closeout and handoff** | What happens next, who owns it, open issues, and lessons for the next cycle | At closeout |

The "Meeting record" section is where the group Topic Reference replaces ad hoc email summaries. InteropHub's meeting notes stay the detailed source. The guide holds the decisions and points to the notes.

### 3.3 Who can read it

Hosted Topic References today are readable by any signed-in user who can view the topic (`../tasks/topic-reference-private-hosting.md`, Section 3). For a public topic, that means any signed-in user. The Small Group's Topic Reference needs a narrower audience, so hosting gains an **audience** setting on the guide document:

| Audience | Who can read the guide |
|---|---|
| `TOPIC` (default, today's behavior) | Signed-in users who can view the topic |
| `SMALL_GROUP` | Active Group and Reviewer participants of the linked Small Group, the initiative's managers, the topic's champions and staff, and global admins |

- Comments follow the same rule, because only readers can open the guide.
- People in the group can see each other: the "Participants and roles" section names everyone, with their organizations and roles. Email addresses are not shown there, and are never put on calendar invites (Section 7.3).
- A participant who leaves the group (`REMOVED`) loses access. Their comments stay.
- After the group closes, the audience stays the same: the people who took part keep access to the record.
- A person reading the public group topic who isn't in the group sees that a Topic Reference exists for the group, with a link to the participation page instead of the guide.

### 3.4 Lifecycle

| Small Group status | Guide |
|---|---|
| `PLANNING` | Draft written by the organizer. Private review with staff if wanted. |
| `RECRUITING` | v0.1 uploaded. Participants can read it as soon as they join, so they read the plan before the cycle starts. |
| `ACTIVE` | Kickoff round on the plan (Section 6). Updated after each meeting. |
| `HANDOFF` | Actual deliverables and handoff written. A final review round can include the Reviewers. |
| `CLOSED` | A final version is uploaded and marked as the closed record. No further rounds. |

A small InteropHub hint for the Small Group checklist ("The group's Topic Reference has no Meeting record entry for the meeting on 9 January") can be added later. It is not required for the pilots.

### 3.5 What InteropHub needs

- Read the Small Group type marker when a guide is registered, and show the guide on the Small Group page and the group topic.
- Link the Small Group to its guide document (`es_small_group.guide_document_id`, nullable). `charter_url` stays for groups that keep their charter elsewhere.
- The `SMALL_GROUP` audience check on guide serving and the comment API.
- Comments and review rounds already work.

## 4. Participation Levels

### 4.1 The levels

| Level | Meaning | Choice in the invitation |
|---|---|---|
| **Group** | Commits to the cycle: attends the meetings and the working day (missing one is fine) and takes on assignments | A: "I can commit to the cycle and attend the meetings" |
| **Reviewer** | Doesn't attend the group's meetings, but reviews what the group produces, including the final outputs | B: "I can't commit that much time, but I will review the outputs" |
| **Following** | Wants to stay informed. Not a participant. Their answer for this group stays open: they haven't declined. | C: "Just keep following; I can't commit to attend or review" |
| **Declined** | Actively says no to this group | "No thanks, not for this group" |

The invitation also offers **Stop following this topic**, **Opt out of all future emails** (the existing unsubscribe-all) and **Share this invitation**.

### 4.2 How the levels are stored

- **Group** and **Reviewer** are participants of the Small Group. `es_small_group_participant` gains a `participation_level` column (`GROUP`, `REVIEWER`). Existing participants become `GROUP`. Both levels count as joining the initiative (`JOINED`) and follow the group topic, as the Phase 3 rules already say for participants.
- **Following**, **Declined**, stop following and opt-out are **not** participants. They are recorded as the person's answer to the invitation (Section 8), so staff know the person was reached and what they said.
- The Small Group page shows Group and Reviewer people separately, with counts. The participant table gains a Level column that staff can change.
- When a new Small Group copies participants from an earlier one, it copies their levels too. Reviewers from Cycle 1 carry into Cycle 2 as Reviewers unless they change it. Group members from Cycle 1 are copied as Group, but they still have to answer the meeting step (Section 5.3) for the new cycle.

### 4.3 Changing level

A person can move between any of the levels, or out, at any time, from the same page they used to answer (Section 5), except that moving **into** Group after Group registration closes (Section 5.4) needs the organizer. Each change goes on the initiative timeline. A change can trigger other effects:

| Change | Effect |
|---|---|
| Moves to Group | Asked which meetings they can attend and offered the invites (step 2), then shown their assignments (step 3) |
| Moves from Group to Reviewer | Emailed calendar invites for future meetings are cancelled (Section 7.4). Stays on review rounds. Keeps access to the group's Topic Reference. |
| Moves to Following or Declined, or leaves | Participant row set to `REMOVED`, future calendar invites cancelled, access to the group's Topic Reference ends, and removed from future rounds drawn from the group (Section 6). The topic follow stays, as now. Open review rounds are not changed: the person can still finish or step out. |
| Stops following / opts out of email | As above, plus the existing unfollow and unsubscribe behavior |

## 5. The Self-Service Flow

### 5.1 One page, three steps

Each Small Group has a **participation page**: "Join the *Cycle 1* work group." It shows the group's purpose, the cycle dates, what the Group level asks of people (Section 1.1, in plain words), and three steps:

1. **Tell us what you want to do.** The choices from Section 4.1. One click (and one confirming click, Section 5.2) records it.
2. **Your meetings** (Group only). The group's meetings, each with **I can attend** or **I can't attend**, and then **Email me the calendar invites** and **Download them** (Section 5.3).
3. **See your assignments.** The group's open review round with its questions (the homework), and anything else they are asked to do now, with a **Start now** button into the guide.

Each step says plainly whether it's done ("You said you can attend 5 of 6 meetings. We've sent 5 invites.") and can be changed. **The page is the same whether it's the first visit or the tenth.** It always shows the person where they stand and what's left, so they can stop halfway and come back later, from any entry point, and pick up where they left off.

### 5.2 Ways in

All of these lead to the same participation page:

- **The invitation email.** It has a button for each choice (A, B, C) and a link for the rest. A button opens the page with that answer **pre-selected and waiting for one confirming click**. It is not recorded on the click in the email, because mail security scanners follow links in emails and would answer for people. After the confirming click the page moves straight on to the next step.
- **The public group topic**, which shows a **Take part** button.
- **A share link**, which anyone can forward to a colleague. A person arriving this way enters their name, email and organization, then continues.
- **A banner for followers.** Signed-in followers of the invited topics who haven't answered see a banner on the topic pages and an item in the **Action needed** queue: "You're invited to the *Cycle 1* work group. **[Tell us what you'd like to do]**". The queue item goes away once they answer or snooze it. This uses the generalized action queue (`UserActionSource`) built for review rounds.
- **The initiative's public page** and the **primary topic's banner**, when Phase 4 is built.

### 5.3 Step 2: committing to the meetings

The Group level is a commitment to be present, so step 2 asks about each meeting before sending anything:

- The page lists every scheduled meeting of the group's series in the cycle, including the working day, in the person's time zone. Each gets **I can attend** or **I can't attend**. All must be answered to finish the step.
- **Can't attend one meeting:** fine. The page says so ("Missing one meeting is fine; please catch up from the notes.")
- **Can't attend two or more:** the page explains the principle in a sentence or two and offers the switch: "This group depends on everyone being present. You may be better placed as a Reviewer, where you'll review everything the group produces without needing to attend. **[Switch me to Reviewer]** **[Keep me in the group]**". A person who keeps the Group level is **flagged for the organizer** on the participant table and the coverage view ("Can't attend 3 of 6"), so the organizer can follow up. InteropHub doesn't move anyone on its own.
- **Invites follow the answers.** Emailed invites (Section 7) go only for the meetings the person said they can attend. Changing an answer to "can't attend" cancels that invite; changing it to "can attend" sends one.
- **Meetings added or moved later.** When a meeting is added to the cycle, or a meeting's date moves, Group members are asked about it: an item in the action queue and a line in the next group email ("A meeting was added on 20 January. Can you attend?"). The same two-or-more rule applies.
- After a meeting has been held, the existing attendance record can show who missed it. A checklist hint for the organizer ("Two Group members have now missed two meetings") is a later addition, not needed for the pilots.

Reviewers don't see step 2 and aren't sent meeting invites. They can still see the meetings and their notes on the public group topic.

### 5.4 Joining late

- **Group registration closes at a set date and time.** Each Small Group has an optional **Group registration closes** date and time (`group_registration_closes_at`), set and changed by the organizer, in the organizer's time zone and stored in UTC. It is empty by default, so nothing closes on its own. The Small Group page and the participation page both show it ("Group registration closes Friday, 9 January 2027, 5:00 PM EST").
- **After it closes, only the Group option goes away.** The participation page still offers Reviewer, Following and Declined. In place of the Group choice it says: "Registration for the working group closed on 9 January. If you'd like to join the group, please contact *organizer name* directly." with the organizer's contact. This is the same whether the person is signed in or not, and whether they came from an email, the share link or the topic. The organizer can still add someone to the Group by hand, for example to replace a member who dropped out of a partner organization.
- An email button for "Group" that is clicked after the close lands on the same page, with the explanation above and the Reviewer choice ready instead.
- **Reviewers can sign up at any time until the Small Group is finished**: during `PLANNING` (once participation is open), `RECRUITING`, `ACTIVE` and `HANDOFF`, but not once it is `CLOSED` or `CANCELLED`. A Reviewer who joins while a round drawn from the group is open is **added to that round straight away**, as Not started, and step 3 shows it immediately.
- A Group member who joins while the kickoff round is open is added to it the same way.

### 5.5 Who has to sign in

- **Step 1 doesn't need an account.** The email links carry a per-person invitation token, and the share link asks for an email address. Answers recorded without signing in are tied to that email, the same way roster rows and follows already are.
- **Steps 2 and 3 need an account,** because meeting answers, the group's Topic Reference and review rounds need one. The page offers the existing magic-link sign-in in place. For someone without an account, the token completes the existing pending-account path, so they never see a separate registration form.

### 5.6 Joining policy

For the pilots, the participation page is open to anyone with the link or a follow. Choosing A (before the cycle starts) or B joins right away, with no approval step. Staff can see every answer and change a person's level or remove them, so a mistaken join costs one click. Because joining gives access to the group's private Topic Reference, staff should check the participant list when recruiting closes. If a later group needs approval, the Phase 4 `APPLY` policy can be applied to the Small Group the same way. That is not needed now.

## 6. Standing Reviewers and Review Rounds

### 6.1 Agreeing to a level is agreeing to review

When a person chooses Group or Reviewer, they have already said yes to reviewing the group's work. So when they are added to a review round through the Small Group:

- They start as **Not started**, not **Invited**. They get the shorter **round-open notice**, never the "will you review?" invitation (review rounds design, Section 4.1).
- They keep every way out: **Not able to review this time** and **Remove me from future review rounds** work as they do today. Remove me from future review rounds applies to rounds drawn from this Small Group on that topic. It doesn't change their Small Group level unless they also choose to.
- A person who has opted out of review rounds for the topic is not added automatically. The champion sees them flagged, as today.

This uses the existing `needs_confirmation` flag on `es_guide_review_member`: it is set to false for people added through a Small Group, whatever the round's confirm mode.

### 6.2 Adding the Small Group to a round

When setting up a round (review rounds design, Section 4), the reviewer step gains **Add people from a Small Group**:

- choose a Small Group, from any initiative the champion can see;
- choose **Group**, **Reviewers** or **Both**;
- the matching active participants are added as above, with their negative signals shown, as for any other pick.

This works for a round on **any** Topic Reference, not just the group's own. That's what the final-outputs review needs: when the group's deliverable is in a lasting topic's Topic Reference, its champion sets up a round there and adds "Cycle 1 work group: Reviewers" (or Both) in one step.

### 6.3 Rounds stay linked to the group

A round remembers which Small Group audiences it was given, in a new table `es_guide_review_round_source` (`review_round_id`, `es_small_group_id`, `participation_level`: `GROUP`, `REVIEWER` or `BOTH`). While the round is Planned, Open or Past due:

- a person who **joins** the group at a matching level is added to the round (Not started) and gets the round-open notice;
- a person who **leaves** the group is not removed from the round. They can step out, and their status stays visible.

The champion can still remove anyone by hand. The private topic space rules in Section 4.0.2 of the review rounds design apply to automatic adds too: a person who would need space membership is listed as **Needs space access** for the champion to resolve, not added silently.

### 6.4 The kickoff round

The Small Group checklist gains an item, "Open the kickoff review round on the group plan," due when recruiting starts. The round:

- is on the group's own Topic Reference (Section 3), on the `RECRUITING` version of the plan;
- draws on the group with **Both**, because Reviewers should see the plan too;
- uses required review questions as the first homework, for example "Which part of the work do you want to take on?", "Which systems or products will you bring?", "What should we have in scope that isn't?";
- stays open into the first weeks of the cycle so Reviewers who join late can do it.

A ready-made **kickoff question set** comes with the Small Group template, so organizers copy it rather than write it each time.

## 7. Calendar Invites for InteropHub Meetings

This is a **general meeting feature**. Small Groups are its first user, but any meeting series can use it.

### 7.1 Who manages a meeting's calendar

Each meeting has a **calendar management** setting:

| Setting | Meaning |
|---|---|
| **Outside InteropHub** (`EXTERNAL`) | Invites are sent from someone's Outlook or another tool, as today. InteropHub sends no invites. This is the default, and every existing meeting and series stays this way. |
| **InteropHub** (`INTEROPHUB`) | InteropHub is the only source of invites. Nobody also sends one from Outlook, and the organizer gets theirs from InteropHub like everyone else. |

- **A meeting is one or the other, never both.** The setting can be changed for a meeting that hasn't happened yet. Changing a meeting from InteropHub to Outside sends cancellations for any invites InteropHub already sent, after a warning ("23 people have this meeting on their calendar from InteropHub. Their invites will be cancelled.").
- **Series default.** A meeting series has a default setting that new meetings in it take. Changing the series default changes future meetings only, after a preview. Past meetings keep whatever they had, so a series can show older meetings managed outside and newer ones managed by InteropHub.
- New Small Group series default to InteropHub. All other series default to Outside until someone chooses otherwise.

### 7.2 Download: "Add to my calendar"

Every meeting page offers an `.ics` download for anyone who can see the meeting, whatever its calendar setting. It uses the same content as the emailed invite. For InteropHub-managed meetings, the page notes that a downloaded event won't update when the meeting changes, and suggests the emailed invites instead.

### 7.3 What an invite looks like

The decisions from 3 December stand:

- One invite per meeting, never a recurring series. Reschedules happen in InteropHub and update only that meeting.
- Each person gets their own invite, with its own UID. Other attendees are not listed, so nobody's email address is shared through the calendar.
- The invite's description points back to InteropHub, and its location is the InteropHub meeting page, which forwards to the join link. Changing the join link or the agenda doesn't need a calendar update.
- Delivery depends on the recipient's mail system. If a state's system blocks calendar mail, the download is the fallback.

### 7.4 Updates and cancellations

Every invite sent is logged (Section 9), with its UID and SEQUENCE number. InteropHub sends:

| Event | What is sent |
|---|---|
| Meeting rescheduled (start, end or time zone changes) | `METHOD:REQUEST` with the same UID and the next SEQUENCE, to everyone who was sent the invite |
| Meeting cancelled or deleted | `METHOD:CANCEL` to everyone who was sent the invite |
| Meeting switched to Outside InteropHub | `METHOD:CANCEL` to everyone who was sent it |
| Person is no longer invited (turns off invites, says they can't attend, changes level, leaves, stops following, opts out of all email) | `METHOD:CANCEL` for each affected **future** meeting |
| Person is invited again | A fresh `REQUEST` with the same UID and the next SEQUENCE |

Changes to the agenda, title or join link don't send anything, because the invite points back to InteropHub.

### 7.5 Who gets invites

Who is invited depends on the series:

- **Small Group series:** active **Group** participants who asked for emailed invites, for the meetings they said they can attend (Section 5.3). Reviewers never get them.
- **Other InteropHub-managed series:** approved series registrants (`es_topic_meeting_member`, `APPROVED`) who asked for emailed invites. They ask on the meeting or series page with **Email me the calendar invites for this series**.

Either way, the request is stored per person and series, and each person can see on the meeting page what InteropHub has sent them ("Invite sent 4 January; updated 8 January"). Staff see the same per-person state on the meeting and the Small Group page.

### 7.6 The organizer address

The invite's ORGANIZER and the email's From must be the same address, or Outlook and Gmail warn or misbehave. Three choices:

| Address | Pros | Cons |
|---|---|---|
| `informatics-noreply@immregistries.org` (today's sender) | Nothing to set up | Accept and Decline replies go to an address nobody reads, and they may bounce back to the attendee, which looks broken. Changing the address later breaks updates to invites already sent, because clients match updates by UID **and** organizer. |
| The person organizing (e.g. Sabrina) | Familiar name on the invite | Needs permission to send as that person. Every reply lands in their inbox, which is the email load this design is trying to remove. Outlook may treat the event as "theirs" and conflict with their own copy. Doesn't survive a change of organizer. |
| **A dedicated meetings address** (e.g. `meetings@immregistries.org`) | Replies land somewhere harmless. It never changes, so updates keep working for years. It's the same address the deferred reply-reading would read, so that can be added later without changing anything. | Needs a mailbox or alias created, and AIRA's mail setup must let InteropHub send as it (SPF/DKIM) |

**Decided (14 December 2026):** try to set up `meetings@immregistries.org` first, and fall back to `informatics-noreply@immregistries.org` if it can't be done in time. A switch later is a small job: these meetings aren't scheduled far ahead, so only a few open invites would need to be cancelled and re-sent.

**Updated (15 December 2026):** use `informatics-noreply@immregistries.org`, the current sender, for the pilots. There's no news on `meetings@immregistries.org`, and the setup step below is on hold. Invites are sent with `RSVP=FALSE`, so few replies are expected and InteropHub doesn't read them. Any that come in are kept on that account and can be read there if needed, so the "nobody reads it" point above matters less. The organizer address stays a setting.

The original recommendation, kept for the record: a dedicated meetings address, with the organizer's name in the display name ("Sabrina via InteropHub" or "AIRA Meetings"). To start, its incoming mail can simply be kept and not read. Attendee entries are sent with `RSVP=FALSE`, which tells most clients not to send a reply at all. If the dedicated address can't be set up in time for January, `informatics-noreply@` with `RSVP=FALSE` works for the pilots. The organizer address is a setting, not hard-coded, and the invite log records which address each invite was sent from, so a switch is handled by cancelling and re-sending from the new address.

**Setup step (on hold):** ask whoever runs AIRA's email to create `meetings@immregistries.org` (a shared mailbox, or an alias whose mail is kept), and confirm InteropHub's mail server is allowed to send as it (SPF and DKIM for immregistries.org). Send test invites from it to Outlook, Gmail and Apple Calendar.

### 7.7 What has to be built

- `EmailService` today sends plain text only. It needs multipart messages: a `text/calendar; method=REQUEST` (or `CANCEL`) part, an `.ics` attachment and a readable body. This is the same change the email template task needs (Section 11), so they should share one design.
- An iCalendar writer (VEVENT with UID, SEQUENCE, DTSTAMP, DTSTART and DTEND with the time zone, ORGANIZER, a single ATTENDEE with `RSVP=FALSE`, SUMMARY, LOCATION, DESCRIPTION and STATUS). `EsMeeting` already has `scheduledStart`, `scheduledEnd`, `timezoneId` and `onlineMeetingUrl`.
- The calendar management setting on meetings and series, with the switch warning.
- Hooks in meeting reschedule and cancel, and in participant and registrant changes, that queue updates and cancellations. They are sent by the existing scheduler, which makes them idempotent and lets a missed run catch up.
- Testing in Outlook (desktop and web), Gmail and Apple Calendar, including the update and cancel paths, before the pilots use it.

## 7A. Time Zones on Meeting Pages

Times are already stored in UTC with each meeting's time zone, and users already have a time zone (`users.timezone_id`). What's missing is making the viewer's time zone **visible and easy to change wherever meetings are listed or scheduled**, because the people in these groups are spread across the country and abroad.

- **Shown on every page that lists or schedules meetings**: the participation page's step 2, the meeting page, the series page, the Small Group page, the meetings list and the meeting scheduling pages for organizers. A line near the top reads "Times are shown in **Eastern Time (America/New_York)**. [Change]".
- **Changing it** opens a time zone picker (common zones first, then all IANA zones, searchable). Choosing one **saves it to the person's profile** and reloads the page, with the new time zone shown and every meeting listed in it. The change applies everywhere in InteropHub from then on, including emails.
- **Not signed in:** times are shown in the browser's time zone, detected in the page, with the same Change link. The choice is kept for the visit, and saved to the profile when they sign in.
- **No time zone in the profile yet:** the browser's time zone is used, and the first time a signed-in user sees the line it says "We've set your time zone to Eastern Time from your browser. [Change]", and saves it.
- **Organizers scheduling a meeting** see the meeting's own time zone (the one it is scheduled in) next to their own when they differ: "Thursday, 8 January 2027, 1:00 PM MST (3:00 PM EST, the meeting's time zone)".
- Times are written with the month spelled out and the zone abbreviation, as the review rounds emails already do, through the existing `MeetingTimeFormatter`.

## 8. Invitation Campaigns and Coverage

### 8.1 Inviting

From the Small Group page, staff choose **Invite people**:

1. **Audience:** followers of one or more chosen topics (by default the group topic and the initiative's primary topic), the initiative roster (any statuses chosen), and individual people from the shared people search. People who already answered for this group, who opted out of all email, or whose follow is unsubscribed are left out and counted ("12 already answered, 3 opted out of email").
2. **Message:** a short note from the organizer above the standard invitation, with a preview.
3. **Send now or later,** with one **reminder** at a chosen date to those who haven't answered. Further reminders are sent only by hand.

Sending the invitation also turns on the follower banner and action item (Section 5.2) for signed-in invitees. Staff can **add people to the campaign** later, and they get the same email.

### 8.2 Coverage

The Small Group page gets a **Coverage** tab, which answers "has everyone been reached, and what do they want?":

| Column | Values |
|---|---|
| Person and organization | From the roster or the follow |
| Reached | Not yet; Emailed (date); Reminded (date); Saw the page or banner (date); Email bounced |
| Answer | No answer yet; Group; Reviewer; Following; Declined; Stopped following; Opted out of email |
| Meetings (Group) | Not answered; Can attend all; Can't attend 1; **Can't attend 2 or more** (flagged) |
| Next steps | Meeting invites requested or sent; Kickoff round status (Not started, Started, Complete, Not this round) |

There are counts at the top, filters on each column, and an export for Sabrina's Smartsheet. "No answer yet" and "Following" are the follow-up list. **Organizations** in the initiative roster also show whether any of their contacts has answered, so "needs a contact" and "contacted, no answer" are visible for each partner, which matters for the Indiana project.

### 8.3 Effects on the initiative roster

- Answering Group or Reviewer: the person becomes a `JOINED` member (created with `member_source` `INVITATION` if they weren't on the roster), linked to their organization, with a timeline entry.
- Answering Following: a timeline entry records the answer. Their roster status is **not changed**, because Following leaves the answer open.
- Answering Declined: a timeline entry. If they were `PROSPECT` or `INVITED` on the roster, they become `DECLINED`, since that is an active no. A `JOINED` member who declines this group stays `JOINED` in the initiative; they've only said no to this cycle.
- Stopping following or opting out: a timeline entry. Status unchanged.
- Being sent an invitation moves a `PROSPECT` to `INVITED`, with a timeline entry.

## 9. Data Model Sketch

Final names to be settled when building. All changes go into `db/unapplied_updates.sql` following `docs/database-release-practice.md`.

**Changes**

- `es_small_group_participant`: `participation_level` (`GROUP`, `REVIEWER`; default `GROUP`).
- `es_small_group`: `guide_document_id` (nullable), `participation_open` (boolean, default false; set when recruiting starts), `group_registration_closes_at` (UTC, nullable; empty means never closes).
- `es_initiative_member.member_source`: add `INVITATION`.
- `es_guide_document`: `audience` (`TOPIC`, `SMALL_GROUP`; default `TOPIC`).
- `es_meeting`: `calendar_managed_by` (`EXTERNAL`, `INTEROPHUB`; default `EXTERNAL`).
- `es_topic_meeting` (the series): `default_calendar_managed_by` (same values; default `EXTERNAL`).

**New tables**

- `es_small_group_invitation`: one row per person per Small Group. `es_small_group_id`, `email`, `user_id` (nullable), `es_initiative_member_id` (nullable), `token` (for the email links), `source` (`CAMPAIGN`, `SHARE_LINK`, `BANNER`, `TOPIC_PAGE`, `PUBLIC_PAGE`), `invited_at`, `reminded_at`, `bounced_at`, `first_seen_at`, `answer` (`GROUP`, `REVIEWER`, `FOLLOWING`, `DECLINED`, `STOPPED_FOLLOWING`, `OPTED_OUT`, null), `answered_at`, `created_at`, `updated_at`. Unique on (`es_small_group_id`, `email`). Each answer change also goes on the initiative timeline, so the history isn't lost when the answer is overwritten.
- `es_small_group_campaign`: `es_small_group_id`, `audience_json`, `organizer_note`, `send_at`, `reminder_at`, `sent_at`, `reminder_sent_at`, `created_by_user_id`, `created_at`.
- `es_meeting_availability`: `es_meeting_id`, `user_id`, `can_attend` (boolean), `answered_at`, `updated_at`. Unique on (`es_meeting_id`, `user_id`). Used by Small Groups now; any series could use it later.
- `es_meeting_invite_request`: `es_topic_meeting_id` (the series), `user_id`, `requested_at`, `withdrawn_at`. One row per person per series: "email me the invites."
- `es_meeting_calendar_invite`: `es_meeting_id`, `user_id`, `email`, `uid`, `sequence`, `state` (`SENT`, `CANCELLED`), `last_method` (`REQUEST`, `CANCEL`), `last_sent_at`, `last_start_sent` (the start time in the last REQUEST, to detect reschedules), `organizer_email`, `created_at`, `updated_at`. Unique on (`es_meeting_id`, `user_id`). The UID stays the same across cancel and resend.
- `es_guide_review_round_source`: `review_round_id`, `es_small_group_id`, `participation_level` (`GROUP`, `REVIEWER`, `BOTH`), `added_by_user_id`, `created_at`.

## 10. Deferred

These are agreed as not needed for the pilots. Each can be added just in time if it turns out to be needed.

- **Small Group chat.** For now the conversation can happen in the group Topic Reference's comments and the meeting notes.
- **A separate pre-meeting checklist inside the meeting.** The kickoff round's questions and step 3's assignments cover the first need. Revisit after the pilots if each meeting needs its own checklist.
- **Reading invite replies** from the organizer mailbox (Accepted, Tentative, Declined). Step 2's "I can attend" answers replace most of what replies would tell us.
- **Mailbox access request.** Decided: **don't ask yet.** Revisit after the first cycle if staff still find themselves asking "is this person actually coming?" Choosing a dedicated organizer address now (Section 7.6) keeps that option open.

## 11. Related Task: Better-Looking Emails

InteropHub's emails are plain text and look unfinished next to the rest of the site. This is a **separate task** from this design, but it should land first or alongside, because this design adds several new emails (invitation, reminder, meeting questions, calendar invites) and they should be written once, in the new style.

The task's scope, to be designed on its own:

- One HTML email template with a plain-text alternative, matching the AIRA web look (`aira-web`): header, body, a clear primary button, footer with why you got this and the unsubscribe and preference links.
- A short **email strategy**: which emails exist, who sends them (sender name and address), tone, how many a person can get in a day, and when to batch them into a digest.
- Moving existing emails (sign-in, welcome, meeting notices, review rounds, digests) onto the template.
- The multipart support it needs is the same as calendar invites need (Section 7.7), so `EmailService` changes once.

## 12. Order of Work

Approved 14 December 2026. The work is done in this order, as one open Dandelion action at a time. Each action ends by updating this section and proposing the next one. The sizes are still estimates. Indiana's first meeting is on 12 January 2027 and the holidays fall in between, so what's needed to **start recruiting** comes first.

| # | Piece | Depends on | Rough size |
|---|---|---|---|
| 0 | **Email template and strategy** (separate task, Section 11): template, multipart `EmailService`, strategy note. Started 14 December 2026; design approved and wave 1 built (`InteropHub_Email_Template_Design.md`). | — | 2–3 days |
| 0a | ~~**Set up `meetings@immregistries.org`**~~ On hold (15 December 2026): the pilots use `informatics-noreply@` (Section 7.6) | — | — |
| 1 | **Small Group Topic Reference type**: template, sections, marker, kickoff question set (`content-publishing-templates` release), guide link on the Small Group. **Done 15 December 2026:** the `small-group` type in templates v0.31.0 (now `topic-reference-kit`), and `es_small_group.guide_document_id` with a Topic Reference picker and link on the Small Group page | — | 1–2 days |
| 2 | **Group-only guide access**: `audience` on the guide document, checks on serving and comments. **Done 15 December 2026:** `es_guide_document.audience` (`TOPIC`, `SMALL_GROUP`), set under "Who can read it" in Guide settings or through the guide PATCH API; checked on the hosted viewer, the versions list, comments, review rounds and My Reviews; others on the topic see a "Work group only" entry without a link | 1 | 1 day |
| 3 | **Participation levels**: `participation_level`, the Level column, copying levels into new groups. **Done 15 December 2026:** `es_small_group_participant.participation_level` (`GROUP`, `REVIEWER`; existing participants are `GROUP`); the Small Group page lists Group and Reviewers separately with counts, a Level column staff can change (recorded on the initiative timeline) and a Level choice when adding someone; Copy participants carries levels; both levels read a group-only guide | — | 0.5–1 day |
| 4 | **Participation page, step 1 and invitations**: tokens, confirm-click, share link, Take part on the topic, follower banner and action item, roster effects, Group registration close date. Split into 4a–4d (15 December 2026). **4a done 15 December 2026:** `es_small_group.participation_open` and `group_registration_closes_at`, the `es_small_group_invitation` table, a Participation page card on the Small Group (open it, copy its link, set the close date); the participation page at `/es/work-group/{id}` for signed-in people with step 1 (`?answer=` pre-selects, one button saves), roster effects and timeline entries; the Group choice replaced by "contact the organizer" after the close; **Take part** on the group topic; the "Work group only" entry links to the page. **4b done 15 December 2026:** step 1 without signing in: personal links (`?t=` token; staff make one per person with **Personal invitation link** on the Small Group page, and campaigns will send them in piece 5) and the share link (name, email, organization). An answer made without signing in uses the pending-account rule, so signing in later never asks to register; a share-link visitor can't change an answer already recorded for an email unless they sign in, hold its token, or answered in the same browser session. Group and Reviewer people who aren't signed in get **Email me a sign-in link**, which returns to the page. **4c done 15 December 2026:** the page's Other choices: **Stop following** the group topic and **Opt out of all InteropHub emails** (the existing unsubscribe-all), both recorded as answers that end any participation and leave the roster status as it is; **Share this invitation** with the general link. Unfollowing an initiative's primary topic from the topic page now asks "This will remove you from the *X* initiative…" and, if confirmed, marks the member Left and removes them from the initiative's Small Groups (Initiatives design, following rule 3); unsubscribe links still never remove anyone. **4d done 15 December 2026, so piece 4 is done:** a follower banner at the top of the group topic and the initiative's primary topic ("You're invited to the *X* work group", with Tell us what you'd like to do and Remind me next week), and the same invitation as an Action needed item (source `SMALL_GROUP_INVITE`, key the Small Group id, no staff digest). Until piece 5's campaigns exist, they go to signed-in followers of either topic while the page is open, except the initiative's managers, and go away once the person answers (any answer) or snoozes; answers through them are recorded with source Banner. | 3 | 3–4 days |
| 5 | **Campaigns and coverage**: audience picker, emails and reminder, Coverage tab, export. **Done 16 December 2026** (5a–5c). Split into 5a–5c (15 December 2026): 5a Invite people and the invitation email, 5b send later and the reminder, 5c the Coverage tab and export. **5a done 15 December 2026:** the `es_small_group_campaign` table and `es_small_group_invitation.es_small_group_campaign_id`; **Invite people** on the Small Group's Participation page card (shown while the page is open): followers of chosen topics (the group topic and the primary topic ticked by default, plus one other), roster statuses, and individual email addresses (typed, one per line; not the people search), leaving out and counting those with no or a bad email, who run the initiative, already answered, opted out of all email, unfollowed the group or primary topic, or were already invited; an organizer note; a preview with the counts, the list and the email itself; **Send now**. The email (reason `SMALL_GROUP_INVITATION`, Asked of you) is written to the email template, from "*organizer* via InteropHub" with replies to them, with Join the group, Be a reviewer, Just follow along and Other choices, each opening the person's token link with the answer waiting for one confirming click. A campaign scheduler sends on one thread, straight away and every minute; a send sets `invited_at` and moves a roster Prospect to Invited, and an address the mail server refuses sets `bounced_at`. The Participation page card lists the invitations (emailed, waiting, answered, bounced) with **Add people**, which sends the campaign's email to new people in its audience and any added addresses. The follower banner and Action needed item now go only to people a campaign has emailed who haven't answered. **5b done 16 December 2026** (no schema change): a new invitation sends **now or later** (a date and time in the organizer's zone), with one optional **planned reminder** at least a day after it. Each campaign's page (**Reminders and adding people**) changes the send time and the reminder, has **Send now** for a scheduled campaign and **Send a reminder now** once it has gone, and a **Mark bounced** form for an address that came back undeliverable. A reminder (reason `SMALL_GROUP_REMINDER`, Asked of you) goes to people who were emailed, haven't answered, didn't bounce, and weren't emailed in the last day; it says when they were invited and leaves the organizer's note out. It sets `reminded_at`; the planned one also sets `reminder_sent_at` and goes once, through the campaign scheduler. The invitations list shows when a campaign sends and its reminders. Each schedule change, reminder and bounce goes on the timeline. **5c done 16 December 2026** (no schema change): a **Coverage** page for each Small Group (`/small-groups/{id}/coverage`, the Coverage button on the Participation page card; staff only, since it lists email addresses), a page rather than a tab because the Small Group page has none. It lists everyone invited plus participants added without an invitation, with their organization and roster status, **Reached** (Not yet, Emailed, Reminded, Email bounced, Saw the page or banner, Added by staff; the furthest step wins, with its date), **Answer** (No answer yet, Group, Reviewer, Following, Declined, Stopped following, Opted out of email; an active participant's level counts as their answer) and how they came. Counts at the top are links that filter, plus filters for Reached, Answer (including "To follow up": no answer yet or following) and Organization. **Organizations on the roster** shows each one's contacts, how many were reached and answered, and Needs a contact, Contacted, no answer, or Answered, with counts that filter. **Export people** and **Export organizations** download CSV files for Sabrina's Smartsheet. The Meetings and Next steps columns come with pieces 6 and 8. | 0, 4 | 2 days |
| 6 | **Review rounds from a Small Group**: picker option, pre-confirmed adds, `es_guide_review_round_source`, automatic adds for late joiners. **Done 16 December 2026** (6-1 to 6-3). Split into 6-1 to 6-3 (16 December 2026; not 6a–6c, since 6a is the time zones piece): 6-1 Add people from a Small Group, 6-2 automatic adds for late joiners, 6-3 the kickoff checklist item. **6-1 done 16 December 2026:** the `es_guide_review_round_source` table; **Add people from a Small Group** (a group, then Both, Group or Reviewers) in a new round's Reviewers step and in Add reviewers on a planned or open round, and the same through the API (`smallGroups` on create, `addSmallGroups` on patch; contract 11.6–11.7). The groups offered are those of initiatives the champion manages (all for global admins), plus any group on the guide's topic or linked to the guide; cancelled groups are left out. The group's active participants at that level are added with `needs_confirmation` false whatever the confirm mode, so they start Not started and get the round-open notice; Not able to review this time and Remove me from future review rounds work as before. People who opted out of review rounds on the topic are not added and are listed with the reason; people who would need space access are listed as Needs space access; a participant on the roster by email only gets a pending account. The round page shows **From Small Groups** with each audience; an audience already covered (the same level or Both) isn't recorded twice. **6-2 done 16 December 2026** (no schema change): someone who becomes an active participant at a matching level (staff add, the participation page, Copy participants, or a level change) is added to the group's Planned, Open and Past due rounds as Not started, with the round-open notice when the round is open, an `es_topic_change` row, and an initiative timeline entry ("Added *X* to review round *N*…"); leaving the group changes nothing on the round. People who opted out of the topic's review rounds, need access to the private space, or can't read a group-only guide aren't added: the round page lists them under **From its Small Groups, not on the round**, and a space admin gets **Give space access and add**. Anyone in a round's group audience whom a champion adds by hand also starts Not started, unless they opted out. Someone a champion removed by hand isn't listed, but is added again if they later change level. **6-3 done 16 December 2026:** Small Group checklist template v2 (`docs/initiatives/templates/small-group-checklist-v2.md`, seeded as the current template in `db/unapplied_updates.sql`; existing checklists get it through "Template v2 is available") adds **[kickoff-round]** "Open the kickoff review round on the group plan" under Roles and recruitment, due seven days before the cycle starts (the date Group members should be confirmed; the templates have no recruiting-start anchor), with the `kickoff-review-round` check. Its hint says whether the group's Topic Reference is linked and whether a round on it draws on the group (planned, open or past due, with the reviewer count), with **Set up the kickoff round** (the review rounds page with the group and Both chosen) or **Open review rounds**. The Coverage page's **Next steps** column, and a Kickoff round column in the people export, show each person's status in that round; meeting invites join Next steps with pieces 8–9. | 3 | 1.5–2 days |
| 6a | **Time zones on meeting pages** (Section 7A): visible time zone, change saved to the profile, browser default. **Done 16 December 2026** (6a-1 to 6a-3, no schema change). **6a-1:** one shared way to choose the zone a page shows times in (`ViewerTimeZones`, `TimeZoneLine`): the profile's zone, else the zone chosen during the visit, else the browser's, else Eastern. With no zone set, the page reports the browser's zone once (`POST /timezone`, `detected=1`): signed in, it is saved to the profile and the line says "We've set your time zone to *X* from your browser"; not signed in, it is kept for the visit and saved to the profile when they sign in. The line "Times are shown in **Eastern Time (America/New_York)**. [Change]" opens a searchable picker (common zones first, then every IANA region zone), which saves to the profile or the visit and returns to the page. The meetings list and series page use it in place of their own 16-zone lists. **6a-2:** the meeting page, the Small Group page and the participation page show the line; the meeting page's own My Timezone choices are gone, and a visitor who isn't signed in sees the browser's zone rather than the meeting's. Times carry the zone abbreviation and dates spell the month out. The meeting workspace shows its schedule and agenda times in the viewer's zone (it had used the meeting's, or the server's), without the line. **6a-3:** organizers see the meeting's own zone next to theirs when the clocks differ ("Tuesday, 22 December 2026, 8:00 AM – 9:00 AM MST (10:00 AM – 11:00 AM EST, the meeting's time zone)"): on the meeting page for editors and in the agendas list of the meeting series admin page (`MeetingTimeFormatter.forOrganizer`). Emails already use the profile zone (`ReviewTimes`). | — | 1 day |
| 7 | **Add to my calendar** (`.ics` download on every meeting). **Done 16 December 2026** (no schema change): `/es/meeting-calendar?meetingId=N` serves the meeting as an iCalendar file to anyone who can see the meeting page, signed in or not (a download never becomes the page a visitor returns to after signing in). `MeetingCalendarFile` writes one VEVENT with `METHOD:PUBLISH`, start and end in the meeting's own zone (`TZID` plus a VTIMEZONE built from Java's zone rules; an hour long when there is no end), the meeting page as LOCATION and URL, a description saying the copy won't change with the meeting, and `STATUS:CANCELLED` for a cancelled meeting. The UID is the same for every copy of a meeting (`interophub-meeting-{id}@immregistries.org`, `MeetingCalendarFile.uidFor`), so the emailed invites of pieces 9–10 should use it too and will replace a downloaded copy; the writer already takes a method, SEQUENCE, organizer and one `RSVP=FALSE` attendee for them. **Add to my calendar** is under the Time on the meeting page (not for cancelled meetings), in the series page's table and on the meetings list's Upcoming rows (search and My Meetings) for meetings not yet over; the month calendar's small cards stay single links. The note for InteropHub-managed meetings (Section 7.2) waits for the calendar management setting in piece 9. | — | 0.5 day |
| 8 | **Step 2, meeting availability**: can attend or can't, the two-or-more prompt, the organizer flag, asking about added meetings. **Done 16 December 2026** (8-1 to 8-3). Split into 8-1 to 8-3 (16 December 2026): 8-1 step 2 on the participation page, 8-2 the organizer's flags, 8-3 meetings added or moved later. **8-1 done 16 December 2026:** the `es_meeting_availability` table (with `answered_start`, the meeting's start when the person answered, so a moved meeting asks again) and `es_small_group_participant.group_kept_at`. Step 2 shows signed-in Group members every meeting of the group's series in the cycle (not cancelled, from the earlier of the working day and the cycle start to the closeout date, by the meeting's own date) in their time zone, each with **I can attend** / **I can't attend**, changeable until the meeting starts; a meeting already held without an answer isn't counted. The step says where they stand ("Done: you said you can attend 5 of 6 meetings."), and shows **Add to my calendar** beside each meeting they can attend. Missing one shows "Missing one meeting is fine; please catch up from the notes."; two or more offers **Switch me to Reviewer** (the usual level change) or **Keep me in the group**, which sets `group_kept_at` and goes on the initiative timeline; a later "can't attend" asks again. A group with no meeting series, or none scheduled yet, says the meetings will appear here. **8-2 done 16 December 2026** (no schema change): the Small Group page's Group table has a **Meetings** column once the group has meetings in its cycle ("Can't attend 3 of 6", "Can attend all", "2 of 6 not answered", "Not answered"), with two or more missed shown as a warning badge, plus "Chose to stay in the group" for those who pressed Keep me in the group. The Coverage page's **Meetings** column shows the same for Group members (Not answered, Can attend all, Can't attend 1, **Can't attend 2 or more** flagged), with counts that filter, a Meetings filter, and a Meetings column in the people export. Reviewers aren't asked, so their Meetings cell is empty. **8-3 done 16 December 2026** (no schema change): a meeting added to the cycle is New ("New: can you attend?" in step 2, once the person has answered any meeting), and a meeting whose start has changed since they answered is Moved ("Moved: please answer again"); both count as unanswered again, so the step and the organizer's flags show them and the two-or-more rule applies again. An **Action needed** item (source `SMALL_GROUP_MEETINGS`) goes to Group members with meetings waiting while the participation page is open: "Tell us which of the *X* work group's meetings you can attend" the first time, then "A meeting was added to…", "A meeting of … moved" or "*N* meetings … were added or moved", linking to step 2. Its key is the Small Group id plus a fingerprint of the meetings waiting, so a snooze covers those meetings and a later change asks again; nothing goes in the staff digest. The line in the next group email (Section 5.3) waits for the group emails of pieces 9–10. | 4 | 1.5 days |
| 9 | **InteropHub-managed calendar invites**: the calendar management setting on meetings and series, invite requests, the per-person log, emailed invites. **Done 16 December 2026** (9-1 to 9-3). Split into 9-1 to 9-3 (16 December 2026): 9-1 the calendar management setting, 9-2 invite requests, the invite log and sending (with the cancellations for "can't attend" and a withdrawn request), 9-3 showing what was sent. **9-1 done 16 December 2026:** `es_meeting.calendar_managed_by` and `es_topic_meeting.default_calendar_managed_by` (`EXTERNAL`, the default for everything existing, or `INTEROPHUB`). The series admin page has a **Calendar invites** setting for its default; when future meetings would change it lists them for a confirming click, and meetings already held, under way or cancelled keep theirs. Its agendas table has a Calendar invites column. New meetings take the series default. Editors change a single meeting under its Time on the meeting page (only before it starts; also when finalized). Linking a Small Group to a series with no meetings yet makes the series default InteropHub, with a timeline entry; a series that already has meetings is changed by staff with the preview. On InteropHub-managed meetings, Add to my calendar notes that InteropHub can email an invite that is updated when the meeting changes (Section 7.2). The warning when switching a meeting to Outside comes with the invite log in 9-2. **9-2 done 16 December 2026:** the `es_meeting_invite_request` (one per person and series; `withdrawn_at` when they ask to stop) and `es_meeting_calendar_invite` tables (one per person and meeting, with the meeting's UID from `MeetingCalendarFile.uidFor`, SEQUENCE, state `SENT`, `CANCELLED` or `FAILED`, the last method and reason, `last_start_sent` and the organizer address). **Email me the calendar invites** / **Stop emailing me the invites** is in step 2 for Group members (when any of the group's meetings ahead is InteropHub-managed), and on an InteropHub-managed meeting's page for anyone InteropHub would send them to (an active Group member of a Small Group on the series, or an approved registrant). `MeetingInviteService` runs on the Small Group campaign scheduler's thread (every minute, and straight away after a request, a withdrawal or a changed answer) and compares what each person should have with what was last sent, for InteropHub-managed meetings that aren't cancelled and haven't started: a meeting in a Small Group's cycle goes to active Group members who asked and said they can attend; other meetings go to approved registrants who asked. It sends a `REQUEST` (SEQUENCE 0, then one more each send) to those who should have it, and a `CANCEL` to those who have it and no longer should: they said they can't attend, withdrew, left the Group or the series, opted out of all email, or the meeting was switched to Outside. The emails (reasons `MEETING_CALENDAR_INVITE` and `MEETING_CALENDAR_CANCEL`, category Calendar) come from "AIRA Meetings" at the hub's default From address (`informatics-noreply@`), which is also the ORGANIZER, with one `RSVP=FALSE` attendee; a cancellation goes from the address its invite went from. They give the time in the person's zone and, for a cancellation, why. An address the mail server refuses is marked `FAILED` and retried when the person asks again. Each send goes in `email_send_log`. Switching a meeting to Outside now warns "*N* people have this meeting on their calendar from InteropHub…" on the meeting page and in the series default preview. Both emails are in the admin email preview. Reschedules and cancelled meetings are piece 10. **9-3 done 16 December 2026** (no schema change): each person sees what InteropHub has sent them ("Invite sent 4 January; updated 8 January", "Invite cancelled 5 January (can't attend)") under each meeting in step 2 and on the meeting page, and step 2's standing adds "We've sent 3 invites." Editors see **Invites from InteropHub** on the meeting page: how many people have it on their calendar, and each person's state. The Small Group page's Group table (under Meetings) and the Coverage page's Next steps show each Group member's "Meeting invites not requested", "Meeting invites requested" or "3 meeting invites sent" when any of the group's meetings ahead is InteropHub-managed, and the people export has a Meeting invites column. Not yet done: the series page has no request button (the meeting page has it), and the approved-registrant path was checked by unit tests, not on the local server. | 0, 7, 8 | 2–3 days |
| 10 | **Updates and cancellations**, plus testing in Outlook, Gmail and Apple Calendar. Split into 10-1 to 10-3 (16 December 2026): 10-1 reschedules and cancellations (`last_end_sent` and `last_timezone_sent` on `es_meeting_calendar_invite`, an update with the next SEQUENCE when the start, end or time zone changes, a cancellation when the meeting is cancelled; meetings can't be deleted in InteropHub, so cancelled covers it), 10-2 the "a meeting was added" line in the next group email (the meeting communications sent to a Small Group's series), 10-3 a dry run in production. **10-1 done 16 December 2026:** `es_meeting_calendar_invite.last_end_sent` and `last_timezone_sent` (with `last_start_sent`, the times in the last REQUEST). When a meeting with standing invites moves (start, end or time zone), `MeetingInviteService` sends each holder an update: a `REQUEST` with the same UID and the next SEQUENCE (reason `MEETING_CALENDAR_UPDATE`, category Calendar), subject "Updated invitation: …", with Now and Was in the person's zone. When the start moved, a Group member is asked "Please tell us again whether you can attend" with a link to step 2 (which asks again, piece 8-3); an end-time change only says the time has changed. A cancelled meeting that hasn't started sends a `CANCEL` to everyone holding its invite ("Cancelled: …", reason `MEETING_CANCELLED`, shown as "Invite cancelled … (meeting cancelled)"); reopening it sends a fresh invite. Changing a meeting's date, time or zone, or its status, on the meeting page runs the sender straight away. The update and the meeting-cancelled email are in the admin email preview. Checked on the local server: a meeting moved a day, an end time lengthened, a meeting cancelled and reopened. **10-2 done 16 December 2026** (no schema change): the meeting communications (call for topics, proposed and final agenda, reminder, notes; not the cancellation notice) sent for a meeting of a series that a Small Group open for participation uses carry, for each Group member with meetings waiting (the same ones the Action needed item asks about), a line after the greeting: "A meeting was added on Wednesday, 20 January. Can you attend?", "The meeting on Wednesday, 20 January moved to Thursday, 21 January. Can you attend?", or "Please tell us which of the *X* work group's meetings you can attend" for someone who hasn't answered any, with the link to step 2 (`SmallGroupMeetingEmailLine`). It shows in every such email until they answer. Checked on the local server with a reminder. **10-3 (decided 16 December 2026):** client testing happens in production after the release, not locally. A new private Topic Space, **InteropHub Testing** (kept afterwards), is set up in the release for `immregistries.org` plus Nick by name, with a test topic, a private initiative and a copy of the Indiana Small Group Topic Reference. Sabrina, as organizer, sets up the Small Group, its InteropHub-managed series and meetings, the campaign, Coverage and the kickoff round from a test script; Nathan, Nick and Melissa play the people invited, and between them cover Outlook (desktop and web), Gmail and Apple Calendar, including a moved meeting, a changed end time and a cancelled meeting. Cleanup notes list every row the dry run makes, so a later release can remove it (cancelling open test invites first). **Updated 16 December 2026:** Sabrina is made an InteropHub admin (series and meeting changes are admin-only), and the dry run walks her through every communication: the invitation and its reminder, step 2 and the calendar invites, the kickoff round (with a review flag on the copy's Scope section as the first homework), an agenda email with the added-meeting line, and a moved, a shortened and a cancelled meeting. The release seeds the space, the test topic (`interophub-test-work-group`), a private initiative with Sabrina and Nathan as managers, and an InteropHub-managed series with four draft meetings; Sabrina sets up the Small Group. Runbook, test script, feedback table and cleanup notes: `docs/tasks/small-group-production-test.md`. | 9 | 1–2 days |

That totals roughly 17–23 days. A pilot can start recruiting once 1–5 are in (0 can be cut down to "the new emails use the template" if time is short). The kickoff round needs 6. Pieces 7–10 can follow while the group is recruiting, as long as they're ready before the cycle's first meeting, because Group members can download invites (7) in the meantime.

**Working back from Indiana's dates (Section 13):**

- **Recruiting opens** as soon as 1–5 are in. That's about 8–11 days of work from 15 December, with the holidays in between, so roughly the turn of the year. Recruiting starts while fewer than three weeks of working time remain, so it is the date to watch. If it slips, a cut-down 5 (one invitation email and the Coverage tab, with the reminder and export later) gets recruiting going sooner.
- **Group members registered and confirmed by Tuesday, 5 January 2027**, a week before the first meeting. The kickoff round (6) should be ready to start then.
- **Calendar invites (7–10) and time zones (6a)** should be ready before 5 January too, so confirmed Group members get their invites that week. If 9–10 aren't ready, Add to my calendar (7) covers the first meeting.
- **Group registration closes** at the end of the first week, around Friday, 15 January 2027 (Section 5.4). This is the first real use of the close date in piece 4.

Phase 4 of the initiative design (the public Initiatives menu, initiative-level apply and join, and the primary topic banner) is not required for the pilots. The group topic's **Take part** button and the participation page are the way in. Only the confirmation when unfollowing the primary topic is worth doing alongside piece 4.

## 13. Pilot Schedule and Open Questions

### 13.1 Indiana: the first Small Group

Indiana (primary topic #77) is the first pilot. The meetings are set (all times Eastern):

| Date | Meeting | Time (ET) |
|---|---|---|
| Tuesday, 12 January 2027 | Week 1 meeting | 1:00 PM |
| Tuesday, 19 January 2027 | Week 2 meeting | 1:00 PM |
| (week 3, 26 January) | No meeting | — |
| Tuesday, 2 February 2027 | Week 4 intensive, part 1 | 1:00–5:00 PM |
| Wednesday, 3 February 2027 | Week 4 intensive, part 2 | 9:00 AM–1:00 PM |
| Tuesday, 9 February 2027 | Week 5 wrap-up | 1:00 PM |

The second intensive day was given as "Wednesday, February 2". 2 February 2027 is a Tuesday, so this records it as Wednesday, 3 February. The end times of the weekly meetings and the wrap-up aren't set yet.

Not set yet, but expected:

- **Registered and confirmed** a week before the first meeting, so by Tuesday, 5 January 2027.
- **Group registration closes** at the end of the first week, around Friday, 15 January 2027. The exact time isn't set.
- **The Small Group finishes** after the wrap-up meeting on 9 February 2027. After that, Reviewer sign-up closes too.
- The date recruiting opens isn't set. Section 12 shows when the software allows it.

### 13.2 Risk-Based Forecasting

Follows Indiana. No dates yet.

### 13.3 Open questions

1. ~~**Pilot dates.**~~ Indiana's meeting dates are set (13.1). Still open: the recruiting start, the exact registration close time, and all of Risk-Based Forecasting's dates.
2. ~~**Email task scope.**~~ Settled 14 December 2026 in `InteropHub_Email_Template_Design.md`: the new emails first, with a generic wrapper on all the others until they move over.
3. ~~**Approval.**~~ Approved without changes at the 14 December 2026 afternoon meeting.

## 14. Decisions Log

| Date | Decision |
|---|---|
| 2026-12-03 | Calendar invites: one source per meeting, one invite per meeting, one per person, invite points back to InteropHub. Don't ask for mailbox access yet. |
| 2026-12-14 | A Small Group type of Topic Reference, on its own public topic in the Emerging Standards Topic Space. The Topic Reference is private to the group and kept as the record after the group closes. |
| 2026-12-14 | Three-step self-service flow that can be done in pieces, resumed and changed. Email buttons pre-fill the answer. |
| 2026-12-14 | Reviewers are participants at their own level and are tracked so they can be added to later review rounds. Agreeing to a level is agreeing to review: no confirmation request, opt-out kept. |
| 2026-12-14 | Calendar invites are a general meeting feature. A meeting's calendar is managed either outside InteropHub or by InteropHub, never both. Existing meetings stay outside. Both download and emailed invites, with tracking and cancellations. |
| 2026-12-14 | Only Group participants get meeting invites. Group members say which meetings they can attend. Missing one is fine; two or more prompts a switch to Reviewer. People shouldn't join the Group partway through. |
| 2026-12-14 | Group and Reviewer participants can see each other's names; they just aren't listed on calendar invites. |
| 2026-12-14 | Following leaves the answer open. Declined is only for an active no. |
| 2026-12-14 | Make InteropHub's emails look better overall, with one template and a coherent strategy, as a separate task. Start it first, on 14 December, before the rest of the plan is approved. |
| 2026-12-14 | Try to set up `meetings@immregistries.org` as the invite organizer; fall back to `informatics-noreply@`. A later switch is small, because meetings aren't scheduled far ahead. |
| 2026-12-14 | Group registration closes at a date and time the Small Group sets, not by default. After it, only the Group option goes away and people are told to contact the organizer. Reviewers can sign up until the Small Group is finished. |
| 2026-12-14 | The viewer's time zone is shown on meeting pages and can be changed there; the change is saved to their profile and the meetings are relisted in it. |
| 2026-12-14 | Chat, a pre-meeting checklist and reading invite replies are deferred until needed. |
| 2026-12-14 | The plan was approved without changes at the afternoon meeting. |
| 2026-12-15 | Indiana is the first pilot. Its meetings are 12 and 19 January, 2–3 February (the intensive) and 9 February 2027 (Section 13.1). Group members are to be confirmed a week before the first meeting. Group registration closes at the end of the first week, and the Small Group finishes after the last meeting. Risk-Based Forecasting follows, with no dates yet. |
| 2026-12-15 | Invites come from `informatics-noreply@immregistries.org`, the current sender. `meetings@immregistries.org` is on hold. InteropHub doesn't read replies; any that come in can be seen on that account. |
| 2026-12-15 | The order of work is run one Dandelion action at a time. Each action updates this plan and proposes the next. |
| 2026-12-15 | Piece 1 built. The `small-group` type (templates v0.31.0) may be public or private: keeping a group's guide to the group is the InteropHub `audience` setting (piece 2), not a rule of the type. Its sections are SG-1 About This Work Group to SG-8 Closeout and Handoff, plus the appendix SG-9 Resources. The group's scope uses the front-section Scope that every Topic Reference has, rather than a section of its own. The type marker is the existing `referenceType` in `guide.json` and the build manifest. A Small Group links to a guide on its own topic; until piece 2, that link follows today's topic-level access. |
| 2026-12-15 | Piece 2 built. Group-only readers are found through the Small Group that links the guide (`es_small_group.guide_document_id`): its active participants (matched by account, or by email when the member has no account yet) and the initiative's managers of any role. "The topic's champions and staff" are the topic's editors: its champions and support, Topic Space admins and global admins. `SMALL_GROUP` needs hosting on InteropHub, because an externally published guide can't be held to a group. A reviewer outside the group is skipped from a round with the reason `not_in_group`. A reader outside the group who opens the guide gets a "for its work group" page linking to the topic. The topic page's "Work group only" entry gets its link to the participation page in piece 4. |
