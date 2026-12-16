package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * In-memory shapes for review rounds and review questions
 * (docs/topic-reference-review-rounds-design.md Sections 3, 5 and 10), shared by
 * {@link GuideReviewService} and its stores.
 */
public final class ReviewRows {
    public static final String PLANNED = "PLANNED";
    public static final String OPEN = "OPEN";
    public static final String PAST_DUE = "PAST_DUE";
    public static final String SUPERSEDED = "SUPERSEDED";
    public static final String CANCELLED = "CANCELLED";

    public static final String NEW_ONLY = "NEW_ONLY";
    public static final String EVERYONE = "EVERYONE";

    public static final String Q_OPEN = "OPEN";
    public static final String Q_RESOLVED = "RESOLVED";
    public static final String Q_WITHDRAWN = "WITHDRAWN";

    public static final String YES_NO = "YES_NO";
    public static final String CHOOSE_ONE = "CHOOSE_ONE";
    public static final String CHOOSE_ANY = "CHOOSE_ANY";
    public static final String SHORT_TEXT = "SHORT_TEXT";
    public static final String LONG_TEXT = "LONG_TEXT";

    /** The reserved document-root anchor (contract 1.1). */
    public static final String DOCUMENT_ANCHOR = "_document";

    private ReviewRows() {
    }

    public static final class RoundRow {
        public Long id;
        public long documentId;
        public int number;
        public String label;
        public String state;
        public long authorUserId;
        public String focus;
        public LocalDateTime startsAt;
        public LocalDateTime remindAt;
        public LocalDateTime closesAt;
        public String confirmMode;
        public LocalDateTime openedAt;
        public LocalDateTime reminderSentAt;
        public LocalDateTime summarySentAt;
        /** The last daily digest check (rounds design 8). */
        public LocalDateTime digestSentAt;
        public LocalDateTime supersededAt;
        public LocalDateTime cancelledAt;
        public Long cancelledByUserId;
        public long createdByUserId;
        public LocalDateTime createdAt;
        public long updatedByUserId;
        public LocalDateTime updatedAt;

        /** OPEN or PAST_DUE: the guide's active round (contract 11.1). */
        public boolean active() {
            return OPEN.equals(state) || PAST_DUE.equals(state);
        }

        /** SUPERSEDED or CANCELLED: history that no longer changes. */
        public boolean finished() {
            return SUPERSEDED.equals(state) || CANCELLED.equals(state);
        }

        RoundRow copy() {
            RoundRow row = new RoundRow();
            row.id = id;
            row.documentId = documentId;
            row.number = number;
            row.label = label;
            row.state = state;
            row.authorUserId = authorUserId;
            row.focus = focus;
            row.startsAt = startsAt;
            row.remindAt = remindAt;
            row.closesAt = closesAt;
            row.confirmMode = confirmMode;
            row.openedAt = openedAt;
            row.reminderSentAt = reminderSentAt;
            row.summarySentAt = summarySentAt;
            row.digestSentAt = digestSentAt;
            row.supersededAt = supersededAt;
            row.cancelledAt = cancelledAt;
            row.cancelledByUserId = cancelledByUserId;
            row.createdByUserId = createdByUserId;
            row.createdAt = createdAt;
            row.updatedByUserId = updatedByUserId;
            row.updatedAt = updatedAt;
            return row;
        }
    }

    public static final class MemberRow {
        public Long id;
        public long roundId;
        public long userId;
        public long addedByUserId;
        public Long carriedFromMemberId;
        public boolean needsConfirmation;
        public LocalDateTime invitedAt;
        public LocalDateTime confirmedAt;
        public LocalDateTime declinedRoundAt;
        public LocalDateTime respondedAt;
        public LocalDateTime completedAt;
        /** The last "new required question" notice, and whether another waits for the hour to pass. */
        public LocalDateTime requiredNoticeSentAt;
        public boolean requiredNoticePending;
        public LocalDateTime createdAt;
        public LocalDateTime updatedAt;
    }

