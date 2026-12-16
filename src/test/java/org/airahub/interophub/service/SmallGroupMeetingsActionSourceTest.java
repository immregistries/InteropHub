package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.junit.jupiter.api.Test;

class SmallGroupMeetingsActionSourceTest {

    private static final Instant NOW = Instant.parse("2027-01-04T12:00:00Z");

    private static EsMeeting meeting(long id, String start) {
        EsMeeting meeting = new EsMeeting();
        meeting.setEsMeetingId(id);
        meeting.setScheduledStart(LocalDateTime.parse(start));
        meeting.setTimezoneId("America/New_York");
        meeting.setStatus(EsMeeting.MeetingStatus.FINALIZED);
        return meeting;
    }

    private static EsMeetingAvailability answer(long meetingId, String answeredStart) {
        EsMeetingAvailability answer = new EsMeetingAvailability();
        answer.setEsMeetingId(meetingId);
        answer.setCanAttend(true);
        answer.setAnsweredStart(LocalDateTime.parse(answeredStart));
        return answer;
    }

    private static SmallGroupMeetingsActionSource.Pending pending(List<Line> lines) {
        EsSmallGroup group = new EsSmallGroup();
        group.setEsSmallGroupId(7L);
        group.setSmallGroupName("Cycle 1");
        EsInitiative initiative = new EsInitiative();
        initiative.setInitiativeName("Indiana School Roster");
        return new SmallGroupMeetingsActionSource.Pending(group, initiative, lines);
    }

    @Test
    void theFirstTimeItAsksForEveryMeetingAndLinksToStepTwo() {
        List<Line> lines = SmallGroupMeetingRules.lines(
                List.of(meeting(1, "2027-01-12T13:00"), meeting(2, "2027-01-19T13:00")), Map.of(), NOW);
        UserAction action = SmallGroupMeetingsActionSource.toAction(pending(lines));
        assertEquals(SmallGroupMeetingsActionSource.SOURCE, action.getSource());
        assertEquals("Tell us which of the Cycle 1 work group's meetings you can attend", action.getTitle());
        assertEquals("/es/work-group/7#step-2", action.getHref());
        assertTrue(action.getSourceKey().startsWith("7:"));
        assertTrue(action.needsAttention());
    }

    @Test
    void laterItSaysWhatWasAddedOrMoved() {
        List<EsMeeting> meetings = List.of(meeting(1, "2027-01-12T13:00"), meeting(2, "2027-01-19T13:00"),
                meeting(3, "2027-02-02T13:00"));
        Map<Long, EsMeetingAvailability> answers = new HashMap<>();
        answers.put(1L, answer(1, "2027-01-12T13:00"));
        answers.put(2L, answer(2, "2027-01-19T13:00"));
        assertEquals("A meeting was added to the Cycle 1 work group", SmallGroupMeetingsActionSource.title(
                SmallGroupMeetingRules.lines(meetings, answers, NOW), "Cycle 1"));

        answers.put(3L, answer(3, "2027-02-02T13:00"));
        answers.get(2L).setAnsweredStart(LocalDateTime.parse("2027-01-18T13:00"));
        assertEquals("A meeting of the Cycle 1 work group moved", SmallGroupMeetingsActionSource.title(
                SmallGroupMeetingRules.lines(meetings, answers, NOW), "Cycle 1"));

        answers.remove(3L);
        assertEquals("2 meetings of the Cycle 1 work group were added or moved", SmallGroupMeetingsActionSource
                .title(SmallGroupMeetingRules.lines(meetings, answers, NOW), "Cycle 1"));
    }

    @Test
    void aMeetingAddedOrMovedLaterChangesTheKeySoASnoozeDoesNotHideIt() {
        List<EsMeeting> meetings = List.of(meeting(1, "2027-01-12T13:00"), meeting(2, "2027-01-19T13:00"));
        Map<Long, EsMeetingAvailability> answers = new HashMap<>();
        answers.put(1L, answer(1, "2027-01-12T13:00"));
        String one = pending(SmallGroupMeetingRules.lines(meetings, answers, NOW)).key();
        assertEquals(one, pending(SmallGroupMeetingRules.lines(meetings, answers, NOW)).key());
        meetings.get(1).setScheduledStart(LocalDateTime.parse("2027-01-20T13:00"));
        assertNotEquals(one, pending(SmallGroupMeetingRules.lines(meetings, answers, NOW)).key());
    }
}
