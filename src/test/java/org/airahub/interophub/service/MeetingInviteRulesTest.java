package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingCalendarInvite;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.MeetingInviteRules.Action;
import org.airahub.interophub.service.MeetingInviteRules.Facts;
import org.airahub.interophub.service.MeetingInviteRules.Reason;
import org.junit.jupiter.api.Test;

class MeetingInviteRulesTest {

    private static Facts group(boolean requested, boolean member, Boolean canAttend) {
        return new Facts(true, requested, false, true, member, canAttend, false);
    }

    private static EsMeetingCalendarInvite invite(EsMeetingCalendarInvite.State state, int sequence) {
        EsMeetingCalendarInvite invite = new EsMeetingCalendarInvite();
        invite.setState(state);
        invite.setSequence(sequence);
        return invite;
    }

    @Test
    void smallGroupMeetingsFollowTheAnswers() {
        assertEquals(Reason.INVITED, MeetingInviteRules.reason(group(true, true, true)));
        assertEquals(Reason.CANT_ATTEND, MeetingInviteRules.reason(group(true, true, false)));
        assertEquals(Reason.NOT_ANSWERED, MeetingInviteRules.reason(group(true, true, null)));
        assertEquals(Reason.WITHDRAWN, MeetingInviteRules.reason(group(false, true, true)));
        // A Reviewer, or someone who left: not in the Group.
        assertEquals(Reason.NOT_INVITED, MeetingInviteRules.reason(group(true, false, true)));
    }

    @Test
    void otherSeriesInviteApprovedRegistrants() {
        assertEquals(Reason.INVITED, MeetingInviteRules.reason(new Facts(true, true, false, false, false, null, true)));
        assertEquals(Reason.NOT_INVITED,
                MeetingInviteRules.reason(new Facts(true, true, false, false, false, null, false)));
    }

    @Test
    void outsideAndOptedOutComeFirst() {
        assertEquals(Reason.MANAGED_OUTSIDE,
                MeetingInviteRules.reason(new Facts(false, true, false, true, true, true, false)));
        assertEquals(Reason.OPTED_OUT, MeetingInviteRules.reason(new Facts(true, true, true, true, true, true, false)));
    }

