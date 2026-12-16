package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.model.User;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.GuideRows.AuditRow;
import org.airahub.interophub.service.GuideRows.CommentRow;
import org.airahub.interophub.service.GuideRows.Disposition;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.FlagRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.RoundRef;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.ReviewRows.AnswerRow;
import org.airahub.interophub.service.ReviewRows.MemberRow;
import org.airahub.interophub.service.ReviewRows.QuestionRow;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

/** Review rounds and review questions: contract Sections 11 and 12, and the _document anchor. */
class GuideReviewRoundsTest {
    private static final String KEY = "contextual-conditions";
    private static final long TOPIC = 7;

    private final World world = new World();
    private final User author = world.user(1, true);
    private final User lee = world.user(2, false);
    private final User pat = world.user(3, false);
    private final User sam = world.user(4, false);

    @Test
    void aRoundOpensAndReviewersMoveFromInvitedToComplete() {
        JSONObject created = createRound(new JSONObject().put("confirmMode", "everyone")
                .put("reviewers", reviewers(lee, pat)));
        assertEquals("OPEN", created.getString("state"));
        long roundId = created.getLong("roundId");
        assertEquals(1, created.getInt("roundNumber"));
        assertEquals(2, created.getJSONObject("counts").getInt("invited"));
        assertEquals(1, world.notices.opened);

        JSONObject review = world.reviews.review(lee, KEY, null, null).getJSONObject("review");
        assertEquals("INVITED", review.getString("status"));
        assertEquals(roundId, review.getLong("roundId"));
        assertTrue(world.reviews.review(sam, KEY, null, null).isNull("review"), "not a reviewer: no round");

        world.comments.post(lee, 9L, KEY, comment("Please say which certificates."));
        review = world.reviews.review(lee, KEY, null, null).getJSONObject("review");
        assertEquals("STARTED", review.getString("status"), "commenting while invited accepts");
        assertEquals(1, review.getInt("commentCount"));
        assertTrue(world.followed.contains("2:7"), "accepting makes the reviewer a follower");

        GuideReviewService.SummaryResult summary = world.reviews.summary(lee, 9L, KEY, roundId,
                new JSONObject().put("text", "Reads well."));
        assertTrue(summary.created());
        JSONObject thread = summary.thread();
        assertEquals("_document", thread.getString("anchor"));
        assertTrue(thread.isNull("blockIndex"));
        assertTrue(thread.getBoolean("isReviewSummary"));
        assertEquals(roundId, thread.getLong("reviewRoundId"));
        assertEquals(1, thread.getInt("reviewRoundNumber"));
        assertTrue(thread.isNull("editableUntil"), "a summary has no edit window while its round is open");
        review = world.reviews.review(lee, KEY, null, null).getJSONObject("review");
        assertEquals("COMPLETE", review.getString("status"));
        assertEquals(summary.commentId(), review.getLong("summaryCommentId"));
        assertEquals(1, world.notices.completed, "the round author hears once");

        GuideReviewService.SummaryResult replaced = world.reviews.summary(lee, 9L, KEY, roundId,
                new JSONObject().put("text", "Reads well now."));
        assertFalse(replaced.created());
        assertEquals(summary.commentId(), replaced.commentId());
        assertEquals(1, world.notices.completed, "replacing sends nothing");

        JSONObject listed = world.reviews.rounds(author, KEY).getJSONArray("rounds").getJSONObject(0);
        assertEquals(1, listed.getJSONObject("counts").getInt("complete"));
        assertEquals(1, listed.getJSONObject("counts").getInt("invited"));
        assertEquals(1, listed.getJSONObject("counts").getInt("openSummaries"));

        world.comments.withdraw(lee, 9L, summary.commentId());
        review = world.reviews.review(lee, KEY, null, null).getJSONObject("review");
        assertEquals("STARTED", review.getString("status"), "a withdrawn summary does not complete a review");
        assertTrue(world.member(roundId, 2).completedAt == null);
    }

    @Test
    void stepOutsAndUndoAreRecordedAndCarriedForward() {
        long roundId = createRound(new JSONObject().put("reviewers", reviewers(lee, pat, sam))).getLong("roundId");
        JSONObject response = world.reviews.respond(pat, KEY, roundId, new JSONObject().put("response", "not_this_round"));
        assertEquals("NOT_THIS_ROUND", response.getJSONObject("review").getString("status"));
        world.reviews.respond(sam, KEY, roundId, new JSONObject().put("response", "opt_out_future"));
        assertTrue(world.reviews.review(sam, KEY, null, null).getJSONObject("review").getBoolean("optedOutOfFuture"));

        response = world.reviews.respond(pat, KEY, roundId, new JSONObject().put("response", "accept"));
        assertEquals("NOT_STARTED", response.getJSONObject("review").getString("status"), "accept undoes the step-out");
        world.reviews.respond(pat, KEY, roundId, new JSONObject().put("response", "not_this_round"));

        GuideApiException bad = assertThrows(GuideApiException.class,
                () -> world.reviews.respond(pat, KEY, roundId, new JSONObject().put("response", "maybe")));
        assertEquals("response", bad.getField());

        JSONObject second = createRound(new JSONObject());
        assertEquals("new_only", second.getString("confirmMode"), "previous round closed less than 90 days ago");
        JSONArray roster = second.getJSONArray("reviewers");
        assertEquals(1, roster.length(), "declined and opted-out reviewers are not carried forward");
        assertEquals(2, roster.getJSONObject(0).getJSONObject("user").getLong("userId"));
        assertTrue(roster.getJSONObject(0).getBoolean("carriedForward"));
        assertFalse(roster.getJSONObject(0).getBoolean("needsConfirmation"));
        assertEquals("SUPERSEDED", world.rounds.get(roundId).state, "the new round supersedes the old one");

        JSONObject withSam = createDryRun(new JSONObject().put("reviewers", reviewers(lee, sam)));
        assertTrue(withSam.getBoolean("dryRun"));
        boolean optedOutSignal = false;
        for (Object signal : withSam.getJSONArray("signals")) {
            JSONObject json = (JSONObject) signal;
            if (json.getLong("userId") == 4 && "opted_out_future".equals(json.getString("signal"))) {
                optedOutSignal = true;
            }
        }
        assertTrue(optedOutSignal, "the champion sees that Sam asked to be left out");
        assertEquals(2, world.rounds.size(), "a dry run saves nothing");
    }

