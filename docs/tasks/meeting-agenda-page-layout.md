# Meeting Agenda Page: Layout Plan

**Status:** Plan agreed by the product owner 2026-12-16 (Dandelion action 799347). Piece 1 built locally 2026-12-23 (Dandelion action 799547), tested by the product owner and pushed to main the same day. Piece 2 built and tested locally 2026-12-23 (Dandelion action 799846), tested by the product owner and pushed to main the same day. Piece 3 built and tested locally 2026-12-23 (Dandelion action 799850), tested by the product owner and pushed to main the same day. Piece 4 not started.
**Page:** `/es/agenda?meetingId=…`, drawn by `EsAgendaServlet.renderPage` (`src/main/java/org/airahub/interophub/servlet/EsAgendaServlet.java`), styles in `src/main/webapp/css/agenda.css`, live updates in `src/main/webapp/js/agenda-live.js`.

## 1. The problem

The agenda is the main thing on the page, but everything above it pushes it down. The product owner scrolls down to it all the time, both during meetings and while editing.

- **During a meeting**, a signed-in participant sees 5 to 6 panels before the agenda table: the page header, the Details panel (4 rows stacked), Meeting Information, Will you attend?, Attendance (which can be a long list of names) and the duration alert. An invited presenter also gets the "Your Agenda Items" panel above all of that.
- **While editing**, every save goes back to the top of the page. Every change (item status, item text, presenters, order) posts the form and `redirectBack` sends the browser to `/es/agenda?meetingId=…&saved=1` with no anchor. A "Saved" banner then appears at the very top, which pushes the page down even more.
- **Approving the agenda** takes a lot of clicking. Finalizing needs every active item Accepted. For each item you click its status badge, a stack of 4 to 5 buttons opens down the row, you click Accept, the page reloads at the top, and you scroll back down to the next item. When all are accepted, you go back up to the Status field to click Finalize.

## 2. Decisions

| # | Decision |
|---|---|
| D1 | The blocks at the top stay where they are and in the same order. They become foldable so the agenda gets the room. |
| D2 | Whether a section is folded or open is remembered **in the browser (localStorage), one setting for all meetings**, not separately for each meeting. |
| D3 | The Attendance information stays on every meeting from 15 minutes before the start, past meetings included. It is part of the meeting's record. Folding it is fine; hiding it is not. |
| D4 | Editing rules stay as they are. Items can be added or changed at any time, during the meeting too. A Finalized meeting still needs an intentional "Edit Meeting" (`&edit=true`) before it can be edited. That keeps a fixed version and makes editing a deliberate choice. |
| D5 | Each agenda item is still approved one at a time. There is no "accept all". The goal is fewer clicks and no scrolling, not fewer decisions. |
| D6 | The work is done in the order of Section 3: pieces 1 and 2 first, since they fix the editing pain, then 3 and 4. |

## 3. Pieces

### Piece 1: Come back to where you were after a save

- Every redirect after an item-level change (status, text, presenters, order, attachments) lands on that item's row, with a `#agenda-item-<id>` anchor on the `<tr>`. Changes to the whole meeting (name, date, time, status, information) land on the section that was changed.
- "Saved" becomes a small note that fades out on its own (a toast) instead of an alert at the top of the page. Error messages stay visible until the reader closes them.
- `redirectBack` and `redirectBackWithSuggest` get an optional anchor parameter. The handlers pass the item ID they already have.

**Done when:** accepting, editing or reordering an item, or adding a presenter to it, leaves that item on screen, and no banner appears at the top.

**As built (2026-12-23):** the notice is the shared `aira-toast` (`agenda-notice.js`), shown for 30 seconds as the AIRA Web guide asks, then faded out. Errors stay until closed, and are also in the alert at the top. Cancelling an item goes to the row that took its place. A meeting status change that suggests a message goes to that suggestion. A presenter answering their own invitation goes back to the invitation panel. Attachments are changed in the meeting workspace, not here, so they needed no change.

### Piece 2: Approve items in one click, without reloading

