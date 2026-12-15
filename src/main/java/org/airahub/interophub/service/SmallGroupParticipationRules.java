package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation.Answer;
import org.airahub.interophub.model.EsSmallGroupParticipant.Level;

/**
 * What an answer on a Small Group's participation page does (Small Group design,
 * Sections 4.3, 5.4 and 8.3). Pure: the service applies the plan.
 */
public final class SmallGroupParticipationRules {

    /** The four choices of step 1, in the order the page shows them. */
    public static final List<Answer> CHOICES = List.of(Answer.GROUP, Answer.REVIEWER, Answer.FOLLOWING,
            Answer.DECLINED);

    /** The ways out the page also offers (Section 4.1): they end any participation, like Declined. */
    public static final List<Answer> EXITS = List.of(Answer.STOPPED_FOLLOWING, Answer.OPTED_OUT);

    public enum ParticipantChange {
        NONE,
        ADD,
        CHANGE_LEVEL,
        REMOVE
    }

    /**
     * {@code level} is the participant level to add or change to (null unless ADD or
     * CHANGE_LEVEL). {@code memberStatus} is the roster status to set, null to leave it.
     * {@code onRoster}: the person must be on the initiative roster (created if missing).
     * {@code followTopic}: follow the group topic (Following; participants follow it
     * through the participant rules). {@code refused}: the answer is not allowed, and
     * nothing changes.
     */
    public record Plan(ParticipantChange participant, Level level, EsInitiativeMember.MemberStatus memberStatus,
            boolean onRoster, boolean followTopic, boolean refused) {
    }

    private SmallGroupParticipationRules() {
    }

    /** The page takes answers once the organizer opens it, until the group is closed or cancelled. */
    public static boolean accepting(boolean participationOpen, EsSmallGroup.Status status) {
        return participationOpen && status != EsSmallGroup.Status.CLOSED && status != EsSmallGroup.Status.CANCELLED;
    }

    /** Group registration is closed from its close time on; no time means it never closes. */
    public static boolean groupClosed(LocalDateTime closesAt, LocalDateTime now) {
        return closesAt != null && now != null && !now.isBefore(closesAt);
    }

    /** An answer from a form: one of the four step 1 choices, or null when blank or unknown. */
    public static Answer parseChoice(String code) {
        return parse(code, CHOICES);
    }

    /** A step 1 choice or one of the ways out; null when blank or unknown. */
    public static Answer parseAnswer(String code) {
        Answer choice = parse(code, CHOICES);
        return choice != null ? choice : parse(code, EXITS);
    }

