package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.airahub.interophub.model.RecipientGroup;

/**
 * Sample data for every email reason, for the admin preview page (email
 * template design, Section 2.2). Emails already written to the layout are
 * built by their real composer; the rest show their current text in the
 * generic wrapper, the way they go out until their wave moves them.
 */
public final class EmailPreviewCatalog {

    /** A preview-only entry for checking the calendar invite MIME shape in mail clients. */
    public static final String SAMPLE_CALENDAR_INVITE = "SAMPLE_CALENDAR_INVITE";

    /** The calendar cancellation sent when a meeting is cancelled (piece 10), beside the can't-attend one. */
    public static final String SAMPLE_MEETING_CANCELLED = "SAMPLE_MEETING_CANCELLED";

    /** One entry: the reason, where its content comes from, and the sample message. */
    public record Sample(String reason, EmailCategory category, String source, EmailMessage message) {
    }

    private static final String LAYOUT = "Written to the layout";
    private static final String WRAPPED_TEMPLATES = "Current text in the generic wrapper (EmailTemplates; moves in wave 4)";
    private static final String WRAPPED_REVIEW = "Sample of the current text in the generic wrapper "
            + "(composed in EmailReviewNotifier; moves in wave 3)";
    private static final String WRAPPED_MEETING = "Staff-written text in the layout, with one-click unsubscribe "
            + "(sample text; the real text is the communication staff wrote)";
    private static final String WRAPPED_DIGEST = "Current text in the generic wrapper (daily digest; moves in wave 4)";

    private EmailPreviewCatalog() {
    }

    /** Every known reason plus the calendar sample, in category order. */
    public static List<String> reasons() {
        List<String> reasons = new ArrayList<>(EmailCategory.knownReasons());
        reasons.add(SAMPLE_CALENDAR_INVITE);
        reasons.add(SAMPLE_MEETING_CANCELLED);
        return reasons;
    }

    public static EmailCategory categoryOf(String reason) {
        return SAMPLE_CALENDAR_INVITE.equals(reason) || SAMPLE_MEETING_CANCELLED.equals(reason)
                ? EmailCategory.CALENDAR : EmailCategory.forReason(reason);
    }

