package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.zone.ZoneOffsetTransitionRule;
import java.util.List;
import org.airahub.interophub.model.EsMeeting;
import org.junit.jupiter.api.Test;

class MeetingCalendarFileTest {

    private static final Instant NOW = Instant.parse("2026-12-16T20:00:00Z");

    private static EsMeeting meeting() {
        EsMeeting m = new EsMeeting();
        m.setEsMeetingId(812L);
        m.setMeetingName("Indiana Small Group, kickoff; first meeting");
        m.setScheduledStart(LocalDateTime.of(2027, 1, 12, 13, 0));
        m.setScheduledEnd(LocalDateTime.of(2027, 1, 12, 14, 0));
        m.setTimezoneId("America/Indiana/Indianapolis");
        m.setStatus(EsMeeting.MeetingStatus.FINALIZED);
        return m;
    }

    private static String unfolded(String ics) {
        return ics.replace("\r\n ", "");
    }

    @Test
    void theDownloadCarriesTheMeetingsOwnZoneAndAStableUid() {
        String ics = MeetingCalendarFile.forDownload(meeting(), "https://hub.example.org/hub/", NOW);
        String text = unfolded(ics);
        assertTrue(text.startsWith("BEGIN:VCALENDAR\r\n"));
        assertTrue(text.endsWith("END:VCALENDAR\r\n"));
        assertTrue(text.contains("\r\nMETHOD:PUBLISH\r\n"));
        assertTrue(text.contains("\r\nUID:interophub-meeting-812@immregistries.org\r\n"));
        assertTrue(text.contains("\r\nDTSTAMP:20261216T200000Z\r\n"));
        assertTrue(text.contains("\r\nDTSTART;TZID=America/Indiana/Indianapolis:20270112T130000\r\n"));
        assertTrue(text.contains("\r\nDTEND;TZID=America/Indiana/Indianapolis:20270112T140000\r\n"));
        assertTrue(text.contains("\r\nTZID:America/Indiana/Indianapolis\r\n"));
        assertTrue(text.contains("\r\nSUMMARY:Indiana Small Group\\, kickoff\\; first meeting\r\n"));
        assertTrue(text.contains("\r\nLOCATION:https://hub.example.org/hub/es/agenda?meetingId=812\r\n"));
        assertTrue(text.contains("\r\nSTATUS:CONFIRMED\r\n"));
        assertFalse(text.contains("ORGANIZER"));
        assertFalse(text.contains("ATTENDEE"));
        assertEquals(MeetingCalendarFile.uidFor(812L),
                "interophub-meeting-812@immregistries.org");
    }

    @Test
    void easternTimeGetsItsDaylightAndStandardRules() {
        List<String> lines = MeetingCalendarFile.vtimezone(ZoneId.of("America/New_York"),
                LocalDateTime.of(2027, 1, 12, 13, 0));
        String text = String.join("\n", lines);
        assertTrue(text.contains("BEGIN:DAYLIGHT\nDTSTART:20270314T020000\nTZOFFSETFROM:-0500\nTZOFFSETTO:-0400\n"
                + "RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=2SU\nTZNAME:EDT\nEND:DAYLIGHT"), text);
        assertTrue(text.contains("BEGIN:STANDARD\nDTSTART:20271107T020000\nTZOFFSETFROM:-0400\nTZOFFSETTO:-0500\n"
                + "RRULE:FREQ=YEARLY;BYMONTH=11;BYDAY=1SU\nTZNAME:EST\nEND:STANDARD"), text);
    }

    @Test
    void europeUsesTheLastSundayAndArizonaAFixedOffset() {
        for (ZoneOffsetTransitionRule rule : ZoneId.of("Europe/London").getRules().getTransitionRules()) {
            assertTrue(MeetingCalendarFile.rrule(rule).endsWith("BYDAY=-1SU"), MeetingCalendarFile.rrule(rule));
        }
        String phoenix = String.join("\n", MeetingCalendarFile.vtimezone(ZoneId.of("America/Phoenix"),
                LocalDateTime.of(2027, 7, 1, 10, 0)));
        assertTrue(phoenix.contains("BEGIN:STANDARD\nDTSTART:19700101T000000\nTZOFFSETFROM:-0700\n"
                + "TZOFFSETTO:-0700\nTZNAME:MST\nEND:STANDARD"), phoenix);
        assertFalse(phoenix.contains("DAYLIGHT"));
    }

