# Small Group dry run in production

A dry run of the whole Small Group flow in production, before Indiana uses it
(Small Group design, Section 12, piece 10-3). **Sabrina** sets up a pretend work
group and runs it the way she'll run Indiana's, and four testers answer as
members would, so we see **every email and calendar invite** the flow sends.

| Who | Role in the test | Calendar to check |
|---|---|---|
| Sabrina Matlock | Organizer: does the walkthrough in Part 2 | Outlook (desktop) |
| Nathan Bunker (`nbunker@immregistries.org`) | Invited, joins the Group; does the setup in Part 1 | Outlook (web) |
| Nathan Bunker (`nathan.bunker@gmail.com`) | Invited, joins the Group | Gmail and Google Calendar |
| Melissa McClung | Invited, joins as a Reviewer, then switches | Outlook (desktop or web) |
| Nick MacDonald (HLN) | Invited, joins the Group; outside AIRA | His own mail system; Apple Calendar if he has it |

If nobody has Apple Calendar, Nathan adds an iCloud address as a second address
on one of the accounts, or forwards an invite to an iPhone, and notes it in the
feedback table.

## Part 0. What you're about to do (Sabrina, read this first)

A **Small Group** is a short, focused work group: a few people meet several times
over a month or two to produce one thing, and others review what they produce.
InteropHub runs the paperwork: it invites people, asks who will join, asks the
members which meetings they can attend, sends them calendar invites with the
Zoom link, and keeps those invites up to date when meetings change.

For this test you play the organizer of a pretend group, **Test Work Group,
cycle 1**. Its four meetings are real calendar events at 1:00 PM Eastern, so
the testers will see real emails and invites. Nothing goes to anyone outside the
four testers.

**Your home base is the Small Group page.** You'll create it in step A. At the
top is a **Getting ready** panel with seven steps, each with a short "what this
is for" and the button that does it. Work down it in order; each step turns to
**Done** when it's finished, and a step you can't do yet says **Waiting** and
what it's waiting for. Under the panel are the group's **Meetings**, the
**Participation page** card, the people, and (folded away at the bottom) the
full checklist of a Small Group's work, which you can ignore for this test.

Every step below says **why** you're doing it, **where** to click, and **what
you should see**. If what you see doesn't match, write it in the feedback table
(Part 4) and carry on if you can. Confusing wording counts as a finding too.

**Before you start:** create a Zoom meeting for the test in your Zoom account:
a recurring meeting, Tuesdays and Thursdays at 1:00 PM Eastern for 30 minutes
(or one meeting with no fixed time). Keep its **join link** and its **meeting
ID and passcode** handy; you'll paste them in step 3.

## Part 1. Set up before Sabrina starts (Nathan)

### Already in the release

- Sabrina is an InteropHub admin (she runs Small Groups, including their meetings).
- Private Topic Space **InteropHub Testing** (`interophub-testing`), kept after the
  test: everyone with an `immregistries.org` address, plus Nick and Nathan's Gmail
  account by name.
- Topic **Test Work Group (dry run)** (`interophub-test-work-group`) in that space.
- Private initiative **InteropHub Test Work Group (dry run)**, with Sabrina and
  Nathan as managers. Its roster is empty: the testers come in through the
  invitation.
- Meeting series **Test Work Group meetings (dry run)**, calendar invites sent by
  InteropHub, with four draft meetings at 1:00 PM Eastern for half an hour, named
  Test meeting 1 to 4: the Tuesday at least a week after the release, the
  Thursday after it, and the same two days a week later. They have no Zoom link
  yet: Sabrina adds it in step 3.

### Done by Nathan (with Claude) after the release

1. **Check the release.** Open the space, the topic, the initiative and the series
   in production, and write their ids in the cleanup notes (Part 5). Check the four
   meetings' dates. If they fall where nobody will be around, move them on each
   meeting page (this sends nothing yet, because no invites exist).
