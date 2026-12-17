package org.airahub.interophub.service;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneOffsetTransitionRule;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.model.EsMeeting;

/**
 * Writes one InteropHub meeting as an iCalendar (RFC 5545) file: a single VEVENT,
 * never a recurring series (Small Group design Sections 7.2, 7.3 and 7.7).
 *
 * <p>Start and end are written in the meeting's own time zone ({@code TZID}), with
 * a VTIMEZONE built from Java's zone rules, so calendars show the zone the meeting
 * was scheduled in. The UID is the same for every copy of a meeting ({@link #uidFor}),
 * so a later emailed invite or update for the meeting replaces a downloaded copy.
 *
 * <p>The "Add to my calendar" download uses {@code METHOD:PUBLISH} with no organizer
 * or attendee. Emailed invites (pieces 9-10) use REQUEST or CANCEL with an organizer,
 * one attendee and a SEQUENCE.
 */
public final class MeetingCalendarFile {

    public static final String PRODID = "-//AIRA//InteropHub//EN";
    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter LOCAL_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss",
            Locale.ROOT);
    private static final DateTimeFormatter UTC_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'",
            Locale.ROOT);
    private static final int DEFAULT_MINUTES = 60;

    /** What goes into one calendar file. Optional fields may be null. */
    public record Event(
            String method,
            String uid,
            int sequence,
            Instant stamp,
            String summary,
            LocalDateTime start,
            LocalDateTime end,
            String timezoneId,
            String location,
            String url,
            String description,
            boolean cancelled,
            String organizerName,
            String organizerEmail,
            String attendeeEmail) {
    }

    private MeetingCalendarFile() {
    }

    /** The one UID a meeting has, wherever its calendar entry comes from. */
    public static String uidFor(Long meetingId) {
        return "interophub-meeting-" + meetingId + "@immregistries.org";
    }

    /** The meeting page a calendar entry points to. */
    public static String meetingPageUrl(String baseUrl, Long meetingId) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/es/agenda?meetingId=" + meetingId;
    }

    /** The meeting's join link (Zoom or similar), or null when it has none. */
    public static String joinUrl(EsMeeting meeting) {
        String url = meeting.getOnlineMeetingUrl();
        return url == null || url.isBlank() ? null : url.trim();
    }

    /** The join details (dial-in, passcode), or null when there are none. */
    public static String joinDetails(EsMeeting meeting) {
        String details = meeting.getOnlineMeetingDetails();
        return details == null || details.isBlank() ? null : details.strip();
    }

    /**
     * Where a calendar entry says the meeting is: the join link, so calendars
     * offer to join from the event, or else the meeting page.
     */
    public static String location(EsMeeting meeting, String pageUrl) {
        String join = joinUrl(meeting);
        return join != null ? join : pageUrl;
    }

    /**
     * The event's text: the join link and details first, so people can join
     * from their calendar, then the meeting page for the agenda, then
     * {@code closing}.
     */
    public static String description(EsMeeting meeting, String pageUrl, String closing) {
        StringBuilder text = new StringBuilder();
        String join = joinUrl(meeting);
        String details = joinDetails(meeting);
        if (join != null) {
            text.append("Join the meeting:\n").append(join).append("\n\n");
        }
        if (details != null) {
            text.append(details).append("\n\n");
        }
        text.append(join != null ? "Agenda and meeting page:\n" : "Meeting page, with the agenda and the join link:\n")
                .append(pageUrl);
        if (closing != null && !closing.isBlank()) {
            text.append("\n\n").append(closing);
        }
        return text.toString();
    }

    /** The "Add to my calendar" download for a meeting. */
    public static String forDownload(EsMeeting meeting, String baseUrl, Instant now) {
        String pageUrl = meetingPageUrl(baseUrl, meeting.getEsMeetingId());
        boolean cancelled = meeting.getStatus() == EsMeeting.MeetingStatus.CANCELLED;
        String description = (cancelled ? "This meeting has been cancelled.\n\n" : "")
                + description(meeting, pageUrl, "This copy was downloaded from InteropHub and won't change if the"
                        + " meeting does. Check the meeting page for the latest time and details.");
        return write(new Event("PUBLISH", uidFor(meeting.getEsMeetingId()), 0, now,
                meeting.getMeetingName(), meeting.getScheduledStart(), meeting.getScheduledEnd(),
                meeting.getTimezoneId(), location(meeting, pageUrl), pageUrl, description, cancelled,
                null, null, null));
    }

    /** A file name for the download, from the meeting's name. */
    public static String fileName(EsMeeting meeting) {
        String name = meeting.getMeetingName() == null ? "" : meeting.getMeetingName();
        String slug = name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (slug.length() > 60) {
            slug = slug.substring(0, 60).replaceAll("-+$", "");
        }
        if (slug.isEmpty()) {
            slug = "meeting-" + meeting.getEsMeetingId();
        }
        return slug + ".ics";
    }

    public static String write(Event event) {
        ZoneId zone = zoneOf(event.timezoneId());
        LocalDateTime start = event.start();
        LocalDateTime end = event.end() != null && event.end().isAfter(start) ? event.end()
                : start.plusMinutes(DEFAULT_MINUTES);
        String tzid = zone.getId();

        List<String> lines = new ArrayList<>();
        lines.add("BEGIN:VCALENDAR");
        lines.add("PRODID:" + PRODID);
        lines.add("VERSION:2.0");
        lines.add("CALSCALE:GREGORIAN");
        lines.add("METHOD:" + event.method());
        lines.addAll(vtimezone(zone, start));
        lines.add("BEGIN:VEVENT");
        lines.add("UID:" + event.uid());
        lines.add("SEQUENCE:" + event.sequence());
        lines.add("DTSTAMP:" + UTC_FMT.format(event.stamp().atZone(ZoneOffset.UTC)));
        lines.add("DTSTART;TZID=" + tzid + ":" + LOCAL_FMT.format(start));
        lines.add("DTEND;TZID=" + tzid + ":" + LOCAL_FMT.format(end));
        lines.add("SUMMARY:" + text(event.summary() == null || event.summary().isBlank()
                ? "InteropHub meeting" : event.summary()));
        if (event.location() != null) {
            lines.add("LOCATION:" + text(event.location()));
        }
        if (event.url() != null) {
            lines.add("URL:" + event.url());
        }
        if (event.description() != null) {
            lines.add("DESCRIPTION:" + text(event.description()));
        }
        if (event.organizerEmail() != null) {
            String cn = event.organizerName() == null ? "" : ";CN=" + param(event.organizerName());
            lines.add("ORGANIZER" + cn + ":mailto:" + event.organizerEmail());
        }
        if (event.attendeeEmail() != null) {
            lines.add("ATTENDEE;ROLE=REQ-PARTICIPANT;PARTSTAT=NEEDS-ACTION;RSVP=FALSE:mailto:"
                    + event.attendeeEmail());
        }
        lines.add("STATUS:" + (event.cancelled() ? "CANCELLED" : "CONFIRMED"));
        lines.add("TRANSP:OPAQUE");
        lines.add("END:VEVENT");
        lines.add("END:VCALENDAR");

        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            out.append(fold(line)).append(CRLF);
        }
        return out.toString();
    }

    /** The meeting's zone, or Eastern when it has none (as the meeting pages assume). */
    static ZoneId zoneOf(String timezoneId) {
        if (timezoneId != null && !timezoneId.isBlank()) {
            try {
                return ZoneId.of(timezoneId.trim());
            } catch (Exception ignored) {
                // Fall back below.
            }
        }
        return ZoneId.of(MeetingTimeFormatter.DEFAULT_TIMEZONE);
    }

    /**
     * A VTIMEZONE for the zone as it stands at the meeting: yearly STANDARD and
     * DAYLIGHT rules when the zone changes its clocks, else a single fixed offset.
     */
    static List<String> vtimezone(ZoneId zone, LocalDateTime around) {
        List<String> lines = new ArrayList<>();
        lines.add("BEGIN:VTIMEZONE");
        lines.add("TZID:" + zone.getId());
        ZoneRules rules = zone.getRules();
        Instant at = around.atZone(zone).toInstant();
        List<ZoneOffsetTransitionRule> yearly = rules.getTransitionRules();
        List<ZoneOffsetTransition> history = rules.getTransitions();
        // The yearly rules hold from the last listed transition on.
        boolean rulesApply = yearly.size() == 2
                && (history.isEmpty() || history.get(history.size() - 1).getInstant().isBefore(at));
        if (rulesApply) {
            int year = around.getYear();
            for (ZoneOffsetTransitionRule rule : yearly) {
                ZoneOffsetTransition transition = rule.createTransition(year);
                boolean daylight = rule.getOffsetAfter().getTotalSeconds()
                        > rule.getStandardOffset().getTotalSeconds();
                String kind = daylight ? "DAYLIGHT" : "STANDARD";
                lines.add("BEGIN:" + kind);
                lines.add("DTSTART:" + LOCAL_FMT.format(transition.getDateTimeBefore()));
                lines.add("TZOFFSETFROM:" + offset(rule.getOffsetBefore()));
                lines.add("TZOFFSETTO:" + offset(rule.getOffsetAfter()));
                lines.add("RRULE:" + rrule(rule));
                String name = abbreviation(zone, transition.getInstant().plusSeconds(3600));
                if (name != null) {
                    lines.add("TZNAME:" + name);
                }
                lines.add("END:" + kind);
            }
        } else {
            ZoneOffset current = rules.getOffset(at);
            lines.add("BEGIN:STANDARD");
            lines.add("DTSTART:19700101T000000");
            lines.add("TZOFFSETFROM:" + offset(current));
            lines.add("TZOFFSETTO:" + offset(current));
            String name = abbreviation(zone, at);
            if (name != null) {
                lines.add("TZNAME:" + name);
            }
            lines.add("END:STANDARD");
        }
        lines.add("END:VTIMEZONE");
        return lines;
    }

    /** RRULE for a yearly clock change such as "second Sunday in March". */
    static String rrule(ZoneOffsetTransitionRule rule) {
        int month = rule.getMonth().getValue();
        DayOfWeek day = rule.getDayOfWeek();
        int indicator = rule.getDayOfMonthIndicator();
        if (day == null) {
            return "FREQ=YEARLY;BYMONTH=" + month + ";BYMONTHDAY=" + indicator;
        }
        String byday = day.name().substring(0, 2);
        if (indicator > 0 && (indicator - 1) % 7 == 0 && indicator <= 22) {
            // Sun>=1, Sun>=8, ...: the first, second, ... Sunday.
            return "FREQ=YEARLY;BYMONTH=" + month + ";BYDAY=" + ((indicator - 1) / 7 + 1) + byday;
        }
        boolean fixedLength = rule.getMonth().minLength() == rule.getMonth().maxLength();
        if (indicator == -1 || (fixedLength && indicator > 0 && indicator + 6 == rule.getMonth().maxLength())) {
            // Sun>=25 in a 31-day month, or Sun<=last: the last Sunday.
            return "FREQ=YEARLY;BYMONTH=" + month + ";BYDAY=-1" + byday;
        }
        StringBuilder days = new StringBuilder();
        for (int i = 0; i < 7; i++) {
            if (i > 0) {
                days.append(',');
            }
            days.append(indicator > 0 ? indicator + i : indicator - i);
        }
        return "FREQ=YEARLY;BYMONTH=" + month + ";BYDAY=" + byday + ";BYMONTHDAY=" + days;
    }

    private static String abbreviation(ZoneId zone, Instant at) {
        String name = DateTimeFormatter.ofPattern("zzz", Locale.ENGLISH).format(ZonedDateTime.ofInstant(at, zone));
        // Zones without a short name come out as "GMT+05:30"; leave TZNAME out then.
        return name.startsWith("GMT") && name.length() > 3 ? null : name;
    }

    private static String offset(ZoneOffset offset) {
        int total = offset.getTotalSeconds();
        String sign = total < 0 ? "-" : "+";
        total = Math.abs(total);
        return String.format(Locale.ROOT, "%s%02d%02d", sign, total / 3600, (total % 3600) / 60);
    }

    /** RFC 5545 TEXT escaping. */
    static String text(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    private static String param(String value) {
        String clean = value.replace("\"", "'").replaceAll("[\\r\\n]", " ");
        return "\"" + clean + "\"";
    }

    /** Folds a content line at 75 octets, never splitting a UTF-8 character. */
    static String fold(String line) {
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            return line;
        }
        StringBuilder out = new StringBuilder();
        int count = 0;
        int limit = 75;
        for (int i = 0; i < line.length();) {
            int cp = line.codePointAt(i);
            int size = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8).length;
            if (count + size > limit) {
                out.append(CRLF).append(' ');
                count = 1;
                limit = 75;
            }
            out.appendCodePoint(cp);
            count += size;
            i += Character.charCount(cp);
        }
        return out.toString();
    }
}