    @Test
    void noEndMeansAnHourAndNoZoneMeansEastern() {
        EsMeeting m = meeting();
        m.setScheduledEnd(null);
        m.setTimezoneId(null);
        String text = unfolded(MeetingCalendarFile.forDownload(m, "http://localhost:8080/hub", NOW));
        assertTrue(text.contains("\r\nDTSTART;TZID=America/New_York:20270112T130000\r\n"));
        assertTrue(text.contains("\r\nDTEND;TZID=America/New_York:20270112T140000\r\n"));
    }

    @Test
    void aCancelledMeetingSaysSo() {
        EsMeeting m = meeting();
        m.setStatus(EsMeeting.MeetingStatus.CANCELLED);
        String text = unfolded(MeetingCalendarFile.forDownload(m, "http://localhost:8080/hub", NOW));
        assertTrue(text.contains("\r\nSTATUS:CANCELLED\r\n"));
        assertTrue(text.contains("DESCRIPTION:This meeting has been cancelled."));
    }

    @Test
    void invitesCarryOneAttendeeWhoIsNotAskedToReply() {
        String text = unfolded(MeetingCalendarFile.write(new MeetingCalendarFile.Event("REQUEST",
                MeetingCalendarFile.uidFor(812L), 2, NOW, "Kickoff", LocalDateTime.of(2027, 1, 12, 13, 0), null,
                "America/New_York", null, null, null, false, "AIRA Meetings",
                "informatics-noreply@immregistries.org", "pat@example.org")));
        assertTrue(text.contains("\r\nMETHOD:REQUEST\r\n"));
        assertTrue(text.contains("\r\nSEQUENCE:2\r\n"));
        assertTrue(text.contains("\r\nORGANIZER;CN=\"AIRA Meetings\":mailto:informatics-noreply@immregistries.org\r\n"));
        assertTrue(text.contains("RSVP=FALSE:mailto:pat@example.org\r\n"));
    }

    @Test
    void longLinesAreFoldedAt75OctetsWithoutSplittingCharacters() {
        String line = "DESCRIPTION:" + "é".repeat(80);
        String folded = MeetingCalendarFile.fold(line);
        for (String part : folded.split("\r\n")) {
            assertTrue(part.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 75, part);
        }
        assertEquals(line, folded.replace("\r\n ", ""));
    }

    @Test
    void theFileNameComesFromTheMeetingName() {
        assertEquals("Indiana-Small-Group-kickoff-first-meeting.ics", MeetingCalendarFile.fileName(meeting()));
        EsMeeting unnamed = meeting();
        unnamed.setMeetingName("  ");
        assertEquals("meeting-812.ics", MeetingCalendarFile.fileName(unnamed));
    }

    @Test
    void theDownloadPutsTheJoinLinkWhereCalendarsLook() {
        EsMeeting m = meeting();
        m.setOnlineMeetingUrl("https://zoom.us/j/555");
        String text = unfolded(MeetingCalendarFile.forDownload(m, "http://localhost:8080/hub", NOW));
        assertTrue(text.contains("LOCATION:https://zoom.us/j/555"), text);
        assertTrue(text.contains("URL:http://localhost:8080/hub/es/agenda?meetingId=812"), text);
        assertTrue(text.contains("DESCRIPTION:Join the meeting:\\nhttps://zoom.us/j/555"), text);
        // Without a join link, the meeting page is the location, as before.
        m.setOnlineMeetingUrl(" ");
        text = unfolded(MeetingCalendarFile.forDownload(m, "http://localhost:8080/hub", NOW));
        assertTrue(text.contains("LOCATION:http://localhost:8080/hub/es/agenda?meetingId=812"), text);
    }
}