2. **Copy the Topic Reference.** The copy is ready in
   `AIRA Dropbox/Nathan Bunker/InteropHub Testing/test-work-group-2027` (from the
   Indiana work group's, retitled "Test Work Group (dry run)", with a "Test copy"
   notice). Check `guide.json`'s `interophubTopic` is the production test topic's
   id, build it, register it on the test topic and upload it as `v0.1.0` and
   `latest` (`publish_guide_to_hub.py`), then make it the topic's current guide.
   Leave **who can read it** at the default: Sabrina sets it in step 2.
3. **Set the first homework.** Through the guide API, set a **review flag on the
   Scope section** (`POST /api/guide/test-work-group-2027/review-flags`, anchor
   `scope`), with the note "Read the scope: is anything missing, or in the wrong
   list?". This stands in for the Group's first homework, which the kickoff round
   will ask them to do.
4. **Check the testers can sign in.** Nick signs in once and opens the test topic,
   so we know he can see the private space before the invitation goes.

## Part 2. Sabrina's walkthrough

Tick each step off as you go. Emails go within a minute or two.

### A. Create the Small Group (5 minutes)

**Why:** the Small Group ties together everything for one cycle of the work
group: its topic, its meetings, its Topic Reference and its people.

**Where:** sign in to InteropHub. Choose **Initiatives** in the top menu, then
**InteropHub Test Work Group (dry run)**. In the row of tabs under the menu,
choose **Small Groups**, then **New Small Group**. Fill in:

- Name: **Test Work Group, cycle 1**
- Topic: **Test Work Group (dry run)** and Meeting series: **Test Work Group
  meetings (dry run)** (both are already chosen for you).
- Cycle start: the day of **Test meeting 1**; Working day: leave empty;
  Closeout: the day after **Test meeting 4**. (Nathan will tell you the dates;
  they're also in step 3's table once the group exists.)
- Leave the rest as it is.

**You should see:** the new Small Group page, with the **Getting ready** panel
saying **1 of 7 done**: step 1, Group details, is Done.

### B. Getting ready: steps 2 to 4 (10 minutes)

Work down the panel. Each step's button is in its row on the right.

**Step 2. Topic Reference.**
*Why:* the Topic Reference is the group's working document. Members and
Reviewers read it and comment on it, and the kickoff round (step 6) asks them
to. Keeping it to the work group means only the people in the group can read
the draft.
*Where:* press **Set who can read it** (or **Link it**, if none is linked). In
the box, the Topic Reference is **Test Work Group (dry run)**; tick **Only this
Small Group can read it** and save.
*You should see:* step 2 Done, "Linked; only this Small Group can read it".
**Open it** shows the document.

**Step 3. Meetings and Zoom link.**
*Why:* Group members are asked which of the meetings they can attend, and those
who ask for calendar invites get one for each meeting they can make. The invite
carries the Zoom link, so people join straight from their calendar. Set it
before anyone answers, so the first invites already have it.
*Where:* press **Go to Meetings** (it scrolls down to the Meetings section).
Press **Zoom link**, paste the join link from Zoom, and paste the meeting ID and
passcode into **Join details**. Leave **Also use it for the series' upcoming
meetings** ticked, and save.
*You should see:* "Zoom link:" followed by your link, and every meeting in the
table with Zoom link **Set** and Calendar invites "From InteropHub, none sent
yet". Back in the panel, step 3 is Done. To check one meeting, click its name:
the meeting page opens.

**Step 4. Participation page.**
*Why:* the participation page is where each invited person chooses: join the
Group (attend the meetings), be a Reviewer (review without attending), just
follow, or decline. Until it's open, only you can see it. The **Group
registration close date** is when the "join the Group" choice goes away;
people can still become Reviewers after it.
*Where:* press **Open the participation page**. In the box, tick **Open the
participation page, so people can answer**, set **Group registration closes**
to a week after Test meeting 1, and save. (Later, the same box is the
**Open or close it, close date** button on the Participation page card.)
*You should see:* step 4 Done, and step 5's **Invite people** button now
active. **View it** shows the page as the testers will see it.

