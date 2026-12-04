package org.airahub.interophub.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.ReviewRows.AnswerRow;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundData;
import org.airahub.interophub.service.ReviewRows.RoundRow;

/**
 * The review round emails (docs/topic-reference-review-rounds-design.md Section 8):
 * invitation, round-open notice, reminder, new required question, review complete,
 * daily comment digest, and round summary. Plain text, in each recipient's time
 * zone with the month spelled out; every reviewer email carries the step-out
 * links. Sends go through {@link PersonInviteMailer}, which skips people who
 * unsubscribed from all InteropHub email and records each send. A failure here
 * never undoes the change that caused it.
 */
public class EmailReviewNotifier implements ReviewNotifier {
    private static final Logger LOGGER = Logger.getLogger(EmailReviewNotifier.class.getName());
    static final Duration REQUIRED_NOTICE_GAP = Duration.ofHours(1);
    static final Duration DIGEST_EVERY = Duration.ofDays(1);

    /** Sends one email; true when it was sent. */
    interface Mailer {
        boolean send(String reason, User recipient, String subject, String body);
    }

    private final GuideReviewService.Store store;
    private final Clock clock;
    private final Mailer mailer;
    private final Supplier<String> baseUrl;
    private final GuideReviewService reader;

    EmailReviewNotifier(GuideReviewService.Store store, Clock clock) {
        this(store, clock, new PersonInviteMailer()::send, () -> new PublicUrlService().resolveExternalBaseUrl());
    }

    EmailReviewNotifier(GuideReviewService.Store store, Clock clock, Mailer mailer, Supplier<String> baseUrl) {
        this.store = store;
        this.clock = clock;
        this.mailer = mailer;
        this.baseUrl = baseUrl;
        this.reader = new GuideReviewService(store, ReviewNotifier.logging(), clock, null);
    }

    // ------------------------------------------------------------------
    // The moments
    // ------------------------------------------------------------------

    @Override
    public void roundOpened(RoundRow round, List<MemberRow> members) {
        Context context = context(round);
        if (context == null) {
            return;
        }
        for (MemberRow member : members) {
            welcome(context, member);
        }
    }

    @Override
    public void reviewersAdded(RoundRow round, List<MemberRow> added) {
        roundOpened(round, added);
    }

    @Override
    public void reminderDue(RoundRow round) {
        Context context = context(round);
        if (context == null) {
            return;
        }
        for (ReviewStatus.Reviewer reviewer : context.statuses.values()) {
            if (!reviewer.open()) {
                continue;
            }
            User user = store.user(reviewer.member.userId);
            if (user == null) {
                continue;
            }
            ZoneId zone = ReviewTimes.zone(user);
            StringBuilder body = greeting(user);
            body.append("This is a reminder that Round ").append(round.number).append(" of the ")
                    .append(context.topic.name).append(" Topic Reference (").append(round.label)
                    .append(") closes on ").append(ReviewTimes.full(round.closesAt, zone)).append(".\n\n");
            body.append("Your status: ").append(ReviewTimes.statusLabel(reviewer.status, false));
            if (reviewer.commentCount > 0) {
                body.append(", ").append(ReviewTimes.count(reviewer.commentCount, "comment", "comments"));
            }
            body.append(".\n");
            List<QuestionRow> missing = questions(context, reviewer.missingRequired);
            if (!missing.isEmpty()) {
                body.append("\nRequired questions you have not answered yet:\n");
                for (QuestionRow question : missing) {
                    body.append("  - ").append(question.text).append("\n    ").append(questionLink(context, question))
                            .append("\n");
                }
            }
            focus(body, round);
            body.append("\nOpen the guide and choose Finish my review when you are done:\n  ")
                    .append(guideLink(context)).append("\n");
            if (!missing.isEmpty()) {
                myReviews(body, round);
            }
            stepOuts(body, round);
            mailer.send(EmailReason.REVIEW_REMINDER, user, "Reminder: review the " + context.topic.name
                    + " Topic Reference by " + ReviewTimes.day(round.closesAt, zone), body.toString());
        }
    }

