package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.airahub.interophub.service.SmallGroupMeetingRules.State;
import org.airahub.interophub.service.SmallGroupMeetingRules.Summary;
import org.junit.jupiter.api.Test;

class SmallGroupMeetingRulesTest {

    /** Before Indiana's first meeting: Monday 4 January 2027, noon UTC. */
    private static final Instant BEFORE = Instant.parse("2027-01-04T12:00:00Z");

    private static EsMeeting meeting(long id, String start) {
        return meeting(id, start, EsMeeting.MeetingStatus.FINALIZED);
    }

    private static EsMeeting meeting(long id, String start, EsMeeting.MeetingStatus status) {
        EsMeeting meeting = new EsMeeting();
        meeting.setEsMeetingId(id);
        meeting.setScheduledStart(LocalDateTime.parse(start));
        meeting.setTimezoneId("America/New_York");
        meeting.setStatus(status);
        meeting.setMeetingName("Meeting " + id);
        return meeting;
    }

    private static EsMeetingAvailability answer(long meetingId, boolean can, String answeredStart) {
        EsMeetingAvailability answer = new EsMeetingAvailability();
        answer.setEsMeetingId(meetingId);
        answer.setUserId(7L);
        answer.setCanAttend(can);
        answer.setAnsweredStart(LocalDateTime.parse(answeredStart));
        answer.setUpdatedAt(LocalDateTime.of(2027, 1, 2, 9, 0));
        return answer;
    }

    private static EsSmallGroup indiana() {
        EsSmallGroup group = new EsSmallGroup();
        group.setWorkingDayDate(LocalDate.of(2027, 1, 4));
        group.setCycleStartDate(LocalDate.of(2027, 1, 11));
        group.setCloseoutDate(LocalDate.of(2027, 2, 9));
        return group;
    }

    @Test
    void theCycleRunsFromTheWorkingDayOrCycleStartToCloseoutWithoutCancelledMeetings() {
        List<EsMeeting> series = List.of(
                meeting(5, "2027-02-09T13:00"),
                meeting(1, "2026-12-15T13:00"),
                meeting(2, "2027-01-04T09:00"),
                meeting(3, "2027-01-12T13:00"),
                meeting(4, "2027-01-19T13:00", EsMeeting.MeetingStatus.CANCELLED),
                meeting(6, "2027-02-16T13:00"));
        List<EsMeeting> inCycle = SmallGroupMeetingRules.inCycle(indiana(), series);
        assertEquals(List.of(2L, 3L, 5L), inCycle.stream().map(EsMeeting::getEsMeetingId).toList());
    }

    @Test
    void openDatesMeanNoLimit() {
        EsSmallGroup group = new EsSmallGroup();
        assertEquals(2, SmallGroupMeetingRules.inCycle(group,
                List.of(meeting(1, "2020-01-01T10:00"), meeting(2, "2030-01-01T10:00"))).size());
    }

    @Test
    void eachMeetingShowsWhereThePersonStands() {
        EsMeeting unanswered = meeting(1, "2027-01-12T13:00");
        EsMeeting can = meeting(2, "2027-01-19T13:00");
        EsMeeting moved = meeting(3, "2027-02-03T09:00");
        EsMeeting heldUnanswered = meeting(4, "2027-01-04T09:00");
        Map<Long, EsMeetingAvailability> answers = new HashMap<>();
        answers.put(2L, answer(2, true, "2027-01-19T13:00"));
        answers.put(3L, answer(3, false, "2027-02-02T09:00"));
        Instant afterWorkingDay = Instant.parse("2027-01-05T12:00:00Z");
        List<Line> lines = SmallGroupMeetingRules.lines(List.of(heldUnanswered, unanswered, can, moved), answers,
                afterWorkingDay);
        assertEquals(List.of(State.HELD, State.UNANSWERED, State.CAN_ATTEND, State.MOVED),
                lines.stream().map(Line::state).toList());
        Summary summary = SmallGroupMeetingRules.summary(lines);
        assertEquals(new Summary(3, 1, 0, 2), summary);
        assertFalse(summary.complete());
        assertEquals("2 of 3 meetings still need your answer.", SmallGroupMeetingRules.standing(summary));
    }