    @Test
    void requiredQuestionsGateCompletionAndHideAnswersUntilAnswered() {
        long roundId = createRound(new JSONObject().put("reviewers", reviewers(lee, pat))).getLong("roundId");
        world.reviews.summary(lee, 9L, KEY, roundId, new JSONObject().put("text", "Fine."));
        assertEquals("COMPLETE", status(lee));

        GuideReviewService.RoundResult asked = world.reviews.createQuestion(author, 5L, KEY, roundId,
                new JSONObject().put("anchor", "consent").put("blockIndex", 2).put("text", "Per vaccine or per visit?")
                        .put("type", "choose_one").put("options", new JSONArray().put("Per vaccine").put("Per visit"))
                        .put("allowOther", true).put("required", true), false);
        assertEquals(201, asked.status());
        long questionId = asked.body().getLong("questionId");
        assertEquals(1, asked.body().getJSONArray("reopenedReviewers").length());
        assertEquals(1, world.notices.reopened);
        assertEquals("STARTED", status(lee), "a new required question reopens a complete review");
        JSONObject review = world.reviews.review(lee, KEY, null, null).getJSONObject("review");
        assertEquals(questionId, review.getJSONArray("missingRequiredQuestionIds").getLong(0));

        JSONObject before = question(world.reviews.questions(pat, KEY, roundId), questionId);
        assertFalse(before.getBoolean("answersVisible"));
        assertTrue(before.isNull("tally"));

        GuideApiException twoChoices = assertThrows(GuideApiException.class, () -> world.reviews.answer(lee, KEY,
                roundId, questionId, new JSONObject().put("choices", new JSONArray().put("a").put("b"))));
        assertEquals("choices", twoChoices.getField());
        GuideApiException noOtherText = assertThrows(GuideApiException.class, () -> world.reviews.answer(lee, KEY,
                roundId, questionId, new JSONObject().put("choices", new JSONArray().put("other"))));
        assertEquals("otherText", noOtherText.getField());

        JSONObject answered = world.reviews.answer(lee, KEY, roundId, questionId,
                new JSONObject().put("choices", new JSONArray().put("b")).put("note", "Clinics do it per visit."));
        assertTrue(answered.getBoolean("answersVisible"));
        assertTrue(answered.getBoolean("locked"));
        assertEquals("b", answered.getJSONObject("myAnswer").getJSONArray("choices").getString(0));
        assertTrue(answered.isNull("notAnsweredBy"), "reviewers never see who has not answered");
        assertEquals("COMPLETE", status(lee), "the last required answer completes the review");
        assertEquals(2, world.notices.completed);

        world.reviews.answer(pat, KEY, roundId, questionId,
                new JSONObject().put("choices", new JSONArray().put("other")).put("otherText", "Per dose"));
        JSONObject tally = question(world.reviews.questions(author, KEY, roundId), questionId).getJSONObject("tally");
        assertEquals(2, tally.getInt("answered"));
        assertEquals("[{\"count\":0,\"key\":\"a\"},{\"count\":1,\"key\":\"b\"},{\"count\":1,\"key\":\"other\"}]",
                sorted(tally.getJSONArray("choices")));

        GuideApiException locked = assertThrows(GuideApiException.class, () -> world.reviews.patchQuestion(author, 5L,
                KEY, roundId, questionId, new JSONObject().put("text", "Reworded?"), false));
        assertEquals("invalid_state", locked.getError());

        world.reviews.clearAnswer(pat, KEY, roundId, questionId);
        assertEquals(1, question(world.reviews.questions(author, KEY, roundId), questionId)
                .getJSONObject("tally").getInt("answered"));
        assertTrue(question(world.reviews.questions(author, KEY, roundId), questionId).getBoolean("locked"),
                "a cleared answer leaves the question locked");

        world.reviews.patchQuestion(author, 5L, KEY, roundId, questionId,
                new JSONObject().put("state", "RESOLVED").put("resolutionNote", "Decided: per visit."), false);
        GuideApiException resolved = assertThrows(GuideApiException.class, () -> world.reviews.answer(pat, KEY,
                roundId, questionId, new JSONObject().put("choices", new JSONArray().put("a"))));
        assertEquals("invalid_state", resolved.getError());
        assertEquals("COMPLETE", status(lee), "a resolved question no longer gates completion");
    }

    @Test
    void finishedRoundsOnlyAcceptResolutionsAndWithdrawnQuestionsAreHidden() {
        long first = createRound(new JSONObject().put("reviewers", reviewers(lee))).getLong("roundId");
        long kept = world.reviews.createQuestion(author, 5L, KEY, first, new JSONObject().put("anchor", "_document")
                .put("text", "Is this ready to publish?").put("type", "yes_no").put("required", true), false)
                .body().getLong("questionId");
        long dropped = world.reviews.createQuestion(author, 5L, KEY, first, new JSONObject().put("anchor", "scope")
                .put("text", "Anything missing?").put("type", "long_text").put("required", false), false)
                .body().getLong("questionId");
        world.reviews.patchQuestion(author, 5L, KEY, first, dropped, new JSONObject().put("state", "WITHDRAWN"), false);
        assertEquals(1, world.reviews.questions(lee, KEY, first).getJSONArray("questions").length(),
                "reviewers do not see withdrawn questions");
        assertEquals(2, world.reviews.questions(author, KEY, first).getJSONArray("questions").length());

        GuideApiException withdrawnCopy = assertThrows(GuideApiException.class, () -> createRound(new JSONObject()
                .put("copyQuestionIds", new JSONArray().put(dropped))));
        assertEquals("copyQuestionIds", withdrawnCopy.getField());
        JSONObject second = createRound(new JSONObject().put("copyQuestionIds", new JSONArray().put(kept)));
        assertEquals(1, second.getJSONObject("counts").getInt("questions"));
        assertEquals(1, second.getJSONObject("counts").getInt("requiredQuestions"));

        GuideApiException late = assertThrows(GuideApiException.class, () -> world.reviews.patchQuestion(author, 5L,
                KEY, first, kept, new JSONObject().put("required", false), false));
        assertEquals("invalid_state", late.getError());
        JSONObject resolved = world.reviews.patchQuestion(author, 5L, KEY, first, kept,
                new JSONObject().put("state", "RESOLVED").put("resolutionNote", "Published as v0.3.0."), false);
        assertEquals("RESOLVED", resolved.getString("state"), "the outcome can be recorded after supersession");
        GuideApiException noQuestions = assertThrows(GuideApiException.class, () -> world.reviews.createQuestion(
                author, 5L, KEY, first, new JSONObject().put("anchor", "scope").put("text", "Late?")
                        .put("type", "yes_no").put("required", false), false));
        assertEquals("invalid_state", noQuestions.getError());
    }