    @Override
    public void roundPastDue(RoundRow round) {
        Context context = context(round);
        User author = context == null ? null : store.user(round.authorUserId);
        if (author == null) {
            return;
        }
        ZoneId zone = ReviewTimes.zone(author);
        StringBuilder body = greeting(author);
        body.append("Round ").append(round.number).append(" of the ").append(context.topic.name)
                .append(" Topic Reference (").append(round.label).append(") closed on ")
                .append(ReviewTimes.full(round.closesAt, zone)).append(". You are its round author.\n\n");
        Map<String, List<String>> groups = new LinkedHashMap<>();
        groups.put("Completed", new ArrayList<>());
        groups.put("Started", new ArrayList<>());
        groups.put("Did not start", new ArrayList<>());
        groups.put("Stepped out", new ArrayList<>());
        int comments = 0;
        for (ReviewStatus.Reviewer reviewer : context.statuses.values()) {
            comments += reviewer.commentCount;
            String name = context.name(reviewer.member.userId);
            switch (reviewer.status) {
                case ReviewStatus.COMPLETE -> groups.get("Completed").add(name);
                case ReviewStatus.STARTED -> groups.get("Started").add(name);
                case ReviewStatus.NOT_THIS_ROUND -> groups.get("Stepped out").add(name);
                default -> groups.get("Did not start").add(name);
            }
        }
        for (Map.Entry<String, List<String>> group : groups.entrySet()) {
            body.append(group.getKey()).append(" (").append(group.getValue().size()).append(")")
                    .append(group.getValue().isEmpty() ? "" : ": " + String.join(", ", group.getValue()))
                    .append("\n");
        }
        body.append("\n").append(ReviewTimes.count(comments, "comment", "comments")).append(" in the round, ")
                .append(ReviewTimes.count(openSummaries(context), "overall review", "overall reviews"))
                .append(" still open for your response.\n");
        List<QuestionRow> questions = liveQuestions(context);
        if (!questions.isEmpty()) {
            body.append("\nQuestions:\n");
            for (QuestionRow question : questions) {
                body.append("  - ").append(question.text)
                        .append(ReviewRows.Q_RESOLVED.equals(question.state) ? " (resolved)" : "").append("\n    ")
                        .append(tally(context, question)).append("\n");
            }
        }
        body.append("\nThe review is still welcome after the close; reviewers can finish late. See the round:\n  ")
                .append(roundsLink(context)).append("\n");
        mailer.send(EmailReason.REVIEW_ROUND_SUMMARY, author, "Round " + round.number + " of the " + context.topic.name
                + " Topic Reference has closed", body.toString());
    }

    @Override
    public void reviewComplete(RoundRow round, MemberRow member) {
        Context context = context(round);
        User author = context == null ? null : store.user(round.authorUserId);
        ReviewStatus.Reviewer reviewer = context == null ? null : context.statuses.get(member.userId);
        if (author == null || reviewer == null) {
            return;
        }
        ZoneId zone = ReviewTimes.zone(author);
        String name = context.name(member.userId);
        StringBuilder body = greeting(author);
        body.append(name).append(" finished reviewing Round ").append(round.number).append(" of the ")
                .append(context.topic.name).append(" Topic Reference (").append(round.label).append(")")
                .append(reviewer.completedAfterClose(round) ? ", after the round closed" : "").append(".\n\n");
        body.append(ReviewTimes.count(reviewer.commentCount, "comment", "comments")).append(" in the round.\n");
        if (reviewer.summary != null) {
            body.append("\nOverall comment:\n\n").append(indent(reviewer.summary.text)).append("\n");
            body.append("\nRespond to it in the guide (it needs a disposition like any comment):\n  ")
                    .append(commentLink(context, reviewer.summary.id)).append("\n");
        }
        List<QuestionRow> questions = liveQuestions(context);
        if (!questions.isEmpty()) {
            body.append("\nAnswers:\n");
            for (QuestionRow question : questions) {
                AnswerRow answer = answerOf(context, question, member.userId);
                body.append("  - ").append(question.text).append("\n    ")
                        .append(answer == null ? "(not answered)" : GuideReviewService.answerSummary(question, answer))
                        .append(answer == null || answer.note == null ? "" : "\n    Note: " + answer.note).append("\n");
            }
        }
        body.append("\nThe round's reviewers and answers:\n  ").append(roundsLink(context)).append("\n");
        body.append("\nSent ").append(ReviewTimes.full(now(), zone)).append(".\n");
        mailer.send(EmailReason.REVIEW_COMPLETE, author, name + " finished reviewing the " + context.topic.name
                + " Topic Reference (Round " + round.number + ")", body.toString());
    }

