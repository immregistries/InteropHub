package org.airahub.interophub.service;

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
        MANAGED_OUTSIDE
    }

    /** What to send. */
    public enum Action {
        NONE,
        REQUEST,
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
     * nothing was). A standing invite isn't sent again here; reschedules are
     * piece 10. A refused address ({@code FAILED}) waits until the person asks
     * again.
     */
    public static Action action(Reason reason, EsMeetingCalendarInvite existing) {
        EsMeetingCalendarInvite.State state = existing == null ? null : existing.getState();
        if (reason == Reason.INVITED) {
            return state == null || state == EsMeetingCalendarInvite.State.CANCELLED ? Action.REQUEST : Action.NONE;
        }
        return state == EsMeetingCalendarInvite.State.SENT ? Action.CANCEL : Action.NONE;
    }

    /** SEQUENCE for the next send: 0 for the first, then one more each time. */
    public static int nextSequence(EsMeetingCalendarInvite existing) {
        return existing == null ? 0 : existing.getSequence() + 1;
    }
}
