package org.airahub.interophub.service;

import java.time.Instant;
import java.util.List;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.model.CalendarManagement;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsTopicMeeting;

/**
 * Sets who manages a meeting's calendar invites, for one meeting or as a
 * series default (Small Group design, Section 7.1).
 */
public class CalendarManagementService {

    private final EsMeetingDao meetingDao;
    private final EsTopicMeetingDao seriesDao;

    public CalendarManagementService() {
        this(new EsMeetingDao(), new EsTopicMeetingDao());
    }

    CalendarManagementService(EsMeetingDao meetingDao, EsTopicMeetingDao seriesDao) {
        this.meetingDao = meetingDao;
        this.seriesDao = seriesDao;
    }

    /** The series' meetings a new default would change (the preview). */
    public List<EsMeeting> previewSeriesDefault(EsTopicMeeting series, CalendarManagement next) {
        return CalendarManagementRules.changedBySeriesDefault(
                meetingDao.findByEsTopicMeetingId(series.getEsTopicMeetingId()), next, Instant.now());
    }

    /**
     * Sets the series default and changes its future meetings to match.
     * Returns the meetings changed.
     */
    public List<EsMeeting> applySeriesDefault(EsTopicMeeting series, CalendarManagement next) {
        if (next == null) {
            throw new IllegalArgumentException("Choose who sends the calendar invites.");
        }
        List<EsMeeting> changed = previewSeriesDefault(series, next);
        series.setDefaultCalendarManagedBy(next);
        seriesDao.saveOrUpdate(series);
        for (EsMeeting meeting : changed) {
            setMeeting(meeting, next);
        }
        return changed;
    }

    /** Sets one meeting's setting, if it hasn't happened yet. */
    public void setMeeting(EsMeeting meeting, CalendarManagement next) {
        if (next == null) {
            throw new IllegalArgumentException("Choose who sends the calendar invites.");
        }
        if (!CalendarManagementRules.canChange(meeting, Instant.now())) {
            throw new IllegalArgumentException(
                    "The calendar setting can only be changed for a scheduled meeting that hasn't started.");
        }
        if (CalendarManagementRules.of(meeting) == next) {
            return;
        }
        meeting.setCalendarManagedBy(next);
        meetingDao.saveOrUpdate(meeting);
    }

    /**
     * New Small Group series default to InteropHub (Section 7.1): when a Small
     * Group is linked to a series that has no meetings yet and is still on
     * the Outside default, its default becomes InteropHub. A series that
     * already has meetings is left for staff to change with the preview.
     * Returns true when the default changed.
     */
    public boolean defaultNewSmallGroupSeries(Long seriesId) {
        if (seriesId == null) {
            return false;
        }
        EsTopicMeeting series = seriesDao.findById(seriesId).orElse(null);
        if (series == null || series.getDefaultCalendarManagedBy() == CalendarManagement.INTEROPHUB) {
            return false;
        }
        if (!meetingDao.findByEsTopicMeetingId(seriesId).isEmpty()) {
            return false;
        }
        series.setDefaultCalendarManagedBy(CalendarManagement.INTEROPHUB);
        seriesDao.saveOrUpdate(series);
        return true;
    }
}