### C. Step 5. Invite people (5 minutes)

*Why:* the invitation emails each person their own link to the participation
page, and a reminder later to those who haven't answered. Each person also sees
a banner and an Action needed item when they sign in to InteropHub.
*Where:* press **Invite people** (in the panel or on the Participation page
card). On the invitation page:

1. Under **Followers of these topics**, untick the topic, so only the four
   testers are invited.
2. Under **Individual people**, type the four addresses:
   `nbunker@immregistries.org`, `nathan.bunker@gmail.com`,
   `mmcclung@immregistries.org`, `nmacdonald@hln.com`.
3. In **A note from you**, add a short note (for example, "This is a test of
   the Small Group invitations. Please follow the test script.").
4. Under **Send the invitation**, choose **Now**, and set **Reminder** to
   tomorrow morning.
5. Press **Preview**. Look at the counts, the list of four people and the email
   itself. Then press **Send now**.

**Each tester gets:** "Join the Test Work Group, cycle 1 work group?" from
"Sabrina via InteropHub" (replies go to you), with buttons Join the group, Be a
reviewer, Just follow along and Other choices.

*You should see:* back on the Small Group page, step 5 Done and the
Participation page card listing four people emailed.

### D. The testers answer (testers; Sabrina watches)

1. Nathan (both addresses) and Nick press **Join the group**; Melissa presses
   **Be a reviewer**. Each confirms on the page that opens and signs in if asked.
2. On the same page, **Step 2. Your meetings**, each Group member answers every
   meeting with **I can attend** or **I can't attend**:
   - Nathan (immregistries): can attend all four.
   - Nathan (Gmail): can attend 1, 2 and 3; **can't attend 4**.
   - Nick: can attend 1 and 3; **can't attend 2 and 4**. Because that's two or
     more, the page suggests switching to Reviewer; Nick chooses **Keep me in
     the group**.
3. Under the table, each Group member presses **Email me the calendar
   invites**. (Without this, no invites are sent.)

Testers answer on the participation page, not on the meeting pages: a meeting
page's "Will you attend?" buttons are a separate question and don't send
invites.

**Each Group member gets:** one calendar invite per meeting they can attend, from
"AIRA Meetings" (`informatics-noreply@immregistries.org`). Its location is the
Zoom link, the description starts with the join link and the meeting ID, and
the InteropHub meeting page is linked below. It should be in their calendar at
the right time in their own time zone.

*You should see (step 7, Coverage):* who answered what, Nick flagged "Can't
attend 2 of 4" and "Chose to stay in the group", and each member's invites. On
the Small Group page, the Meetings table counts the invites sent for each
meeting.

### E. Step 6. Kickoff review round (5 minutes)

*Why:* the kickoff round is the group's first homework: everyone in the group
reads the Topic Reference and comments on it before the first meeting. People
who join later are added to it automatically.
*Where:* press **Set up the kickoff round** in step 6. On the round page, add
people from the Small Group (**Both**: Group members and Reviewers), then open
the round.

**Each participant gets:** the round-open email. Opening the guide shows the
**review flag on the Scope section**. Nathan (Gmail) leaves one comment on Scope.

*You should see:* step 6 Done. The round page shows **From Small Groups** and
each reviewer's status; Coverage's Next steps shows their status in the round.

### F. The reminder (the next day)

The reminder goes the next morning to anyone who hasn't answered. If everyone
has, nobody gets one, which is right. To see one anyway: on the Participation
page card, open **Reminders and adding people**, add one more address (someone
at AIRA who agrees to be emailed), and the next day press **Send a reminder
now**. Or skip this step.

### G. Add a meeting, and the agenda email

*Why:* when a meeting is added after people have answered, InteropHub asks the
Group members about it in the next group email.

1. On the Small Group page, in **Meetings**, press **Add a meeting**: name
   **Test meeting 5 (added)**, the Wednesday between Test meetings 3 and 4,
   1:00 PM to 1:30 PM. It takes the series' Zoom link.
2. Click **Test meeting 1** in the Meetings table. On its meeting page, click its
   status (**Draft**) and change it to **Proposed**. Send the suggested
   **Proposed agenda** email to the series (InteropHub offers it once the
   meeting is Proposed).

**Group members get:** the agenda email with a line after the greeting: "A
meeting was added on *day*. Can you attend?", linking to their step 2. They also
see an **Action needed** item. Each answers the new meeting; those who can
attend get its invite.

### H. Change meetings (updates and cancellations)

*Why:* everyone holding a calendar invite must see changes in their calendar
without doing anything.

Open each meeting from the Meetings table. On the meeting page, click the date
or time to change it.

1. **Move Test meeting 2** to the next day, same time.
2. **Change the end time of Test meeting 3** to 2:00 PM.
3. **Cancel Test meeting 4** (the **Cancel Meeting** button).
4. **Change the Zoom link:** on the Small Group page, press **Zoom link**, change
   the link (for example, add `&test=2` to the end) and save, keeping **Also use
   it for the series' upcoming meetings** ticked.

**Those holding each invite get:**

- For 1: "Updated invitation: Test meeting 2…", with Now and Was, and "Please
  tell us again whether you can attend", linking to step 2. The calendar event
  moves (it must not be duplicated).
- For 2: "Updated invitation: Test meeting 3…" saying the time has changed; the
  event's end changes. No request to answer again.
- For 3: "Cancelled: Test meeting 4…"; the event is removed or marked cancelled.
  (Nathan's Gmail said can't attend 4, so got nothing.) The series' cancellation
  email (if you send the suggested one) goes too.
- For 4: an updated invite for each upcoming meeting saying the join link has
  changed; the calendar events show the new link.

*You should see:* step 2 of the testers' page shows Test meeting 2 as **Moved:
please answer again**.

### I. People changing their minds (testers)

1. Nathan (immregistries) changes Test meeting 3 to **can't attend**: a
   cancellation arrives and the event goes. He changes it back: a new invite.
2. Nick presses **Stop emailing me the invites**: cancellations for every
   meeting he had.
3. Melissa goes back to the participation page, changes her step 1 answer to
   **Join the group**, answers step 2, and asks for the invites: she gets them.
4. Nathan (Gmail) changes to **Reviewer**: cancellations for his invites.

### J. Wrap up

1. Press **Coverage** (step 7), then **Export people (CSV)** and **Export
   organizations (CSV)**, and open them.
2. Everyone fills in Part 4. Nathan collects it and writes the follow-ups as
   Dandelion actions.

## Part 3. What each tester does

- Open each email as it comes and **look in your calendar** after each one: is the
  event there, at the right time, once?
- Answer the invitation, step 2 and the review round as the script says. Answer
  on the participation page (the link in your email), not with a meeting page's
  "Will you attend?" buttons.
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
- The invite's location is the Zoom link, and clicking it joins the meeting.
- Nick's mail system lets the calendar part through (outside AIRA).

## Part 5. Cleanup notes

Fill in the ids as the test runs. A later release removes the test data in this
order; nothing here deletes the space, its members or Sabrina's admin flag.

| What | Id(s) |
|---|---|
| Topic Space InteropHub Testing (kept) | `interophub-testing` (numeric id not shown in the UI or API; look up by code) |
| Test topic `interophub-test-work-group` | 239 |
| Initiative `interophub-test-work-group` | by code (numeric id not shown in the UI) |
| Small Group "Test Work Group, cycle 1" | |
| Meeting series "Test Work Group meetings (dry run)" | 6 |
| Meetings (four seeded, plus any added) | 125 (Tue 29 Dec 2026), 126 (Thu 31 Dec), 127 (Tue 5 Jan 2027), 128 (Thu 7 Jan); all 1:00 PM ET, Draft |
| Guide document `test-work-group-2027` | registered 17 Dec 2026, v0.1.0 + latest uploaded, current; Scope review flag id 13 |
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
