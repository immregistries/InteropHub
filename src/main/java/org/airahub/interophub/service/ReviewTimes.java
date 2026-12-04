package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.model.User;

/**
 * Review round times and small wordings for pages and emails (rounds design
 * Section 8: "times in the recipient's time zone with the month spelled out").
 * Rows store {@link LocalDateTime} in the JVM's zone, as {@link ApiTime} says.
 */
public final class ReviewTimes {
    private static final DateTimeFormatter FULL = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a zzz",
            Locale.ENGLISH);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a zzz",
            Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", Locale.ENGLISH);

    private ReviewTimes() {
    }

    /** The user's zone, or the InteropHub default. */
    public static ZoneId zone(User user) {
        return MeetingTimeFormatter.resolveViewerZone(user);
    }

    private static ZonedDateTime in(LocalDateTime stored, ZoneId zone) {
        return stored.atZone(ZoneId.systemDefault()).withZoneSameInstant(zone);
    }

    /** "Friday, 5 December 2026, 5:00 PM EST". */
    public static String full(LocalDateTime stored, ZoneId zone) {
        return stored == null ? "" : in(stored, zone).format(FULL);
    }

    /** "5 December 2026, 5:00 PM EST". */
    public static String shortTime(LocalDateTime stored, ZoneId zone) {
        return stored == null ? "" : in(stored, zone).format(SHORT);
    }

    /** "Friday, 5 December 2026". */
    public static String day(LocalDateTime stored, ZoneId zone) {
        return stored == null ? "" : in(stored, zone).format(DAY);
    }

    /** "3 December 2026", in the JVM's zone: for dates where the hour does not matter. */
    public static String date(LocalDateTime stored) {
        return stored == null ? "" : stored.format(DATE);
    }

    /** The value of an {@code <input type="datetime-local">} in the zone. */
    public static String inputValue(LocalDateTime stored, ZoneId zone) {
        return stored == null ? "" : in(stored, zone).format(INPUT);
    }

    /**
     * An {@code <input type="datetime-local">} value read in the zone, as the API's
     * UTC instant text, or null when blank. Throws on text that is not a time.
     */
    public static String inputToApi(String value, ZoneId zone) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        LocalDateTime local;
        try {
            local = LocalDateTime.parse(text.length() == 16 ? text : text.substring(0, Math.min(text.length(), 16)),
                    INPUT);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException ex) {
            throw new IllegalArgumentException("\"" + text + "\" is not a date and time.");
        }
        LocalDateTime stored = local.atZone(zone).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        return ApiTime.format(stored);
    }

    /** "Round 2", "Rounds 2 and 3", "Rounds 1, 2 and 3". */
    public static String roundList(List<Integer> numbers) {
        if (numbers == null || numbers.isEmpty()) {
            return "";
        }
        if (numbers.size() == 1) {
            return "Round " + numbers.get(0);
        }
        StringBuilder text = new StringBuilder("Rounds ");
        for (int i = 0; i < numbers.size(); i++) {
            if (i > 0) {
                text.append(i == numbers.size() - 1 ? " and " : ", ");
            }
            text.append(numbers.get(i));
        }
        return text.toString();
    }

    /** "1 comment", "4 comments". */
    public static String count(int n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }

    /** "This round asks 3 questions, 2 of them required." or null when the round has none. */
    public static String questionSentence(int total, int required) {
        if (total <= 0) {
            return null;
        }
        String asks = "This round asks " + count(total, "question", "questions");
        if (required <= 0) {
            return asks + ", none of them required.";
        }
        if (required == total) {
            return asks + (total == 1 ? ", and it is required." : ", all of them required.");
        }
        return asks + ", " + required + " of them required.";
    }

    /** Reviewer status for people: "Not started", "Complete (after close)". */
    public static String statusLabel(String status, boolean completedAfterClose) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case ReviewStatus.INVITED -> "Invited";
            case ReviewStatus.NOT_STARTED -> "Not started";
            case ReviewStatus.STARTED -> "Started";
            case ReviewStatus.COMPLETE -> completedAfterClose ? "Complete (after close)" : "Complete";
            case ReviewStatus.NOT_THIS_ROUND -> "Not this round";
            default -> status.toLowerCase(Locale.ROOT);
        };
    }

    /** Round state for people. */
    public static String roundStateLabel(String state) {
        if (state == null) {
            return "";
        }
        return switch (state) {
            case ReviewRows.PLANNED -> "Planned";
            case ReviewRows.OPEN -> "Open";
            case ReviewRows.PAST_DUE -> "Past due";
            case ReviewRows.SUPERSEDED -> "Superseded";
            case ReviewRows.CANCELLED -> "Cancelled";
            default -> state;
        };
    }

    /** Question type for people. */
    public static String typeLabel(String type) {
        if (type == null) {
            return "";
        }
        return switch (type.toUpperCase(Locale.ROOT)) {
            case ReviewRows.YES_NO -> "Yes/no";
            case ReviewRows.CHOOSE_ONE -> "Choose one";
            case ReviewRows.CHOOSE_ANY -> "Choose any";
            case ReviewRows.SHORT_TEXT -> "Short text";
            case ReviewRows.LONG_TEXT -> "Long text";
            default -> type;
        };
    }
}
