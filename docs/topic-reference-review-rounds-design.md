# Topic Reference Review Rounds in InteropHub

**Status:** Proposed design, not yet scheduled
**Scope:** InteropHub, and `content-publishing-templates` release v0.26.0 for the reviewer's side in the web guide (Section 13)
**Builds on:** `docs/topic-reference-comments-design.md`, `docs/tasks/topic-reference-comments-api-contract.md`, `docs/tasks/topic-reference-version-display-and-comment-modes.md`, `docs/interophub-meeting-cadence-design.md` (action queue and badge)
**Primary purpose:** Let a topic's champions ask a named set of people to review a specific version of a Topic Reference by a stated time, show each reviewer where they stand, and keep the round's author informed, without ever blocking comments.
**Amended 2026-12-03** for review questions (Section 10): authors ask a round's reviewers questions anchored in the text and see the answers. This replaces the deferred verdict. Decisions by the product owner 2026-12-01 (from a reviewer's request 2026-11-30).

## 1. Decision Summary

- A **review round** is a time-bounded request for review of one version (label) of one Topic Reference. A guide goes through a series of rounds. There is at most one active round per guide.
- Champions set up a round by picking **reviewers** from the topic's followers or from any user, including people invited by email who have no InteropHub account yet.
- Each round has one **round author**, a champion who receives the round's updates. Any champion can edit a round's dates, roster, and author at any time.
- Each round has an exact **start**, **reminder**, and **close** time. They are coordination only. Comments are accepted before, during, and after a round. After the close time, reviewers are told that the review period is over and that their review is still welcome.
- When a new round is set up, the previous round's reviewers are carried forward by default. The champion chooses whether to **ask everyone to confirm** (useful after a gap) or **ask only new reviewers** (useful for tight back-to-back rounds).
- Each reviewer has a status in the round: **Invited**, **Not started**, **Started**, **Complete**, or **Not this round**. One comment moves a reviewer to Started. Leaving an **overall comment** on the whole document is what completes a review, and that comment goes straight to the round author.
- Reviewers can step out at any time, either for this round ("Not able to review this time") or for good ("Remove me from future review rounds"). The interface makes both easy and guilt-free. The point is honesty, not compliance.
- The round author gets an email for each completed review, a daily digest of new comments, and a summary at the close time. Champions see the same information in InteropHub.
- Reviewers with an open review get the red **Action needed** badge in the InteropHub header, through the same action queue that drives meeting-cadence actions today.
- Accepting a review invitation makes the reviewer a follower of the topic.
- All times are stored as UTC instants and displayed in the viewer's time zone with the month spelled out ("Friday, 5 December 2026, 5:00 PM EST"), because reviewers are international.
- Champions can ask the round's reviewers **review questions**, anchored in the text like comments: yes/no, choose one, choose any, short text, or long text, each required or optional. Answers are their own records, tallied per question. A reviewer is Complete only with the overall comment and every required question answered. A verdict such as "Is this ready to publish?" is just a required yes/no question (Section 10).

## 2. Terms

| Term | Meaning |
|---|---|
| Review round | One time-bounded review of one label of a guide. Numbered 1, 2, 3 within the guide. |
| Round label | The guide version under review, for example `v0.3.0`. Rounds use the labels from the version-display design. |
| Champions | In this design, the topic team: champions (including Support) and staff. Staff have the same rights as champions over review rounds, because they support the champions and act on their behalf. They are only left out of the headline champion list. |
| Round author | The champion or staff member who receives the round's emails. One per round. |
| Reviewer | A user on the round's roster. |
| Overall comment | A reviewer's top-level comment on the whole document, attached at the document root. It completes their review. |
| Round focus | A short note from the champions telling reviewers what this round is for, for example "Check the consent section. We expect one more round in January." |
| Review question | A one-sentence question the champions ask the round's reviewers, anchored to a place in the guide or to the whole document (Section 10). |
| Answer | One reviewer's answer to one review question. One per reviewer per question, editable. Not a comment. |

## 3. Round Lifecycle

| State | When | What happens |
|---|---|---|
| **Planned** | Created, start time in the future | No emails yet. Champions can edit freely. Reviewers do not see it. |
| **Open** | Start time reached | Invitations and round-open notices go out. Reviewers see the banner and the badge. |
| **Past due** | Close time passed | Reviewers who are not complete see "The review period ended on ... Your review is still welcome." The badge stays until they finish or step out. The round author gets the summary email. |
| **Superseded** | The next round for the guide opens | The round becomes history. Open reviewer actions from it are dropped from the badge and digest. Reviews that arrive later still count toward the round they were made in (Section 5.2). |

A champion can also **cancel** a Planned or Open round, which drops its actions and sends nothing further.

When a round is superseded or cancelled its answers are frozen. Its questions can still be resolved, so the author can record what was decided (Section 10.6).

