package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** The review round emails of rounds design Section 8, against the in-memory guide of GuideReviewRoundsTest. */
class EmailReviewNotifierTest {
    private static final String KEY = "contextual-conditions";

    record Sent(String reason, long to, String subject, String body) {
    }

    private final GuideReviewRoundsTest.World world = new GuideReviewRoundsTest.World();
    private final User author = world.user(1, true);
    private final User lee = world.user(2, false);
    private final User pat = world.user(3, false);
    private final List<Sent> sent = new ArrayList<>();
    private final EmailReviewNotifier emails = new EmailReviewNotifier(world, world.clock,
            (reason, user, subject, body) -> sent.add(new Sent(reason, user.getUserId(), subject, body)),
            () -> "https://hub.example/hub/");

    @Test
    void invitationsAndRoundOpenNoticesSayWhatAndWhenWithStepOutLinks() {
        long first = round(new JSONObject().put("confirmMode", "everyone").put("reviewers", reviewers(lee)));
        world.reviews.createQuestion(author, 5L, KEY, first, new JSONObject().put("anchor", "_document")
                .put("text", "Ready?").put("type", "yes_no").put("required", true), false);
        RoundRow round = world.rounds.get(first);
        round.focus = "Is the consent section right?";
        emails.roundOpened(round, world.reviews.queueFor(2).isEmpty() ? List.of() : members(first));

        Sent invite = only(EmailReason.REVIEW_INVITATION);
        assertEquals(2, invite.to());
        assertEquals("Will you review the Contextual Conditions Topic Reference? (Round 1, v0.3.0)", invite.subject());
        assertTrue(invite.body().startsWith("Hi Person,\n\nPerson 1 asks you to review"), invite.body());
        assertTrue(invite.body().contains("This round asks 1 question, and it is required."), invite.body());
        assertTrue(invite.body().contains("Is the consent section right?"));
        assertTrue(invite.body().contains("https://hub.example/hub/guide/open?doc=contextual-conditions&label=v0.3.0&lens=review"));
        assertTrue(invite.body().contains("on My reviews:\n  https://hub.example/hub/reviews?round=" + first + "\n"));
        assertTrue(invite.body().contains("https://hub.example/hub/reviews?round=" + first + "&respond=accept"));
        assertTrue(invite.body().contains("&respond=not_this_round"));
        assertTrue(invite.body().contains("&respond=opt_out_future"));
        assertTrue(invite.body().matches("(?s).*Please review by: \\w+day, \\d+ [A-Z][a-z]+ \\d{4}, .*"),
                "month spelled out: " + invite.body());

        sent.clear();
        world.clock.advance(Duration.ofMinutes(1));
        long second = round(new JSONObject());
        emails.roundOpened(world.rounds.get(second), members(second));
        Sent notice = only(EmailReason.REVIEW_ROUND_OPEN);
        assertEquals("Round 2 of the Contextual Conditions Topic Reference is open for review", notice.subject());
        assertTrue(notice.body().contains("Round 2 of the Contextual Conditions Topic Reference is open for review on"
                + " v0.3.0, until "), notice.body());
        assertTrue(notice.body().contains("Remove me from future review rounds for this topic:"));
    }

    @Test
    void remindersGoOnlyToUnfinishedReviewersAndNameTheirMissingQuestions() {
        long roundId = round(new JSONObject().put("reviewers", reviewers(lee, pat)));
        long question = world.reviews.createQuestion(author, 5L, KEY, roundId, new JSONObject().put("anchor", "consent")
                .put("text", "Per vaccine or per visit?").put("type", "yes_no").put("required", true), false)
                .body().getLong("questionId");
        world.reviews.summary(pat, 9L, KEY, roundId, new JSONObject().put("text", "Done."));
        world.reviews.answer(pat, KEY, roundId, question, new JSONObject().put("choices", new JSONArray().put("yes")));

        emails.reminderDue(world.rounds.get(roundId));
        Sent reminder = only(EmailReason.REVIEW_REMINDER);
        assertEquals(2, reminder.to(), "pat is complete");
        assertTrue(reminder.subject().startsWith("Reminder: review the Contextual Conditions Topic Reference by "));
        assertTrue(reminder.body().contains("Per vaccine or per visit?"));
        assertTrue(reminder.body().contains("&anchor=consent"));
    }

    @Test
    void reviewCompleteCarriesTheOverallCommentAndEveryAnswer() {
        long roundId = round(new JSONObject().put("reviewers", reviewers(lee)));
        long question = world.reviews.createQuestion(author, 5L, KEY, roundId, new JSONObject().put("anchor", "_document")
                .put("text", "Which option?").put("type", "choose_one")
                .put("options", new JSONArray().put("Option A").put("Option B")).put("required", false), false)
                .body().getLong("questionId");
        world.reviews.answer(lee, KEY, roundId, question, new JSONObject().put("choices", new JSONArray().put("b"))
                .put("note", "B reads better."));
        world.reviews.summary(lee, 9L, KEY, roundId, new JSONObject().put("text", "Reads well.\nOne gap in scope."));

        emails.reviewComplete(world.rounds.get(roundId), world.member(roundId, 2));
        Sent complete = only(EmailReason.REVIEW_COMPLETE);
        assertEquals(1, complete.to(), "to the round author only");
        assertEquals("Person 2 finished reviewing the Contextual Conditions Topic Reference (Round 1)",
                complete.subject());
        assertTrue(complete.body().contains("  Reads well.\n  One gap in scope."), complete.body());
        assertTrue(complete.body().contains("Which option?\n    Option B\n    Note: B reads better."), complete.body());
        assertTrue(complete.body().contains("/es/topic-guide-reviews/7?document=contextual-conditions"));
    }

