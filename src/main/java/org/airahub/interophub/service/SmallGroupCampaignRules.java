package org.airahub.interophub.service;

import java.time.Duration;
import java.time.LocalDateTime;
import org.airahub.interophub.model.EsSmallGroupInvitation;

/**
 * When a Small Group campaign sends, and who a reminder goes to (Small Group
 * design, Section 8.1; piece 5b). Pure rules, no database.
 */
public final class SmallGroupCampaignRules {

    /** A reminder skips anyone emailed (invited or reminded) less than this long ago. */
    public static final Duration QUIET = Duration.ofHours(24);
    /** A send time this little in the past still counts as now (the form took a while). */
    static final Duration GRACE = Duration.ofMinutes(10);

    private SmallGroupCampaignRules() {
    }

    /** The send time to store: {@code sendAt}, or now when it is blank. */
    public static LocalDateTime sendTime(LocalDateTime sendAt, LocalDateTime now) {
        if (sendAt == null) {
            return now;
        }
        if (sendAt.isBefore(now.minus(GRACE))) {
            throw new IllegalArgumentException("That send time has passed. Choose a later time, or send now.");
        }
        return sendAt.isBefore(now) ? now : sendAt;
    }

    /** Checks the one planned reminder against the send time; null means no reminder. */
    public static LocalDateTime reminderTime(LocalDateTime reminderAt, LocalDateTime sendAt) {
        if (reminderAt == null) {
            return null;
        }
        if (reminderAt.isBefore(sendAt.plus(QUIET))) {
            throw new IllegalArgumentException("Set the reminder at least a day after the invitation goes out.");
        }
        return reminderAt;
    }

    /**
     * Whether a reminder goes to this person now: they were emailed the
     * invitation, haven't answered, it didn't bounce, and nothing was emailed to
     * them in the last day.
     */
    public static boolean remindable(EsSmallGroupInvitation invitation, LocalDateTime now) {
        LocalDateTime quietSince = now.minus(QUIET);
        return invitation.getInvitedAt() != null && invitation.getAnswer() == null
                && invitation.getBouncedAt() == null && !invitation.getInvitedAt().isAfter(quietSince)
                && (invitation.getRemindedAt() == null || !invitation.getRemindedAt().isAfter(quietSince));
    }
}
