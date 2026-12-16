package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.airahub.interophub.model.User;

/**
 * Converts a meeting's stored wall-clock start time (naive {@link LocalDateTime}
 * plus the meeting's own {@code timezoneId}) into the viewer's configured time
 * zone for display, per {@code docs/InteropHub_Global_Search_Design.md}
 * ("Date and time in the user's configured time zone"). Falls back to a
 * fixed default zone when neither the meeting nor the viewer has one set.
 */
public final class MeetingTimeFormatter {

    public static final String DEFAULT_TIMEZONE = "America/New_York";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_WITH_ZONE_FMT = DateTimeFormatter.ofPattern("h:mm a zzz",
            Locale.ENGLISH);

    private MeetingTimeFormatter() {
    }

    public static ZoneId resolveViewerZone(User viewer) {
        if (viewer != null) {
            String tzId = viewer.getTimezoneId();
            if (tzId != null && !tzId.isBlank()) {
                try {
                    return ZoneId.of(tzId.trim());
                } catch (Exception ignored) {
                    // Fall through to default below.
                }
            }
        }
        return ZoneId.of(DEFAULT_TIMEZONE);
    }

    /** Converts a meeting's own wall-clock start time into the viewer's zone. */
    public static ZonedDateTime toViewerZone(LocalDateTime scheduledStart, String meetingTimezoneId,
            ZoneId viewerZone) {
        if (scheduledStart == null) {
            return null;
        }
        ZoneId meetingZone = meetingTimezoneId == null || meetingTimezoneId.isBlank()
                ? viewerZone
                : safeZone(meetingTimezoneId, viewerZone);
        return ZonedDateTime.of(scheduledStart, meetingZone).withZoneSameInstant(viewerZone);
    }

    public static String formatDate(ZonedDateTime displayTime) {
        return displayTime == null ? "" : displayTime.format(DATE_FMT);
    }

    public static String formatDateAndTime(ZonedDateTime displayTime) {
        if (displayTime == null) {
            return "";
        }
        return displayTime.format(DATE_FMT) + " · " + displayTime.format(TIME_WITH_ZONE_FMT);
    }

    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter ZONE_FMT = DateTimeFormatter.ofPattern("zzz", Locale.ENGLISH);

    /**
     * For organizers (Small Group design Section 7A): the meeting in the viewer's
     * zone, followed by the meeting's own zone when its clock differs, as in
     * "Thursday, 8 January 2027, 1:00 PM MST (3:00 PM EST, the meeting's time zone)".
     * {@code end} may be null. Blank when there is no start.
     */
    public static String forOrganizer(LocalDateTime start, LocalDateTime end, String meetingTimezoneId,
            ZoneId viewerZone) {
        if (start == null) {
            return "";
        }
        ZonedDateTime viewerStart = toViewerZone(start, meetingZone(meetingTimezoneId).getId(), viewerZone);
        return viewerStart.format(DAY_FMT) + ", " + organizerTimes(start, end, meetingTimezoneId, viewerZone);
    }

    /**
     * {@link #forOrganizer} without the viewer's day, for a page that shows the date
     * separately: "1:00 PM – 2:00 PM MST (3:00 PM – 4:00 PM EST, the meeting's time
     * zone)". The meeting's day is named when it differs from the viewer's.
     */
    public static String organizerTimes(LocalDateTime start, LocalDateTime end, String meetingTimezoneId,
            ZoneId viewerZone) {
        if (start == null) {
            return "";
        }
        ZoneId meetingZone = meetingZone(meetingTimezoneId);
        ZonedDateTime viewerStart = toViewerZone(start, meetingZone.getId(), viewerZone);
        ZonedDateTime viewerEnd = end == null ? null : toViewerZone(end, meetingZone.getId(), viewerZone);
        String text = range(viewerStart, viewerEnd);
        ZonedDateTime meetingStart = ZonedDateTime.of(start, meetingZone);
        if (meetingStart.getOffset().equals(viewerStart.getOffset())) {
            return text;
        }
        ZonedDateTime meetingEnd = end == null ? null : ZonedDateTime.of(end, meetingZone);
        String own = meetingStart.toLocalDate().equals(viewerStart.toLocalDate())
                ? range(meetingStart, meetingEnd)
                : meetingStart.format(DAY_FMT) + ", " + range(meetingStart, meetingEnd);
        return text + " (" + own + ", the meeting's time zone)";
    }

    /**
     * The meeting in the viewer's zone only: "Tuesday, 12 January 2027, 1:00 PM – 2:00 PM EST".
     * {@code end} may be null. Blank when there is no start.
     */
    public static String forViewer(LocalDateTime start, LocalDateTime end, String meetingTimezoneId,
            ZoneId viewerZone) {
        if (start == null) {
            return "";
        }
        ZoneId meetingZone = meetingZone(meetingTimezoneId);
        ZonedDateTime viewerStart = toViewerZone(start, meetingZone.getId(), viewerZone);
        ZonedDateTime viewerEnd = end == null ? null : toViewerZone(end, meetingZone.getId(), viewerZone);
        return viewerStart.format(DAY_FMT) + ", " + range(viewerStart, viewerEnd);
    }

    private static ZoneId meetingZone(String meetingTimezoneId) {
        return meetingTimezoneId == null || meetingTimezoneId.isBlank() ? ZoneId.of(DEFAULT_TIMEZONE)
                : safeZone(meetingTimezoneId, ZoneId.of(DEFAULT_TIMEZONE));
    }

    /** "1:00 PM – 2:00 PM MST", or "1:00 PM MST" without an end. */
    private static String range(ZonedDateTime start, ZonedDateTime end) {
        String zone = start.format(ZONE_FMT);
        return end == null ? start.format(TIME_FMT) + " " + zone
                : start.format(TIME_FMT) + " – " + end.format(TIME_FMT) + " " + zone;
    }

    private static ZoneId safeZone(String zoneId, ZoneId fallback) {
        try {
            return ZoneId.of(zoneId.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }
}
