# Small Group dry run in production

A dry run of the whole Small Group flow in production, before Indiana uses it
(Small Group design, Section 12, piece 10-3). The point is for **Sabrina** to go
through **every communication** the flow sends, as the organizer, and for the
people invited to see what lands in their inbox and calendar.

| Who | Role in the test | Calendar to check |
|---|---|---|
| Sabrina Matlock | Organizer: does most steps | Outlook (desktop) |
| Nathan Bunker (`nbunker@immregistries.org`) | Invited, joins the Group; does the setup | Outlook (web) |
| Nathan Bunker (`nathan.bunker@gmail.com`) | Invited, joins the Group | Gmail and Google Calendar |
| Melissa McClung | Invited, joins as a Reviewer, then switches | Outlook (desktop or web) |
| Nick MacDonald (HLN) | Invited, joins the Group; outside AIRA | His own mail system; Apple Calendar if he has it |

If nobody has Apple Calendar, Nathan adds an iCloud address as a second address
on one of the accounts, or forwards an invite to an iPhone, and notes it in the
feedback table.

## Part 1. Set up before Sabrina starts

### Already in the release (`db/unapplied_updates.sql`)

- Sabrina is an InteropHub admin (she runs Small Groups, including their meetings).
- Private Topic Space **InteropHub Testing** (`interophub-testing`), kept after the
  test: everyone with an `immregistries.org` address, plus Nick and Nathan's Gmail
  account by name.
- Topic **Test Work Group (dry run)** (`interophub-test-work-group`) in that space.
- Private initiative **InteropHub Test Work Group (dry run)**, with Sabrina and
  Nathan as managers. Its roster is empty: the testers come in through the
  invitation campaign.
- Meeting series **Test Work Group meetings (dry run)**, calendar invites managed by
  InteropHub, with four draft meetings at 1:00 PM Eastern for half an hour: the
  Tuesday at least a week after the release, the Thursday after it, and the same
  two days a week later.

### Done by Nathan (with Claude) after the release

1. **Check the release.** Open the space, the topic, the initiative and the series
   in production, and write their ids in the cleanup notes (Part 5). Check the four
   meetings' dates. If they fall where nobody will be around, move them on each
   meeting page (this sends nothing yet, because no invites exist).
2. **Copy the Topic Reference.** Copy the Indiana work group's Topic Reference
   (`AIRA Dropbox/Nathan Bunker/Indiana School Interop Project/3_Topic References/in-roster-work-group-2027`)
   to `AIRA Dropbox/Nathan Bunker/InteropHub Testing/test-work-group-2027`. In the copy:
   - `guide.json`: `id` and `comments.document` become `test-work-group-2027`,
     `interophubTopic` becomes the test topic's id, `location` the new folder,
     `version` `v0.1.0`.
   - Title and opening: "Test Work Group (dry run)", with a line saying it's a copy
     of the Indiana work group's Topic Reference for testing; replace "Indiana" in
     the group's name where it reads as the real group.
   - Build it, register it on the test topic and upload it as `v0.1.0` and
     `latest` (`publish_guide_to_hub.py`), then make it the topic's current guide.
3. **Set the first homework.** Through the guide API, set a **review flag on the
   Scope section** (`POST /api/guide/test-work-group-2027/review-flags`, anchor
   `scope`), with the note "Read the scope: is anything missing, or in the wrong
   list?". This stands in for the Group's first homework, which the kickoff round
   will ask them to do.
4. **Check the testers can sign in.** Nick signs in once and opens the test topic,
   so we know he can see the private space before the invitation goes.

## Part 2. Sabrina's script

Each step says what to do, what should happen, and who gets what. Tick it off and
note anything odd in the feedback table (Part 4). Times are approximate; the
emails go within a minute.

### A. Set up the Small Group (about 10 minutes)

1. On the initiative **InteropHub Test Work Group (dry run)**, add a Small Group:
   - Name: **Test Work Group, cycle 1**
   - Topic: **Test Work Group (dry run)**
   - Meeting series: **Test Work Group meetings (dry run)**
   - Cycle start: the day of **Test meeting 1**; working day: none; closeout date:
     the day after **Test meeting 4**.
2. On the Small Group page, link the **Topic Reference** (Test Work Group (dry
   run)), and in its Guide settings set **Who can read it** to the work group only.
3. Open the **Participation page** (Participation page card), copy its link, and
   set the Group registration close date to a week after Test meeting 1.