The scheduler that already runs the meeting lifecycle and digests moves rounds from Planned to Open and from Open to Past due, and sends the reminder at the reminder time. The transitions are idempotent, so a missed run catches up on the next one.

## 4. Setting Up a Round

From the topic's Topic Reference page in InteropHub, a champion chooses **Start a review round** and fills in:

1. **Label** under review, from the guide's labels. The label must have a hosted upload or a registered URL.
2. **Start**, **reminder**, and **close** times, as exact dates and times in the champion's time zone. Sensible defaults: start now, close in 7 days, remind 2 days before close.
3. **Round author**, defaulting to the person setting it up. Must be a champion or staff member of the topic.
4. **Round focus**: optional, shown to reviewers in the guide banner and the emails. This is where the champions say what "ready" means for this round.
5. **Reviewers**. The roster starts with the previous round's reviewers, except those who chose "Remove me from future review rounds" (who are not offered at all) and those who said "Not able to review this time" (who are listed but unchecked). The champion can add topic followers, other users, or email addresses.
6. **Confirmation**: "Ask only new reviewers to confirm" (default when the previous round closed less than 90 days ago) or "Ask everyone to confirm" (default otherwise). The 90 days is fixed in code. The champion can always change the choice.
7. **Questions**: optional. The previous round's questions are offered to copy, with those not yet resolved or withdrawn pre-checked. More can be added now or later (Section 10).

### 4.0 Negative signals when picking reviewers

When a champion adds reviewers, the picker shows any negative signal next to each person so the champion can decide knowingly:

- "Asked not to be included in future review rounds for this topic" (with the date).
- "Not able to review" in recent rounds (for example "Stepped out of Rounds 2 and 3").
- "Did not start" in the last round.

People who asked not to be included are not pre-checked when the roster is carried forward. A champion can still add them, which sends a fresh invitation they can decline again. Reviewers never see these signals about others.

The champion can save the round as Planned or open it now.

### 4.0.1 Picking people

Reviewers are added with the universal person picker (`docs/tasks/universal-person-picker.md`): a quick search that lists the topic's followers first, then other InteropHub users, with a fallback to enter a new person by email and invite them in the same step. The negative signals above are notes the review-round context attaches to matches. The picker should exist before the champion UI for rounds is built, so the reviewer picker is not yet another variant.

### 4.0.2 Private topic spaces

There are no per-topic permissions. Access to a topic in a private topic space comes only from membership in the whole space. When a chosen reviewer is not a member of the topic's private space:

- **A champion or staff member who is not a space admin or global admin is blocked**: "*Name* is not a member of the *space* topic space. Ask a space admin to add them." The rest of the roster can still be saved.
- **A space admin or global admin** is asked to confirm: "Adding *name* as a reviewer gives them access to the entire *space* topic space, not just this topic." On confirmation they are added to the space as an approved member, then to the round. Their invitation says they have been given access to the space.

Public topics need no such step.

### 4.1 Invitations and confirmation

A reviewer who must confirm starts as **Invited** and gets an invitation email. A reviewer who need not confirm starts as **Not started** and gets a shorter round-open notice.

- **Invitation** (first-time reviewers of this topic, or everyone when the champion asks): what a review round is, what the round is for, the dates, how to sign in, and three choices: **I'll review**, **Not able to review this time**, **Not interested in reviewing this topic**. Email addresses without an account get a pending account through the existing invitation path. Signing in through the link completes it.
- **Round-open notice** (carried-forward reviewers): "Round 3 of the *Topic* Topic Reference is open for review on v0.4.0, until Friday, 5 December 2026, 5:00 PM EST." It carries the round focus and the same two step-out links.

Commenting on the guide while Invited counts as accepting. Nobody has to click a button to be allowed to help.

Accepting makes the reviewer a follower of the topic if they are not one already.

## 5. Reviewer Status

### 5.1 Statuses

| Status | Meaning |
|---|---|
| **Invited** | Asked to confirm, has not answered or commented. |
| **Not started** | On the round, no comments yet. |
| **Started** | At least one comment, reply, overall comment, or answer in the round, but not Complete. |
| **Complete** | Has left an overall comment in the round **and** answered every required question that is still open (Section 10.5). Shown as "Complete (after close)" when it became complete after the close time. |
| **Not this round** | Said "Not able to review this time". |

Separately, a reviewer can choose **Remove me from future review rounds** for the topic. That sets Not this round on the current round and keeps them off future rosters. A champion can still add them back by hand, which sends a fresh invitation.

Started and Complete are computed from comments, the overall comment, and answers, so they cannot drift. Invited and Not this round are stored with timestamps, because they are decisions the reviewer made. The time a reviewer last became Complete is also stored, because it triggers the "review complete" email and decides "after close".

