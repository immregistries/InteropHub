# InteropHub Email Template and Strategy: Design

**Status:** Approved by Nathan, 14 December 2026 (decisions in Section 8). Wave 1 built 14 December 2026 (Section 9); not released.
**Scope from:** Section 11 of `InteropHub_Small_Group_Self_Service_Design.md` (piece 0 in its Section 12). Dandelion action 799489.
**Shares with:** Section 7.7 of that design (calendar invites need the same multipart `EmailService`).

## 1. Where things stand

- `EmailService.send(to, subject, bodyText)` sends **plain text only**, from the one From address in `hub_setting` (`smtp_from_email`, `smtp_from_name`). It has no Reply-To, no headers and no attachments.
- About **30 email reasons** are listed in `EmailReason` (plus two meeting-registration notices that are only string literals in `EsRegisterForMeetingServlet`). Their text is composed in four places: `EmailTemplates` (sign-in, followers, attendance, presenter, comments, digest), `EmailReviewNotifier` (review rounds), `MeetingCommunicationSendService` (staff-written meeting messages, with a footer appended), and the daily digest sources.
- Every send is logged in `email_send_log` with its reason, subject and **plain-text body**, which the admin email log and user detail pages show.
- Opting out: `/es/unsubscribe?email=…` lists a person's topic subscriptions and offers "unsubscribe from all". **The link carries only the email address**, so anyone who knows an address can change its preferences. `es_subscription.unsubscribe_token_hash` exists but isn't used for this. Only meeting communications and follower emails include the link today; and review rounds have their own per-round opt-out.

## 2. The template

One HTML layout with a plain-text alternative, sent as `multipart/alternative`. Every email gets both parts; the text part is what the log keeps.

### 2.1 Layout

```
┌──────────────────────────────────────────┐
│ [AIRA logo]  InteropHub                  │  navy band (#1c3c50), white text
├──────────────────────────────────────────┤
│ Context line (small, muted):             │  e.g. "Indiana School Interop · Small Group 1"
│ Heading (one line, what this is)         │
│                                          │
│ Body: 1–3 short paragraphs               │
│ Optional details box (label: value rows) │  date, time with time zone, topic, role
│                                          │
│ [ Primary button ]                       │  one per email, navy; green only for "confirm"
│ Secondary links, plain text              │  up to 3 (e.g. "I can't commit", "Stop following")
│                                          │
│ Signature: who this is from              │  "Sabrina, AIRA" or "InteropHub"
├──────────────────────────────────────────┤
│ Why you got this: …                      │  footer, muted, small
│ Manage email · Unsubscribe from this     │
│ AIRA · address · immregistries.org       │
└──────────────────────────────────────────┘
```