    public record Option(String key, String text) {
    }

    /** Small Group participation levels a round can draw on (Small Group design 6.2). */
    public static final String LEVEL_GROUP = "GROUP";
    public static final String LEVEL_REVIEWER = "REVIEWER";
    public static final String LEVEL_BOTH = "BOTH";

    /** A Small Group audience a round was given (es_guide_review_round_source). */
    public static final class SourceRow {
        public Long id;
        public long roundId;
        public long smallGroupId;
        public String level;
        public long addedByUserId;
        public LocalDateTime createdAt;

        public boolean matches(String participantLevel) {
            return LEVEL_BOTH.equals(level) || level.equals(participantLevel);
        }
    }

    /** An active participant of a Small Group: an account, or only an email on the initiative roster. */
    public record GroupPerson(Long userId, String email, String level) {
    }

    /** A Small Group the caller can draw reviewers from, with its active participants. */
    public record SmallGroupRow(long id, String name, String initiativeName, String status, List<GroupPerson> people) {
        public long count(String level) {
            return people.stream().filter(p -> LEVEL_BOTH.equals(level) || level.equals(p.level())).count();
        }
    }

    public static final class QuestionRow {
        public Long id;
        public long roundId;
        public String anchor;
        public Integer blockIndex;
        public String snippet;
        public String text;
        public String type;
        public List<Option> options = new ArrayList<>();
        public boolean allowOther;
        public boolean required;
        public String state = Q_OPEN;
        public LocalDateTime lockedAt;
        public String resolutionNote;
        public Long resolvedByUserId;
        public LocalDateTime resolvedAt;
        public Long withdrawnByUserId;
        public LocalDateTime withdrawnAt;
        public Long copiedFromQuestionId;
        public long createdByUserId;
        public LocalDateTime createdAt;
        public long updatedByUserId;
        public LocalDateTime updatedAt;

        public boolean open() {
            return Q_OPEN.equals(state);
        }

        public boolean locked() {
            return lockedAt != null;
        }

        public boolean choiceType() {
            return CHOOSE_ONE.equals(type) || CHOOSE_ANY.equals(type);
        }

        public boolean textType() {
            return SHORT_TEXT.equals(type) || LONG_TEXT.equals(type);
        }

        QuestionRow copy() {
            QuestionRow row = new QuestionRow();
            row.id = id;
            row.roundId = roundId;
            row.anchor = anchor;
            row.blockIndex = blockIndex;
            row.snippet = snippet;
            row.text = text;
            row.type = type;
            row.options = new ArrayList<>(options);
            row.allowOther = allowOther;
            row.required = required;
            row.state = state;
            row.lockedAt = lockedAt;
            row.resolutionNote = resolutionNote;
            row.resolvedByUserId = resolvedByUserId;
            row.resolvedAt = resolvedAt;
            row.withdrawnByUserId = withdrawnByUserId;
            row.withdrawnAt = withdrawnAt;
            row.copiedFromQuestionId = copiedFromQuestionId;
            row.createdByUserId = createdByUserId;
            row.createdAt = createdAt;
            row.updatedByUserId = updatedByUserId;
            row.updatedAt = updatedAt;
            return row;
        }
    }

    public static final class AnswerRow {
        public Long id;
        public long questionId;
        public long userId;
        /** Option keys, {@code yes}/{@code no}, or {@code other}; empty for the text types. */
        public List<String> choices = new ArrayList<>();
        public String otherText;
        public String text;
        public String note;
        public LocalDateTime createdAt;
        public LocalDateTime updatedAt;
    }

    /** A round and its rows, as one unit of work for the status rules. */
    public record RoundData(RoundRow round, LocalDateTime nextOpenedAt, List<MemberRow> members,
            List<QuestionRow> questions, List<AnswerRow> answers) {
    }
}
