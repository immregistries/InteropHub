package org.airahub.interophub.service;

/**
 * Composes email subjects and bodies for every outgoing email type.
 * Add a subject + body method pair here whenever a new email type is
 * introduced.
 *
 * The composition is intentionally kept here (high up, separate from the SMTP
 * transport) so that the content of every email is easy to find and change.
 * Callers (servlets) compose the message, then pass subject + bodyText to
 * EmailService.send(), and can log the already-composed text directly.
 *
 * Emails moving to the layout (email template design, Section 5) return an
 * EmailMessage instead, for EmailService.send(EmailMessage); log the
 * result's bodyText, which is the plain-text part as sent.
 */
public final class EmailTemplates {

    // -------------------------------------------------------------------------
    // MAGIC_LINK and MEETING_MAGIC_LINK — sign-in links (email template design,
    // wave 1: the first email written to the layout)
    // -------------------------------------------------------------------------

    /**
     * The sign-in email for the main sign-in flow (reason MAGIC_LINK) or the
     * meeting attendance check-in (MEETING_MAGIC_LINK); the text is the same.
     */
    public static EmailMessage magicLinkMessage(String reason, String recipientEmail, String loginLink) {
        return EmailMessage.builder(reason, recipientEmail, "Your InteropHub sign-in link")
                .category(EmailCategory.ACCOUNT)
                .preheader("Sign in with one click. The link works once, for " + AuthFlowService.MAGIC_LINK_DAYS + " days.")
                .heading("Sign in to InteropHub")
                .paragraph("Use the button below to sign in. The link works once and expires in "
                        + AuthFlowService.MAGIC_LINK_DAYS + " days.")
                .primaryAction("Sign in to InteropHub", loginLink)
                .closingParagraph("If you didn't ask to sign in, you can ignore this email. No one can sign in "
                        + "with your address without this link.")
                .signature("InteropHub")
                .footerReason("You got this email because someone asked to sign in to InteropHub with this "
                        + "address.")
                .build();
    }

    // -------------------------------------------------------------------------
    // PRESENTER_INVITATION — notify a newly-added presenter
    // -------------------------------------------------------------------------

    public static String presenterInvitationSubject(String itemTitle) {
        return "You've been added as a presenter: " + (itemTitle != null ? itemTitle : "Agenda Item");
    }