- **Email-safe HTML**: a single 600px table layout, inline styles, system fonts falling back from Open Sans, no web fonts, no CSS classes that depend on `aira.css`. The look comes from the `aira-web` tokens (navy `#1c3c50`, green `#629f44`, text muted `#58646c`, border `#e4e7e8`, surface muted `#f8fafb`), copied in as values. Nothing goes into the shared CSS: email HTML can't use it. If `aira-web` later wants a shared email layout, that's a proposal for `aira-css-proposed-changes.md`, not something to start here.
- **Bulletproof button**: a table-cell button with the link also written out below it in the text part, so it works in Outlook desktop and when images or styles are blocked.
- **Logo**: one small PNG served from InteropHub (`/hub/images/email-logo.png`), with alt text "AIRA InteropHub". No tracking pixels.
- **Dark mode and narrow screens**: colours that keep contrast when clients invert them; the layout shrinks to the screen width.
- **Plain-text part**: the same content in the same order, with links on their own lines, ending with the same footer. Written so it reads well on its own (it's what many state government mail systems will show).

### 2.2 How it's built

- A small `EmailMessage` value: reason, recipient, subject, preheader, context line, heading, paragraphs, optional detail rows, primary action (label, URL), secondary actions, signature, footer reason, and optional attachments.
- One renderer, `EmailLayout`, turns an `EmailMessage` into the HTML and text parts. All escaping happens there. Composers (`EmailTemplates`, `EmailReviewNotifier`, the new Small Group emails) build `EmailMessage`s instead of strings.
- **Staff-written messages** (meeting communications today, invitation campaigns soon): staff write plain text as now. Paragraph breaks become paragraphs, bare URLs become links, and the message goes into the body area of the layout. No staff-authored HTML.
- A **preview page** for admins listing every email reason with sample data, shown as HTML and text side by side. This replaces guessing and is how new emails get checked. The existing meeting communication preview uses the same renderer.

## 3. Multipart `EmailService`

`EmailService` changes once, for both this task and calendar invites:

- New `send(EmailMessage)` builds:
  - `multipart/alternative` with `text/plain` then `text/html`;
  - wrapped in `multipart/mixed` when there's an attachment;
  - for a calendar invite, a third alternative part `text/calendar; method=REQUEST` (or `CANCEL`) plus the same `.ics` as an attachment, which is the shape Outlook, Gmail and Apple all accept.
- Per-message **From name**, **From address** (from a short list of allowed senders in settings) and **Reply-To**.
- Headers: `List-Unsubscribe` (URL) and `List-Unsubscribe-Post: List-Unsubscribe=One-Click` on every email that has an opt-out; `Auto-Submitted: auto-generated` on automated ones.
- The old `send(to, subject, text)` stays and wraps its text in the layout with a generic footer, so nothing breaks while emails move over one at a time.
- `email_send_log` keeps only the text part in `body_text`, as now. The HTML is not stored (decided 14 December 2026): it can be re-rendered in the preview if ever needed, and keeping both doubles the log.

## 4. Email strategy

### 4.1 Senders

| Kind of email | From name | From address | Reply-To |
|---|---|---|---|
| Account and sign-in (magic links, verify email) | InteropHub | `informatics-noreply@immregistries.org` | none |
| Automated notices (comments, digest, review round reminders and summaries, follower added) | InteropHub | `informatics-noreply@` | none; the email says where to respond on InteropHub |
| A person asking something (review invitation, presenter invitation, Small Group invitation, meeting communications) | "Sabrina via InteropHub" (the staff member who sent it, or the round author) | `informatics-noreply@` | that person's address |
| Calendar invites | "AIRA Meetings" or the organizer "via InteropHub" | `meetings@immregistries.org` (fallback `informatics-noreply@`), the same address as ORGANIZER | none |

"X via InteropHub" with Reply-To is the safe way to send on someone's behalf: the From domain stays ours, so SPF and DKIM pass, and replies reach a real person.

### 4.2 Tone

- Say in the subject and heading what the email is and what to do: "Join the Indiana Small Group? Answer by 9 January", not "InteropHub notification".
- One main action per email. Short paragraphs. Plain words; no "Dear user".
- Dates always with weekday, and times always with the time zone, in the recipient's time zone when we know it (Section 7A of the Small Group design).
- Every email says why the person got it, in one line, at the bottom.

### 4.3 Categories and opt-outs

Each reason belongs to one category. The category decides the footer, whether it can be turned off, and whether it counts toward the daily limit.

| Category | Reasons (today and planned) | Can be turned off? | Counts toward limit? |
|---|---|---|---|
| **Account** | magic links, verify email | No | No |
| **Asked of you** (direct requests) | presenter invitation, review invitation/open/new required question, Small Group invitation and reminder, attendance confirmation | Per item (decline, opt out of the round or group) | No |
| **Calendar** | meeting invites, updates, cancellations | By turning off invites for the series | No |
| **Meeting updates** | call for topics, agendas, reminder, cancelled, notes available, registration notices | Per topic/series, or all | Yes |
| **Notices** | comment notifications, review complete, round summary, follower/space added | Per kind on the preferences page | Yes |
| **Digests** | daily digest, review daily digest | Yes | No (it is the batch) |

**Signed preference links.** Replace `?email=` with a signed token (HMAC of email and purpose, no expiry) in every footer and in `List-Unsubscribe`. "Unsubscribe from this" turns off that one topic, series or kind with one click; "Manage email" opens the existing preferences page, extended to show the categories above. Opting out of everything never stops Account emails or a calendar cancellation for an invite we already sent.

### 4.4 Daily limits and digests

- **No more than 3 non-urgent emails per person per day** (Meeting updates and Notices). Past that, further ones that day go into the next morning's digest instead of being sent. The limit is a setting.
- Account, Asked of you and Calendar emails are always sent at once: they're the ones a person is waiting for or needs to act on.
- The existing daily digest becomes the one place that collects overflow, plus what already goes there. Topic contacts who get many comment notifications can choose "digest only" for Notices.
- Campaign sends (Small Group invitations) are spread so that one person who follows several pilot topics gets **one** invitation listing them, not one each.

## 5. Moving existing emails

The order follows who sees them most and what the pilots need:

| Wave | Emails | Why this order |
|---|---|---|
| 1 | `EmailService` multipart, `EmailLayout`, preview page, signed preference links; **sign-in / magic link** | Everyone gets the sign-in email; it proves the layout in every client |
| 2 | **New Small Group emails** (invitation, reminder, meeting questions) and **calendar invites**, written straight to the template | Needed for the January pilots |
| 3 | **Review round emails** (`EmailReviewNotifier`) and **meeting communications** | The pilots' kickoff is a review round; meeting communications go to the most people |
| 4 | Everything else in `EmailTemplates` (followers, attendance, presenter, comments) and the daily digest with the daily limit | Lower volume; the generic wrapper already makes them look consistent meanwhile |

Because the old `send(to, subject, text)` wraps plain text in the layout, **every email gets the header, footer and opt-out from wave 1 on**, even before its own content is rewritten. That's what makes the open question below cheap to answer.

## 6. Open question: everything before January, or new emails first?

**Decided: new emails first, with the generic wrapper on everything.** "New emails" means the ones being created now (the Small Group emails and calendar invites), for this first phase. Waves 1 and 2 before the pilots start recruiting; wave 3 before the kickoff round; wave 4 after the holidays. All emails look like InteropHub from wave 1, so nothing looks unfinished, and the rewrite effort goes where the pilots will notice it.

Moving every email properly before January is about 2 more days of rewriting and testing over the holidays, for emails the pilot participants mostly won't see.

## 7. Size

| Piece | Rough size |
|---|---|
| Multipart `EmailService`, `EmailMessage`, `EmailLayout`, headers, wrapper for old sends | 1 day |
| Preview page, testing in Outlook (desktop and web), Gmail, Apple Mail, and a plain-text client | 0.5 day |
| Signed preference links, category on each reason, preferences page update | 0.5–1 day |
| Wave 1 sign-in rewrite | included above |
| Wave 3 (review rounds, meeting communications) | 0.5–1 day |
| Wave 4 and the daily limit with digest overflow | 1–1.5 days |

Waves 1 + 3 plus the infrastructure is about 2.5–3.5 days, in line with the 2–3 day estimate in the Small Group plan; wave 2's emails are counted in that plan's own pieces. Wave 4 is extra.

## 8. Decisions

| Date | Decision |
|---|---|
| 2026-12-14 | First phase: the new emails being created now (Small Group emails, calendar invites) are written to the template first; every other email gets the generic wrapper and moves over in waves 3 and 4 (Section 6). |
| 2026-12-14 | Emails sent on a person's behalf use "X via InteropHub" as the From name, with Reply-To set to that person (Section 4.1). |
| 2026-12-14 | At most 3 non-urgent emails (Meeting updates, Notices) per person per day; the rest go into the next daily digest (Section 4.4). |
| 2026-12-14 | `email_send_log` keeps only the plain-text part (Section 3). |
| 2026-12-14 | Signed preference links replace the `?email=` unsubscribe link, in wave 1 (Section 4.3). |

## 9. Wave 1 as built

Dandelion action 799491. What exists, and where it differs from the sections above:

- `EmailMessage` (content), `EmailLayout` (HTML and text parts, all escaping), `EmailMimeBuilder` (MIME shape), `EmailCategory` (Section 4.3 table; `EmailCategory.forReason`). Paragraph text is plain; `closingParagraph` holds fine print that goes after the button.
- `EmailService.send(EmailMessage)` returns the plain-text part in `SendResult.getBodyText()`, which callers log. The old `send(to, subject, text)` wraps the text with the generic footer and a Manage email link. Senders: `fromAddress` must be `smtp_from_email` or listed in the new `hub_settings.email_allowed_senders`, or the default is used.
- New `hub_settings` columns (in `db/unapplied_updates.sql`): `email_link_secret` (made on first use), `email_allowed_senders`, `email_footer_address` (both on the Hub Settings page; the footer address is set to AIRA's mailing address in `db/unapplied_updates.sql`).
- Logo: `/image/email-logo.png` (the AIRA logo recoloured for the navy band), not `/hub/images/`.
- Signed links: `/es/unsubscribe?t=<token>` (manage) and `&scope=all|topic:<id>` (one thing). A GET only shows a confirm button; mail clients' one-click POST does it directly. Old `?email=` links, and broken ones, show a form that emails a fresh link (reason `PREFERENCES_LINK`, only to addresses InteropHub knows, at most one per 10 minutes). "Unsubscribe from everything" now also records a general unsubscribe for people who only followed topics, so every send path's `hasGeneralUnsubscribed` check stops them.
- Meeting communications: staff text goes into the layout with a one-click opt-out of all InteropHub email (`scope=all`; a per-series opt-out needs the preferences work below).
- Sign-in emails (`MAGIC_LINK`, `MEETING_MAGIC_LINK`) are written to the layout; subject is now "Your InteropHub sign-in link".
- Admin preview: `/admin/email-preview` (People menu, and linked from Hub Settings), every reason plus a calendar invite sample, HTML and text side by side, with "Send this sample to me". Review round and meeting samples are representative text until waves 3 and 4 move those composers.

Not in wave 1: per-category or per-kind opt-outs on the preferences page (Section 4.3), and the daily limit (Section 4.4); both go with wave 4. Testing in Outlook, Gmail and Apple Mail needs email turned on (local is the Mailtrap sandbox with sending off) and is still to do.
