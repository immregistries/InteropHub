package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.Objects;
import org.airahub.interophub.model.EsMeetingCalendarInvite;

/**
 * Whether one person should have InteropHub's calendar invite for one meeting,
 * and what to send to get there (Small Group design, Sections 5.3, 7.4 and
 * 7.5). The sender compares what should be with what was last sent, so a
 * missed run catches up and nothing is sent twice.
 */
public final class MeetingInviteRules {

    private MeetingInviteRules() {
    }

    /** Why a person does or doesn't get the invite; anything but INVITED takes a standing invite back. */
    public enum Reason {
        INVITED,
        /** A Small Group meeting they said they can't attend. */
        CANT_ATTEND,
        /** A Small Group meeting they haven't said they can attend. */
        NOT_ANSWERED,
        /** They asked InteropHub to stop emailing the invites. */
        WITHDRAWN,
        /** No longer in the Group, or no longer an approved registrant of the series. */
        NOT_INVITED,
        /** They opted out of all InteropHub email. */
        OPTED_OUT,
        /** The meeting's invites now come from outside InteropHub. */
        MANAGED_OUTSIDE,
        /** The meeting was cancelled (piece 10). */
        MEETING_CANCELLED
    }

    /** What to send. */
    public enum Action {
        NONE,
        REQUEST,
        /** A REQUEST with the next SEQUENCE because the meeting moved (Section 7.4). */
        UPDATE,
        CANCEL
    }

    /**
     * What is known about one person and one meeting that hasn't started and
     * isn't cancelled. {@code smallGroupMeeting}: the meeting is in the cycle of
     * a Small Group on its series, so the Group rules apply (Section 7.5);
     * otherwise approved registrants of the series are invited.
     * {@code canAttend} is null when they haven't answered.
     */
    public record Facts(boolean interopHubManaged, boolean requested, boolean optedOut, boolean smallGroupMeeting,
            boolean groupMember, Boolean canAttend, boolean approvedRegistrant) {
    }

    /**
     * As {@link #reason(Facts)}, for a meeting that may have been cancelled: a
     * cancelled meeting takes back every standing invite.
     */
    public static Reason reason(boolean meetingCancelled, Facts facts) {
        return meetingCancelled ? Reason.MEETING_CANCELLED : reason(facts);
    }

    public static Reason reason(Facts facts) {
        if (!facts.interopHubManaged()) {
            return Reason.MANAGED_OUTSIDE;
        }
        if (!facts.requested()) {
            return Reason.WITHDRAWN;
        }
        if (facts.optedOut()) {
            return Reason.OPTED_OUT;
        }
        if (facts.smallGroupMeeting()) {
            if (!facts.groupMember()) {
                return Reason.NOT_INVITED;
            }
            if (facts.canAttend() == null) {
                return Reason.NOT_ANSWERED;
            }
            return facts.canAttend() ? Reason.INVITED : Reason.CANT_ATTEND;
        }
        return facts.approvedRegistrant() ? Reason.INVITED : Reason.NOT_INVITED;
    }

    /**
     * What to send, given what was last sent ({@code existing}, null when
     * nothing was). A standing invite isn't sent again here; the overload
     * below sends an update when the meeting has moved. A refused address
     * ({@code FAILED}) waits until the person asks again.
     */
    public static Action action(Reason reason, EsMeetingCalendarInvite existing) {
        EsMeetingCalendarInvite.State state = existing == null ? null : existing.getState();
        if (reason == Reason.INVITED) {
            return state == null || state == EsMeetingCalendarInvite.State.CANCELLED ? Action.REQUEST : Action.NONE;
        }
        return state == EsMeetingCalendarInvite.State.SENT ? Action.CANCEL : Action.NONE;
    }

    /**
     * As {@link #action(Reason, EsMeetingCalendarInvite)}, and a standing
     * invite whose meeting has moved since it was sent (start, end or time
     * zone) gets an UPDATE (Section 7.4).
     */
    public static Action action(Reason reason, EsMeetingCalendarInvite existing, LocalDateTime start,
            LocalDateTime end, String timezoneId) {
        Action action = action(reason, existing);
        if (action == Action.NONE && reason == Reason.INVITED && existing != null
                && existing.getState() == EsMeetingCalendarInvite.State.SENT
                && moved(existing, start, end, timezoneId)) {
            return Action.UPDATE;
        }
        return action;
    }