    @Override
    public void requiredQuestionAdded(RoundRow round, QuestionRow question, List<MemberRow> reopened) {
        Context context = context(round);
        if (context == null || reopened.isEmpty()) {
            return;
        }
        LocalDateTime now = now();
        Set<Long> users = new LinkedHashSet<>();
        reopened.forEach(m -> users.add(m.userId));
        List<MemberRow> changed = new ArrayList<>();
        for (MemberRow member : store.members(round.id)) {
            if (!users.contains(member.userId)) {
                continue;
            }
            if (member.requiredNoticeSentAt != null
                    && member.requiredNoticeSentAt.plus(REQUIRED_NOTICE_GAP).isAfter(now)) {
                if (!member.requiredNoticePending) {
                    member.requiredNoticePending = true;
                    member.updatedAt = now;
                    changed.add(member);
                }
                continue;
            }
            if (sendRequiredNotice(context, member)) {
                member.requiredNoticeSentAt = now;
            }
            member.requiredNoticePending = false;
            member.updatedAt = now;
            changed.add(member);
        }
        if (!changed.isEmpty()) {
            store.saveMembers(changed);
        }
    }

    @Override
    public void sweep() {
        LocalDateTime now = now();
        for (RoundRow round : store.roundsInStates(List.of(ReviewRows.OPEN, ReviewRows.PAST_DUE))) {
            try {
                sendPendingRequiredNotices(round, now);
                dailyDigest(round, now);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Review round emails failed for round " + round.id, ex);
            }
        }
    }

    // ------------------------------------------------------------------
    // Reviewer emails
    // ------------------------------------------------------------------

    /** The invitation (must confirm) or the round-open notice (carried forward). */
    private void welcome(Context context, MemberRow member) {
        User user = store.user(member.userId);
        if (user == null) {
            return;
        }
        RoundRow round = context.round;
        ZoneId zone = ReviewTimes.zone(user);
        String author = context.name(round.authorUserId);
        ReviewStatus.QuestionCounts counts = ReviewStatus.questionCounts(context.data.questions());
        String questions = ReviewTimes.questionSentence(counts.total(), counts.required());
        StringBuilder body = greeting(user);
        if (member.needsConfirmation) {
            body.append(author).append(" asks you to review the ").append(context.topic.name)
                    .append(" Topic Reference on InteropHub (Round ").append(round.number).append(").\n\n");
            body.append("A review round asks a few people to read one version of the guide by a date, comment where"
                    + " it needs work, and finish with an overall comment that goes to the round author, ")
                    .append(author).append(".\n\n");
            body.append("Version: ").append(round.label).append("\n");
            body.append("Please review by: ").append(ReviewTimes.full(round.closesAt, zone)).append("\n");
            focus(body, round);
            if (questions != null) {
                body.append("\n").append(questions).append("\n");
            }
            body.append("\nRead the guide:\n  ").append(guideLink(context)).append("\n");
            if (questions != null) {
                myReviews(body, round);
            }
            body.append("\nTo comment, sign in to InteropHub with this email address (").append(user.getEmail())
                    .append("). The guide sends you a sign-in link; there is no password.\n");
            if ("PRIVATE".equals(context.topic.visibility)) {
                body.append("\nThis topic is in a private topic space. As a reviewer you have access to that space.\n");
            }
            body.append("\nPlease let ").append(author).append(" know:\n");
            body.append("  I'll review:\n    ").append(respondLink(round, "accept")).append("\n");
            body.append("  Not able to review this time:\n    ").append(respondLink(round, "not_this_round"))
                    .append("\n");
            body.append("  Not interested in reviewing this topic:\n    ").append(respondLink(round, "opt_out_future"))
                    .append("\n");
            body.append("\nCommenting on the guide also counts as saying yes.\n");
            mailer.send(EmailReason.REVIEW_INVITATION, user, "Will you review the " + context.topic.name
                    + " Topic Reference? (Round " + round.number + ", " + round.label + ")", body.toString());
            return;
        }
        body.append("Round ").append(round.number).append(" of the ").append(context.topic.name)
                .append(" Topic Reference is open for review on ").append(round.label).append(", until ")
                .append(ReviewTimes.full(round.closesAt, zone)).append(".\n");
        focus(body, round);
        if (questions != null) {
            body.append("\n").append(questions).append("\n");
        }
        body.append("\nRead the guide:\n  ").append(guideLink(context)).append("\n");
        if (questions != null) {
            myReviews(body, round);
        }
        body.append("\nYour overall comment goes to ").append(author).append(", the author for this round.\n");
        stepOuts(body, round);
        mailer.send(EmailReason.REVIEW_ROUND_OPEN, user, "Round " + round.number + " of the " + context.topic.name
                + " Topic Reference is open for review", body.toString());
    }