    @Test
    void newRequiredQuestionNoticesAreBatchedToOneAnHour() {
        long roundId = round(new JSONObject().put("reviewers", reviewers(lee)));
        world.reviews.summary(lee, 9L, KEY, roundId, new JSONObject().put("text", "Done."));
        RoundRow round = world.rounds.get(roundId);

        QuestionRow first = ask(roundId, "First required?");
        emails.requiredQuestionAdded(round, first, List.of(world.member(roundId, 2)));
        Sent notice = only(EmailReason.REVIEW_NEW_REQUIRED_QUESTION);
        assertEquals("Round 1 of the Contextual Conditions Topic Reference has 1 new required question", notice.subject());

        sent.clear();
        QuestionRow second = ask(roundId, "Second required?");
        emails.requiredQuestionAdded(round, second, List.of(world.member(roundId, 2)));
        assertTrue(sent.isEmpty(), "within the hour: batched");
        assertTrue(world.member(roundId, 2).requiredNoticePending);
        emails.sweep();
        assertTrue(sent.isEmpty(), "still within the hour");

        world.clock.advance(Duration.ofMinutes(61));
        emails.sweep();
        Sent batched = only(EmailReason.REVIEW_NEW_REQUIRED_QUESTION);
        assertEquals("Round 1 of the Contextual Conditions Topic Reference has 2 new required questions",
                batched.subject());
        assertTrue(batched.body().contains("First required?") && batched.body().contains("Second required?"));
        assertFalse(world.member(roundId, 2).requiredNoticePending);
    }

    @Test
    void theDailyDigestGoesOnlyWhenThereIsSomethingNewAndTheSummaryTalliesQuestions() {
        long roundId = round(new JSONObject().put("reviewers", reviewers(lee, pat)));
        long question = world.reviews.createQuestion(author, 5L, KEY, roundId, new JSONObject().put("anchor", "_document")
                .put("text", "Ready?").put("type", "yes_no").put("required", false), false)
                .body().getLong("questionId");
        world.clock.advance(Duration.ofHours(25));
        emails.sweep();
        assertTrue(sent.isEmpty(), "nothing new: no digest");
        assertTrue(world.rounds.get(roundId).digestSentAt != null);

        world.comments.post(lee, 9L, KEY, new JSONObject().put("anchor", "secure-transport").put("blockIndex", 1)
                .put("text", "Say which certificates."));
        world.rows.get(world.rows.size() - 1).createdAt = java.time.LocalDateTime.now(world.clock); // comments use the real clock
        world.reviews.answer(pat, KEY, roundId, question, new JSONObject().put("choices", new JSONArray().put("no")));
        emails.sweep();
        assertTrue(sent.isEmpty(), "not a day since the last check");
        world.clock.advance(Duration.ofHours(25));
        emails.sweep();
        Sent digest = only(EmailReason.REVIEW_DAILY_DIGEST);
        assertEquals(1, digest.to());
        assertTrue(digest.body().contains("#secure-transport\n  - Person 2: Say which certificates."), digest.body());
        assertTrue(digest.body().contains("Ready?\n  - Person 3: No"), digest.body());

        sent.clear();
        emails.roundPastDue(world.rounds.get(roundId));
        Sent summary = only(EmailReason.REVIEW_ROUND_SUMMARY);
        assertTrue(summary.body().contains("Started (2): Person 2, Person 3"), summary.body());
        assertTrue(summary.body().contains("Ready?\n    Yes 0, No 1, not answered 1"), summary.body());
    }

    // ------------------------------------------------------------------

    private long round(JSONObject extra) {
        JSONObject body = new JSONObject().put("label", "v0.3.0").put("closesAt", world.iso(Duration.ofDays(7)));
        for (String key : extra.keySet()) {
            body.put(key, extra.get(key));
        }
        return world.reviews.createRound(author, 5L, KEY, body, false).body().getLong("roundId");
    }

    private QuestionRow ask(long roundId, String text) {
        long id = world.reviews.createQuestion(author, 5L, KEY, roundId, new JSONObject().put("anchor", "_document")
                .put("text", text).put("type", "yes_no").put("required", true), false).body().getLong("questionId");
        return world.questions.stream().filter(q -> q.id == id).findFirst().orElseThrow();
    }

    private List<MemberRow> members(long roundId) {
        return world.members.stream().filter(m -> m.roundId == roundId).toList();
    }

    private Sent only(String reason) {
        List<Sent> matching = sent.stream().filter(s -> s.reason().equals(reason)).toList();
        assertEquals(1, matching.size(), reason + " in " + sent);
        return matching.get(0);
    }

    private static JSONArray reviewers(User... users) {
        JSONArray array = new JSONArray();
        for (User user : users) {
            array.put(new JSONObject().put("userId", user.getUserId()));
        }
        return array;
    }
}
