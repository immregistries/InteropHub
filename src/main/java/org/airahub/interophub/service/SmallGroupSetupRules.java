package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Getting ready" steps at the top of a Small Group page: what an organizer
 * does, in order, before and while recruiting, with why each step matters and
 * whether it's done. Pure rules, so the wording and order are tested.
 */
public final class SmallGroupSetupRules {

    /** DONE: finished. TODO: the next thing to do. WAITING: needs an earlier step first. */
    public enum State {
        DONE, TODO, WAITING
    }

    public enum Key {
        DETAILS, GUIDE, MEETINGS, PARTICIPATION, INVITE, KICKOFF, ANSWERS
    }

    /** {@code status}: a short line on where it stands; {@code blockedBy}: why it waits, when it does. */
    public record Step(Key key, int number, String title, String why, State state, String status,
            String blockedBy) {
    }

    /**
     * What the steps are worked out from. {@code meetings}: meetings in the
     * cycle (not cancelled); {@code meetingsWithoutJoin}: of those, how many
     * have no join link; {@code meetingsOutside}: how many have their invites
     * sent from outside InteropHub. {@code kickoffRound}: the round's number, or
     * null when there's none yet.
     */
    public record Facts(boolean seriesSet, boolean cycleDatesSet, boolean guideLinked, boolean guideGroupOnly,
            int meetings, int meetingsWithoutJoin, int meetingsOutside, boolean participationOpen,
            int campaignsSent, int invited, int answered, Integer kickoffRound, int kickoffReviewers) {
    }

    private SmallGroupSetupRules() {
    }

    public static List<Step> steps(Facts f) {
        List<Step> steps = new ArrayList<>();
        boolean details = f.seriesSet() && f.cycleDatesSet();
        steps.add(new Step(Key.DETAILS, 1, "Group details",
                "The topic, the meeting series and the cycle dates. The meetings, invitations and checklist due"
                        + " dates all come from these.",
                details ? State.DONE : State.TODO,
                details ? "Series and cycle dates set."
                        : !f.seriesSet() ? "Choose the meeting series." : "Set the cycle start and closeout dates.",
                null));

        boolean guide = f.guideLinked() && f.guideGroupOnly();
        steps.add(new Step(Key.GUIDE, 2, "Topic Reference",
                "The group's working document. Group members and Reviewers read it and comment on it, and the"
                        + " kickoff review round asks them to. Setting it to the work group only keeps it to them.",
                guide ? State.DONE : State.TODO,
                !f.guideLinked() ? "No Topic Reference linked yet."
                        : f.guideGroupOnly() ? "Linked; only this Small Group can read it."
                                : "Linked, but anyone who can see the topic can read it.",
                null));

        boolean meetingsReady = f.meetings() > 0 && f.meetingsWithoutJoin() == 0 && f.meetingsOutside() == 0;
        String meetingStatus;
        if (!details) {
            meetingStatus = null;
        } else if (f.meetings() == 0) {
            meetingStatus = "No meetings in the cycle yet.";
        } else {
            List<String> gaps = new ArrayList<>();
            if (f.meetingsWithoutJoin() > 0) {
                gaps.add(f.meetingsWithoutJoin() + " without a Zoom link");
            }
            if (f.meetingsOutside() > 0) {
                gaps.add(f.meetingsOutside() + " with invites sent from outside InteropHub");
            }
            meetingStatus = plural(f.meetings(), "meeting", "meetings") + " in the cycle"
                    + (gaps.isEmpty() ? ", each with a Zoom link and InteropHub invites." : ": " + String.join(", ", gaps)
                            + ".");
        }
        steps.add(new Step(Key.MEETINGS, 3, "Meetings and Zoom link",
                "Group members are asked which of these meetings they can attend. Those who ask for calendar invites"
                        + " get one, with the Zoom link, for each meeting they can attend. Set the Zoom link before people"
                        + " answer.",
                !details ? State.WAITING : meetingsReady ? State.DONE : State.TODO, meetingStatus,
                details ? null : "Set the group details first."));

        steps.add(new Step(Key.PARTICIPATION, 4, "Participation page",
                "Where people choose: join the Group, be a Reviewer, just follow, or decline. Until it's open only"
                        + " the people running the group can see it. The Group registration close date ends sign-ups"
                        + " for the Group; Reviewers can still sign up.",
                f.participationOpen() ? State.DONE : State.TODO,
                f.participationOpen() ? "Open." : "Not open yet.", null));

        steps.add(new Step(Key.INVITE, 5, "Invite people",
                "Emails each person their own link to the participation page, with a reminder later for those who"
                        + " haven't answered. They also see a banner and an Action needed item when they sign in.",
                f.campaignsSent() > 0 ? State.DONE : f.participationOpen() ? State.TODO : State.WAITING,
                f.campaignsSent() > 0 ? plural(f.invited(), "person", "people") + " invited." : null,
                f.participationOpen() ? null : "Open the participation page first."));

        steps.add(new Step(Key.KICKOFF, 6, "Kickoff review round",
                "The Group's first homework: everyone in the group reads the Topic Reference and comments on it"
                        + " before the first meeting. People who join later are added to it automatically.",
                f.kickoffRound() != null ? State.DONE : f.guideLinked() ? State.TODO : State.WAITING,
                f.kickoffRound() != null ? "Round " + f.kickoffRound() + ", "
                        + plural(f.kickoffReviewers(), "reviewer", "reviewers") + "."
                        : "No round yet. Set it up once people start joining; it stays open for late joiners.",
                f.guideLinked() ? null : "Link the Topic Reference first."));

        steps.add(new Step(Key.ANSWERS, 7, "Follow the answers",
                "Coverage shows who has answered, who is in the Group or reviewing, who can't make the meetings, and"
                        + " who still needs a nudge. It exports to a spreadsheet.",
                f.campaignsSent() > 0 && f.answered() >= f.invited() && f.invited() > 0 ? State.DONE
                        : f.campaignsSent() > 0 ? State.TODO : State.WAITING,
                f.campaignsSent() > 0 ? f.answered() + " of " + plural(f.invited(), "person", "people") + " answered."
                        : null,
                f.campaignsSent() > 0 ? null : "Invite people first."));
        return steps;
    }

    /** How many steps are done, for the panel's heading. */
    public static int done(List<Step> steps) {
        int done = 0;
        for (Step step : steps) {
            if (step.state() == State.DONE) {
                done++;
            }
        }
        return done;
    }

    static String plural(int count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }
}