    private boolean sendRequiredNotice(Context context, MemberRow member) {
        ReviewStatus.Reviewer reviewer = context.statuses.get(member.userId);
        User user = store.user(member.userId);
        if (reviewer == null || user == null || reviewer.missingRequired.isEmpty()
                || ReviewStatus.NOT_THIS_ROUND.equals(reviewer.status)) {
            return false;
        }
        RoundRow round = context.round;
        List<QuestionRow> missing = questions(context, reviewer.missingRequired);
        String count = ReviewTimes.count(missing.size(), "new required question", "new required questions");
        StringBuilder body = greeting(user);
        body.append("Round ").append(round.number).append(" of the ").append(context.topic.name)
                .append(" Topic Reference has ").append(count).append(" since you finished your review:\n\n");
        for (QuestionRow question : missing) {
            body.append("  - ").append(question.text).append("\n    ").append(questionLink(context, question))
                    .append("\n");
        }
        body.append("\nYour review counts as complete again once you answer ")
                .append(missing.size() == 1 ? "it" : "them").append(".\n");
        myReviews(body, round);
        stepOuts(body, round);
        return mailer.send(EmailReason.REVIEW_NEW_REQUIRED_QUESTION, user, "Round " + round.number + " of the "
                + context.topic.name + " Topic Reference has " + count, body.toString());
    }

    private void sendPendingRequiredNotices(RoundRow round, LocalDateTime now) {
        List<MemberRow> due = new ArrayList<>();
        for (MemberRow member : store.members(round.id)) {
            if (member.requiredNoticePending && (member.requiredNoticeSentAt == null
                    || !member.requiredNoticeSentAt.plus(REQUIRED_NOTICE_GAP).isAfter(now))) {
                due.add(member);
            }
        }
        if (due.isEmpty()) {
            return;
        }
        Context context = context(round);
        if (context == null) {
            return;
        }
        for (MemberRow member : due) {
            if (sendRequiredNotice(context, member)) {
                member.requiredNoticeSentAt = now;
            }
            member.requiredNoticePending = false;
            member.updatedAt = now;
        }
        store.saveMembers(due);
    }

    // ------------------------------------------------------------------
    // Round author emails
    // ------------------------------------------------------------------