A Complete reviewer can keep commenting and change their answers. Their status stays Complete unless a new required question is added (Section 10.7). They can edit their overall comment until the round is superseded.

### 5.2 Which comments count

A comment counts toward a round when its author is on the round's roster and it was created after the round opened and before the next round opened. The label it was made on does not matter. A reviewer reading `latest` instead of `v0.3.0` has still reviewed. Each comment still records `made_on_label` for context.

### 5.3 The overall comment

The overall comment is a top-level comment attached to a reserved document-root anchor (`_document`), with a flag marking it as a **review summary** for a specific round. Each reviewer has at most one per round. Because it is an ordinary top-level comment, it gets a state, a disposition, and a change note like any other, so the round author must respond to it.

Overall comments follow the same visibility as every other comment: anyone who can see the document sees them. "Goes directly to the author" describes the email the round author gets, not a private channel.

The guide shows review summaries in their own "Overall reviews" group at the top of the comment rail, above the anchored comments. The finish-review form says plainly: "Your overall comment goes directly to *Round author name*, the author for this round."

A document-root anchor is useful beyond review rounds: anyone may want to comment on the whole document. This design adds `_document` as a valid anchor for all top-level comments. Only comments flagged as review summaries complete a review.

## 6. What Reviewers See

### 6.1 In the guide

Signed-in reviewers see a banner at the top of the guide once the round opens. Everyone else sees nothing new, and nobody sees a Planned round (Section 3).

- Open: "You're a reviewer for Round 2 (v0.3.0). Please review by Friday, 5 December 2026, 5:00 PM EST. Your status: Started, 4 comments, 2 of 3 required questions answered. **[Finish my review]**" The question part appears only when the round has questions.
- Past due: "The review period for Round 2 ended on Friday, 5 December 2026. Your review is still welcome. **[Finish my review]**"
- Complete: "Thank you. Your review of Round 2 is complete. You can keep commenting or edit your overall comment."

The banner also shows the round focus, a small **Not able to review this time** link, and, when the reader is on a different label than the round's, "This round is reviewing v0.3.0. **[Open v0.3.0]**".

Reviewers see only their own status, never the roster or other reviewers' progress.

### 6.2 In InteropHub

- **Action needed badge.** An open review appears in the header badge and the action queue on `/welcome` (Section 7).
- **Account page.** A "My reviews" list: open and recent rounds with status, dates, and a link into the guide.

## 7. Action Queue and Badge

Today `InteropAiraPageFactory.countNeedsAttention` counts unsnoozed, due-or-overdue meeting-cadence actions from `MeetingActionQueueService`, and shows the red **Action needed** badge linking to `/welcome`. The actions are computed, and only per-user read and snooze state is stored (`es_meeting_action_state`, keyed by meeting and action type).

Review rounds add a second source of actions:

- **Reviewer action:** "Review *Topic* (Round 2, v0.3.0)", due at the round's close time, linking into the guide. It is present while the round is Open or Past due and the reviewer is Invited, Not started, or Started. Finishing, or choosing Not this round, removes it.
- **Round author action (optional):** at close, "Respond to 5 overall reviews for *Topic* Round 2", present while review summaries in the round are still open. This uses the same queue so authors are reminded too.

A review action counts toward the badge from the moment the round opens, not only once it is overdue. Unlike meeting actions, which surface just before they are due, a review is useful to start right away. Snoozing works as it does for meeting actions.

To do this cleanly, the queue should be generalized rather than special-cased:

- Introduce a `UserAction` (source, key, title, context, href, due time, overdue flag) with `MeetingAction` as one producer and review rounds as another.
- Have `countNeedsAttention` and `MeetingActionQueueRenderer` (renamed for the general queue) read from a combined service.
- Store per-user read and snooze state in a table keyed by source and source key, or add a review-round variant alongside `es_meeting_action_state`. The first option is preferred, migrating the existing meeting rows.

The existing daily staff digest (one email per user per day when they have due actions) can then include review actions too. Until the queue is generalized, review reminders are sent only by the round's own reminder email.