- In the Status column, an item that can move to Accepted (Draft, Proposed, Needs Revision) shows its badge with a small **✓ Accept** button beside it. One click accepts it.
- The other changes (Proposed, Needs Revision, Postponed, Covered, Not Covered, Cancelled, per `validItemTransitions`) go in a compact **⋯** menu on the same line, instead of the tall stack of buttons.
- The change is posted with `fetch` (a JSON reply from `updateItemStatus`) and the badge and buttons update in place. The page doesn't reload. If JavaScript is unavailable, the form still posts normally and Piece 1 brings you back to the row.
- Above the agenda table, editors see a progress line: **"5 of 7 items accepted"**. When every active item is accepted and the meeting can be finalized, a **Finalize** button appears on that line (the same `updateMeetingStatus` action and the same confirmation as now). The Status field in the Details panel keeps working as it does today.

**Done when:** you can accept a 7-item agenda and finalize it with 8 clicks, without scrolling or reloading the page.

**As built (2026-12-23):** the badge, Accept and ⋯ have fixed places in the Status column, so accepting one item doesn't move the other buttons. A status change also updates what depends on it: item times, planned minutes, the progress line and the Finalize button in the Details panel. A cancelled item's row goes away. Postponed and cancelled items aren't counted; Covered and Not Covered count as accepted. The progress line shows only while the agenda can be edited, and Finalize on it needs every active item accepted (the one in Details still allows Needs Revision, as before). Finalize itself posts normally after its confirmation, then goes to the suggested message. The script is `agenda-status.js`. The menu is the shared `aira-menu` (AIRA Web 0.1.21).

### Piece 3: Fold the top of the page

- Details, Meeting Information, Will you attend? and Attendance are combined into one **Meeting details** section (`<details>`), in their current order.
- Folded, it shows one summary line with what's needed during a meeting: *Date · Time · Status badge · Join Online ↗ · your RSVP · N attendees*. "Join Online" works from the folded line too.
- Open, it shows everything it shows today, including all the editing.
- The folded or open state is remembered as one setting in localStorage (D2). Folded is the default the first time.
- The duplicate "Meeting" row (the name again, under the H1) goes away. Editors edit the name by clicking the page title.
- The duration alert moves onto the agenda's heading line as small text ("55 of 60 min planned", in the warning color when over time). Only editors see it.
- The presenter-invitation panel ("Your Agenda Items") stays at the top, since it needs an answer, but becomes one line per invitation.
- The Attendance list inside the section can also be folded behind its count (D3).

**Done when:** on a signed-in participant's screen during a meeting, the agenda table starts right after the title and the one summary line.

**As built (2026-12-23):** the "Times are shown in..." line moved inside the section too, since the summary line names the time zone. It shows above the section once, just after the time zone changes. Someone who hasn't signed in for a started meeting also gets "Sign in for this meeting" on the summary line, so folding doesn't hide it. The number of attendees shows to everyone from 15 minutes before the start; the names still show only to people who signed in. A save that comes back to a folded section opens it without changing the remembered setting. The planned minutes share a line with "5 of 7 items accepted". The script is `agenda-fold.js`; the style is the shared `aira-fold` (AIRA Web 0.1.22).

### Piece 4: Fold the planning tools below the agenda

- Add Agenda Item stays open.
- Open Items, Copy from Previous Meetings and Curated Topic Cadence each become a `<details>` section whose title shows a count ("Open Items (2)"). Each remembers its folded or open state in localStorage (D2).

**Done when:** an editor's page ends shortly after Add Agenda Item unless they open a planning tool.

## 4. Notes for whoever builds it

- Check `docs/aira-web/README.md` before adding a general-purpose class (a toast, a folding summary line). A toast or a folding section header may belong upstream in `aira-web`.
- `agenda-live.js` already polls `/es/agenda?action=state` every 7 seconds and updates notes and outcomes in place. Piece 2's in-place status update should not conflict with that polling.
- The print view (`aira-no-print`) should still print the whole agenda and the meeting details, whether or not they're folded on screen.
- Check each piece with the four viewers: anonymous, signed-in participant, editor viewing a Finalized meeting, and editor editing.
- None of this needs a database change.