    public static String presenterInvitationBody(
            String recipientName, String itemTitle, String topicName,
            String meetingName, String meetingDateDisplay, String roleLabel,
            String agendaLink) {
        StringBuilder body = new StringBuilder();
        body.append("Hi ").append(recipientName != null ? recipientName : "there").append(",\n\n");
        body.append("You've been added as a presenter for the following agenda item:\n\n");
        body.append("  ").append(itemTitle != null ? itemTitle : "Agenda Item").append("\n");
        if (topicName != null && !topicName.isBlank()) {
            body.append("  Topic: ").append(topicName).append("\n");
        }
        if (meetingName != null && !meetingName.isBlank()) {
            body.append("  Meeting: ").append(meetingName).append("\n");
        }
        if (meetingDateDisplay != null && !meetingDateDisplay.isBlank()) {
            body.append("  Date: ").append(meetingDateDisplay).append("\n");
        }
        if (roleLabel != null && !roleLabel.isBlank()) {
            body.append("  Your role: ").append(roleLabel).append("\n");
        }
        body.append("\nPlease visit the agenda to confirm or decline your participation:\n");
        body.append("  ").append(agendaLink).append("\n\n");
        body.append("Thank you,\nInteropHub\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // TOPIC_COMMENT_*_NOTIFY — notify a topic's support/champion/admins of a new
    // comment
    // -------------------------------------------------------------------------

    public static String topicCommentNotifySubject(String topicName) {
        return "New comment on " + (topicName != null && !topicName.isBlank() ? topicName : "a topic");
    }

    public static String topicCommentNotifyBody(
            String commenterName, String topicName, String commentText, String topicLink) {
        StringBuilder body = new StringBuilder();
        body.append(commenterName != null ? commenterName : "Someone")
                .append(" left a comment on ")
                .append(topicName != null && !topicName.isBlank() ? topicName : "a topic")
                .append(":\n\n");
        body.append("  ").append(commentText != null ? commentText : "").append("\n\n");
        body.append("View the topic:\n");
        body.append("  ").append(topicLink).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // DAILY_DIGEST — "InteropHub Daily Digest" recurring roundup
    // -------------------------------------------------------------------------

    public static String dailyDigestSubject() {
        return "InteropHub Daily Digest";
    }

    /**
     * @param sectionBodies section title (e.g. "New Followers") mapped to its
     *                      already-formatted item blocks, in the order they
     *                      should appear.
     */
    public static String dailyDigestBody(java.util.Map<String, java.util.List<String>> sectionBodies) {
        StringBuilder body = new StringBuilder();
        body.append("Your InteropHub Daily Digest:\n\n");
        for (var entry : sectionBodies.entrySet()) {
            body.append(entry.getKey()).append("\n\n");
            for (String itemBody : entry.getValue()) {
                body.append(itemBody).append("\n");
            }
        }
        body.append("--\n");
        body.append("You are receiving this because of your role, activity, or responsibilities on InteropHub.\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // TOPIC_FOLLOWER_ADDED — notify someone a manager added them as a follower
    // -------------------------------------------------------------------------

    public static String topicFollowerAddedSubject(String topicName) {
        return "You've been added as a follower of "
                + (topicName != null && !topicName.isBlank() ? topicName : "a topic");
    }

    public static String topicFollowerAddedBody(
            String recipientName, String topicName, String addedByName, String reason,
            String topicLink, String manageLink, String homeLink, boolean includeRegistrationCta) {
        StringBuilder body = new StringBuilder();
        body.append("Hi ").append(recipientName != null && !recipientName.isBlank() ? recipientName : "there")
                .append(",\n\n");
        body.append("You've been added as a follower of ")
                .append(topicName != null && !topicName.isBlank() ? topicName : "a topic")
                .append(" on InteropHub");
        if (addedByName != null && !addedByName.isBlank()) {
            body.append(" by ").append(addedByName);
        }
        body.append(".\n");
        if (reason != null && !reason.isBlank()) {
            body.append("\nReason given: ").append(reason).append("\n");
        }
        body.append("\nView the topic:\n  ").append(topicLink).append("\n");
        if (includeRegistrationCta) {
            body.append("\nTo manage your participation and get the most out of InteropHub, finish registering:\n  ")
                    .append(homeLink != null ? homeLink : topicLink).append("\n");
        }
        body.append("\nIf you'd rather not follow this topic, you can unfollow it or manage all of your "
                + "InteropHub email preferences here:\n  ").append(manageLink).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // TOPIC_SPACE_MEMBER_ADDED — tell someone an admin added them to a topic space
    // -------------------------------------------------------------------------

    public static String topicSpaceMemberAddedSubject(String spaceName) {
        return "You've been added to the "
                + (spaceName != null && !spaceName.isBlank() ? spaceName : "InteropHub") + " topic space";
    }

    public static String topicSpaceMemberAddedBody(String recipientName, String spaceName, String addedByName,
            String spaceLink, String homeLink, boolean includeRegistrationCta) {
        String space = spaceName != null && !spaceName.isBlank() ? spaceName : "an InteropHub";
        StringBuilder body = new StringBuilder();
        body.append("Hi ").append(recipientName != null && !recipientName.isBlank() ? recipientName : "there")
                .append(",\n\n");
        body.append("You've been added to the ").append(space).append(" topic space on InteropHub");
        if (addedByName != null && !addedByName.isBlank()) {
            body.append(" by ").append(addedByName);
        }
        body.append(".\n\nYou can now see its topics and meetings:\n  ").append(spaceLink).append("\n");
        if (includeRegistrationCta) {
            body.append("\nTo sign in for the first time, enter this email address at:\n  ")
                    .append(homeLink != null ? homeLink : spaceLink).append("\n");
        }
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // TOPIC_FOLLOWER_REGISTRATION_INVITE — invite an unregistered follower to
    // finish registering
    // -------------------------------------------------------------------------

    public static String topicFollowerRegistrationInviteSubject() {
        return "Finish registering on InteropHub";
    }

    public static String topicFollowerRegistrationInviteBody(String topicName, String homeLink) {
        StringBuilder body = new StringBuilder();
        body.append("Hi,\n\n");
        body.append("You're currently following ")
                .append(topicName != null && !topicName.isBlank() ? topicName : "a topic")
                .append(" on InteropHub by email.\n\n");
        body.append("To manage your participation, get updates, and take part in discussions, finish "
                + "registering for an InteropHub account:\n  ").append(homeLink).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // TOPIC_FOLLOWER_VERIFY_EMAIL — invite a follower with an unverified account
    // to verify their email
    // -------------------------------------------------------------------------

    public static String topicFollowerVerifyEmailSubject() {
        return "Please verify your email for InteropHub";
    }

    public static String topicFollowerVerifyEmailBody(String topicName, String magicLinkUrl) {
        StringBuilder body = new StringBuilder();
        body.append("Hi,\n\n");
        body.append("You're following ")
                .append(topicName != null && !topicName.isBlank() ? topicName : "a topic")
                .append(" on InteropHub, but your email address hasn't been verified yet.\n\n");
        body.append("Use this link to verify your email and sign in:\n  ").append(magicLinkUrl).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // MEETING_ATTENDANCE_OBSERVED_INVITE — invite a staff-observed attendee
    // (registered, verified account) to confirm/sign their own attendance
    // -------------------------------------------------------------------------

    public static String meetingAttendanceObservedInviteSubject(String meetingName) {
        return "Please confirm your attendance at "
                + (meetingName != null && !meetingName.isBlank() ? meetingName : "a recent InteropHub meeting");
    }

    public static String meetingAttendanceObservedInviteBody(String meetingName, String attendLink) {
        StringBuilder body = new StringBuilder();
        body.append("Hi,\n\n");
        body.append("Meeting staff noted that you attended ")
                .append(meetingName != null && !meetingName.isBlank() ? meetingName : "a recent InteropHub meeting")
                .append(", but haven't seen you sign your own attendance yet. Self sign-in is the record that "
                        + "counts, so please confirm it yourself.\n\n");
        body.append("Confirm your attendance (sign in if asked):\n  ").append(attendLink).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // MEETING_ATTENDANCE_REGISTRATION_INVITE — invite a staff-observed
    // attendee with no registered account to confirm attendance
    // -------------------------------------------------------------------------

    public static String meetingAttendanceRegistrationInviteSubject(String meetingName) {
        return "Confirm your attendance at "
                + (meetingName != null && !meetingName.isBlank() ? meetingName : "a recent InteropHub meeting");
    }

    public static String meetingAttendanceRegistrationInviteBody(String meetingName, String attendLink) {
        StringBuilder body = new StringBuilder();
        body.append("Hi,\n\n");
        body.append("Meeting staff noted that you attended ")
                .append(meetingName != null && !meetingName.isBlank() ? meetingName : "a recent InteropHub meeting")
                .append(" on InteropHub, but haven't seen you sign your own attendance yet.\n\n");
        body.append("You don't need an account to confirm it yourself - just visit this link:\n  ")
                .append(attendLink).append("\n");
        return body.toString();
    }

    // -------------------------------------------------------------------------
    // MEETING_ATTENDANCE_VERIFY_EMAIL — invite a staff-observed attendee with
    // an unverified account to verify their email
    // -------------------------------------------------------------------------

    public static String meetingAttendanceVerifyEmailSubject() {
        return "Please verify your email for InteropHub";
    }

    public static String meetingAttendanceVerifyEmailBody(String meetingName, String magicLinkUrl) {
        StringBuilder body = new StringBuilder();
        body.append("Hi,\n\n");
        body.append("Meeting staff noted that you attended ")
                .append(meetingName != null && !meetingName.isBlank() ? meetingName : "a recent InteropHub meeting")
                .append(", but your email address hasn't been verified yet.\n\n");
        body.append("Use this link to verify your email and sign in:\n  ").append(magicLinkUrl).append("\n");
        return body.toString();
    }

    private EmailTemplates() {
    }
}