**Done (2026-12-03, workstream 4 groundwork):** the queue is generalized. `UserAction` (with `needsAttention()` = overdue or `actionableBeforeDue`) comes from `UserActionSource` producers; `MeetingUserActionSource` is the first, with key `<meetingId>:<actionType>` and `actionableBeforeDue` false so meeting actions behave as before. `UserActionQueueService` combines sources and attaches state from `es_user_action_state` (source, source_key), which replaces `es_meeting_action_state` (rows migrated in `db/unapplied_updates.sql`). The badge, the `/welcome` queue (`UserActionQueueRenderer`), read/snooze (`POST /action-queue/state` with `source`, `key`, `op`) and the staff digest (`StaffActionDigestSource`, every source's `actionsForDigest`) all read it. A review-rounds source only needs to implement `UserActionSource` and be added to `UserActionQueueService.defaultSources()`.

## 8. Emails

All emails show times in the recipient's time zone with the month spelled out, and every reviewer email carries the step-out links.

| Email | To | When |
|---|---|---|
| Invitation | Reviewers asked to confirm | Round opens, or when added to an open round. States the number of required questions ("This round asks 3 questions, 2 of them required."). |
| Round-open notice | Carried-forward reviewers not asked to confirm | Round opens. States the number of required questions, as the invitation does. |
| Reminder | Reviewers who are Invited, Not started, or Started | Reminder time. Names the required questions the reviewer has not answered. |
| New required question | Complete reviewers | A required question is added to an Open or Past due round, or an optional one is made required. Short: "Round 2 of the *Topic* Topic Reference has 1 new required question", the question, and a link to it. At most one per reviewer per hour; later additions in that hour are batched. |
| Review complete | Round author only | Each time a reviewer becomes Complete (Section 5.1). Includes the full overall comment, the reviewer's answers to every question, and links. |
| Daily comment digest | Round author only | Once a day while the round is Open or Past due, only when there are new comments or answers. Lists the new comments by anchor, and the new or changed answers by question, with links. |
| Round summary | Round author only | Close time: who completed, started, did not start, or stepped out, with counts of comments and open review summaries, and for each question its tally (for example "Yes 4, No 1, not answered 2") or the number of text answers. |

There is no separate close email to reviewers. The past-due banner and the badge carry that message more politely.

## 9. Champion View in InteropHub

The Topic Reference page gets a **Review rounds** section, visible to champions and other users who can edit the topic:

- The active round: label, dates, round focus, round author, and a roster table with each reviewer's status, comment count, required questions answered ("2 of 3"), last activity, and a link to their overall comment.
- The round's **questions** in the order they were asked (InteropHub cannot see the guide's reading order; the guide shows them in reading order), each with its anchor, type, required flag, state, and tally (choice counts, "Other" answers listed, text answers listed with names). Each opens to the per-reviewer answers with notes, and to the reviewers who have not answered.
- Edit controls for dates, roster, round author, and focus, and a cancel control. Question controls: add (choosing the place in the guide from its anchors, or the whole document), edit until answered, make required or optional, withdraw, resolve with a note, reopen, and copy from the previous round.
- History of earlier rounds with the same roster table, frozen at supersession.
- The same counts that the round summary email gives.

The daily digest content is also visible here as "New comments since yesterday", so a champion who is not the round author sees what the author sees.

## 10. Review Questions

Authors often need decisions from reviewers, in or about the document: "Should this section cover the 2.5.1 profile too?", "Option A or option B?", "Is this ready to publish?". Comments carry these poorly: the question gets buried and the answers cannot be counted. A review question asks it once, at the place it belongs, and collects one countable answer from each reviewer.

### 10.1 Questions belong to a round

A question exists only inside a review round. To ask a question, a champion sets up a round (Section 4): the round fixes the label, the roster, the dates, the round author, the emails, and the badge. Questions can be added while the round is Planned, Open, or Past due.

### 10.2 The question

- **Text:** one sentence, at most 300 characters.
- **Place:** an anchor, as for a comment, including a block within the anchor area, or `_document` for the whole guide. The guide places a question with the same code that places comments, so it appears next to the text it is about.
- **Required or optional**, set per question.
- **Answer type:**

| Type | Reviewer gives |
|---|---|
| Yes/no | Yes or No |
| Choose one | One of the listed options |
| Choose any | Any number of the listed options, including none (checkboxes) |
| Short text | One line, at most 200 characters |
| Long text | Multi-line text, at most 4,000 characters |

- **Other:** a choice question (choose one or choose any) can add an "Other" option that opens a text box. Expect this to be used a lot; it is one switch when writing the question.
- Choice questions have 2 to 12 options, each at most 200 characters. A round has at most 20 questions.

### 10.3 Answers

- Only reviewers on the round's roster answer. Anyone who can see the document can still comment, including on the question's text.
- One answer per reviewer per question. The reviewer can change or clear it while the round is Open or Past due and the question is open.
- An answer may carry an optional short **note** (at most 500 characters). For discussion, the reviewer leaves an ordinary comment at the same anchor.
- Answers are their own records, not comments. They have no disposition and no state; they are tallied ("Yes 4, No 1").
- Answering counts as activity: it moves a reviewer to Started, and while Invited it counts as accepting, as a comment does.

### 10.4 Who sees answers

- The topic team (champions, Support, space admins) always sees every answer, with names.
- A reviewer sees other reviewers' answers, with names, only after answering that question themselves. Until then they see only that the question exists and whether they have answered it. This is the rule for every question, not a per-question option.
- Other readers of the guide see no questions, answers, or resolution notes (10.9).

### 10.5 Completion

