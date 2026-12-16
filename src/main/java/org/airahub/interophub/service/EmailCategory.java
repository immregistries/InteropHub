package org.airahub.interophub.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The six kinds of InteropHub email (email template design, Section 4.3).
 * A reason's category decides its footer, whether a person can turn it off
 * and whether it counts toward the daily limit for non-urgent email.
 */
public enum EmailCategory {
    ACCOUNT("Account", false, false),
    ASKED_OF_YOU("Asked of you", true, false),
    CALENDAR("Calendar", true, false),
    MEETING_UPDATES("Meeting updates", true, true),
    NOTICES("Notices", true, true),
    DIGESTS("Digests", true, false);

    private static final Map<String, EmailCategory> BY_REASON = new LinkedHashMap<>();

    static {
        put(ACCOUNT, EmailReason.MAGIC_LINK, EmailReason.MEETING_MAGIC_LINK, EmailReason.TOPIC_FOLLOWER_VERIFY_EMAIL,
                EmailReason.MEETING_ATTENDANCE_VERIFY_EMAIL, EmailReason.PREFERENCES_LINK);
        put(ASKED_OF_YOU, EmailReason.PRESENTER_INVITATION, EmailReason.REVIEW_INVITATION,
                EmailReason.REVIEW_ROUND_OPEN, EmailReason.REVIEW_NEW_REQUIRED_QUESTION, EmailReason.REVIEW_REMINDER,
                EmailReason.MEETING_ATTENDANCE_OBSERVED_INVITE, EmailReason.MEETING_ATTENDANCE_REGISTRATION_INVITE,
                EmailReason.TOPIC_FOLLOWER_REGISTRATION_INVITE, EmailReason.SMALL_GROUP_INVITATION,
                EmailReason.SMALL_GROUP_REMINDER);
        put(CALENDAR, EmailReason.MEETING_CALENDAR_INVITE, EmailReason.MEETING_CALENDAR_UPDATE,
                EmailReason.MEETING_CALENDAR_CANCEL);
        put(MEETING_UPDATES, EmailReason.MEETING_COMMUNICATION_CALL_FOR_TOPICS,
                EmailReason.MEETING_COMMUNICATION_PROPOSED_AGENDA, EmailReason.MEETING_COMMUNICATION_FINAL_AGENDA,
                EmailReason.MEETING_COMMUNICATION_REMINDER, EmailReason.MEETING_COMMUNICATION_CANCELLED,
                EmailReason.MEETING_COMMUNICATION_NOTES_AVAILABLE, EmailReason.MEETING_REGISTRATION_SUPPORT_NOTIFY,
                EmailReason.MEETING_REGISTRATION_CHAMPION_NOTIFY);
        put(NOTICES, EmailReason.TOPIC_COMMENT_SUPPORT_NOTIFY, EmailReason.TOPIC_COMMENT_CHAMPION_NOTIFY,
                EmailReason.TOPIC_COMMENT_ADMIN_NOTIFY, EmailReason.REVIEW_COMPLETE, EmailReason.REVIEW_ROUND_SUMMARY,
                EmailReason.TOPIC_FOLLOWER_ADDED, EmailReason.TOPIC_SPACE_MEMBER_ADDED);
        put(DIGESTS, EmailReason.DAILY_DIGEST, EmailReason.REVIEW_DAILY_DIGEST);
    }

    private final String label;
    private final boolean canTurnOff;
    private final boolean countsTowardDailyLimit;

    EmailCategory(String label, boolean canTurnOff, boolean countsTowardDailyLimit) {
        this.label = label;
        this.canTurnOff = canTurnOff;
        this.countsTowardDailyLimit = countsTowardDailyLimit;
    }

    private static void put(EmailCategory category, String... reasons) {
        for (String reason : reasons) {
            BY_REASON.put(reason, category);
        }
    }

    /** The category of an email reason; an unknown or missing reason counts as a notice. */
    public static EmailCategory forReason(String reason) {
        if (reason == null) {
            return NOTICES;
        }
        return BY_REASON.getOrDefault(reason, NOTICES);
    }

    /** Every known reason, grouped by category in the order above. */
    public static List<String> knownReasons() {
        return List.copyOf(BY_REASON.keySet());
    }

    public String label() {
        return label;
    }

    public boolean canTurnOff() {
        return canTurnOff;
    }

    public boolean countsTowardDailyLimit() {
        return countsTowardDailyLimit;
    }
}
