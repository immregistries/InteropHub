package org.airahub.interophub.service;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.model.CalendarManagement;
import org.airahub.interophub.model.EsMeeting;

/**
 * Which meetings a calendar management change may touch (Small Group design,
 * Section 7.1): only meetings that haven't happened yet. Past meetings keep
 * whatever they had.
 */
public final class CalendarManagementRules {

    private CalendarManagementRules() {
    }

    /** The setting a meeting has, treating an unset one as Outside InteropHub. */
    public static CalendarManagement of(EsMeeting meeting) {
        return meeting == null || meeting.getCalendarManagedBy() == null ? CalendarManagement.EXTERNAL
                : meeting.getCalendarManagedBy();
    }

    /**
     * True when the meeting's setting can still be changed: it is scheduled,
     * not cancelled, not under way or over, and its start is still ahead.
     */
    public static boolean canChange(EsMeeting meeting, Instant now) {
        if (meeting == null || meeting.getScheduledStart() == null || now == null) {
            return false;
        }
        EsMeeting.MeetingStatus status = meeting.getStatus();
        if (status == EsMeeting.MeetingStatus.CANCELLED || status == EsMeeting.MeetingStatus.IN_SESSION
                || status == EsMeeting.MeetingStatus.COMPLETED || status == EsMeeting.MeetingStatus.CLOSED) {
            return false;
        }
        return startInstant(meeting).isAfter(now);
    }

    /**
     * The meetings of a series that a new series default would change: those
     * that can still change and don't already have that setting, earliest first.
     */
    public static List<EsMeeting> changedBySeriesDefault(List<EsMeeting> meetings, CalendarManagement next,
            Instant now) {
        List<EsMeeting> changed = new ArrayList<>();
        if (meetings == null || next == null) {
            return changed;
        }
        for (EsMeeting meeting : meetings) {
            if (canChange(meeting, now) && of(meeting) != next) {
                changed.add(meeting);
            }
        }
        changed.sort((a, b) -> a.getScheduledStart().compareTo(b.getScheduledStart()));
        return changed;
    }

    /** The meeting's start as an instant (scheduled_start is wall-clock time in the meeting's zone). */
    public static Instant startInstant(EsMeeting meeting) {
        ZoneId zone = MeetingCalendarFile.zoneOf(meeting.getTimezoneId());
        return meeting.getScheduledStart().atZone(zone).toInstant();
    }
}