    private static Answer parse(String code, List<Answer> allowed) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (Answer choice : allowed) {
            if (choice.name().equalsIgnoreCase(code.trim())) {
                return choice;
            }
        }
        return null;
    }

    /**
     * The choices offered. After Group registration closes the Group choice goes away,
     * except for someone already in the Group, who can keep it.
     */
    public static List<Answer> offered(boolean groupClosed, Level currentLevel) {
        List<Answer> offered = new ArrayList<>();
        for (Answer choice : CHOICES) {
            if (choice == Answer.GROUP && groupClosed && currentLevel != Level.GROUP) {
                continue;
            }
            offered.add(choice);
        }
        return offered;
    }

    /**
     * {@code currentLevel}: the person's level as an active participant, or null.
     * {@code memberStatus}: their initiative roster status, or null when not on it.
     */
    public static Plan plan(Answer answer, Level currentLevel, EsInitiativeMember.MemberStatus memberStatus,
            boolean groupClosed) {
        if (answer == null) {
            throw new IllegalArgumentException("Choose what you'd like to do.");
        }
        return switch (answer) {
            case GROUP -> {
                if (groupClosed && currentLevel != Level.GROUP) {
                    yield new Plan(ParticipantChange.NONE, null, null, false, false, true);
                }
                yield join(Level.GROUP, currentLevel, memberStatus);
            }
            case REVIEWER -> join(Level.REVIEWER, currentLevel, memberStatus);
            case FOLLOWING -> new Plan(currentLevel == null ? ParticipantChange.NONE : ParticipantChange.REMOVE, null,
                    null, false, true, false);
            case DECLINED -> new Plan(currentLevel == null ? ParticipantChange.NONE : ParticipantChange.REMOVE, null,
                    declinedStatus(memberStatus), false, false, false);
            // Section 8.3: stopping following or opting out leaves the roster status as it is.
            case STOPPED_FOLLOWING, OPTED_OUT -> new Plan(
                    currentLevel == null ? ParticipantChange.NONE : ParticipantChange.REMOVE, null, null, false, false,
                    false);
            default -> throw new IllegalArgumentException("Choose what you'd like to do.");
        };
    }

    private static Plan join(Level level, Level currentLevel, EsInitiativeMember.MemberStatus memberStatus) {
        ParticipantChange change = currentLevel == null ? ParticipantChange.ADD
                : currentLevel == level ? ParticipantChange.NONE : ParticipantChange.CHANGE_LEVEL;
        EsInitiativeMember.MemberStatus status = memberStatus == EsInitiativeMember.MemberStatus.JOINED ? null
                : EsInitiativeMember.MemberStatus.JOINED;
        return new Plan(change, change == ParticipantChange.NONE ? null : level, status, true, false, false);
    }

    /** Declined is an active no: a prospect or invitee becomes Declined; anyone else keeps their status. */
    static EsInitiativeMember.MemberStatus declinedStatus(EsInitiativeMember.MemberStatus memberStatus) {
        return memberStatus == EsInitiativeMember.MemberStatus.PROSPECT
                || memberStatus == EsInitiativeMember.MemberStatus.INVITED
                        ? EsInitiativeMember.MemberStatus.DECLINED : null;
    }

    /** The answer a person's state shows when they have none stored (a participant staff added). */
    public static Answer current(Answer stored, Level currentLevel) {
        if (currentLevel == Level.GROUP) {
            return Answer.GROUP;
        }
        if (currentLevel == Level.REVIEWER) {
            return Answer.REVIEWER;
        }
        if (stored == Answer.GROUP || stored == Answer.REVIEWER) {
            // Staff removed them since: their answer no longer holds.
            return null;
        }
        return stored;
    }

    /** The initiative timeline line for an answer. */
    public static String timelineText(String name, Answer previous, Answer next) {
        String who = name == null || name.isBlank() ? "Someone" : name.trim();
        if (previous == null) {
            return who + " answered " + next.getLabel() + " on the participation page.";
        }
        return who + " changed their answer from " + previous.getLabel() + " to " + next.getLabel()
                + " on the participation page.";
    }

    /** What the page says after an answer is saved. */
    public static String notice(Answer answer) {
        return switch (answer) {
            case GROUP -> "You're in the work group. Thank you for committing your time.";
            case REVIEWER -> "You're a Reviewer for this work group. Thank you.";
            case FOLLOWING -> "You're following the work group's topic. Your answer stays open, and you can change it"
                    + " here at any time.";
            case DECLINED -> "Thanks for letting us know. You can change your answer here at any time.";
            case STOPPED_FOLLOWING -> "You no longer follow the work group's topic. You can still change your answer"
                    + " here.";
            case OPTED_OUT -> "You've opted out of all InteropHub emails you can turn off. You can still change your"
                    + " answer here.";
        };
    }

    /** "You're in the Group." and so on: where the person stands now. */
    public static String standing(Answer current) {
        if (current == null) {
            return "You haven't answered yet.";
        }
        return switch (current) {
            case GROUP -> "You're in the Group: you've committed to attend the meetings.";
            case REVIEWER -> "You're a Reviewer: you'll review what the group produces.";
            case FOLLOWING -> "You're following along. Your answer is still open.";
            case DECLINED -> "You said no thanks for this group.";
            case STOPPED_FOLLOWING -> "You stopped following this group's topic.";
            case OPTED_OUT -> "You opted out of InteropHub emails.";
        };
    }
}
