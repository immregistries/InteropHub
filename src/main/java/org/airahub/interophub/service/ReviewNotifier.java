package org.airahub.interophub.service;

import java.util.List;
import java.util.logging.Logger;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundRow;

/**
 * The moments a review round sends email (rounds design Section 8). The emails
 * themselves are workstream 3; until then {@link #logging()} records each moment
 * in the server log and sends nothing. Called after the change is saved; a failure
 * here never undoes it.
 */
public interface ReviewNotifier {

    /** The round opened: invitations to members who must confirm, round-open notices to the rest. */
    void roundOpened(RoundRow round, List<MemberRow> members);

    /** Reviewers added to a round that is already open (rounds design 15.1). */
    void reviewersAdded(RoundRow round, List<MemberRow> added);

    /** The reminder time arrived. */
    void reminderDue(RoundRow round);

    /** The close time passed: the round summary to the round author. */
    void roundPastDue(RoundRow round);

    /** A reviewer became Complete: the "review complete" email to the round author. */
    void reviewComplete(RoundRow round, MemberRow member);

    /** A required question was added, or made required, and these reviewers are no longer Complete. */
    void requiredQuestionAdded(RoundRow round, QuestionRow question, List<MemberRow> reopened);

    /**
     * Each scheduler pass: batched "new required question" notices whose hour has
     * passed, and the round author's daily digest. Idempotent.
     */
    default void sweep() {
    }

    static ReviewNotifier logging() {
        return new ReviewNotifier() {
            private final Logger logger = Logger.getLogger(ReviewNotifier.class.getName());

            @Override
            public void roundOpened(RoundRow round, List<MemberRow> members) {
                logger.info("Review round " + round.id + " opened with " + members.size()
                        + " reviewers; round emails are not sent yet.");
            }

            @Override
            public void reviewersAdded(RoundRow round, List<MemberRow> added) {
                logger.info(added.size() + " reviewers added to open review round " + round.id
                        + "; round emails are not sent yet.");
            }

            @Override
            public void reminderDue(RoundRow round) {
                logger.info("Review round " + round.id + " reached its reminder time; round emails are not sent yet.");
            }

            @Override
            public void roundPastDue(RoundRow round) {
                logger.info("Review round " + round.id + " is past due; round emails are not sent yet.");
            }

            @Override
            public void reviewComplete(RoundRow round, MemberRow member) {
                logger.info("Reviewer " + member.userId + " completed review round " + round.id
                        + "; round emails are not sent yet.");
            }

            @Override
            public void requiredQuestionAdded(RoundRow round, QuestionRow question, List<MemberRow> reopened) {
                logger.info("Required question " + question.id + " in review round " + round.id + " reopened "
                        + reopened.size() + " reviews; round emails are not sent yet.");
            }
        };
    }
}
