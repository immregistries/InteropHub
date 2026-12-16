package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.airahub.interophub.service.SmallGroupMeetingRules.State;

/**
 * The line in the next group email about meetings added or moved (Small Group
 * design, Section 5.3): "A meeting was added on Wednesday, 20 January. Can you
 * attend?" The meeting communications sent to a Small Group's series carry it
 * for each Group member who has meetings waiting for an answer, the same ones
 * the Action needed item asks about (piece 8-3).
 */
public class SmallGroupMeetingEmailLine {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH);

    private final EsSmallGroupDao groupDao = new EsSmallGroupDao();
    private final SmallGroupMeetingsActionSource pending = new SmallGroupMeetingsActionSource();

    /** Whether any Small Group open for participation uses this series, so the line is worth looking for. */
    public boolean anyFor(Long seriesId) {
        if (seriesId == null) {
            return false;
        }
        for (EsSmallGroup group : groupDao.findAccepting()) {
            if (seriesId.equals(group.getEsTopicMeetingId())) {
                return true;
            }
        }
        return false;
    }

    /** The line for this person and series, or null when nothing is waiting. */
    public String lineFor(User user, Long seriesId, String baseUrl) {
        if (user == null || seriesId == null) {
            return null;
        }
        List<String> lines = new ArrayList<>();
        for (SmallGroupMeetingsActionSource.Pending p : pending.pending(user)) {
            if (seriesId.equals(p.group().getEsTopicMeetingId())) {
                String url = (baseUrl == null ? "" : baseUrl) + SmallGroupCampaignService.PAGE_PATH
                        + p.group().getEsSmallGroupId() + "#step-2";
                lines.add(text(p.group().getSmallGroupName(), p.lines(), ReviewTimes.zone(user), url));
            }
        }
        return lines.isEmpty() ? null : String.join("\n\n", lines);
    }

    /**
     * "Please tell us which of the X work group's meetings you can attend: URL" if
     * they haven't answered any; otherwise what changed, then "Can you attend? URL".
     */
    static String text(String groupName, List<Line> lines, ZoneId zone, String url) {
        boolean answeredAny = false;
        List<String> changes = new ArrayList<>();
        for (Line line : lines) {
            if (line.answer() != null) {
                answeredAny = true;
            }
            EsMeeting meeting = line.meeting();
            if (line.state() == State.UNANSWERED) {
                changes.add("A meeting was added on " + day(meeting.getScheduledStart(), meeting, zone) + ".");
            } else if (line.state() == State.MOVED) {
                LocalDateTime was = line.answer() == null ? null : line.answer().getAnsweredStart();
                changes.add(was == null
                        ? "The meeting on " + day(meeting.getScheduledStart(), meeting, zone) + " moved."
                        : "The meeting on " + day(was, meeting, zone) + " moved to "
                                + day(meeting.getScheduledStart(), meeting, zone) + ".");
            }
        }
        if (changes.isEmpty()) {
            return null;
        }
        if (!answeredAny) {
            return "Please tell us which of the " + groupName + " work group's meetings you can attend: " + url;
        }
        return String.join(" ", changes) + (changes.size() == 1 ? " Can you attend? " : " Can you attend them? ")
                + url;
    }

    /** The email body with the line after its greeting ("Hi Pat,"), or first when there is none. */
    static String withLine(String body, String line) {
        if (line == null || line.isBlank()) {
            return body;
        }
        if (body == null || body.isBlank()) {
            return line;
        }
        int gap = body.indexOf("\n\n");
        if (body.startsWith("Hi") && gap > 0) {
            return body.substring(0, gap + 2) + line + "\n\n" + body.substring(gap + 2);
        }
        return line + "\n\n" + body;
    }

    private static String day(LocalDateTime start, EsMeeting meeting, ZoneId zone) {
        return MeetingTimeFormatter.toViewerZone(start, meeting.getTimezoneId(), zone).format(DAY);
    }
}