4. On **Test meeting 1**, check the calendar setting under its time says
   **InteropHub** (it comes from the series).

**Check:** the Small Group page lists no participants yet; the Participation page
opens for you.

### B. Invite people (the invitation and its reminder)

5. **Invite people**: untick the topic followers, and type the four addresses:
   `nbunker@immregistries.org`, `nathan.bunker@gmail.com`,
   `mmcclung@immregistries.org`, `nmacdonald@hln.com`. Add a short note.
   Choose **Send now**, with a **planned reminder** for the next day.
6. Look at the preview: the counts, the list and the email itself. Send.

**Each tester gets:** "You're invited to the Test Work Group…" from "Sabrina via
InteropHub", replies going to Sabrina, with Join the group, Be a reviewer, Just
follow along and Other choices.

**Check:** the Participation page card lists four people emailed. **Coverage**
shows them as Emailed with No answer yet.

### C. The testers answer (testers, then Sabrina checks)

7. Nathan (both addresses) and Nick choose **Join the group**; Melissa chooses
   **Be a reviewer**. Each confirms with one click and signs in if asked.
8. In **step 2**, each Group member answers the four meetings:
   - Nathan (immregistries): can attend all four.
   - Nathan (Gmail): can attend 1, 2 and 3; **can't attend 4**.
   - Nick: can attend 1 and 3; **can't attend 2 and 4** (two or more), then
     chooses **Keep me in the group**.
9. Each Group member presses **Email me the calendar invites**.

**Each Group member gets:** one calendar invite per meeting they can attend, from
"AIRA Meetings" (`informatics-noreply@immregistries.org`). Each should appear in
their calendar (or offer to), at the right time in their own time zone, with the
meeting page as its location.

**Check (Sabrina):** the Small Group page's Group table shows Nick flagged "Can't
attend 2 of 4" and "Chose to stay in the group"; each member's "N meeting invites
sent". Coverage shows the answers, Meetings and Next steps. Test meeting 1's page
shows **Invites from InteropHub** with who has it.

### D. The reminder (the next day)

10. The planned reminder goes the next day to anyone who hasn't answered. If
    everyone has, open **Reminders and adding people** and add one more address
    (someone at AIRA who agrees to be emailed), then **Send a reminder now** the
    next day, or skip this step.

### E. The kickoff review round (the first homework)

11. On the Small Group's checklist, follow **Set up the kickoff round**: a round
    on the Test Work Group's Topic Reference, adding people from the Small Group
    (**Both**). Open it.

**Each participant gets:** the round-open email. Opening the guide shows the
**review flag on the Scope section**. Nathan (Gmail) leaves one comment on Scope.

**Check:** the round page shows **From Small Groups** and each reviewer's status;
Coverage's Next steps shows their status in the round.

### F. Meeting emails, with the added-meeting line

12. As admin, **add a fifth meeting** to the series inside the cycle: the
    Wednesday between Test meetings 3 and 4, 1:00 PM Eastern, named **Test
    meeting 5 (added)**.
13. On **Test meeting 1**, move it to **Proposed** and send the suggested
    **Proposed agenda** email to the series.

**Group members get:** the agenda email with a line after the greeting: "A
meeting was added on *day*. Can you attend?", linking to step 2. They also see an
**Action needed** item. Each answers the new meeting; those who can attend get its
invite.

### G. Changes to meetings (updates and cancellations)

14. **Move Test meeting 2** to the next day, same time.
15. **Change the end time of Test meeting 3** to 2:00 PM.
16. **Cancel Test meeting 4.**

**Those holding each invite get:**

- For 14: "Updated invitation: Test meeting 2…", with Now and Was, and "Please
  tell us again whether you can attend", linking to step 2. The calendar event
  moves (it must not be duplicated).
- For 15: "Updated invitation: Test meeting 3…" saying the time has changed; the
  event's end changes. No request to answer again.
- For 16: "Cancelled: Test meeting 4…"; the event is removed or marked cancelled.
  (Nathan's Gmail answered can't attend 4, so got nothing.) The series' cancellation
  email (if Sabrina sends the suggested one) goes too.

**Check:** step 2 shows Test meeting 2 as **Moved: please answer again**; each
person's line on the meeting pages says "Invite sent …; updated …" or "Invite
cancelled … (meeting cancelled)".

### H. People changing their minds

17. Nathan (immregistries) changes Test meeting 3 to **can't attend**: a
    cancellation arrives and the event goes. He changes it back: a new invite.