A reviewer is Complete when they have left an overall comment **and** answered every required question that is still open. Questions that are resolved or withdrawn no longer count, answered or not.

"Finish my review" never fails silently. If required questions are unanswered, the form names them with links to each. The overall comment is saved anyway, and the reviewer becomes Complete the moment the last required answer arrives; the "review complete" email goes then.

### 10.6 Resolving

The round author, or any champion, **closes** a question with a short resolution note, for example "Decided: option B." The note is shown with the question to its reviewers. A resolved question takes no more answers, keeps its answers and tally, and can be reopened. Resolving is allowed after the round is superseded, so the outcome can be recorded late.

### 10.7 Changing questions

- Wording, type, and options are **locked once anyone has answered**. To change a question after that, the champion withdraws it and asks a new one. Withdrawn questions are hidden from reviewers; their answers are kept for the topic team.
- The place (anchor) can be changed at any time, as a comment can be re-attached. The required flag can be changed at any time.
- Adding a required question to an Open or Past due round, or making an optional one required, moves Complete reviewers back to Started (the status is computed) and sends them a short "new required question" notice (Section 8). Their badge action returns.
- A new round can copy questions from the previous round (Section 4, step 7). Copies start with no answers.

### 10.8 The verdict, resolved

The verdict deferred in the first version of this design ("Ready", "Ready with changes", "Needs another round") is now just a question: a required yes/no "Is this ready to publish?", or a required choose-one with the champion's own options. Because questions are set per round, each round asks what "ready" means for it.

### 10.9 Confirmed details

Confirmed by the product owner 2026-12-03, where the earlier decisions did not say:

1. Readers who are not on the roster and not on the topic team see no questions (10.4).
2. The guide shows the topic team the questions with their tallies and answers, read-only, in the Review tab (13.1). Writing and resolving questions happens in InteropHub and through MCP.
3. Finishing with required questions unanswered saves the overall comment and leaves the reviewer Started (10.5). A review cannot be completed with a required question unanswered; it becomes Complete when the last one is answered.

### 10.10 Later: questions by Topic Reference type

