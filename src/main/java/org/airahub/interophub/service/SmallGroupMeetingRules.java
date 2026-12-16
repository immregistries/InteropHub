package org.airahub.interophub.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.model.EsSmallGroup;

/**
 * Step 2 of a Small Group's participation page (Small Group design, Section 5.3):
 * which of the series' meetings belong to the cycle, where a Group member stands on
 * each, and when to offer the switch to Reviewer. Pure rules, no database.
 */
public final class SmallGroupMeetingRules {

    /** Missing this many meetings or more leads to the switch to Reviewer, and flags the member. */
    public static final int MANY_MISSED = 2;

    private SmallGroupMeetingRules() {
    }

    /** Where a person stands on one meeting. */
    public enum State {
        /** Not answered yet. */
        UNANSWERED,
        /** Answered, but the meeting has moved since: asked again. */
        MOVED,
        CAN_ATTEND,
        CANT_ATTEND,
        /** Already held without an answer: not asked any more. */
        HELD
    }

    /** One meeting with the person's answer. */
    public record Line(EsMeeting meeting, EsMeetingAvailability answer, State state) {
        public boolean needsAnswer() {
            return state == State.UNANSWERED || state == State.MOVED;
        }
    }

    /**
     * {@code counted}: meetings that count (everything but meetings held without an
     * answer). {@code toAnswer}: meetings still waiting for an answer, including moved
     * ones.
     */
    public record Summary(int counted, int canAttend, int cantAttend, int toAnswer) {
        public boolean complete() {
            return counted > 0 && toAnswer == 0;
        }

        public boolean missesMany() {
            return cantAttend >= MANY_MISSED;
        }
    }

    /**
     * The group's meetings in the cycle, by start: not cancelled, on or after the
     * earlier of the working day and the cycle start (by the meeting's own clock),
     * and on or before the closeout date. An open end means no limit that way.
     */
    public static List<EsMeeting> inCycle(EsSmallGroup group, List<EsMeeting> seriesMeetings) {
        List<EsMeeting> result = new ArrayList<>();
        if (group == null || seriesMeetings == null) {
            return result;
        }
        LocalDate from = earlier(group.getCycleStartDate(), group.getWorkingDayDate());
        LocalDate to = group.getCloseoutDate();
        for (EsMeeting meeting : seriesMeetings) {
            if (meeting == null || meeting.getScheduledStart() == null
                    || meeting.getStatus() == EsMeeting.MeetingStatus.CANCELLED) {
                continue;
            }
            LocalDate day = meeting.getScheduledStart().toLocalDate();
            if ((from != null && day.isBefore(from)) || (to != null && day.isAfter(to))) {
                continue;
            }
            result.add(meeting);
        }
        result.sort(Comparator.comparing(EsMeeting::getScheduledStart)
                .thenComparing(EsMeeting::getEsMeetingId, Comparator.nullsLast(Comparator.naturalOrder())));
        return result;
    }

    /** Each meeting with the person's answer, keyed by meeting id. */
    public static List<Line> lines(List<EsMeeting> meetings, Map<Long, EsMeetingAvailability> answers, Instant now) {
        List<Line> lines = new ArrayList<>();
        for (EsMeeting meeting : meetings) {
            EsMeetingAvailability answer = answers == null ? null : answers.get(meeting.getEsMeetingId());
            lines.add(new Line(meeting, answer, state(meeting, answer, now)));
        }
        return lines;
    }

    static State state(EsMeeting meeting, EsMeetingAvailability answer, Instant now) {
        boolean held = now != null && started(meeting, now);
        if (answer == null) {
            return held ? State.HELD : State.UNANSWERED;
        }
        if (moved(meeting, answer) && !held) {
            return State.MOVED;
        }
        return answer.isCanAttend() ? State.CAN_ATTEND : State.CANT_ATTEND;
    }

    /** The meeting's start differs from the start the person answered for. */
    public static boolean moved(EsMeeting meeting, EsMeetingAvailability answer) {
        return answer != null && answer.getAnsweredStart() != null && meeting.getScheduledStart() != null
                && !answer.getAnsweredStart().equals(meeting.getScheduledStart());
    }

    /** Whether the meeting has started, by its own clock. */
    public static boolean started(EsMeeting meeting, Instant now) {
        ZoneId zone = ViewerTimeZones.isValid(meeting.getTimezoneId()) ? ZoneId.of(meeting.getTimezoneId().trim())
                : ZoneId.of(MeetingTimeFormatter.DEFAULT_TIMEZONE);
        return !meeting.getScheduledStart().atZone(zone).toInstant().isAfter(now);
    }

    public static Summary summary(List<Line> lines) {
        int counted = 0;
        int can = 0;
        int cant = 0;
        int toAnswer = 0;
        for (Line line : lines) {
            switch (line.state()) {
                case HELD -> {
                    continue;
                }
                case CAN_ATTEND -> can++;
                case CANT_ATTEND -> cant++;
                case UNANSWERED, MOVED -> toAnswer++;
            }
            counted++;
        }
        return new Summary(counted, can, cant, toAnswer);
    }

    /**
     * Whether to offer Switch me to Reviewer / Keep me in the group: they can't attend
     * two or more meetings, and haven't chosen to keep the group since their latest
     * "can't attend".
     */
    public static boolean offerSwitch(List<Line> lines, LocalDateTime keptAt) {
        if (!summary(lines).missesMany()) {
            return false;
        }
        if (keptAt == null) {
            return true;
        }
        for (Line line : lines) {
            if (line.state() == State.CANT_ATTEND && line.answer().getUpdatedAt() != null
                    && line.answer().getUpdatedAt().isAfter(keptAt)) {
                return true;
            }
        }
        return false;
    }

    /** "You said you can attend 5 of 6 meetings." and the like, for the step's status line. */
    public static String standing(Summary summary) {
        if (summary.counted() == 0) {
            return "There are no meetings to answer for yet.";
        }
        if (summary.toAnswer() == summary.counted()) {
            if (summary.counted() == 1) {
                return "Please tell us whether you can attend the meeting.";
            }
            return "Please tell us which of the " + meetings(summary.counted()) + " you can attend.";
        }
        if (summary.toAnswer() > 0) {
            return summary.toAnswer() + " of " + meetings(summary.counted()) + " still "
                    + (summary.toAnswer() == 1 ? "needs" : "need") + " your answer.";
        }
        return "Done: you said you can attend " + summary.canAttend() + " of " + meetings(summary.counted()) + ".";
    }

    /** The organizer's flag: "Can't attend 3 of 6", "Can attend all", "Meetings not answered". */
    public static String organizerLabel(Summary summary) {
        if (summary.counted() == 0) {
            return "No meetings yet";
        }
        if (summary.cantAttend() > 0) {
            return "Can't attend " + summary.cantAttend() + " of " + summary.counted()
                    + (summary.toAnswer() > 0 ? " (" + summary.toAnswer() + " not answered)" : "");
        }
        if (summary.toAnswer() == summary.counted()) {
            return "Not answered";
        }
        if (summary.toAnswer() > 0) {
            return summary.toAnswer() + " of " + summary.counted() + " not answered";
        }
        return "Can attend all";
    }

    private static String meetings(int count) {
        return count + (count == 1 ? " meeting" : " meetings");
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return a.isBefore(b) ? a : b;
    }
}
