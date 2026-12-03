package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.ReviewRows.AnswerRow;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundData;
import org.airahub.interophub.service.ReviewRows.RoundRow;

/**
 * Reviewer status for a round (contract 11.1), computed from the round's rows and
 * the guide's comments so it cannot drift. Pure: no storage, no clock.
 */
public final class ReviewStatus {
    public static final String COMPLETE = "COMPLETE";
    public static final String NOT_THIS_ROUND = "NOT_THIS_ROUND";
    public static final String INVITED = "INVITED";
    public static final String STARTED = "STARTED";
    public static final String NOT_STARTED = "NOT_STARTED";

    private ReviewStatus() {
    }

    /** One reviewer's place in a round. */
    public static final class Reviewer {
        public final MemberRow member;
        public String status;
        public int commentCount;
        public CommentRow summary;
        public int answered;
        public int requiredAnswered;
        public List<Long> missingRequired = new ArrayList<>();
        public boolean anyAnswer;
        public LocalDateTime lastActivityAt;

        Reviewer(MemberRow member) {
            this.member = member;
        }

        /** The reviewer still has something to do: Invited, Not started, or Started. */
        public boolean open() {
            return INVITED.equals(status) || NOT_STARTED.equals(status) || STARTED.equals(status);
        }

        public boolean completedAfterClose(RoundRow round) {
            return COMPLETE.equals(status) && member.completedAt != null && round.closesAt != null
                    && member.completedAt.isAfter(round.closesAt);
        }
    }

    /** Counts over the round's {@code OPEN} questions (contract 11.2 {@code questions}). */
    public record QuestionCounts(int total, int required, int resolved) {
    }

    public static QuestionCounts questionCounts(List<QuestionRow> questions) {
        int total = 0;
        int required = 0;
        int resolved = 0;
        for (QuestionRow question : questions) {
            if (question.open()) {
                total++;
                if (question.required) {
                    required++;
                }
            } else if (ReviewRows.Q_RESOLVED.equals(question.state)) {
                resolved++;
            }
        }
        return new QuestionCounts(total, required, resolved);
    }

    /** Every roster member's status, keyed by user id, in roster order. */
    public static Map<Long, Reviewer> compute(RoundData data, List<CommentRow> documentComments) {
        RoundRow round = data.round();
        Map<Long, Reviewer> reviewers = new LinkedHashMap<>();
        for (MemberRow member : data.members()) {
            reviewers.put(member.userId, new Reviewer(member));
        }
        for (CommentRow row : documentComments) {
            Reviewer reviewer = reviewers.get(row.userId);
            if (reviewer == null || row.deleted()) {
                continue;
            }
            if (row.reviewSummary()) {
                if (round.id != null && round.id.equals(row.reviewRoundId) && !row.withdrawn()) {
                    if (reviewer.summary == null || row.createdAt.isAfter(reviewer.summary.createdAt)) {
                        reviewer.summary = row;
                    }
                    reviewer.lastActivityAt = latest(reviewer.lastActivityAt,
                            row.editedAt != null ? row.editedAt : row.createdAt);
                }
                continue;
            }
            if (row.withdrawn() || !countsToward(round, data.nextOpenedAt(), row.createdAt)) {
                continue;
            }
            reviewer.commentCount++;
            reviewer.lastActivityAt = latest(reviewer.lastActivityAt, row.createdAt);
        }
        Map<Long, QuestionRow> questions = new HashMap<>();
        List<QuestionRow> openRequired = new ArrayList<>();
        for (QuestionRow question : data.questions()) {
            questions.put(question.id, question);
            if (question.open() && question.required) {
                openRequired.add(question);
            }
        }
        openRequired.sort(Comparator.comparing((QuestionRow q) -> q.createdAt).thenComparing(q -> q.id));
        Map<Long, Set<Long>> answeredBy = new HashMap<>();
        for (AnswerRow answer : data.answers()) {
            Reviewer reviewer = reviewers.get(answer.userId);
            QuestionRow question = questions.get(answer.questionId);
            if (reviewer == null || question == null) {
                continue;
            }
            reviewer.anyAnswer = true;
            reviewer.lastActivityAt = latest(reviewer.lastActivityAt, answer.updatedAt);
            if (question.open()) {
                reviewer.answered++;
                if (question.required) {
                    reviewer.requiredAnswered++;
                }
                answeredBy.computeIfAbsent(answer.userId, key -> new HashSet<>()).add(question.id);
            }
        }
        for (Reviewer reviewer : reviewers.values()) {
            Set<Long> mine = answeredBy.getOrDefault(reviewer.member.userId, Set.of());
            for (QuestionRow question : openRequired) {
                if (!mine.contains(question.id)) {
                    reviewer.missingRequired.add(question.id);
                }
            }
            MemberRow member = reviewer.member;
            reviewer.lastActivityAt = latest(reviewer.lastActivityAt, member.respondedAt);
            if (reviewer.summary != null && reviewer.missingRequired.isEmpty()) {
                reviewer.status = COMPLETE;
            } else if (member.declinedRoundAt != null) {
                reviewer.status = NOT_THIS_ROUND;
            } else if (member.needsConfirmation && member.confirmedAt == null && reviewer.commentCount == 0
                    && !reviewer.anyAnswer && reviewer.summary == null) {
                reviewer.status = INVITED;
            } else if (reviewer.commentCount > 0 || reviewer.summary != null || reviewer.anyAnswer) {
                reviewer.status = STARTED;
            } else {
                reviewer.status = NOT_STARTED;
            }
        }
        return reviewers;
    }

    /**
     * Rounds design 5.2: created at or after the round opened and before the next
     * round opened. A round that never opened counts nothing.
     */
    static boolean countsToward(RoundRow round, LocalDateTime nextOpenedAt, LocalDateTime createdAt) {
        if (round.openedAt == null || createdAt == null || createdAt.isBefore(round.openedAt)) {
            return false;
        }
        return nextOpenedAt == null || createdAt.isBefore(nextOpenedAt);
    }

    /** When the guide's next round opened, or null: the bound for counting comments. */
    static LocalDateTime nextOpenedAt(RoundRow round, List<RoundRow> guideRounds) {
        LocalDateTime next = null;
        for (RoundRow other : guideRounds) {
            if (other.number > round.number && other.openedAt != null
                    && (next == null || other.openedAt.isBefore(next))) {
                next = other.openedAt;
            }
        }
        return next;
    }

    private static LocalDateTime latest(LocalDateTime current, LocalDateTime candidate) {
        if (candidate == null) {
            return current;
        }
        return current == null || candidate.isAfter(current) ? candidate : current;
    }
}