    /**
     * The sample for a reason, addressed to {@code to}, with links on
     * {@code baseUrl}; {@code manageUrl} is the recipient's signed
     * preferences link (used where an email body includes it).
     */
    public static Optional<Sample> sample(String reason, String to, String baseUrl, String manageUrl) {
        if (reason == null) {
            return Optional.empty();
        }
        String b = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String topic = "Indiana School Interop";
        String meeting = "Emerging Standards Monthly Meeting";
        String date = "Wednesday, 13 January 2027, 2:00 PM Eastern";
        String guide = b + "/guide/open?doc=contextual-conditions&label=v0.3.0&lens=review";
        String reviews = b + "/reviews?round=12";
        EmailMessage message;
        String source = WRAPPED_TEMPLATES;
        switch (reason) {
            case EmailReason.MAGIC_LINK, EmailReason.MEETING_MAGIC_LINK -> {
                message = EmailTemplates.magicLinkMessage(reason, to, b + "/magic-link?token=sample-token");
                source = LAYOUT;
            }
            case EmailReason.SMALL_GROUP_INVITATION -> {
                message = EmailTemplates.smallGroupInvitationMessage(new EmailTemplates.SmallGroupInvite(to, "Pat",
                        "Cycle 1", "Indiana School Roster", "Agree on how school nurses send and query student"
                                + " immunization records, and test it with two schools.",
                        "Tuesday, 12 January 2027", "Friday, 15 January 2027, 5:00 PM EST",
                        b + "/es/work-group/7?t=sample-token", true,
                        "We're starting the first cycle in January and would love your help.\n\nSabrina",
                        "Sabrina Sample", "sabrina@example.org", null));
                source = LAYOUT;
            }
            case EmailReason.SMALL_GROUP_REMINDER -> {
                message = EmailTemplates.smallGroupInvitationMessage(new EmailTemplates.SmallGroupInvite(to, "Pat",
                        "Cycle 1", "Indiana School Roster", "Agree on how school nurses send and query student"
                                + " immunization records, and test it with two schools.",
                        "Tuesday, 12 January 2027", "Friday, 15 January 2027, 5:00 PM EST",
                        b + "/es/work-group/7?t=sample-token", true,
                        "We're starting the first cycle in January and would love your help.\n\nSabrina",
                        "Sabrina Sample", "sabrina@example.org", "15 December 2026"));
                source = LAYOUT;
            }
            case EmailReason.MEETING_CALENDAR_INVITE, EmailReason.MEETING_CALENDAR_CANCEL -> {
                boolean invite = EmailReason.MEETING_CALENDAR_INVITE.equals(reason);
                message = MeetingInviteService.message(sampleMeeting(), "Indiana School Roster", sampleUser(to),
                        invite, invite ? MeetingInviteRules.Reason.INVITED : MeetingInviteRules.Reason.CANT_ATTEND,
                        invite ? 0 : 1, "informatics-noreply@immregistries.org", b, java.time.Instant.now());
                source = "The calendar invite (text/calendar part plus invite.ics) from MeetingInviteService;"
                        + " sent to yourself, its ORGANIZER is the sample address, so replies go nowhere useful.";
            }
            case EmailReason.MEETING_CALENDAR_UPDATE -> {
                // The sample meeting moved a week later and an hour earlier.
                message = MeetingInviteService.message(sampleMeeting(), "Indiana School Roster", sampleUser(to),
                        true, MeetingInviteRules.Reason.INVITED, 1, "informatics-noreply@immregistries.org", b,
                        java.time.Instant.now(), new MeetingInviteService.Moved(
                                java.time.LocalDateTime.of(2027, 1, 5, 14, 0),
                                java.time.LocalDateTime.of(2027, 1, 5, 15, 0), "America/New_York"),
                        b + "/es/work-group/7#step-2");
                source = "The update for a meeting that moved (METHOD:REQUEST, the same UID, the next SEQUENCE)"
                        + " from MeetingInviteService, as a Small Group member gets it.";
            }
            case SAMPLE_MEETING_CANCELLED -> {
                message = MeetingInviteService.message(sampleMeeting(), "Indiana School Roster", sampleUser(to),
                        false, MeetingInviteRules.Reason.MEETING_CANCELLED, 2, "informatics-noreply@immregistries.org",
                        b, java.time.Instant.now());
                source = "The calendar cancellation (METHOD:CANCEL) sent when a meeting is cancelled, from"
                        + " MeetingInviteService (reason MEETING_CALENDAR_CANCEL).";
            }
            case EmailReason.PREFERENCES_LINK -> {
                message = EmailOptOutService.preferencesLinkMessage(to, manageUrl);
                source = LAYOUT;
            }
            case EmailReason.TOPIC_FOLLOWER_VERIFY_EMAIL -> message = wrapped(reason, to,
                    EmailTemplates.topicFollowerVerifyEmailSubject(),
                    EmailTemplates.topicFollowerVerifyEmailBody(topic, b + "/magic-link?token=sample-token"));
            case EmailReason.MEETING_ATTENDANCE_VERIFY_EMAIL -> message = wrapped(reason, to,
                    EmailTemplates.meetingAttendanceVerifyEmailSubject(),
                    EmailTemplates.meetingAttendanceVerifyEmailBody(meeting, b + "/magic-link?token=sample-token"));
            case EmailReason.PRESENTER_INVITATION -> message = wrapped(reason, to,
                    EmailTemplates.presenterInvitationSubject("Consent in school immunization data exchange"),
                    EmailTemplates.presenterInvitationBody("Pat", "Consent in school immunization data exchange",
                            topic, meeting, date, "Presenter", b + "/es/agenda?meetingId=42"));
            case EmailReason.MEETING_ATTENDANCE_OBSERVED_INVITE -> message = wrapped(reason, to,
                    EmailTemplates.meetingAttendanceObservedInviteSubject(meeting),
                    EmailTemplates.meetingAttendanceObservedInviteBody(meeting, b + "/es/attend?meetingId=42"));
            case EmailReason.MEETING_ATTENDANCE_REGISTRATION_INVITE -> message = wrapped(reason, to,
                    EmailTemplates.meetingAttendanceRegistrationInviteSubject(meeting),
                    EmailTemplates.meetingAttendanceRegistrationInviteBody(meeting, b + "/es/attend?meetingId=42"));
            case EmailReason.TOPIC_FOLLOWER_REGISTRATION_INVITE -> message = wrapped(reason, to,
                    EmailTemplates.topicFollowerRegistrationInviteSubject(),
                    EmailTemplates.topicFollowerRegistrationInviteBody(topic, b + "/home"));
            case EmailReason.REVIEW_INVITATION -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to,
                        "Will you review the Contextual Conditions Topic Reference? (Round 1, v0.3.0)",
                        "Hi Pat,\n\nLee Author asks you to review the Contextual Conditions Topic Reference on "
                                + "InteropHub (Round 1).\n\nA review round asks a few people to read one version "
                                + "of the guide by a date, comment where it needs work, and finish with an overall "
                                + "comment that goes to the round author, Lee Author.\n\nVersion: v0.3.0\n"
                                + "Please review by: Friday, 22 January 2027, 5:00 PM Eastern\n\n"
                                + "Read the guide:\n  " + guide + "\n\nTo comment, sign in to InteropHub with this "
                                + "email address. The guide sends you a sign-in link; there is no password.\n\n"
                                + "Please let Lee Author know:\n  I'll review:\n    " + reviews
                                + "&respond=accept\n  Not able to review this time:\n    " + reviews
                                + "&respond=not_this_round\n  Not interested in reviewing this topic:\n    "
                                + reviews + "&respond=opt_out_future\n\nCommenting on the guide also counts as "
                                + "saying yes.\n");
            }
            case EmailReason.REVIEW_ROUND_OPEN -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "Round 2 of the Contextual Conditions Topic Reference is open for review",
                        "Hi Pat,\n\nRound 2 of the Contextual Conditions Topic Reference is open for review on "
                                + "v0.4.0, until Friday, 5 February 2027, 5:00 PM Eastern.\n\nRead the guide:\n  "
                                + guide + "\n\nYour overall comment goes to Lee Author, the author for this round.\n"
                                + stepOuts(reviews));
            }
            case EmailReason.REVIEW_REMINDER -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "Reminder: review the Contextual Conditions Topic Reference by Friday, "
                        + "22 January", "Hi Pat,\n\nThis is a reminder that Round 1 of the Contextual Conditions "
                                + "Topic Reference (v0.3.0) closes on Friday, 22 January 2027, 5:00 PM Eastern.\n\n"
                                + "Your status: Reviewing, 3 comments.\n\nOpen the guide and choose Finish my review "
                                + "when you are done:\n  " + guide + "\n" + stepOuts(reviews));
            }
            case EmailReason.REVIEW_NEW_REQUIRED_QUESTION -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "Round 1 of the Contextual Conditions Topic Reference has 1 new required "
                        + "question", "Hi Pat,\n\nRound 1 of the Contextual Conditions Topic Reference has 1 new "
                                + "required question since you finished your review:\n\n  - Is the consent section "
                                + "right?\n    " + guide + "#q-7\n\nYour review counts as complete again once you "
                                + "answer it.\n" + stepOuts(reviews));
            }
            case EmailReason.MEETING_COMMUNICATION_CALL_FOR_TOPICS, EmailReason.MEETING_COMMUNICATION_PROPOSED_AGENDA,
                    EmailReason.MEETING_COMMUNICATION_FINAL_AGENDA, EmailReason.MEETING_COMMUNICATION_REMINDER,
                    EmailReason.MEETING_COMMUNICATION_CANCELLED, EmailReason.MEETING_COMMUNICATION_NOTES_AVAILABLE -> {
                source = WRAPPED_MEETING;
                message = EmailMessage.plainText(reason, to, meeting + ": " + meetingSubject(reason),
                        "Hello,\n\nThe " + meetingSubject(reason).toLowerCase() + " for the " + meeting + " on "
                                + date + " is ready.\n\nSee the agenda and join details:\n"
                                + b + "/es/agenda?meetingId=42\n\nThank you,\nSabrina, AIRA")
                        .optOut(EmailMessage.OptOut.all())
                        .footerReason(MeetingCommunicationSendService.footerReason(RecipientGroup.TOPIC_SUBSCRIBER))
                        .build();
            }
            case EmailReason.MEETING_REGISTRATION_SUPPORT_NOTIFY, EmailReason.MEETING_REGISTRATION_CHAMPION_NOTIFY ->
                message = wrapped(reason, to, meeting + " – New Registration: Pat Example",
                        "Pat Example (pat@example.org) has registered for " + meeting + " and needs a calendar invite.");
            case EmailReason.TOPIC_COMMENT_SUPPORT_NOTIFY, EmailReason.TOPIC_COMMENT_CHAMPION_NOTIFY,
                    EmailReason.TOPIC_COMMENT_ADMIN_NOTIFY -> message = wrapped(reason, to,
                            EmailTemplates.topicCommentNotifySubject(topic),
                            EmailTemplates.topicCommentNotifyBody("Pat Example", topic,
                                    "Could the next meeting cover how schools receive consent records?",
                                    b + "/es/topic/77"));
            case EmailReason.REVIEW_COMPLETE -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "Pat Example finished reviewing the Contextual Conditions Topic Reference",
                        "Hi Lee,\n\nPat Example finished reviewing Round 1 of the Contextual Conditions Topic "
                                + "Reference (v0.3.0), with 4 comments.\n\nOverall comment:\n  Clear and useful; "
                                + "the consent section needs an example.\n\nSee the round:\n  " + reviews + "\n");
            }
            case EmailReason.REVIEW_ROUND_SUMMARY -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "Round 1 of the Contextual Conditions Topic Reference has closed",
                        "Hi Lee,\n\nRound 1 of the Contextual Conditions Topic Reference (v0.3.0) closed on "
                                + "Friday, 22 January 2027.\n\n3 of 4 reviewers finished, with 11 comments.\n\n"
                                + "See the round:\n  " + reviews + "\n");
            }
            case EmailReason.TOPIC_FOLLOWER_ADDED -> message = wrapped(reason, to,
                    EmailTemplates.topicFollowerAddedSubject(topic),
                    EmailTemplates.topicFollowerAddedBody("Pat", topic, "Sabrina Example",
                            "You work on school immunization data exchange.", b + "/es/topic/77", manageUrl,
                            b + "/home", false));
            case EmailReason.TOPIC_SPACE_MEMBER_ADDED -> message = wrapped(reason, to,
                    EmailTemplates.topicSpaceMemberAddedSubject("Emerging Standards"),
                    EmailTemplates.topicSpaceMemberAddedBody("Pat", "Emerging Standards", "Sabrina Example",
                            b + "/es/topics?space=emerging-standards", b + "/home", false));
            case EmailReason.DAILY_DIGEST -> {
                source = WRAPPED_DIGEST;
                Map<String, List<String>> sections = new LinkedHashMap<>();
                sections.put("New Followers", List.of("  " + topic + ": Pat Example (Indiana Department of Health)\n"
                        + "  " + b + "/es/topic/77\n"));
                sections.put("New Comments", List.of("  " + topic + ": \"Could the next meeting cover consent?\"\n"
                        + "  " + b + "/es/topic/77\n"));
                message = wrapped(reason, to, EmailTemplates.dailyDigestSubject(),
                        EmailTemplates.dailyDigestBody(sections));
            }
            case EmailReason.REVIEW_DAILY_DIGEST -> {
                source = WRAPPED_REVIEW;
                message = wrapped(reason, to, "New review activity on the Contextual Conditions Topic Reference",
                        "Hi Lee,\n\nSince yesterday on Round 1 of the Contextual Conditions Topic Reference:\n\n"
                                + "  Pat Example commented on Consent:\n    \"This needs an example.\"\n\n"
                                + "See the round:\n  " + reviews + "\n");
            }
            case SAMPLE_CALENDAR_INVITE -> {
                source = "Preview only: the wave 2 calendar invite shape (text/calendar part plus invite.ics), "
                        + "for checking how mail clients show it. Send it to yourself; replies go nowhere useful.";
                message = EmailMessage.builder(reason, to, "Invitation: " + meeting + " (sample)")
                        .category(EmailCategory.CALENDAR)
                        .contextLine(topic)
                        .heading(meeting)
                        .paragraph("This is a sample calendar invite from the InteropHub email preview page.")
                        .detail("When", date)
                        .detail("Where", b + "/es/meeting?meetingId=42")
                        .primaryAction("Open the meeting page", b + "/es/meeting?meetingId=42")
                        .signature("InteropHub")
                        .footerReason("You got this sample because you sent it from the InteropHub email preview page.")
                        .calendarInvite("REQUEST", sampleIcs(to, b))
                        .build();
            }
            default -> {
                return Optional.empty();
            }
        }
        return Optional.of(new Sample(reason, categoryOf(reason), source, message));
    }

    private static org.airahub.interophub.model.EsMeeting sampleMeeting() {
        org.airahub.interophub.model.EsMeeting meeting = new org.airahub.interophub.model.EsMeeting();
        meeting.setEsMeetingId(42L);
        meeting.setMeetingName("Week 1 meeting");
        meeting.setScheduledStart(java.time.LocalDateTime.of(2027, 1, 12, 13, 0));
        meeting.setScheduledEnd(java.time.LocalDateTime.of(2027, 1, 12, 14, 0));
        meeting.setTimezoneId("America/New_York");
        return meeting;
    }

    private static org.airahub.interophub.model.User sampleUser(String to) {
        org.airahub.interophub.model.User user = new org.airahub.interophub.model.User();
        user.setEmail(to);
        user.setTimezoneId("America/New_York");
        return user;
    }

    private static EmailMessage wrapped(String reason, String to, String subject, String body) {
        return EmailMessage.plainText(reason, to, subject, body).build();
    }

    private static String stepOuts(String reviews) {
        return "\nNot able to review this time?\n  " + reviews + "&respond=not_this_round\n"
                + "Remove me from future review rounds for this topic:\n  " + reviews + "&respond=opt_out_future\n";
    }

    private static String meetingSubject(String reason) {
        return switch (reason) {
            case EmailReason.MEETING_COMMUNICATION_CALL_FOR_TOPICS -> "Call for topics";
            case EmailReason.MEETING_COMMUNICATION_PROPOSED_AGENDA -> "Proposed agenda";
            case EmailReason.MEETING_COMMUNICATION_FINAL_AGENDA -> "Final agenda";
            case EmailReason.MEETING_COMMUNICATION_REMINDER -> "Reminder";
            case EmailReason.MEETING_COMMUNICATION_CANCELLED -> "Cancellation notice";
            default -> "Notes available";
        };
    }

    private static String sampleIcs(String to, String baseUrl) {
        String crlf = "\r\n";
        return "BEGIN:VCALENDAR" + crlf
                + "PRODID:-//AIRA//InteropHub email preview//EN" + crlf
                + "VERSION:2.0" + crlf
                + "METHOD:REQUEST" + crlf
                + "BEGIN:VEVENT" + crlf
                + "UID:interophub-preview-sample@immregistries.org" + crlf
                + "SEQUENCE:0" + crlf
                + "DTSTAMP:20261214T180000Z" + crlf
                + "DTSTART:20270113T190000Z" + crlf
                + "DTEND:20270113T200000Z" + crlf
                + "SUMMARY:Emerging Standards Monthly Meeting (sample)" + crlf
                + "LOCATION:" + baseUrl + "/es/meeting?meetingId=42" + crlf
                + "DESCRIPTION:Sample invite from the InteropHub email preview page." + crlf
                + "ORGANIZER;CN=InteropHub:mailto:informatics-noreply@immregistries.org" + crlf
                + "ATTENDEE;ROLE=REQ-PARTICIPANT;PARTSTAT=NEEDS-ACTION;RSVP=TRUE:mailto:" + to + crlf
                + "STATUS:CONFIRMED" + crlf
                + "END:VEVENT" + crlf
                + "END:VCALENDAR" + crlf;
    }
}
