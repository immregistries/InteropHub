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

    private EmailReason() {
    }
}
