package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.airahub.interophub.model.CalendarManagement;
import org.airahub.interophub.model.EsMeeting;
import org.junit.jupiter.api.Test;

class CalendarManagementRulesTest {

    /** Monday 11 January 2027, 5:00 PM UTC (noon Eastern). */
    private static final Instant NOW = Instant.parse("2027-01-11T17:00:00Z");

    private static EsMeeting meeting(long id, String start, EsMeeting.MeetingStatus status,
            CalendarManagement managedBy) {
        EsMeeting m = new EsMeeting();
        m.setEsMeetingId(id);
        m.setScheduledStart(LocalDateTime.parse(start));
        m.setTimezoneId("America/New_York");
        m.setStatus(status);
        m.setCalendarManagedBy(managedBy);
        return m;
    }

    @Test
    void unsetMeansOutside() {
        EsMeeting m = meeting(1, "2027-01-12T13:00", EsMeeting.MeetingStatus.FINALIZED, null);
        assertEquals(CalendarManagement.EXTERNAL, CalendarManagementRules.of(m));
    }

    @Test
    void onlyMeetingsAheadCanChange() {
        assertTrue(CalendarManagementRules.canChange(
                meeting(1, "2027-01-12T13:00", EsMeeting.MeetingStatus.FINALIZED, null), NOW));
        // 11:00 AM Eastern on the same day has already started (now is noon Eastern).
        assertFalse(CalendarManagementRules.canChange(
                meeting(2, "2027-01-11T11:00", EsMeeting.MeetingStatus.DRAFT, null), NOW));
        assertFalse(CalendarManagementRules.canChange(
                meeting(3, "2027-01-12T13:00", EsMeeting.MeetingStatus.CANCELLED, null), NOW));
        assertFalse(CalendarManagementRules.canChange(
                meeting(4, "2027-01-12T13:00", EsMeeting.MeetingStatus.IN_SESSION, null), NOW));
    }

    @Test
    void seriesDefaultChangesOnlyFutureMeetingsThatDiffer() {
        EsMeeting past = meeting(1, "2027-01-05T13:00", EsMeeting.MeetingStatus.COMPLETED,
                CalendarManagement.EXTERNAL);
        EsMeeting later = meeting(2, "2027-01-26T13:00", EsMeeting.MeetingStatus.DRAFT, CalendarManagement.EXTERNAL);
        EsMeeting sooner = meeting(3, "2027-01-12T13:00", EsMeeting.MeetingStatus.FINALIZED,
                CalendarManagement.EXTERNAL);
        EsMeeting already = meeting(4, "2027-01-19T13:00", EsMeeting.MeetingStatus.DRAFT,
                CalendarManagement.INTEROPHUB);
        List<EsMeeting> changed = CalendarManagementRules.changedBySeriesDefault(
                List.of(past, later, sooner, already), CalendarManagement.INTEROPHUB, NOW);
        assertEquals(List.of(sooner, later), changed);
    }
}