18. Nick presses **Stop emailing me the invites**: cancellations for every
    meeting he had.
19. Melissa goes back to the Participation page, changes her step 1 answer to
    **Join the group**, answers step 2, and asks for the invites: she gets them.
20. Nathan (Gmail) changes to **Reviewer**: cancellations for his invites.

### I. Wrap up

21. Sabrina exports **Export people** and **Export organizations** from Coverage
    and opens them.
22. Everyone fills in Part 4. Nathan collects it and writes the follow-ups as
    Dandelion actions.

## Part 3. What each tester does

- Open each email as it comes and **look in your calendar** after each one: is the
  event there, at the right time, once?
- Answer the invitation, step 2 and the review round as the script says.
- Don't Accept or Decline the calendar invites (they're sent without asking for a
  reply). If your calendar sends a reply anyway, note it.
- Note anything confusing in the email wording too, not just what's broken.

## Part 4. Feedback

| Step | Tester | Mail and calendar app | What happened | What looked wrong |
|---|---|---|---|---|
| | | | | |

Things to watch especially:

- The invite appears once, at the right time, in the tester's time zone.
- An update moves the existing event; it doesn't add a second one.
- A cancellation removes the event or marks it cancelled.
- A downloaded **Add to my calendar** copy is replaced by the emailed invite, not
  doubled.
- The sender shows as "AIRA Meetings" and doesn't warn about the organizer.
- Nick's mail system lets the calendar part through (outside AIRA).

## Part 5. Cleanup notes

Fill in the ids as the test runs. A later release removes the test data in this
order; nothing here deletes the space, its members or Sabrina's admin flag.

| What | Id(s) |
|---|---|
| Topic Space InteropHub Testing (kept) | |
| Test topic `interophub-test-work-group` | |
| Initiative `interophub-test-work-group` | |
| Small Group "Test Work Group, cycle 1" | |
| Meeting series "Test Work Group meetings (dry run)" | |
| Meetings (four seeded, plus any added) | |
| Guide document `test-work-group-2027` | |
| Review round(s) | |
| Campaign(s) | |

**Before deleting anything:** cancel every test meeting that hasn't happened (on
its meeting page) and let the sender run, so nobody keeps a test event in their
calendar. Check `es_meeting_calendar_invite` has no `SENT` rows for the test
meetings.

**Rows to remove** (draft; confirm the tables and order against the schema at the
time, and run it in a release's `unapplied_updates.sql`):

- Meetings: `es_meeting_calendar_invite`, `es_meeting_availability`,
  `es_meeting_invite_request` (by series), `es_meeting_communication` and the
  `email_send_log` rows that point at those communications (or keep the log and
  null the link), agenda items and presenters, attendance, then `es_meeting` and
  the `es_topic_meeting`.
- Small Group: `es_guide_review_round_source`, the review round's reviewers and
  the round, `es_small_group_invitation`, `es_small_group_campaign`,
  `es_small_group_participant`, the Small Group checklist, then `es_small_group`.
- Initiative: `es_initiative_timeline_entry`, `es_initiative_member`,
  `es_initiative_organization`, `es_initiative_manager`, then `es_initiative`.
- Guide: guide comments and review flags, versions and builds (and their stored
  files), then `es_guide_document`.
- Topic: subscriptions, Action needed state (`SMALL_GROUP_INVITE`,
  `SMALL_GROUP_MEETINGS` keys), `es_topic_change` rows, then `es_topic`.
- Keep: the space and its members, Sabrina's admin flag, the testers' accounts and
  their time zones.

```sql
-- Draft only: fill in the ids, check every table against the schema first.
-- SET @space := ...; SET @topic := ...; SET @initiative := ...; SET @group := ...;
-- SET @series := ...;
-- DELETE FROM es_meeting_calendar_invite WHERE es_meeting_id IN (SELECT es_meeting_id FROM es_meeting WHERE es_topic_meeting_id = @series);
-- DELETE FROM es_meeting_availability WHERE es_meeting_id IN (SELECT es_meeting_id FROM es_meeting WHERE es_topic_meeting_id = @series);
-- DELETE FROM es_meeting_invite_request WHERE es_topic_meeting_id = @series;
-- ... (the rest, in the order above)
```

Also outside the database: delete the test Topic Reference folder
(`AIRA Dropbox/Nathan Bunker/InteropHub Testing/test-work-group-2027`) or keep it as a
sample, and close the Dandelion actions for the follow-ups.