    /** Once a day while the round is active, only when there is something new (rounds design 8). */
    private void dailyDigest(RoundRow round, LocalDateTime now) {
        LocalDateTime since = round.digestSentAt != null ? round.digestSentAt : round.openedAt;
        if (since == null || since.plus(DIGEST_EVERY).isAfter(now)) {
            return;
        }
        GuideReviewService.Activity activity = reader.activitySince(round, since);
        RoundRow stored = store.round(round.id);
        if (stored == null) {
            return;
        }
        stored.digestSentAt = now;
        store.saveRound(stored, List.of(), List.of(), List.of(), List.of(), null);
        if (activity.isEmpty()) {
            return;
        }
        Context context = context(round);
        User author = context == null ? null : store.user(round.authorUserId);
        if (author == null) {
            return;
        }
        ZoneId zone = ReviewTimes.zone(author);
        StringBuilder body = greeting(author);
        body.append("New in Round ").append(round.number).append(" of the ").append(context.topic.name)
                .append(" Topic Reference since ").append(ReviewTimes.full(since, zone)).append(":\n");
        if (!activity.comments().isEmpty()) {
            body.append("\nComments\n");
            String anchor = "\u0000";
            for (GuideReviewService.CommentLine comment : activity.comments()) {
                String place = comment.anchor() == null ? "Not placed"
                        : ReviewRows.DOCUMENT_ANCHOR.equals(comment.anchor()) ? "Whole document" : "#" + comment.anchor();
                if (!place.equals(anchor)) {
                    body.append("\n").append(place).append("\n");
                    anchor = place;
                }
                body.append("  - ").append(comment.author()).append(comment.reply() ? " (reply)" : "").append(": ")
                        .append(excerpt(comment.text())).append("\n    ")
                        .append(commentLink(context, comment.commentId())).append("\n");
            }
        }
        if (!activity.answers().isEmpty()) {
            body.append("\nAnswers\n");
            long question = -1;
            for (GuideReviewService.AnswerLine answer : activity.answers()) {
                if (answer.questionId() != question) {
                    body.append("\n").append(answer.questionText()).append("\n");
                    question = answer.questionId();
                }
                body.append("  - ").append(answer.author()).append(": ").append(excerpt(answer.answer()))
                        .append(answer.note() == null ? "" : " (Note: " + excerpt(answer.note()) + ")").append("\n");
            }
        }
        body.append("\nThe round's reviewers and questions:\n  ").append(roundsLink(context)).append("\n");
        mailer.send(EmailReason.REVIEW_DAILY_DIGEST, author, "New review activity on the " + context.topic.name
                + " Topic Reference (Round " + round.number + ")", body.toString());
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    /** Everything one email needs about a round, read once. */
    private final class Context {
        final RoundRow round;
        final DocumentRow document;
        final TopicRow topic;
        final RoundData data;
        final List<CommentRow> comments;
        final Map<Long, ReviewStatus.Reviewer> statuses;
        final Map<Long, Person> people;

        Context(RoundRow round, DocumentRow document, TopicRow topic, RoundData data, List<CommentRow> comments) {
            this.round = round;
            this.document = document;
            this.topic = topic;
            this.data = data;
            this.comments = comments;
            this.statuses = ReviewStatus.compute(data, comments);
            Set<Long> ids = new LinkedHashSet<>();
            ids.add(round.authorUserId);
            data.members().forEach(m -> ids.add(m.userId));
            this.people = store.people(ids);
        }

        String name(long userId) {
            Person person = people.get(userId);
            return person == null || person.displayName == null || person.displayName.isBlank()
                    ? "A reviewer" : person.displayName;
        }
    }

    private Context context(RoundRow round) {
        try {
            DocumentRow document = store.documentById(round.documentId);
            TopicRow topic = document == null ? null : store.topic(document.topicId);
            if (topic == null) {
                return null;
            }
            List<RoundRow> rounds = store.rounds(round.documentId);
            RoundData data = new RoundData(round, ReviewStatus.nextOpenedAt(round, rounds), store.members(round.id),
                    store.questions(round.id), store.answers(round.id));
            return new Context(round, document, topic, data, store.comments(round.documentId));
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not read review round " + round.id + " for its emails", ex);
            return null;
        }
    }

    private static List<QuestionRow> questions(Context context, List<Long> ids) {
        List<QuestionRow> found = new ArrayList<>();
        for (Long id : ids) {
            for (QuestionRow question : context.data.questions()) {
                if (question.id != null && question.id.equals(id)) {
                    found.add(question);
                }
            }
        }
        return found;
    }

    /** Open and resolved questions, in the order asked. */
    private static List<QuestionRow> liveQuestions(Context context) {
        List<QuestionRow> live = new ArrayList<>();
        for (QuestionRow question : context.data.questions()) {
            if (!ReviewRows.Q_WITHDRAWN.equals(question.state)) {
                live.add(question);
            }
        }
        live.sort(Comparator.comparing((QuestionRow q) -> q.createdAt).thenComparing(q -> q.id));
        return live;
    }

    private static AnswerRow answerOf(Context context, QuestionRow question, long userId) {
        for (AnswerRow answer : context.data.answers()) {
            if (answer.questionId == question.id && answer.userId == userId) {
                return answer;
            }
        }
        return null;
    }

    /** "Yes 4, No 1, not answered 2", or "3 text answers, not answered 2" (rounds design 8). */
    static String tally(QuestionRow question, List<AnswerRow> answers, int reviewers) {
        int answered = 0;
        Map<String, Integer> counts = new LinkedHashMap<>();
        if (!question.textType()) {
            if (ReviewRows.YES_NO.equals(question.type)) {
                counts.put("Yes", 0);
                counts.put("No", 0);
            } else {
                question.options.forEach(o -> counts.put(o.text(), 0));
                if (question.allowOther) {
                    counts.put("Other", 0);
                }
            }
        }
        Map<String, String> names = new LinkedHashMap<>();
        names.put("yes", "Yes");
        names.put("no", "No");
        names.put("other", "Other");
        question.options.forEach(o -> names.put(o.key(), o.text()));
        for (AnswerRow answer : answers) {
            if (answer.questionId != question.id) {
                continue;
            }
            answered++;
            for (String key : answer.choices) {
                counts.merge(names.getOrDefault(key, key), 1, Integer::sum);
            }
        }
        List<String> parts = new ArrayList<>();
        if (question.textType()) {
            parts.add(ReviewTimes.count(answered, "text answer", "text answers"));
        } else {
            counts.forEach((name, n) -> parts.add(name + " " + n));
        }
        parts.add("not answered " + Math.max(0, reviewers - answered));
        return String.join(", ", parts);
    }

    private static String tally(Context context, QuestionRow question) {
        int reviewers = 0;
        List<AnswerRow> answers = new ArrayList<>();
        for (ReviewStatus.Reviewer reviewer : context.statuses.values()) {
            if (!ReviewStatus.NOT_THIS_ROUND.equals(reviewer.status)) {
                reviewers++;
            }
        }
        for (AnswerRow answer : context.data.answers()) {
            if (context.statuses.containsKey(answer.userId)) {
                answers.add(answer);
            }
        }
        return tally(question, answers, reviewers);
    }

    private static int openSummaries(Context context) {
        int open = 0;
        for (CommentRow row : context.comments) {
            if (context.round.id.equals(row.reviewRoundId) && !row.deleted() && "OPEN".equals(row.state)) {
                open++;
            }
        }
        return open;
    }

    // ------------------------------------------------------------------
    // Text
    // ------------------------------------------------------------------

    private static StringBuilder greeting(User user) {
        String first = user.getFirstName() == null || user.getFirstName().isBlank() ? null : user.getFirstName().trim();
        return new StringBuilder("Hi ").append(first == null ? "there" : first).append(",\n\n");
    }

    private static void focus(StringBuilder body, RoundRow round) {
        if (round.focus != null && !round.focus.isBlank()) {
            body.append("\nFocus for this round:\n").append(indent(round.focus)).append("\n");
        }
    }

    /** "Every reviewer email carries the step-out links" (rounds design 8). */
    private void stepOuts(StringBuilder body, RoundRow round) {
        body.append("\nNot able to review this time?\n  ").append(respondLink(round, "not_this_round")).append("\n");
        body.append("Remove me from future review rounds for this topic:\n  ")
                .append(respondLink(round, "opt_out_future")).append("\n");
    }

    private static String indent(String text) {
        StringBuilder out = new StringBuilder();
        for (String line : text.split("\\r?\\n", -1)) {
            out.append("  ").append(line).append("\n");
        }
        return out.toString().stripTrailing();
    }

    private static String excerpt(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > 200 ? flat.substring(0, 197) + "..." : flat;
    }

    // ------------------------------------------------------------------
    // Links
    // ------------------------------------------------------------------

    private String base() {
        String base = baseUrl.get();
        if (base == null) {
            return "";
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private String guideLink(Context context) {
        return base() + "/guide/open?doc=" + enc(context.document.documentKey) + "&label=" + enc(context.round.label)
                + "&lens=review";
    }

    private String questionLink(Context context, QuestionRow question) {
        String link = guideLink(context);
        return ReviewRows.DOCUMENT_ANCHOR.equals(question.anchor) ? link : link + "&anchor=" + enc(question.anchor);
    }

    private String commentLink(Context context, long commentId) {
        return base() + "/guide/open?doc=" + enc(context.document.documentKey) + "&comment=" + commentId;
    }

    private String roundsLink(Context context) {
        return base() + "/es/topic-guide-reviews/" + context.topic.id + "?document=" + enc(context.document.documentKey);
    }

    /** My reviews, where guides built before templates v0.26.0 answer questions and finish (rounds design 11). */
    private String myReviewsLink(RoundRow round) {
        return base() + "/reviews?round=" + round.id;
    }

    /** "Questions and the overall comment can also be given on My reviews." */
    private void myReviews(StringBuilder body, RoundRow round) {
        body.append("\nYou can also answer the questions and leave your overall comment on My reviews:\n  ")
                .append(myReviewsLink(round)).append("\n");
    }

    /** My reviews, with the response to confirm there (a link in an email never changes anything by itself). */
    private String respondLink(RoundRow round, String response) {
        return base() + "/reviews?round=" + round.id + "&respond=" + response;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
    }
}
