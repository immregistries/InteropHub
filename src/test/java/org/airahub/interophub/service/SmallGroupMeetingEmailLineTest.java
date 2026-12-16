package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.airahub.interophub.service.SmallGroupMeetingRules.State;
import org.junit.jupiter.api.Test;

class SmallGroupMeetingEmailLineTest {

    private static final ZoneId EASTERN = ZoneId.of("America/New_York");
    private static final String URL = "https://example.org/hub/es/work-group/7#step-2";

    private static EsMeeting meeting(long id, String start) {
        EsMeeting m = new EsMeeting();
        m.setEsMeetingId(id);
        m.setScheduledStart(LocalDateTime.parse(start));
        m.setTimezoneId("America/New_York");
        return m;
    }

    private static EsMeetingAvailability answer(boolean canAttend, String answeredStart) {
        EsMeetingAvailability a = new EsMeetingAvailability();
        a.setCanAttend(canAttend);
        a.setAnsweredStart(LocalDateTime.parse(answeredStart));
        return a;
    }

    @Test
    void aMeetingAdded() {
        List<Line> lines = List.of(
                new Line(meeting(1, "2027-01-12T13:00"), answer(true, "2027-01-12T13:00"), State.CAN_ATTEND),
                new Line(meeting(2, "2027-01-20T13:00"), null, State.UNANSWERED));
        assertEquals("A meeting was added on Wednesday, 20 January. Can you attend? " + URL,
                SmallGroupMeetingEmailLine.text("Cycle 1", lines, EASTERN, URL));
    }

    @Test
    void aMeetingMovedAndOneAdded() {
        List<Line> lines = List.of(
                new Line(meeting(1, "2027-01-13T13:00"), answer(true, "2027-01-12T13:00"), State.MOVED),
                new Line(meeting(2, "2027-01-20T13:00"), null, State.UNANSWERED));
        assertEquals("The meeting on Tuesday, 12 January moved to Wednesday, 13 January."
                + " A meeting was added on Wednesday, 20 January. Can you attend them? " + URL,
                SmallGroupMeetingEmailLine.text("Cycle 1", lines, EASTERN, URL));
    }

    @Test
    void nothingAnsweredYet() {
        List<Line> lines = List.of(new Line(meeting(1, "2027-01-12T13:00"), null, State.UNANSWERED));
        assertEquals("Please tell us which of the Cycle 1 work group's meetings you can attend: " + URL,
                SmallGroupMeetingEmailLine.text("Cycle 1", lines, EASTERN, URL));
    }

    @Test
    void nothingWaiting() {
        List<Line> lines = List.of(
                new Line(meeting(1, "2027-01-12T13:00"), answer(false, "2027-01-12T13:00"), State.CANT_ATTEND));
        assertNull(SmallGroupMeetingEmailLine.text("Cycle 1", lines, EASTERN, URL));
    }

    @Test
    void theLineGoesAfterTheGreeting() {
        assertEquals("Hi Pat,\n\nLINE\n\nThe agenda is ready.",
                SmallGroupMeetingEmailLine.withLine("Hi Pat,\n\nThe agenda is ready.", "LINE"));
        assertEquals("LINE\n\nThe agenda is ready.",
                SmallGroupMeetingEmailLine.withLine("The agenda is ready.", "LINE"));
        assertEquals("Body", SmallGroupMeetingEmailLine.withLine("Body", null));
    }
}