    @Test
    void roundSetupIsCheckedAndOnlyForTheTopicTeam() {
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> world.reviews.createRound(lee, 5L, KEY, roundBody(), false)).getError());
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> world.reviews.rounds(lee, KEY)).getError());
        assertEquals("label", assertThrows(GuideApiException.class, () -> world.reviews.createRound(author, 5L, KEY,
                roundBody().put("label", "v9.9.9"), false)).getField(), "a label with no upload or URL");
        assertEquals("closesAt", assertThrows(GuideApiException.class, () -> world.reviews.createRound(author, 5L, KEY,
                roundBody().put("closesAt", "2020-01-01T00:00:00Z"), false)).getField());
        assertEquals("roundAuthorUserId", assertThrows(GuideApiException.class, () -> world.reviews.createRound(author,
                5L, KEY, roundBody().put("roundAuthorUserId", 2), false)).getField());

        GuideRows.LabelRow closed = new GuideRows.LabelRow();
        closed.label = "v0.3.0";
        closed.commentMode = GuideLabels.CLOSED;
        world.facts.settings.put("v0.3.0", closed);
        assertEquals("invalid_state", assertThrows(GuideApiException.class,
                () -> world.reviews.createRound(author, 5L, KEY, roundBody(), false)).getError());
        world.facts.settings.clear();

        JSONObject planned = world.reviews.createRound(author, 5L, KEY, roundBody()
                .put("startsAt", world.iso(Duration.ofDays(1))).put("reviewers", reviewers(lee)), false).body();
        assertEquals("PLANNED", planned.getString("state"));
        assertEquals("invalid_state", assertThrows(GuideApiException.class,
                () -> world.reviews.createRound(author, 5L, KEY, roundBody(), false)).getError(),
                "one planned round at a time");
        assertTrue(world.reviews.review(lee, KEY, null, null).isNull("review"), "reviewers never see a planned round");
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> world.reviews.questions(lee, KEY, planned.getLong("roundId"))).getError());
        world.reviews.patchRound(author, 5L, KEY, planned.getLong("roundId"),
                new JSONObject().put("state", "cancelled"), false);

        JSONObject unknown = createDryRun(new JSONObject().put("reviewers",
                new JSONArray().put(new JSONObject().put("userId", 999))));
        assertEquals("unknown_user", unknown.getJSONArray("skipped").getJSONObject(0).getString("reason"));
    }

    @Test
    void aGroupOnlyGuideIsReviewedOnlyByItsReaders() {
        world.document.audience = GuideAudience.SMALL_GROUP;
        world.group.add(lee.getUserId());
        JSONObject planned = createDryRun(new JSONObject().put("reviewers", reviewers(lee, pat)));
        JSONArray skipped = planned.getJSONArray("skipped");
        assertEquals(1, skipped.length());
        assertEquals(pat.getUserId(), skipped.getJSONObject(0).getLong("userId"));
        assertEquals("not_in_group", skipped.getJSONObject(0).getString("reason"));
        assertEquals("forbidden", assertThrows(GuideApiException.class,
                () -> world.reviews.review(pat, KEY, null, null)).getError());
    }

    @Test
    void smallGroupParticipantsStartNotStartedAndTheRoundRemembersTheGroup() {
        world.optOuts.put(sam.getUserId(), LocalDateTime.now().minusDays(3));
        world.smallGroups.add(new ReviewRows.SmallGroupRow(12, "Indiana Cycle 1", "Indiana", "RECRUITING", List.of(
                new ReviewRows.GroupPerson(lee.getUserId(), lee.getEmail(), "GROUP"),
                new ReviewRows.GroupPerson(pat.getUserId(), pat.getEmail(), "REVIEWER"),
                new ReviewRows.GroupPerson(sam.getUserId(), sam.getEmail(), "GROUP"),
                new ReviewRows.GroupPerson(null, "new.member@example.org", "REVIEWER"))));
        JSONObject created = createRound(new JSONObject().put("confirmMode", "everyone")
                .put("reviewers", new JSONArray())
                .put("smallGroups", new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "both"))));
        long roundId = created.getLong("roundId");
        assertEquals(3, created.getJSONObject("counts").getInt("reviewers"), "Lee, Pat and the email-only member");
        assertEquals(3, created.getJSONObject("counts").getInt("notStarted"), "no will-you-review invitation");
        assertEquals(0, created.getJSONObject("counts").getInt("invited"));
        assertFalse(world.member(roundId, lee.getUserId()).needsConfirmation);
        assertTrue(world.member(roundId, lee.getUserId()).invitedAt == null);
        assertNotNull(world.accountByEmail("new.member@example.org"), "an email-only member gets an account");
        JSONArray skipped = created.getJSONArray("skipped");
        assertEquals(1, skipped.length());
        assertEquals(sam.getUserId(), skipped.getJSONObject(0).getLong("userId"));
        assertEquals("opted_out_future", skipped.getJSONObject(0).getString("reason"));
        assertEquals(1, world.sources.size());
        assertEquals("BOTH", world.sources.get(0).level);
        assertEquals(roundId, world.sources.get(0).roundId);
        JSONObject source = world.reviews.rounds(author, KEY).getJSONArray("rounds").getJSONObject(0)
                .getJSONArray("smallGroups").getJSONObject(0);
        assertEquals("Indiana Cycle 1", source.getString("name"));
        assertEquals("both", source.getString("level"));
        assertEquals("NOT_STARTED", status(lee));

        world.reviews.respond(lee, KEY, roundId, new JSONObject().put("response", "not_this_round"));
        assertEquals("NOT_THIS_ROUND", status(lee), "the ways out still work");
    }

    @Test
    void addingASmallGroupLevelToAnOpenRoundAddsOnlyThatLevel() {
        world.smallGroups.add(new ReviewRows.SmallGroupRow(12, "Indiana Cycle 1", "Indiana", "RECRUITING", List.of(
                new ReviewRows.GroupPerson(lee.getUserId(), lee.getEmail(), "GROUP"),
                new ReviewRows.GroupPerson(pat.getUserId(), pat.getEmail(), "REVIEWER"))));
        long roundId = createRound(new JSONObject().put("confirmMode", "everyone").put("reviewers", reviewers(sam)))
                .getLong("roundId");
        JSONObject body = new JSONObject().put("addSmallGroups",
                new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "reviewers")));
        JSONObject patched = world.reviews.patchRound(author, 5L, KEY, roundId, body, false);
        assertEquals(1, patched.getInt("addedCount"));
        assertFalse(world.member(roundId, pat.getUserId()).needsConfirmation);
        assertTrue(world.members(roundId).stream().noneMatch(m -> m.userId == lee.getUserId()));
        assertTrue(world.member(roundId, sam.getUserId()).needsConfirmation, "a hand-picked reviewer still confirms");
        assertEquals(1, world.notices.added);

        JSONObject again = world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject(body.toString()), false);
        assertEquals(0, again.getInt("addedCount"));
        assertEquals(1, world.sources.size(), "an audience is recorded once");
        world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject().put("addSmallGroups",
                new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "both"))), false);
        assertEquals(2, world.sources.size(), "Both is wider than Reviewers");
        assertTrue(world.member(roundId, lee.getUserId()) != null);
        world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject().put("addSmallGroups",
                new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "group"))), false);
        assertEquals(2, world.sources.size(), "Group is already covered by Both");

        GuideApiException hidden = assertThrows(GuideApiException.class, () -> world.reviews.patchRound(author, 5L,
                KEY, roundId, new JSONObject().put("addSmallGroups",
                        new JSONArray().put(new JSONObject().put("smallGroupId", 99).put("level", "group"))), false));
        assertEquals("addSmallGroups", hidden.getField());
        GuideApiException level = assertThrows(GuideApiException.class, () -> world.reviews.patchRound(author, 5L,
                KEY, roundId, new JSONObject().put("addSmallGroups",
                        new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "some"))), false));
        assertEquals("addSmallGroups", level.getField());
    }

    @Test
    void peopleWhoJoinTheGroupLaterAreAddedToItsOpenRounds() {
        List<ReviewRows.GroupPerson> people = new ArrayList<>();
        people.add(new ReviewRows.GroupPerson(lee.getUserId(), lee.getEmail(), "GROUP"));
        world.smallGroups.add(new ReviewRows.SmallGroupRow(12, "Indiana Cycle 1", "Indiana", "RECRUITING", people));
        long roundId = createRound(new JSONObject().put("confirmMode", "everyone").put("reviewers", new JSONArray())
                .put("smallGroups", new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "group"))))
                .getLong("roundId");

        people.add(new ReviewRows.GroupPerson(pat.getUserId(), pat.getEmail(), "REVIEWER"));
        assertTrue(world.reviews.participantJoined(pat, 12, pat.getUserId(), pat.getEmail(), "REVIEWER").isEmpty(),
                "the round drew on Group only");

        people.add(new ReviewRows.GroupPerson(null, "late.joiner@example.org", "GROUP"));
        List<GuideReviewService.JoinedRound> joined = world.reviews.participantJoined(author, 12, null,
                "late.joiner@example.org", "GROUP");
        assertEquals(1, joined.size());
        assertEquals(1, joined.get(0).roundNumber());
        long lateId = world.accountByEmail("late.joiner@example.org").getUserId();
        assertFalse(world.member(roundId, lateId).needsConfirmation, "joins Not started");
        assertEquals(1, world.notices.added, "and gets the round-open notice");
        assertTrue(world.reviews.participantJoined(author, 12, lateId, null, "GROUP").isEmpty(), "added once");

        world.optOuts.put(sam.getUserId(), LocalDateTime.now().minusDays(1));
        people.add(new ReviewRows.GroupPerson(sam.getUserId(), sam.getEmail(), "GROUP"));
        assertTrue(world.reviews.participantJoined(sam, 12, sam.getUserId(), null, "GROUP").isEmpty());
        List<GuideReviewService.GroupGap> gaps = world.reviews.groupGaps(author, KEY, roundId);
        assertEquals(1, gaps.size());
        assertEquals(sam.getUserId(), gaps.get(0).userId());
        assertEquals("opted_out_future", gaps.get(0).reason());

        world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject().put("removeReviewers",
                new JSONArray().put(lee.getUserId())), false);
        assertEquals(1, world.reviews.groupGaps(author, KEY, roundId).size(), "a hand removal is not a gap");

        world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject().put("state", "CANCELLED"), false);
        people.add(new ReviewRows.GroupPerson(null, "too.late@example.org", "GROUP"));
        assertTrue(world.reviews.participantJoined(author, 12, null, "too.late@example.org", "GROUP").isEmpty(),
                "a cancelled round takes nobody new");
    }

    @Test
    void groupMembersWhoNeedSpaceAccessAreListedAndComeInNotStartedOnceGranted() {
        world.topic.visibility = "PRIVATE";
        world.outsideSpace.add(pat.getUserId());
        world.smallGroups.add(new ReviewRows.SmallGroupRow(12, "Indiana Cycle 1", "Indiana", "RECRUITING", List.of(
                new ReviewRows.GroupPerson(lee.getUserId(), lee.getEmail(), "GROUP"),
                new ReviewRows.GroupPerson(pat.getUserId(), pat.getEmail(), "REVIEWER"))));
        JSONObject created = createRound(new JSONObject().put("confirmMode", "everyone")
                .put("reviewers", new JSONArray())
                .put("smallGroups", new JSONArray().put(new JSONObject().put("smallGroupId", 12).put("level", "both"))));
        long roundId = created.getLong("roundId");
        assertEquals("not_space_member", created.getJSONArray("skipped").getJSONObject(0).getString("reason"));
        List<GuideReviewService.GroupGap> gaps = world.reviews.groupGaps(author, KEY, roundId);
        assertEquals(1, gaps.size());
        assertEquals("not_space_member", gaps.get(0).reason());
        assertTrue(world.reviews.canGrantSpaceAccess(author, KEY));

        JSONObject added = world.reviews.patchRound(author, 5L, KEY, roundId, new JSONObject()
                .put("grantSpaceAccess", true)
                .put("addReviewers", new JSONArray().put(new JSONObject().put("userId", pat.getUserId()))), false);
        assertEquals(1, added.getInt("addedCount"));
        assertFalse(world.member(roundId, pat.getUserId()).needsConfirmation,
                "a member of the round's group is already a yes, even added by hand");
        world.outsideSpace.clear();
        assertTrue(world.reviews.groupGaps(author, KEY, roundId).isEmpty());
    }

    @Test
    void theSchedulerOpensRemindsAndMovesRoundsPastDue() {
        long roundId = world.reviews.createRound(author, 5L, KEY, roundBody()
                .put("startsAt", world.iso(Duration.ofHours(1)))
                .put("remindAt", world.iso(Duration.ofDays(2)))
                .put("closesAt", world.iso(Duration.ofDays(3)))
                .put("reviewers", reviewers(lee)), false).body().getLong("roundId");
        world.reviews.runDue();
        assertEquals("PLANNED", world.rounds.get(roundId).state);

        world.clock.advance(Duration.ofHours(2));
        world.reviews.runDue();
        assertEquals("OPEN", world.rounds.get(roundId).state);
        assertNotNull(world.rounds.get(roundId).openedAt);
        assertEquals(1, world.notices.opened);

        world.clock.advance(Duration.ofDays(2));
        world.reviews.runDue();
        assertNotNull(world.rounds.get(roundId).reminderSentAt);
        assertEquals(1, world.notices.reminded);
        world.reviews.runDue();
        assertEquals(1, world.notices.reminded, "the reminder goes once");

        world.clock.advance(Duration.ofDays(1));
        world.reviews.runDue();
        assertEquals("PAST_DUE", world.rounds.get(roundId).state);
        assertEquals(1, world.notices.pastDue);

        JSONObject extended = world.reviews.patchRound(author, 5L, KEY, roundId,
                new JSONObject().put("closesAt", world.iso(Duration.ofDays(2))), false);
        assertEquals("OPEN", extended.getString("state"), "a later close time reopens a past-due round");
        JSONObject cancelled = world.reviews.patchRound(author, 5L, KEY, roundId,
                new JSONObject().put("state", "cancelled"), false);
        assertEquals("CANCELLED", cancelled.getString("state"));
        assertEquals("invalid_state", assertThrows(GuideApiException.class, () -> world.reviews.patchRound(author, 5L,
                KEY, roundId, new JSONObject().put("focus", "late"), false)).getError());
    }

    @Test
    void wholeDocumentCommentsAndSummaryRules() {
        JSONObject whole = world.comments.post(lee, 9L, KEY, new JSONObject().put("anchor", "_document")
                .put("text", "Overall this is clear.")).thread();
        assertEquals("_document", whole.getString("anchor"));
        assertFalse(whole.getBoolean("isReviewSummary"), "an ordinary whole-document comment is not a summary");
        assertEquals("blockIndex", assertThrows(GuideApiException.class, () -> world.comments.post(lee, 9L, KEY,
                new JSONObject().put("anchor", "_document").put("blockIndex", 0).put("text", "no"))).getField());
        assertEquals("anchor", assertThrows(GuideApiException.class, () -> world.comments.post(lee, 9L, KEY,
                new JSONObject().put("anchor", "_other").put("blockIndex", 0).put("text", "no"))).getField());
        assertEquals("anchor", assertThrows(GuideApiException.class, () -> world.comments.flag(author, KEY,
                new JSONObject().put("anchor", "_document").put("note", "Please review"))).getField());

        long roundId = createRound(new JSONObject().put("reviewers", reviewers(lee))).getLong("roundId");
        long summaryId = world.reviews.summary(lee, 9L, KEY, roundId, new JSONObject().put("text", "Good."))
                .commentId();
        assertEquals("anchor", assertThrows(GuideApiException.class, () -> world.comments.patch(author, 5L, summaryId,
                new JSONObject().put("anchor", "scope").put("blockIndex", 0))).getField());
        world.comment(summaryId).createdAt = LocalDateTime.now().minusDays(20);
        JSONObject edited = world.comments.patch(lee, 9L, summaryId, new JSONObject().put("text", "Good, with notes."));
        assertEquals("Good, with notes.", edited.getString("text"), "no 14-day window while the round is open");
        assertTrue(edited.getJSONObject("permissions").getBoolean("canEdit"));

        createRound(new JSONObject());
        assertEquals("edit_window_closed", assertThrows(GuideApiException.class, () -> world.comments.patch(lee, 9L,
                summaryId, new JSONObject().put("text", "Too late."))).getError(),
                "once superseded, the normal window applies again");
        assertEquals("invalid_state", assertThrows(GuideApiException.class, () -> world.reviews.summary(lee, 9L, KEY,
                roundId, new JSONObject().put("text", "Late."))).getError());

        JSONObject document = world.comments.document(lee, KEY);
        assertEquals("[\"document-anchor\",\"review-rounds\",\"review-questions\"]",
                document.getJSONArray("features").toString());
    }

    @Test
    void reviewAndAuthorActionsReachTheQueue() {
        long roundId = createRound(new JSONObject().put("reviewers", reviewers(lee, pat))).getLong("roundId");
        List<GuideReviewService.QueueItem> items = world.reviews.queueFor(2);
        assertEquals(1, items.size());
        UserAction action = ReviewUserActionSource.toAction(items.get(0), world.clock.instant());
        assertEquals("REVIEW", action.getSource());
        assertEquals(roundId + ":2", action.getSourceKey());
        assertTrue(action.needsAttention(), "a review counts from the moment the round opens");
        assertTrue(action.getHref().contains("lens=review"));

        world.reviews.summary(lee, 9L, KEY, roundId, new JSONObject().put("text", "Done."));
        assertTrue(world.reviews.queueFor(2).isEmpty(), "finishing removes the action");
        assertTrue(world.reviews.queueFor(1).isEmpty(), "no author action before the close time");

        world.clock.advance(Duration.ofDays(8));
        world.reviews.runDue();
        List<GuideReviewService.QueueItem> authorItems = world.reviews.queueFor(1);
        assertEquals(1, authorItems.size());
        assertTrue(authorItems.get(0).author());
        assertTrue(ReviewUserActionSource.toAction(authorItems.get(0), world.clock.instant()).getTitle()
                .startsWith("Respond to 1 overall review "));
        assertTrue(world.reviews.involved(roundId, 1, true));
        assertFalse(world.reviews.involved(roundId, 4, false));
    }

    @Test
    void scopesMayListAlternatives() {
        assertTrue(GuideScopes.satisfied(Set.of("comments"), "comments|topics:read"));
        assertTrue(GuideScopes.satisfied(Set.of("topics:write"), "comments|topics:read"));
        assertFalse(GuideScopes.satisfied(Set.of("topics:read"), "comments"));
        assertFalse(GuideScopes.satisfied(Set.of(), "comments|topics:read"));
    }

    @Test
    void signalNotesTellTheChampionWhoSteppedOutOrDidNotStart() {
        long first = createRound(new JSONObject().put("reviewers", reviewers(lee, pat, sam))).getLong("roundId");
        world.reviews.respond(pat, KEY, first, new JSONObject().put("response", "not_this_round"));
        world.reviews.respond(sam, KEY, first, new JSONObject().put("response", "opt_out_future"));

        Map<Long, List<String>> notes = world.reviews.signalNotes(70L);
        assertEquals(List.of("Stepped out of Round 1"), notes.get(3L), "stepping out is not \"did not start\"");
        assertTrue(notes.get(4L).get(0).startsWith("Asked not to be included in future review rounds for this topic ("),
                notes.get(4L).toString());
        assertEquals(List.of("Did not start Round 1"), notes.get(2L), "lee has not commented yet");

        world.comments.post(lee, 9L, KEY, comment("A comment."));
        assertFalse(world.reviews.signalNotes(70L).containsKey(2L), "lee started");
        assertEquals(List.of(2L, 3L, 4L), world.reviews.currentRoster(70L));
        assertTrue(world.reviews.canManage(author, 70L));
        assertFalse(world.reviews.canManage(lee, 70L));
    }

    @Test
    void myReviewsListsActiveRoundsFirstWithTheReviewersOwnCounts() {
        long first = createRound(new JSONObject().put("reviewers", reviewers(lee))).getLong("roundId");
        world.reviews.summary(lee, 9L, KEY, first, new JSONObject().put("text", "Round one is fine."));
        world.clock.advance(Duration.ofMinutes(1));
        long second = createRound(new JSONObject().put("reviewers", reviewers(lee))).getLong("roundId");
        world.reviews.createQuestion(author, 5L, KEY, second, new JSONObject().put("anchor", "_document")
                .put("text", "Ready?").put("type", "yes_no").put("required", true), false);

        List<GuideReviewService.MyReview> mine = world.reviews.myReviews(lee, 10);
        assertEquals(2, mine.size());
        assertEquals(second, mine.get(0).round().id, "the active round comes first");
        assertEquals("NOT_STARTED", mine.get(0).status());
        assertEquals(1, mine.get(0).requiredQuestions());
        assertEquals(first, mine.get(1).round().id);
        assertEquals("COMPLETE", mine.get(1).status());
        assertEquals("Round one is fine.", mine.get(1).summaryText());
        assertTrue(world.reviews.myReviews(sam, 10).isEmpty());
        assertEquals(1, world.reviews.myReviews(lee, 1).size());
    }

    @Test
    void activitySinceListsNewCommentsAndAnswersByPlace() {
        long roundId = createRound(new JSONObject().put("reviewers", reviewers(lee, pat))).getLong("roundId");
        long questionId = world.reviews.createQuestion(author, 5L, KEY, roundId, new JSONObject()
                .put("anchor", "_document").put("text", "Ready?").put("type", "yes_no").put("required", false), false)
                .body().getLong("questionId");
        world.comments.post(pat, 9L, KEY, comment("Second place."));
        world.reviews.answer(lee, KEY, roundId, questionId, new JSONObject().put("choices", new JSONArray().put("yes"))
                .put("note", "Mostly."));

        RoundRow round = world.reviews.roundFor(author, KEY, roundId);
        GuideReviewService.Activity activity = world.reviews.activitySince(round, LocalDateTime.now().minusDays(1));
        assertEquals(1, activity.comments().size());
        assertEquals("secure-transport", activity.comments().get(0).anchor());
        assertEquals("Person 3", activity.comments().get(0).author());
        assertEquals(1, activity.answers().size());
        assertEquals("Yes", activity.answers().get(0).answer());
        assertEquals("Mostly.", activity.answers().get(0).note());
        assertTrue(world.reviews.activitySince(round, LocalDateTime.now().plusDays(1)).isEmpty());

        List<GuideReviewService.AuthorChoice> authors = world.reviews.authorChoices(author, KEY, null);
        assertEquals(1, authors.size());
        assertEquals(1L, authors.get(0).userId());
    }

    // ------------------------------------------------------------------

    private JSONObject createRound(JSONObject extra) {
        JSONObject body = roundBody();
        for (String key : extra.keySet()) {
            body.put(key, extra.get(key));
        }
        GuideReviewService.RoundResult result = world.reviews.createRound(author, 5L, KEY, body, false);
        assertEquals(201, result.status());
        return result.body();
    }

    private JSONObject createDryRun(JSONObject extra) {
        JSONObject body = roundBody();
        for (String key : extra.keySet()) {
            body.put(key, extra.get(key));
        }
        GuideReviewService.RoundResult result = world.reviews.createRound(author, 5L, KEY, body, true);
        assertEquals(200, result.status());
        return result.body();
    }

    private JSONObject roundBody() {
        return new JSONObject().put("label", "v0.3.0").put("closesAt", world.iso(Duration.ofDays(7)));
    }

    private String status(User user) {
        return world.reviews.review(user, KEY, null, null).getJSONObject("review").getString("status");
    }

    private static JSONArray reviewers(User... users) {
        JSONArray array = new JSONArray();
        for (User user : users) {
            array.put(new JSONObject().put("userId", user.getUserId()));
        }
        return array;
    }

    private static JSONObject comment(String text) {
        return new JSONObject().put("anchor", "secure-transport").put("blockIndex", 1).put("text", text);
    }

    private static JSONObject question(JSONObject listing, long id) {
        for (Object item : listing.getJSONArray("questions")) {
            JSONObject question = (JSONObject) item;
            if (question.getLong("questionId") == id) {
                return question;
            }
        }
        throw new AssertionError("question " + id + " not listed");
    }

    private static String sorted(JSONArray array) {
        List<String> rows = new ArrayList<>();
        for (Object item : array) {
            JSONObject json = (JSONObject) item;
            rows.add("{\"count\":" + json.getInt("count") + ",\"key\":\"" + json.getString("key") + "\"}");
        }
        return "[" + String.join(",", rows) + "]";
    }

    /** A clock on real time that tests can move forward. */
    static final class MovableClock extends Clock {
        private Duration offset = Duration.ZERO;

        void advance(Duration by) {
            offset = offset.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.systemDefault();
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(offset);
        }
    }

    static final class Notices implements ReviewNotifier {
        int opened;
        int added;
        int reminded;
        int pastDue;
        int completed;
        int reopened;

        @Override
        public void roundOpened(RoundRow round, List<MemberRow> members) {
            opened++;
        }

        @Override
        public void reviewersAdded(RoundRow round, List<MemberRow> members) {
            added++;
        }

        @Override
        public void reminderDue(RoundRow round) {
            reminded++;
        }

        @Override
        public void roundPastDue(RoundRow round) {
            pastDue++;
        }

        @Override
        public void reviewComplete(RoundRow round, MemberRow member) {
            completed++;
        }

        @Override
        public void requiredQuestionAdded(RoundRow round, QuestionRow question, List<MemberRow> members) {
            reopened++;
        }
    }

    /** One in-memory guide with comments, labels, and review rounds, behind both services. */
    static final class World implements GuideCommentService.Store, GuideReviewService.Store {
        @Override
        public boolean inAudience(User user, DocumentRow document) {
            return user != null && group.contains(user.getUserId());
        }

        final java.util.Set<Long> group = new java.util.HashSet<>();

        final MovableClock clock = new MovableClock();
        final Notices notices = new Notices();
        final GuideReviewService reviews;
        final GuideCommentService comments;
        final DocumentRow document = new DocumentRow();
        final TopicRow topic = new TopicRow();
        final GuideLabels.Facts facts = GuideLabels.Facts.empty();
        final Map<Long, User> users = new HashMap<>();
        final Set<Long> editors = new HashSet<>();
        final List<CommentRow> rows = new ArrayList<>();
        final Map<Long, RoundRow> rounds = new LinkedHashMap<>();
        final List<MemberRow> members = new ArrayList<>();
        final List<QuestionRow> questions = new ArrayList<>();
        final List<AnswerRow> answers = new ArrayList<>();
        final Map<Long, LocalDateTime> optOuts = new HashMap<>();
        final Set<String> followed = new HashSet<>();
        final List<ReviewRows.SmallGroupRow> smallGroups = new ArrayList<>();
        final List<ReviewRows.SourceRow> sources = new ArrayList<>();
        long nextId = 100;

        @Override
        public List<ReviewRows.SmallGroupRow> smallGroupChoices(User caller, TopicRow topic, long documentId) {
            return new ArrayList<>(smallGroups);
        }

        @Override
        public List<ReviewRows.SourceRow> sources(long roundId) {
            return sources.stream().filter(s -> s.roundId == roundId).toList();
        }

        @Override
        public Map<Long, String> smallGroupNames(Collection<Long> ids) {
            Map<Long, String> names = new HashMap<>();
            for (ReviewRows.SmallGroupRow group : smallGroups) {
                names.put(group.id(), group.name());
            }
            return names;
        }

        @Override
        public ReviewRows.SmallGroupRow smallGroup(long smallGroupId) {
            return smallGroups.stream().filter(g -> g.id() == smallGroupId).findFirst().orElse(null);
        }

        @Override
        public List<ReviewRows.SourceRow> sourcesForGroup(long smallGroupId) {
            return sources.stream().filter(s -> s.smallGroupId == smallGroupId).toList();
        }

        final Set<Long> outsideSpace = new HashSet<>();

        @Override
        public void saveSources(List<ReviewRows.SourceRow> rows) {
            for (ReviewRows.SourceRow row : rows) {
                row.id = nextId++;
                sources.add(row);
            }
        }

        World() {
            comments = new GuideCommentService(this, null);
            reviews = new GuideReviewService(this, notices, clock, (user, id) -> comments.comment(user, id));
            comments.attachReviews(reviews);
            topic.id = TOPIC;
            topic.code = "CONTEXTUAL-CONDITIONS";
            topic.name = "Contextual Conditions";
            topic.visibility = "PUBLIC";
            document.id = 70L;
            document.documentKey = KEY;
            document.topicId = TOPIC;
            document.title = "Contextual Conditions";
            document.active = true;
            document.hosting = "HUB";
            facts.uploads.put("v0.3.0", LocalDateTime.now().minusDays(1));
            facts.uploads.put("latest", LocalDateTime.now().minusDays(1));
        }

        User user(long id, boolean editor) {
            User user = new User();
            user.setUserId(id);
            user.setIsAdmin(false);
            user.setFirstName("Person");
            user.setLastName(Long.toString(id));
            user.setEmail("person" + id + "@example.org");
            user.setOrganization("Example");
            users.put(id, user);
            if (editor) {
                editors.add(id);
            }
            return user;
        }

        String iso(Duration fromNow) {
            return clock.instant().plus(fromNow).toString();
        }

        MemberRow member(long roundId, long userId) {
            return members.stream().filter(m -> m.roundId == roundId && m.userId == userId).findFirst().orElseThrow();
        }

        // ---- shared ----

        @Override
        public DocumentRow documentByKey(String key) {
            return KEY.equals(key) ? document : null;
        }

        @Override
        public DocumentRow documentById(long id) {
            return document.id == id ? document : null;
        }

        @Override
        public TopicRow topic(long topicId) {
            return topicId == TOPIC ? topic : null;
        }

        @Override
        public boolean canView(User user, TopicRow topic) {
            return user != null && !outsideSpace.contains(user.getUserId());
        }

        @Override
        public boolean canEdit(User user, TopicRow topic) {
            return user != null && editors.contains(user.getUserId());
        }

        @Override
        public Map<Long, Person> people(Collection<Long> userIds) {
            Map<Long, Person> people = new HashMap<>();
            for (Long id : userIds) {
                if (id != null && id > 0) {
                    people.put(id, new Person(id, "Person " + id, "Example"));
                }
            }
            return people;
        }

        @Override
        public List<CommentRow> comments(long documentId) {
            return new ArrayList<>(rows);
        }

        @Override
        public GuideLabels.Facts labelFacts(long documentId) {
            return facts;
        }

        @Override
        public String publicBaseUrl() {
            return "http://localhost:8080/hub";
        }

        @Override
        public Map<Long, RoundRef> reviewRounds(long documentId) {
            Map<Long, RoundRef> refs = new HashMap<>();
            for (RoundRow round : rounds.values()) {
                refs.put(round.id, new RoundRef(round.id, round.number, round.state));
            }
            return refs;
        }

        // ---- comment store ----

        @Override
        public Person personOf(User user) {
            return GuidePeople.of(user);
        }

        @Override
        public List<Disposition> dispositions() {
            return List.of(new Disposition("PERSUASIVE", "Persuasive"));
        }

        @Override
        public TopicReferenceDigest digest(long documentId) {
            return TopicReferenceDigest.empty();
        }

        @Override
        public List<FlagRow> activeFlags(long documentId) {
            return List.of();
        }

        @Override
        public List<FlagRow> flags(long documentId, boolean includeCleared) {
            return List.of();
        }

        @Override
        public FlagRow flag(long id) {
            return null;
        }

        @Override
        public FlagRow activeFlag(long documentId, String anchor) {
            return null;
        }

        @Override
        public void insertFlag(FlagRow row) {
            row.id = nextId++;
        }

        @Override
        public void saveFlag(FlagRow row) {
        }

        @Override
        public CommentRow comment(long id) {
            return rows.stream().filter(row -> row.id == id).findFirst().orElse(null);
        }

        @Override
        public void insertComment(CommentRow row, CommentRow parent, List<AuditRow> audits) {
            row.id = nextId++;
            rows.add(row);
        }

        @Override
        public void updateComment(CommentRow row, CommentRow parent, List<AuditRow> audits) {
        }

        @Override
        public void updateComments(List<CommentRow> rows, List<AuditRow> audits) {
        }

        @Override
        public String topicUrl(long topicId) {
            return "http://localhost:8080/hub/es/topic/" + topicId;
        }

        // ---- review store ----

        @Override
        public boolean canAdministerSpace(User user, TopicRow topic) {
            return user != null && editors.contains(user.getUserId());
        }

        @Override
        public User user(long userId) {
            return users.get(userId);
        }

        @Override
        public User accountByEmail(String email) {
            return users.values().stream().filter(u -> email.equalsIgnoreCase(u.getEmail())).findFirst().orElse(null);
        }

        @Override
        public User createAccount(String email) {
            User user = user(nextId++, false);
            user.setEmail(email);
            return user;
        }

        @Override
        public void grantSpaceAccess(TopicRow topic, User person, User actor) {
        }

        @Override
        public void follow(TopicRow topic, User person) {
            followed.add(person.getUserId() + ":" + topic.id);
        }

        @Override
        public void insertComment(CommentRow row, List<AuditRow> audits) {
            insertComment(row, null, audits);
        }

        @Override
        public void updateComment(CommentRow row, List<AuditRow> audits) {
        }

        @Override
        public List<RoundRow> rounds(long documentId) {
            return rounds.values().stream().map(RoundRow::copy).toList();
        }

        @Override
        public RoundRow round(long roundId) {
            RoundRow round = rounds.get(roundId);
            return round == null ? null : round.copy();
        }

        @Override
        public List<RoundRow> roundsInStates(Collection<String> states) {
            return rounds.values().stream().filter(r -> states.contains(r.state)).map(RoundRow::copy).toList();
        }

        @Override
        public List<Long> activeRoundIdsForMember(long userId) {
            List<Long> ids = new ArrayList<>();
            for (MemberRow member : members) {
                RoundRow round = rounds.get(member.roundId);
                if (member.userId == userId && round != null && round.active()) {
                    ids.add(round.id);
                }
            }
            return ids;
        }

        @Override
        public List<Long> roundIdsForMember(long userId) {
            return members.stream().filter(m -> m.userId == userId).map(m -> m.roundId).distinct().toList();
        }

        @Override
        public List<Long> championIds(long topicId) {
            return new ArrayList<>(editors);
        }

        @Override
        public List<Long> activeRoundIdsForAuthor(long userId) {
            return rounds.values().stream().filter(r -> r.active() && r.authorUserId == userId).map(r -> r.id).toList();
        }

        @Override
        public List<MemberRow> members(long roundId) {
            return members.stream().filter(m -> m.roundId == roundId).toList();
        }

        @Override
        public List<QuestionRow> questions(long roundId) {
            return questions.stream().filter(q -> q.roundId == roundId).map(QuestionRow::copy).toList();
        }

        @Override
        public List<AnswerRow> answers(long roundId) {
            Set<Long> ids = new HashSet<>();
            for (QuestionRow question : questions) {
                if (question.roundId == roundId) {
                    ids.add(question.id);
                }
            }
            return answers.stream().filter(a -> ids.contains(a.questionId)).toList();
        }

        @Override
        public Map<Long, LocalDateTime> optOuts(long topicId) {
            return new HashMap<>(optOuts);
        }

        @Override
        public void setOptOut(long userId, long topicId, LocalDateTime at) {
            optOuts.putIfAbsent(userId, at);
        }

        @Override
        public void clearOptOut(long userId, long topicId) {
            optOuts.remove(userId);
        }

        @Override
        public void saveRound(RoundRow round, List<RoundRow> others, List<MemberRow> members,
                List<Long> removedMemberIds, List<QuestionRow> questions, GuideReviewService.Change change) {
            for (RoundRow other : others) {
                rounds.put(other.id, other.copy());
            }
            if (round.id == null) {
                round.id = nextId++;
            }
            rounds.put(round.id, round.copy());
            this.members.removeIf(m -> removedMemberIds.contains(m.id));
            for (MemberRow member : members) {
                member.roundId = round.id;
                if (member.id == null) {
                    member.id = nextId++;
                    this.members.add(member);
                }
            }
            for (QuestionRow question : questions) {
                question.roundId = round.id;
                saveQuestion(question, null);
            }
        }

        @Override
        public void saveMembers(List<MemberRow> members) {
        }

        @Override
        public void saveQuestion(QuestionRow question, GuideReviewService.Change change) {
            if (question.id == null) {
                question.id = nextId++;
            }
            questions.removeIf(q -> q.id.equals(question.id));
            questions.add(question.copy());
        }

        @Override
        public void saveAnswer(AnswerRow answer, QuestionRow question) {
            if (answer.id == null) {
                answer.id = nextId++;
                answers.add(answer);
            }
            saveQuestion(question, null);
        }

        @Override
        public void deleteAnswer(AnswerRow answer, QuestionRow question) {
            answers.removeIf(a -> a.id.equals(answer.id));
            saveQuestion(question, null);
        }
    }
}