    @Test
    void aHeldMeetingKeepsItsAnswerEvenIfItHadMoved() {
        EsMeeting held = meeting(1, "2027-01-04T10:00");
        Map<Long, EsMeetingAvailability> answers = Map.of(1L, answer(1, false, "2027-01-04T09:00"));
        assertEquals(State.CANT_ATTEND, SmallGroupMeetingRules.lines(List.of(held), answers,
                Instant.parse("2027-01-05T12:00:00Z")).get(0).state());
    }

    @Test
    void theMeetingsOwnClockDecidesWhetherItHasStarted() {
        EsMeeting meeting = meeting(1, "2027-01-12T13:00");
        assertFalse(SmallGroupMeetingRules.started(meeting, Instant.parse("2027-01-12T17:59:00Z")));
        assertTrue(SmallGroupMeetingRules.started(meeting, Instant.parse("2027-01-12T18:00:00Z")));
    }

    @Test
    void missingTwoOrMoreOffersTheSwitchUntilTheyKeepTheGroup() {
        Map<Long, EsMeetingAvailability> answers = new HashMap<>();
        answers.put(1L, answer(1, false, "2027-01-12T13:00"));
        answers.put(2L, answer(2, true, "2027-01-19T13:00"));
        List<EsMeeting> meetings = List.of(meeting(1, "2027-01-12T13:00"), meeting(2, "2027-01-19T13:00"),
                meeting(3, "2027-02-09T13:00"));
        List<Line> oneMissed = SmallGroupMeetingRules.lines(meetings, answers, BEFORE);
        assertFalse(SmallGroupMeetingRules.offerSwitch(oneMissed, null));

        answers.put(3L, answer(3, false, "2027-02-09T13:00"));
        List<Line> twoMissed = SmallGroupMeetingRules.lines(meetings, answers, BEFORE);
        Summary summary = SmallGroupMeetingRules.summary(twoMissed);
        assertTrue(summary.complete());
        assertTrue(summary.missesMany());
        assertEquals("Done: you said you can attend 1 of 3 meetings.", SmallGroupMeetingRules.standing(summary));
        assertTrue(SmallGroupMeetingRules.offerSwitch(twoMissed, null));
        LocalDateTime kept = LocalDateTime.of(2027, 1, 3, 9, 0);
        assertFalse(SmallGroupMeetingRules.offerSwitch(twoMissed, kept));

        // A later "can't attend" asks again.
        answers.get(2L).setCanAttend(false);
        answers.get(2L).setUpdatedAt(LocalDateTime.of(2027, 1, 4, 9, 0));
        assertTrue(SmallGroupMeetingRules.offerSwitch(SmallGroupMeetingRules.lines(meetings, answers, BEFORE),
                kept));
    }

    @Test
    void theOrganizerSeesWhoWillMissMeetings() {
        assertEquals("Not answered", SmallGroupMeetingRules.organizerLabel(new Summary(6, 0, 0, 6)));
        assertEquals("Can attend all", SmallGroupMeetingRules.organizerLabel(new Summary(6, 6, 0, 0)));
        assertEquals("Can't attend 3 of 6", SmallGroupMeetingRules.organizerLabel(new Summary(6, 3, 3, 0)));
        assertEquals("Can't attend 1 of 6 (2 not answered)",
                SmallGroupMeetingRules.organizerLabel(new Summary(6, 3, 1, 2)));
        assertEquals("2 of 6 not answered", SmallGroupMeetingRules.organizerLabel(new Summary(6, 4, 0, 2)));
        assertEquals("No meetings yet", SmallGroupMeetingRules.organizerLabel(new Summary(0, 0, 0, 0)));
    }
}