    /**
     * As above, and a standing invite whose join link or details have changed
     * since it was sent also gets an UPDATE, so the link in people's calendars
     * stays right.
     */
    public static Action action(Reason reason, EsMeetingCalendarInvite existing, LocalDateTime start,
            LocalDateTime end, String timezoneId, String joinFingerprint) {
        Action action = action(reason, existing, start, end, timezoneId);
        if (action == Action.NONE && reason == Reason.INVITED && existing != null
                && existing.getState() == EsMeetingCalendarInvite.State.SENT
                && joinChanged(existing, joinFingerprint)) {
            return Action.UPDATE;
        }
        return action;
    }

    /**
     * Whether the join link or details differ from those in the last REQUEST.
     * Invites sent before this was recorded (no fingerprint) count as unchanged.
     */
    public static boolean joinChanged(EsMeetingCalendarInvite invite, String joinFingerprint) {
        return invite != null && invite.getLastJoinSent() != null
                && !invite.getLastJoinSent().equals(joinFingerprint);
    }

    /** A short fingerprint of a meeting's join link and details, to notice a change. */
    public static String joinFingerprint(String joinUrl, String joinDetails) {
        String text = (joinUrl == null ? "" : joinUrl.trim()) + "\n" + (joinDetails == null ? "" : joinDetails.strip());
        try {
            byte[] hash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Whether the meeting's times differ from those in the last REQUEST. */
    public static boolean moved(EsMeetingCalendarInvite invite, LocalDateTime start, LocalDateTime end,
            String timezoneId) {
        if (invite == null || invite.getLastStartSent() == null) {
            return false;
        }
        return !Objects.equals(invite.getLastStartSent(), start) || !Objects.equals(invite.getLastEndSent(), end)
                || !Objects.equals(invite.getLastTimezoneSent(), timezoneId);
    }

    /** SEQUENCE for the next send: 0 for the first, then one more each time. */
    public static int nextSequence(EsMeetingCalendarInvite existing) {
        return existing == null ? 0 : existing.getSequence() + 1;
    }

    private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter
            .ofPattern("d MMMM", java.util.Locale.ENGLISH);

    /**
     * What InteropHub has sent one person for one meeting, as they and staff see
     * it (Section 7.5): "Invite sent 4 January; updated 8 January". Null when
     * nothing was sent.
     */
    public static String status(EsMeetingCalendarInvite invite) {
        if (invite == null || invite.getState() == null || invite.getLastSentAt() == null) {
            return null;
        }
        String last = DAY.format(invite.getLastSentAt());
        return switch (invite.getState()) {
            case SENT -> invite.getSequence() == 0 || invite.getCreatedAt() == null
                    || invite.getCreatedAt().toLocalDate().equals(invite.getLastSentAt().toLocalDate())
                            ? "Invite sent " + last
                            : "Invite sent " + DAY.format(invite.getCreatedAt()) + "; updated " + last;
            case CANCELLED -> "Invite cancelled " + last + cancelledBecause(invite.getLastReason());
            case FAILED -> "Invite couldn't be delivered (" + last + ")";
        };
    }

    private static String cancelledBecause(String reason) {
        if (reason == null) {
            return "";
        }
        return switch (reason) {
            case "CANT_ATTEND" -> " (can't attend)";
            case "NOT_ANSWERED" -> " (not answered)";
            case "WITHDRAWN" -> " (asked to stop)";
            case "OPTED_OUT" -> " (opted out of email)";
            case "MANAGED_OUTSIDE" -> " (invites now sent outside InteropHub)";
            case "NOT_INVITED" -> " (no longer invited)";
            case "MEETING_CANCELLED" -> " (meeting cancelled)";
            default -> "";
        };
    }

    /**
     * A Group member's invites for the Small Group page and the Coverage page's
     * Next steps (Section 8.2). Null when InteropHub sends none of the group's
     * invites.
     */
    public static String groupLabel(boolean managed, boolean requested, int sent) {
        if (!managed) {
            return null;
        }
        if (sent > 0) {
            return sent + (sent == 1 ? " meeting invite sent" : " meeting invites sent");
        }
        return requested ? "Meeting invites requested" : "Meeting invites not requested";
    }
}