    @Test
    void sendsOnlyWhatChanges() {
        assertEquals(Action.REQUEST, MeetingInviteRules.action(Reason.INVITED, null));
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.INVITED,
                invite(EsMeetingCalendarInvite.State.SENT, 0)));
        assertEquals(Action.REQUEST, MeetingInviteRules.action(Reason.INVITED,
                invite(EsMeetingCalendarInvite.State.CANCELLED, 1)));
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.INVITED,
                invite(EsMeetingCalendarInvite.State.FAILED, 0)));
        assertEquals(Action.CANCEL, MeetingInviteRules.action(Reason.CANT_ATTEND,
                invite(EsMeetingCalendarInvite.State.SENT, 0)));
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.CANT_ATTEND, null));
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.WITHDRAWN,
                invite(EsMeetingCalendarInvite.State.CANCELLED, 1)));
    }

    @Test
    void sequenceGoesUpWithEachSend() {
        assertEquals(0, MeetingInviteRules.nextSequence(null));
        assertEquals(2, MeetingInviteRules.nextSequence(invite(EsMeetingCalendarInvite.State.CANCELLED, 1)));
    }

    private static EsMeeting meeting() {
        EsMeeting m = new EsMeeting();
        m.setEsMeetingId(125L);
        m.setMeetingName("Indiana Week 1 meeting");
        m.setScheduledStart(LocalDateTime.parse("2027-01-12T13:00"));
        m.setScheduledEnd(LocalDateTime.parse("2027-01-12T14:00"));
        m.setTimezoneId("America/New_York");
        return m;
    }

    private static User user() {
        User u = new User();
        u.setUserId(7L);
        u.setEmail("pat@example.org");
        u.setTimezoneId("America/Chicago");
        return u;
    }

    @Test
    void theInviteCarriesTheMeetingsUidAndOneAttendee() {
        EmailMessage message = MeetingInviteService.message(meeting(), "Indiana", user(), true, Reason.INVITED, 0,
                "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-04T12:00:00Z"));
        assertEquals(EmailReason.MEETING_CALENDAR_INVITE, message.reason());
        assertEquals(EmailCategory.CALENDAR, message.category());
        assertEquals("REQUEST", message.calendarInvite().method());
        String ics = message.calendarInvite().ics().replace("\r\n ", "");
        assertTrue(ics.contains("METHOD:REQUEST"));
        assertTrue(ics.contains("UID:interophub-meeting-125@immregistries.org"));
        assertTrue(ics.contains("SEQUENCE:0"));
        assertTrue(ics.contains("ORGANIZER;CN=") && ics.contains("AIRA Meetings")
                && ics.contains(":mailto:informatics-noreply@immregistries.org"), ics);
        assertTrue(ics.contains("RSVP=FALSE:mailto:pat@example.org"));
        assertTrue(ics.contains("DTSTART;TZID=America/New_York:20270112T130000"));
        // The email shows the time in the person's zone.
        assertTrue(message.subject().contains("Tuesday"), message.subject());
        assertTrue(message.details().get(0).value().contains("12:00 PM"), message.details().get(0).value());
    }

    @Test
    void theCancellationSaysWhy() {
        EmailMessage message = MeetingInviteService.message(meeting(), "Indiana", user(), false,
                Reason.CANT_ATTEND, 1, "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-05T12:00:00Z"));
        assertEquals(EmailReason.MEETING_CALENDAR_CANCEL, message.reason());
        assertEquals("CANCEL", message.calendarInvite().method());
        assertTrue(message.calendarInvite().ics().contains("SEQUENCE:1"));
        assertTrue(message.calendarInvite().ics().contains("STATUS:CANCELLED"));
        assertTrue(message.paragraphs().get(0).startsWith("You said you can't attend"));
    }

    @Test
    void statusSaysWhatWasSent() {
        EsMeetingCalendarInvite first = invite(EsMeetingCalendarInvite.State.SENT, 0);
        first.setLastSentAt(LocalDateTime.parse("2027-01-04T09:00"));
        assertEquals("Invite sent 4 January", MeetingInviteRules.status(first));
        EsMeetingCalendarInvite again = invite(EsMeetingCalendarInvite.State.SENT, 2);
        again.setCreatedAt(LocalDateTime.parse("2027-01-04T09:00"));
        again.setLastSentAt(LocalDateTime.parse("2027-01-08T09:00"));
        assertEquals("Invite sent 4 January; updated 8 January", MeetingInviteRules.status(again));
        EsMeetingCalendarInvite cancelled = invite(EsMeetingCalendarInvite.State.CANCELLED, 1);
        cancelled.setLastSentAt(LocalDateTime.parse("2027-01-05T09:00"));
        cancelled.setLastReason("CANT_ATTEND");
        assertEquals("Invite cancelled 5 January (can't attend)", MeetingInviteRules.status(cancelled));
        assertEquals(null, MeetingInviteRules.status(null));
    }

    private static EsMeetingCalendarInvite sentFor(EsMeeting m) {
        EsMeetingCalendarInvite sent = invite(EsMeetingCalendarInvite.State.SENT, 0);
        sent.setLastStartSent(m.getScheduledStart());
        sent.setLastEndSent(m.getScheduledEnd());
        sent.setLastTimezoneSent(m.getTimezoneId());
        return sent;
    }

    @Test
    void aMovedMeetingUpdatesStandingInvites() {
        EsMeeting m = meeting();
        EsMeetingCalendarInvite sent = sentFor(m);
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), m.getTimezoneId()));
        assertEquals(Action.UPDATE, MeetingInviteRules.action(Reason.INVITED, sent,
                m.getScheduledStart().plusDays(7), m.getScheduledEnd().plusDays(7), m.getTimezoneId()));
        // The end alone, or the time zone alone, is a move too.
        assertEquals(Action.UPDATE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd().plusMinutes(30), m.getTimezoneId()));
        assertEquals(Action.UPDATE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), "America/Chicago"));
        // Not standing: nothing to update; a cancelled one is sent fresh.
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.CANT_ATTEND, null,
                m.getScheduledStart().plusDays(7), m.getScheduledEnd(), m.getTimezoneId()));
        EsMeetingCalendarInvite cancelled = sentFor(m);
        cancelled.setState(EsMeetingCalendarInvite.State.CANCELLED);
        assertEquals(Action.REQUEST, MeetingInviteRules.action(Reason.INVITED, cancelled,
                m.getScheduledStart().plusDays(7), m.getScheduledEnd(), m.getTimezoneId()));
        // Moved and no longer invited: the cancellation wins.
        assertEquals(Action.CANCEL, MeetingInviteRules.action(Reason.NOT_INVITED, sent,
                m.getScheduledStart().plusDays(7), m.getScheduledEnd(), m.getTimezoneId()));
    }

    @Test
    void aCancelledMeetingTakesBackEveryInvite() {
        Facts invited = group(true, true, true);
        assertEquals(Reason.MEETING_CANCELLED, MeetingInviteRules.reason(true, invited));
        assertEquals(Reason.INVITED, MeetingInviteRules.reason(false, invited));
        assertEquals(Action.CANCEL, MeetingInviteRules.action(Reason.MEETING_CANCELLED, sentFor(meeting()),
                null, null, null));
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.MEETING_CANCELLED, null, null, null, null));
        EsMeetingCalendarInvite cancelled = invite(EsMeetingCalendarInvite.State.CANCELLED, 1);
        cancelled.setLastSentAt(LocalDateTime.parse("2027-01-06T09:00"));
        cancelled.setLastReason("MEETING_CANCELLED");
        assertEquals("Invite cancelled 6 January (meeting cancelled)", MeetingInviteRules.status(cancelled));
    }

    @Test
    void theUpdateSaysWhatMoved() {
        EmailMessage message = MeetingInviteService.message(meeting(), "Indiana", user(), true, Reason.INVITED, 1,
                "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-04T12:00:00Z"),
                new MeetingInviteService.Moved(LocalDateTime.parse("2027-01-05T13:00"),
                        LocalDateTime.parse("2027-01-05T14:00"), "America/New_York"),
                "https://example.org/hub/es/work-group/7#step-2");
        assertEquals(EmailReason.MEETING_CALENDAR_UPDATE, message.reason());
        assertEquals(EmailCategory.CALENDAR, message.category());
        assertEquals("REQUEST", message.calendarInvite().method());
        String ics = message.calendarInvite().ics().replace("\r\n ", "");
        assertTrue(ics.contains("SEQUENCE:1"));
        assertTrue(ics.contains("UID:interophub-meeting-125@immregistries.org"));
        assertTrue(ics.contains("DTSTART;TZID=America/New_York:20270112T130000"));
        assertTrue(message.subject().startsWith("Updated invitation:"), message.subject());
        assertEquals("Now", message.details().get(0).label());
        assertTrue(message.details().get(0).value().contains("12 January"), message.details().get(0).value());
        assertEquals("Was", message.details().get(1).label());
        assertTrue(message.details().get(1).value().contains("5 January"), message.details().get(1).value());
        assertEquals("https://example.org/hub/es/work-group/7#step-2", message.primaryAction().url());
    }

    @Test
    void anEndTimeChangeDoesntAskAgain() {
        EmailMessage message = MeetingInviteService.message(meeting(), "Indiana", user(), true, Reason.INVITED, 1,
                "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-04T12:00:00Z"),
                new MeetingInviteService.Moved(LocalDateTime.parse("2027-01-12T13:00"),
                        LocalDateTime.parse("2027-01-12T13:30"), "America/New_York"),
                "https://example.org/hub/es/work-group/7#step-2");
        assertTrue(message.paragraphs().get(0).startsWith("This meeting's time has changed"));
        assertEquals("https://example.org/hub/es/agenda?meetingId=125", message.primaryAction().url());
    }

    @Test
    void theMeetingCancelledEmail() {
        EmailMessage message = MeetingInviteService.message(meeting(), "Indiana", user(), false,
                Reason.MEETING_CANCELLED, 2, "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-06T12:00:00Z"));
        assertEquals(EmailReason.MEETING_CALENDAR_CANCEL, message.reason());
        assertTrue(message.subject().startsWith("Cancelled:"), message.subject());
        assertTrue(message.calendarInvite().ics().contains("METHOD:CANCEL"));
        assertTrue(message.paragraphs().get(0).startsWith("This meeting has been cancelled"));
    }

    @Test
    void groupLabels() {
        assertEquals(null, MeetingInviteRules.groupLabel(false, true, 3));
        assertEquals("Meeting invites not requested", MeetingInviteRules.groupLabel(true, false, 0));
        assertEquals("Meeting invites requested", MeetingInviteRules.groupLabel(true, true, 0));
        assertEquals("3 meeting invites sent", MeetingInviteRules.groupLabel(true, true, 3));
        assertEquals("1 meeting invite sent", MeetingInviteRules.groupLabel(true, true, 1));
    }

    @Test
    void aChangedJoinLinkUpdatesStandingInvites() {
        EsMeeting m = meeting();
        m.setOnlineMeetingUrl("https://zoom.us/j/111");
        EsMeetingCalendarInvite sent = sentFor(m);
        sent.setLastJoinSent(MeetingInviteService.joinFingerprint(m));
        String same = MeetingInviteService.joinFingerprint(m);
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), m.getTimezoneId(), same));
        m.setOnlineMeetingUrl("https://zoom.us/j/222");
        assertEquals(Action.UPDATE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), m.getTimezoneId(), MeetingInviteService.joinFingerprint(m)));
        // New dial-in details count too; spaces around them don't.
        m.setOnlineMeetingUrl("https://zoom.us/j/111");
        m.setOnlineMeetingDetails("Passcode 1234");
        assertEquals(Action.UPDATE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), m.getTimezoneId(), MeetingInviteService.joinFingerprint(m)));
        m.setOnlineMeetingDetails("  ");
        m.setOnlineMeetingUrl(" https://zoom.us/j/111 ");
        assertEquals(same, MeetingInviteService.joinFingerprint(m));
        // An invite sent before fingerprints were kept isn't updated for it.
        sent.setLastJoinSent(null);
        assertEquals(Action.NONE, MeetingInviteRules.action(Reason.INVITED, sent, m.getScheduledStart(),
                m.getScheduledEnd(), m.getTimezoneId(), "something else"));
    }

    @Test
    void theInviteCarriesTheJoinLink() {
        EsMeeting m = meeting();
        m.setOnlineMeetingUrl("https://zoom.us/j/98311347134");
        m.setOnlineMeetingDetails("Meeting ID: 983 1134 7134\nPasscode: 4242");
        EmailMessage message = MeetingInviteService.message(m, "Indiana", user(), true, Reason.INVITED, 0,
                "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-04T12:00:00Z"));
        String ics = message.calendarInvite().ics().replace("\r\n ", "");
        assertTrue(ics.contains("LOCATION:https://zoom.us/j/98311347134"), ics);
        assertTrue(ics.contains("URL:https://example.org/hub/es/agenda?meetingId=125"), ics);
        assertTrue(ics.contains("DESCRIPTION:Join the meeting:\\nhttps://zoom.us/j/98311347134\\n\\nMeeting ID: 983"),
                ics);
        assertTrue(ics.contains("Agenda and meeting page:\\nhttps://example.org/hub/es/agenda?meetingId=125"), ics);
        assertEquals("Online: https://zoom.us/j/98311347134", message.details().get(1).value());
        assertEquals("https://zoom.us/j/98311347134", message.secondaryActions().get(0).url());
    }

    @Test
    void theUpdateForANewJoinLinkSaysSo() {
        EsMeeting m = meeting();
        m.setOnlineMeetingUrl("https://zoom.us/j/222");
        EmailMessage message = MeetingInviteService.message(m, "Indiana", user(), true, Reason.INVITED, 1,
                "informatics-noreply@immregistries.org", "https://example.org/hub",
                Instant.parse("2027-01-04T12:00:00Z"),
                new MeetingInviteService.Moved(m.getScheduledStart(), m.getScheduledEnd(), m.getTimezoneId(), true),
                "https://example.org/hub/es/work-group/7#step-2");
        assertTrue(message.paragraphs().get(0).startsWith("The join link or details"), message.paragraphs().get(0));
        assertEquals("When", message.details().get(0).label());
        assertEquals("Online: https://zoom.us/j/222", message.details().get(1).value());
        assertTrue(message.calendarInvite().ics().contains("LOCATION:https://zoom.us/j/222"));
        assertEquals("https://example.org/hub/es/agenda?meetingId=125", message.primaryAction().url());
    }
}