Some Topic Reference types (the `referenceType` in `guide.json`, such as Country Orientation or Small Group) may need their own standard questions, for example a proposal round asking reviewers about its direction, and a final sign-off answered only by its approver. (InteropHub's old free-text topic type was removed in December 2026.) Copying questions (10.7) and the `copied_from_question_id` link leave room for question sets per Topic Reference type, and a question answered only by named people would need an "asked of" list on the question. Neither is in this release.

## 11. Data Model

Names follow the comments design's `es_guide_*` tables.

**`es_guide_review_round`**: `review_round_id`, `guide_document_id`, `round_number`, `label`, `state` (`PLANNED`, `OPEN`, `PAST_DUE`, `SUPERSEDED`, `CANCELLED`), `round_author_user_id`, `focus_note`, `starts_at`, `remind_at`, `closes_at` (all UTC), `confirm_mode` (`NEW_ONLY`, `EVERYONE`), `opened_at`, `reminder_sent_at`, `summary_sent_at`, `superseded_at`, `created_by_user_id`, `created_at`, `updated_by_user_id`, `updated_at`.

**`es_guide_review_member`**: `review_member_id`, `review_round_id`, `user_id`, `added_by_user_id`, `carried_from_member_id` (null for new), `needs_confirmation`, `invited_at`, `confirmed_at`, `declined_round_at`, `summary_comment_id`, `completed_at`, `created_at`, `updated_at`. Unique on (`review_round_id`, `user_id`).

**`es_guide_reviewer_opt_out`**: `user_id`, `guide_document_id` (or topic), `opted_out_at`. A row means "Remove me from future review rounds". Deleted when a champion adds them back and they accept.

**Comment table changes** (`es_guide_comment`): allow `anchor_id = '_document'`, and add `review_round_id` (nullable), set only on review summary comments.

**`es_guide_review_question`**: `review_question_id`, `review_round_id`, `anchor_id` (may be `_document`), `block_index`, `snippet`, `question_text`, `answer_type` (`YES_NO`, `CHOOSE_ONE`, `CHOOSE_ANY`, `SHORT_TEXT`, `LONG_TEXT`), `options_json` (choice types: ordered list of `{key, text}`; keys `a`, `b`, … assigned on create), `allow_other`, `is_required`, `state` (`OPEN`, `RESOLVED`, `WITHDRAWN`), `resolution_note`, `resolved_by_user_id`, `resolved_at`, `withdrawn_by_user_id`, `withdrawn_at`, `copied_from_question_id`, `created_by_user_id`, `created_at`, `updated_by_user_id`, `updated_at`.

**`es_guide_review_answer`**: `review_answer_id`, `review_question_id`, `user_id`, `choice_keys` (choice types, comma-separated; `yes` or `no` for yes/no), `other_text`, `answer_text` (text types), `note`, `created_at`, `updated_at`. Unique on (`review_question_id`, `user_id`). Clearing an answer deletes the row.

**Member table change** (`es_guide_review_member`): `completed_at` holds the time the reviewer last became Complete (Section 5.1), and is cleared when they stop being Complete.

**Action state:** see Section 7.

All of this goes into `db/unapplied_updates.sql` following `docs/database-release-practice.md`.

## 12. API and MCP Additions

| Endpoint | Purpose |
|---|---|
| `GET /api/guide/{documentKey}/review` | For the signed-in user: the active round they are on (if any) with label, dates, focus, round author name, their status, and comment count. Drives the guide banner. Returns no round for non-reviewers. |
| `POST /api/guide/{documentKey}/review/{roundId}/summary` | Create or replace the caller's overall comment for the round. |
| `POST /api/guide/{documentKey}/review/{roundId}/response` | Caller's answer: `accept`, `not_this_round`, or `opt_out_future`. |
| `GET /api/guide/{documentKey}/review-rounds` | Champions: rounds with rosters and statuses. |
| `POST`/`PATCH /api/guide/{documentKey}/review-rounds[/{roundId}]` | Champions: create and edit rounds, including copying questions from the previous round. |
| `GET /api/guide/{documentKey}/review/{roundId}/questions` | The round's questions as the caller may see them (Section 10.4): the caller's own answers, and others' answers and tallies where allowed. For reviewers and the topic team. |
| `POST`/`DELETE /api/guide/{documentKey}/review/{roundId}/questions/{questionId}/answer` | Reviewers: answer or change an answer, or clear it. |
| `POST`/`PATCH /api/guide/{documentKey}/review-rounds/{roundId}/questions[/{questionId}]` | Champions: add, edit, withdraw, resolve, and reopen questions. |

The step-out links in emails go to signed InteropHub pages, not straight to the API, so they work from any mail client and never carry a token (as with the "Open and comment" bounce in the comments design).

MCP: add `list_review_rounds(document)` and include `review_round_id` and the review-summary flag in `list_comments`, so an author's agent can work through the overall reviews for a round first. For questions: `list_review_questions`, `create_review_question`, `update_review_question`, and `resolve_review_question`, so an author's agent can draft questions while writing and summarize the answers and tallies after.

## 13. Changes in content-publishing-templates (release v0.26.0)

The reviewer's side of a round lives in the web guide, so it needs a new templates release (`C:\dev\writing\content-publishing-templates`). It was planned as v0.24.0; other releases took v0.24.0 and v0.25.0, so it is v0.26.0. Champions' setup, the roster, and all emails stay in InteropHub, and no build tool needs a new option to run a round: a round is set up against a label that is already published.

### 13.1 What the release changes

All of it is in `templates/guide/guide.js` and `guide.css`, and active only when `guide.json` has `comments.mode` `"interophub"` and the reader is signed in. Local-comments mode and readers who are not signed in see no change.

1. **Reading the reviewer's round.** After sign-in, `store.load` also calls `GET /api/guide/{documentKey}/review` (with `pageUrl`, like the other reads). A reader who is not a reviewer gets no round and sees nothing new. The poll that refreshes comments refreshes this too, so the status changes from Not started to Started as soon as the first comment is saved.
2. **Review banner.** A slim banner at the top of the page, below the header and above the front section's status notice, in the states of Section 6.1: open, past due, complete. It shows the round number, the round's label, the dates in the reader's time zone with the month spelled out, the reader's status and comment count, the round focus, and **Finish my review**. When the reader is on a different label than the round's, it adds "This round is reviewing v0.3.0. Open v0.3.0". The reader can collapse it, and the collapsed state is remembered per document and round in local storage, the same way the panel remembers its tab.
3. **"Your review" in the Review tab.** The top of the Review tab gets a "Your review" block above the review flags and feedback-wanted markers, with the same status, focus, and dates as the banner, the finish form, and the step-out links. The strip's Review count gets a marker while the reader's review is open. `?lens=review` links from the emails land here.
4. **Finish my review form.** A text box for the overall comment, with the line "Your overall comment goes directly to *round author name*, the author for this round." It posts to `POST /api/guide/{documentKey}/review/{roundId}/summary`. After submitting, the block shows the comment with **Edit**, and the banner turns to the Complete state. A draft is kept in the browser while it is being written, as comment drafts are today. When required questions are unanswered, the form lists them by name with links before and after saving ("Your overall comment is saved. To finish, answer: …"), and the banner stays Started (Section 10.5).
5. **Step-out links.** "Not able to review this time" and "Remove me from future review rounds", each with a short confirmation inside the page (not a browser dialog), posting to `.../review/{roundId}/response`. Afterward the banner reads "Thanks for letting us know." and offers to undo. An Invited reader also sees **I'll review**, although commenting is enough to accept.
6. **Whole-document comments.** A "Comment on the whole document" button at the top of the Comments tab, for every signed-in reader whose label is not Closed. It posts a top-level comment with `anchor: "_document"`, no block index, and no snippet.
7. **"Overall" group in the Comments tab.** `_document` comments are listed in a group at the top of the Comments tab, before the sections in reading order. They are not "Not placed". Review summaries in it carry a badge such as "Overall review, Round 2". The existing Open/All and Mine filters and author controls (disposition, reply, close) work on them unchanged.
8. **Review questions** (Section 10), when the hub lists the `review-questions` feature. The guide reads `GET /api/guide/{documentKey}/review/{roundId}/questions` with the review and on each poll.
   - **In the text:** a question marker, in its own color, beside the block the question is anchored to, placed by the comment placement code. `_document` questions sit at the top of the Review tab. Selecting a marker opens the question in the Review tab.
   - **In the Review tab:** questions are listed in reading order, mixed with review flags and feedback-wanted markers, in their own color, each with "Required" or "Optional" and the reader's state (not answered, answered, resolved). Unplaced questions follow, as "Not placed".
   - **Answer form:** by type, yes/no and choose-one as radio buttons, choose-any as checkboxes, "Other" opening a text box, short text as one line, long text as a text area, and an optional note. Saving posts to `.../answer`. After answering, the reader sees the others' answers with names and the tally; before, only "Answer to see how others answered." **Change** and **Clear** stay available while the question is open. Drafts are kept in the browser, as comment drafts are.
   - **Resolved questions** show the resolution note and the final tally; withdrawn questions are not shown.
   - **"Your review" block:** "2 of 3 required questions answered", with links that jump to each unanswered required question.
   - **The topic team** sees every question with its tally and answers, read-only, with a link to the round in InteropHub, where questions are written and resolved (Section 10.9).

### 13.2 Anchor name

`_document` cannot collide with a content anchor: `check_content.py` allows only lowercase letters, digits, and hyphens in `<!-- anchor: -->` names, and heading IDs do not start with an underscore. `build_guide.py` needs no change, because no block in the page carries the `_document` anchor. The guide recognizes it by name and places it in the Overall group.

### 13.3 Comment modes

The round's label has its own comment mode from the version-display design. InteropHub refuses to open a round on a label whose mode is **Closed** and warns a champion who closes a label with an active round. Under **Release**, the summary and the reviewer's comments on that label show as usual.

### 13.4 Compatibility

- Additive on both sides. An older guide simply never calls the review endpoint, and its readers can still review: they comment as usual and can finish from InteropHub's "My reviews" page, which offers the same overall-comment form. A v0.26.0 guide against an InteropHub without review rounds gets `404` from `GET .../review`, treats it as "no round", and hides the whole-document button when the hub's document info does not report support for `_document` (a new `features` list in `GET /api/guide/{documentKey}`).
- Older guides show `_document` comments in "Not placed", since the anchor is not on the page. That is acceptable until the project rebuilds. Authors see and dispose of them either way.
- Older guides show no questions. Their reviewers answer on InteropHub's "My reviews" page, which lists the round's questions with the same answer forms. Round emails that mention questions also link to "My reviews", so a reviewer on an older guide has a way to answer. A v0.26.0 guide hides questions when the hub does not list `review-questions` in `features`.
- **Upgrade impact:** rebuild and republish the guide to get the reviewer banner and whole-document comments. No content or configuration changes.

### 13.5 Documentation and tests in the release

- `templates/guide/README.md`: a "Review rounds" section after "Versions and comment modes", and the Overall group under "Annotations panel".
- `guidance/TopicReference.md` and the project agent instructions: when working through comments, take the overall reviews for the current round first. The MCP `list_comments` result marks them (Section 12).
- `CHANGELOG.md` entry, and the release in `process-releases.json` with impact "rebuild".
- Tests in `validate.ps1`, using the existing headless-browser checks against `tests/fixture-project/` with a stubbed hub: banner states (open, past due, complete, other label), finish and edit, step-out and undo, the Overall group, the whole-document button, and behavior when the review endpoint returns `404`. For questions: markers placed beside their blocks, each answer type with and without Other, others' answers hidden until answering, required count and jump links, finishing with a required question unanswered, resolved and withdrawn questions, the topic team's read-only view, and a hub without `review-questions`.
- Nothing internal: the public repository describes the reviewer's mechanics only, with generic names and no InteropHub URLs beyond the configured hub.

### 13.6 API contract

`docs/tasks/topic-reference-comments-api-contract.md` gets an amendment for the endpoints in Section 12, the `_document` anchor, the `reviewRoundId` and `isReviewSummary` fields on comments, and the `features` list. It is written and agreed before either side is built, and its change table records "Templates v0.26.0" as the consumer, as earlier amendments did.

Done 2026-12-01: contract Section 11 and the amendments in 1.1, 3.2, 3.6, 5.1, 5.2, 5.4, 5.6, 6.2, and 8.2, agreed by the product owner. The contract also adds `reviewRoundNumber` on threads, a `lens` parameter on `/guide/open` for email links into the Review tab, and `dryRun` with `skipped` and `signals` on creating a round. Where this design and the contract differ in detail, the contract governs.

Done 2026-12-03: a second amendment for review questions (Section 10), agreed by the product owner the same day: contract Section 12, and changes to 1.2, 3.2, 5.1 (`review-questions` feature), 8.2, 10, and 11.1 to 11.6.

## 14. Suggested Workstreams

Review questions ship in the first review-rounds release: InteropHub 0.13.0 (with the `db/v0.13` tables) and templates v0.26.0. They are folded into the workstreams below rather than added as a later one.

1. **Data and rounds core:** tables (including `es_guide_review_question` and `es_guide_review_answer`), round service, question and answer service, state transitions in the scheduler, status computation including required questions (Section 10.5).
2. **Champion UI:** set up and edit rounds, roster with carry-forward and confirmation modes, review rounds section; question authoring (add, edit until answered, required flag, withdraw, resolve, reopen, copy from the previous round), tallies, and per-reviewer answers (Section 9).
3. **Emails:** invitation and round-open (number of required questions), reminder (unanswered required questions), new required question, review complete (with answers), daily digest (with new answers), round summary (with tallies).
4. **Generalized action queue and badge:** `UserAction`, combined service, state table, digest inclusion. A new required question brings a Complete reviewer's action back.
5. **API contract amendment** (Section 13.6): rounds agreed 2026-12-01; questions (contract Section 12) agreed 2026-12-03. Done.
6. **Guide API in InteropHub:** review endpoint, summary and response endpoints, `_document` anchor, `features` list; question listing, answer, and question authoring endpoints, and the MCP question tools.
7. **content-publishing-templates v0.26.0** (Section 13): banner, Your review block, finish form, step-out links, whole-document comments, Overall group; question markers, Review tab questions, answer forms, required count and jump links, finish form naming unanswered questions; docs, tests, release.
8. **Reviewer account page:** "My reviews", including the overall-comment form and the question answer forms for guides built before v0.26.0.

The universal person picker (`docs/tasks/universal-person-picker.md`, steps 1 to 3) comes before workstream 2. Workstream 4 is useful on its own and can go first. Workstreams 1, 5, 6, and 7 together are still the smallest piece that delivers a working review round with questions; in that piece questions can be written through the API and MCP before the champion UI (workstream 2) exists. Workstream 7 can be built against a stubbed hub once the contract is agreed, so it can run in parallel with 6.

The new answer and question paths (`/api/guide/*/review/*/questions/*`, `/api/guide/*/review-rounds/*/questions*`) must pass production Apache and ModSecurity as the comment paths do (AART #3970, #3973); ask for that in the 0.13.0 release ticket.

## 15. Resolved Questions

1. A reviewer added to an already-open round follows the same rule as at open: an invitation if they must confirm, otherwise the round-open notice.
2. The threshold for defaulting to "Ask everyone to confirm" is 90 days, fixed in code. It is only a default.
3. Champions see negative signals (opted out, stepped out, did not start) when picking reviewers (Section 4.0).
4. No fixed verdict. A verdict is a required review question (Section 10.8).
5. Overall comments are visible to anyone who can see the document, like all comments (Section 5.3).
6. Reviewers outside a private topic space: non-admins are blocked; space and global admins can add them to the whole space after confirming (Section 4.0.2).
7. Staff have the same rights as champions over rounds, including being round author (Section 2).
8. People are added with the universal person picker, a separate task (`docs/tasks/universal-person-picker.md`).
9. Reviewers are not told about a round before it opens. A Planned round is not secret, but there is nothing for a reviewer to do until it starts, so the guide has no "before start" banner (contract 11.2).
10. "Staff" are the topic's Support subscribers, the people staffing the topic. Rights over rounds come from `canEditTopic` (champions, Support, space admins).
11. Review questions exist only inside a round, are anchored like comments, are one sentence, and are required or optional (Section 10).
12. Answers are their own records, one per reviewer per question, editable, tallied, with an optional note and no disposition (10.3).
13. Only the roster answers. The topic team sees all answers with names; a reviewer sees others' answers after answering that question, for every question (10.4).
14. Complete needs the overall comment and every open required question answered (10.5).
15. Wording is locked once answered; a new required question on an open round moves Complete reviewers back to Started and sends a notice; a new round can copy questions (10.7).
16. Readers outside the roster and topic team see no questions; the topic team sees them read-only in the guide; an overall comment without every required answer is saved but does not complete the review (10.9, confirmed 2026-12-03).
