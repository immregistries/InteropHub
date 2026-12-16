package org.airahub.interophub.service;

/**
 * Constants for the email_reason column in email_send_log.
 * This is the canonical list of all possible values stored in the database.
 * Add a new constant here whenever a new category of outgoing email is
 * introduced.
 */
public final class EmailReason {

    /**
     * Magic link / sign-in email sent from the main registration and login flow.
     */
    public static final String MAGIC_LINK = "MAGIC_LINK";

    /**
     * Magic link / sign-in email sent from the meeting attendance check-in flow.
     */
    public static final String MEETING_MAGIC_LINK = "MEETING_MAGIC_LINK";

    /** Meeting communication: call-for-topics blast. */
    public static final String MEETING_COMMUNICATION_CALL_FOR_TOPICS = "MEETING_COMMUNICATION_CALL_FOR_TOPICS";

    /** Meeting communication: proposed-agenda notification. */
    public static final String MEETING_COMMUNICATION_PROPOSED_AGENDA = "MEETING_COMMUNICATION_PROPOSED_AGENDA";

    /** Meeting communication: final-agenda notification. */
    public static final String MEETING_COMMUNICATION_FINAL_AGENDA = "MEETING_COMMUNICATION_FINAL_AGENDA";

    /** Meeting communication: reminder sent before the meeting. */
    public static final String MEETING_COMMUNICATION_REMINDER = "MEETING_COMMUNICATION_REMINDER";

    /** Meeting communication: cancellation notice. */
    public static final String MEETING_COMMUNICATION_CANCELLED = "MEETING_COMMUNICATION_CANCELLED";

    /** Meeting communication: notes-available-for-review notification. */
    public static final String MEETING_COMMUNICATION_NOTES_AVAILABLE = "MEETING_COMMUNICATION_NOTES_AVAILABLE";

    /** Agenda presenter invitation. */
    public static final String PRESENTER_INVITATION = "PRESENTER_INVITATION";

    /** Topic comment notification sent to a topic's support contact. */
    public static final String TOPIC_COMMENT_SUPPORT_NOTIFY = "TOPIC_COMMENT_SUPPORT_NOTIFY";

    /** Topic comment notification sent to a topic's champion contact. */
    public static final String TOPIC_COMMENT_CHAMPION_NOTIFY = "TOPIC_COMMENT_CHAMPION_NOTIFY";

    /**
     * Topic comment notification sent to administrators when no support/champion
     * contact exists.
     */
    public static final String TOPIC_COMMENT_ADMIN_NOTIFY = "TOPIC_COMMENT_ADMIN_NOTIFY";

    /**
     * InteropHub Daily Digest — recurring digest of topic-contact-worthy activity.
     */
    public static final String DAILY_DIGEST = "DAILY_DIGEST";

    /** Sent when a champion/support/admin manually adds someone as a topic follower. */
    public static final String TOPIC_FOLLOWER_ADDED = "TOPIC_FOLLOWER_ADDED";

    /** Invites a manually-added, unregistered topic follower to finish registering. */
    public static final String TOPIC_FOLLOWER_REGISTRATION_INVITE = "TOPIC_FOLLOWER_REGISTRATION_INVITE";

    /** Invites a manually-added topic follower with an unverified account to verify their email. */
    public static final String TOPIC_FOLLOWER_VERIFY_EMAIL = "TOPIC_FOLLOWER_VERIFY_EMAIL";

    /** Sent when an admin adds someone to a topic space through the person picker. */
    public static final String TOPIC_SPACE_MEMBER_ADDED = "TOPIC_SPACE_MEMBER_ADDED";

    /**
     * Invites a staff-observed attendee (registered, verified account) to
     * confirm/sign their own attendance.
     */
    public static final String MEETING_ATTENDANCE_OBSERVED_INVITE = "MEETING_ATTENDANCE_OBSERVED_INVITE";

    /** Invites a staff-observed attendee with no registered account to confirm attendance. */
    public static final String MEETING_ATTENDANCE_REGISTRATION_INVITE = "MEETING_ATTENDANCE_REGISTRATION_INVITE";

    /** Invites a staff-observed attendee with an unverified account to verify their email. */
    public static final String MEETING_ATTENDANCE_VERIFY_EMAIL = "MEETING_ATTENDANCE_VERIFY_EMAIL";

    /** Topic Reference review round: invitation to a reviewer who must confirm (rounds design 8). */
    public static final String REVIEW_INVITATION = "REVIEW_INVITATION";

    /** Review round: round-open notice to a carried-forward reviewer. */
    public static final String REVIEW_ROUND_OPEN = "REVIEW_ROUND_OPEN";

    /** Review round: reminder to reviewers who have not finished. */
    public static final String REVIEW_REMINDER = "REVIEW_REMINDER";

    /** Review round: a new required question for reviewers who had finished. */
    public static final String REVIEW_NEW_REQUIRED_QUESTION = "REVIEW_NEW_REQUIRED_QUESTION";

    /** Review round: a reviewer finished; to the round author. */
    public static final String REVIEW_COMPLETE = "REVIEW_COMPLETE";

    /** Review round: daily comment and answer digest to the round author. */
    public static final String REVIEW_DAILY_DIGEST = "REVIEW_DAILY_DIGEST";

    /** Review round: round summary to the round author at close. */
    public static final String REVIEW_ROUND_SUMMARY = "REVIEW_ROUND_SUMMARY";

    /** Meeting registration notice to a topic's support contact (EsRegisterForMeetingServlet). */
    public static final String MEETING_REGISTRATION_SUPPORT_NOTIFY = "MEETING_REGISTRATION_SUPPORT_NOTIFY";

    /** Meeting registration notice to a topic's champion (EsRegisterForMeetingServlet). */
    public static final String MEETING_REGISTRATION_CHAMPION_NOTIFY = "MEETING_REGISTRATION_CHAMPION_NOTIFY";

    /** A signed link to the email preferences page, sent when someone asks for one. */
    public static final String PREFERENCES_LINK = "PREFERENCES_LINK";

    /** Small Group invitation campaign: the invitation (Small Group design, Section 8.1). */
    public static final String SMALL_GROUP_INVITATION = "SMALL_GROUP_INVITATION";

    /** Small Group invitation campaign: the reminder to those who haven't answered (Section 8.1). */
    public static final String SMALL_GROUP_REMINDER = "SMALL_GROUP_REMINDER";

    /** An InteropHub-managed meeting's calendar invite, METHOD:REQUEST (Small Group design, Section 7). */
    public static final String MEETING_CALENDAR_INVITE = "MEETING_CALENDAR_INVITE";

    /** Taking back an InteropHub calendar invite, METHOD:CANCEL (Small Group design, Section 7.4). */
    public static final String MEETING_CALENDAR_CANCEL = "MEETING_CALENDAR_CANCEL";

    /** A standing InteropHub calendar invite updated because the meeting moved (Small Group design, Section 7.4). */
    public static final String MEETING_CALENDAR_UPDATE = "MEETING_CALENDAR_UPDATE";

    private EmailReason() {
    }
}
