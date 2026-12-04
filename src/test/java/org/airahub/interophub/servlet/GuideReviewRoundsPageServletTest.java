package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class GuideReviewRoundsPageServletTest {

    @Test
    void tallyLinesNameTheOptions() {
        JSONObject question = new JSONObject().put("type", "choose_one").put("options", new JSONArray()
                .put(new JSONObject().put("key", "a").put("text", "Per vaccine"))
                .put(new JSONObject().put("key", "b").put("text", "Per visit")));
        JSONObject tally = new JSONObject().put("answered", 3).put("notAnswered", 2).put("choices", new JSONArray()
                .put(new JSONObject().put("key", "a").put("count", 1))
                .put(new JSONObject().put("key", "b").put("count", 1))
                .put(new JSONObject().put("key", "other").put("count", 1)));
        assertEquals("Per vaccine 1, Per visit 1, Other 1, not answered 2",
                GuideReviewRoundsPageServlet.tallyLine(question, tally));

        JSONObject text = new JSONObject().put("type", "long_text");
        assertEquals("1 text answer, not answered 0", GuideReviewRoundsPageServlet.tallyLine(text,
                new JSONObject().put("answered", 1).put("notAnswered", 0)));
    }

    @Test
    void answersInWords() {
        JSONObject answer = new JSONObject().put("choices", new JSONArray().put("a").put("other"))
                .put("otherText", "Both").put("text", JSONObject.NULL);
        assertEquals("Per vaccine; Other: Both",
                GuideReviewRoundsPageServlet.answerText(answer, Map.of("a", "Per vaccine")));
        assertEquals("Yes", GuideReviewRoundsPageServlet.answerText(
                new JSONObject().put("choices", new JSONArray().put("yes")).put("text", JSONObject.NULL), Map.of()));
    }

    @Test
    void serviceMessagesUseTheFormsWords() {
        assertEquals("The close time must be in the future.",
                GuideReviewRoundsPageServlet.friendly("closesAt must be in the future."));
        assertEquals("The reminder time must be at or after the start time.",
                GuideReviewRoundsPageServlet.friendly("remindAt must be at or after startsAt."));
    }

    @Test
    void summaryLineCountsStatusesCommentsAndQuestions() {
        JSONObject counts = new JSONObject().put("reviewers", 5).put("complete", 2).put("started", 1)
                .put("notStarted", 1).put("invited", 0).put("notThisRound", 1).put("comments", 14)
                .put("openSummaries", 1).put("questions", 2).put("requiredQuestions", 1).put("resolvedQuestions", 0);
        assertEquals("5 reviewers: 2 complete, 1 started, 1 not started, 1 stepped out · 14 comments"
                + " · 1 open overall review · 2 open questions (1 required), 0 resolved",
                GuideReviewRoundsPageServlet.summaryLine(counts));
    }
}
