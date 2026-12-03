package org.airahub.interophub.model;

import java.time.LocalDateTime;

/**
 * One item in a user's action queue (the welcome page queue and the red
 * "Action needed" header badge), from any producer: meeting-cadence actions
 * today, review rounds next (docs/topic-reference-review-rounds-design.md,
 * Section 7). An in-memory value object: each source derives its actions
 * fresh from authoritative state; only the personal {@code readAt} and
 * {@code snoozedUntil} come from storage ({@link UserActionState}, keyed by
 * {@code source} and {@code sourceKey}).
 */
public final class UserAction {

    private final String source;
    private final String sourceKey;
    private final String title;
    private final String context;
    private final String href;
    private final String linkLabel;
    private final LocalDateTime dueAt;
    private final boolean overdue;
    private final boolean actionableBeforeDue;
    private final LocalDateTime readAt;
    private final LocalDateTime snoozedUntil;

    /**
     * @param source              stable source name, e.g. {@code MEETING}; stored in {@link UserActionState}
     * @param sourceKey           stable key of this action within its source; stored in {@link UserActionState}
     * @param title               what to do, shown as the row title
     * @param context             what it is about (meeting name, topic and round), shown under the title
     * @param href                context-relative link to where the action is done
     * @param linkLabel           label of that link's button
     * @param dueAt               due time, for display
     * @param overdue             true once {@code dueAt} has arrived
     * @param actionableBeforeDue true when the action needs attention now even though it is not yet due
     *                            (a review counts from the moment its round opens); false for meeting
     *                            actions, which only need attention once due
     */
    public UserAction(String source, String sourceKey, String title, String context, String href, String linkLabel,
            LocalDateTime dueAt, boolean overdue, boolean actionableBeforeDue) {
        this(source, sourceKey, title, context, href, linkLabel, dueAt, overdue, actionableBeforeDue, null, null);
    }

    private UserAction(String source, String sourceKey, String title, String context, String href, String linkLabel,
            LocalDateTime dueAt, boolean overdue, boolean actionableBeforeDue, LocalDateTime readAt,
            LocalDateTime snoozedUntil) {
        this.source = source;
        this.sourceKey = sourceKey;
        this.title = title;
        this.context = context;
        this.href = href;
        this.linkLabel = linkLabel;
        this.dueAt = dueAt;
        this.overdue = overdue;
        this.actionableBeforeDue = actionableBeforeDue;
        this.readAt = readAt;
        this.snoozedUntil = snoozedUntil;
    }

    /** A copy carrying the user's stored read and snooze state. */
    public UserAction withPersonalState(LocalDateTime readAt, LocalDateTime snoozedUntil) {
        return new UserAction(source, sourceKey, title, context, href, linkLabel, dueAt, overdue,
                actionableBeforeDue, readAt, snoozedUntil);
    }

    public String getSource() {
        return source;
    }

    public String getSourceKey() {
        return sourceKey;
    }

    public String getTitle() {
        return title;
    }

    public String getContext() {
        return context;
    }

    public String getHref() {
        return href;
    }

    public String getLinkLabel() {
        return linkLabel;
    }

    public LocalDateTime getDueAt() {
        return dueAt;
    }

    public boolean isOverdue() {
        return overdue;
    }

    public boolean isActionableBeforeDue() {
        return actionableBeforeDue;
    }

    /** Overdue, or actionable before its due time: belongs in "Needs attention" and the badge unless snoozed. */
    public boolean needsAttention() {
        return overdue || actionableBeforeDue;
    }

    public LocalDateTime getReadAt() {
        return readAt;
    }

    public LocalDateTime getSnoozedUntil() {
        return snoozedUntil;
    }

    public boolean isSnoozed(LocalDateTime now) {
        return snoozedUntil != null && now != null && snoozedUntil.isAfter(now);
    }

    public boolean isUnread() {
        return readAt == null;
    }
}
