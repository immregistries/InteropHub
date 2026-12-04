package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideReviewService;
import org.airahub.interophub.service.GuideReviewService.MyReview;
import org.airahub.interophub.service.ReviewRows;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.airahub.interophub.service.ReviewStatus;
import org.airahub.interophub.service.ReviewTimes;
import org.immregistries.aira.web.AiraPage;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * "My reviews" (docs/topic-reference-review-rounds-design.md Sections 6.2 and 11):
 * the signed-in reviewer's open and recent review rounds, with the overall-comment
 * form and the question answer forms for guides built before templates v0.26.0,
 * and the step-out choices. The links in review emails land here; a link never
 * changes anything by itself, the reader confirms with a button. Route: /reviews
 */
public class MyReviewsPageServlet extends HttpServlet {
    public static final String PATH = "/reviews";
    static final int LIMIT = 25;

    private final AuthFlowService authFlowService = new AuthFlowService();
    private final GuideReviewService reviews = new GuideReviewService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        User user = user(request, response);
        if (user != null) {
            render(request, response, user, null);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        if (!CsrfTokenSupport.isValid(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid request token. Reload the page and try again.");
            return;
        }
        User user = user(request, response);
        if (user == null) {
            return;
        }
        String key = trim(request.getParameter("doc"));
        long roundId;
        try {
            roundId = Long.parseLong(request.getParameter("roundId"));
        } catch (RuntimeException ex) {
            render(request, response, user, "That review round was not found.");
            return;
        }
        String intent = String.valueOf(request.getParameter("intent"));
        try {
            String notice = switch (intent) {
                case "respond" -> respond(user, key, roundId, request.getParameter("response"));
                case "summary" -> {
                    JSONObject body = new JSONObject().put("text", String.valueOf(request.getParameter("text")));
                    String expected = trim(request.getParameter("expectedUpdatedAt"));
                    if (expected != null) {
                        body.put("expectedUpdatedAt", expected);
                    }
                    boolean created = reviews.summary(user, null, key, roundId, body).created();
                    yield created ? "Your overall comment is saved." : "Your overall comment is updated.";
                }
                case "answer" -> {
                    reviews.answer(user, key, roundId, Long.parseLong(request.getParameter("questionId")),
                            answerBody(request));
                    yield "Your answer is saved.";
                }
                case "clearAnswer" -> {
                    reviews.clearAnswer(user, key, roundId, Long.parseLong(request.getParameter("questionId")));
                    yield "Your answer is cleared.";
                }
                default -> null;
            };
            response.sendRedirect(request.getContextPath() + PATH + "?round=" + roundId
                    + (notice == null ? "" : "&notice=" + enc(notice)) + "#round-" + roundId);
        } catch (GuideApiException ex) {
            response.setStatus(ex.getStatus() == 409 ? 409 : HttpServletResponse.SC_BAD_REQUEST);
            render(request, response, user, ex.getStatus() == 409
                    ? "Your overall comment was changed somewhere else, for example in the guide. Here is the"
                            + " saved version; make your change again."
                    : GuideReviewRoundsPageServlet.friendly(ex.getMessage()));
        } catch (NumberFormatException ex) {
            render(request, response, user, "That question was not found.");
        }
    }

    private String respond(User user, String key, long roundId, String response) {
        String value = response == null ? "" : response.trim().toLowerCase(Locale.ROOT);
        reviews.respond(user, key, roundId, new JSONObject().put("response", value));
        return switch (value) {
            case "accept" -> "Thank you for reviewing.";
            case "opt_out_future" -> "Thanks for letting us know. You won't be asked to review this topic again;"
                    + " you can still review this round.";
            default -> "Thanks for letting us know. You're not reviewing this round.";
        };
    }

    /** The answer form's fields as the contract's answer body (12.4). */
    static JSONObject answerBody(HttpServletRequest request) {
        JSONObject body = new JSONObject();
        String type = String.valueOf(request.getParameter("type")).toUpperCase(Locale.ROOT);
        if (ReviewRows.SHORT_TEXT.equals(type) || ReviewRows.LONG_TEXT.equals(type)) {
            body.put("text", String.valueOf(request.getParameter("text")));
        } else {
            String[] chosen = request.getParameterValues("choice");
            JSONArray choices = new JSONArray();
            for (String choice : chosen == null ? new String[0] : chosen) {
                choices.put(choice);
            }
            body.put("choices", choices);
            String other = trim(request.getParameter("otherText"));
            if (other != null && choices.toList().contains("other")) {
                body.put("otherText", other);
            }
        }
        String note = trim(request.getParameter("note"));
        if (note != null) {
            body.put("note", note);
        }
        return body;
    }

    private User user(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> user = authFlowService.findAuthenticatedUser(request);
        if (user.isEmpty()) {
            authFlowService.rememberInternalRequestedUrl(request);
            response.sendRedirect(request.getContextPath() + "/home");
            return null;
        }
        return user.get();
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render(HttpServletRequest request, HttpServletResponse response, User user, String error)
            throws IOException {
        String contextPath = request.getContextPath();
        ZoneId zone = ReviewTimes.zone(user);
        String csrf = CsrfTokenSupport.getOrCreateToken(request);
        Long focusRound = parseLong(request.getParameter("round"));
        String respond = trim(request.getParameter("respond"));
        List<MyReview> mine = reviews.myReviews(user, LIMIT);
        AiraPage page = InteropAiraPageFactory.base(request, "My reviews - InteropHub")
                .applicationSubtitle("My Account")
                .mainClass("aira-main")
                .build();
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--standard aira-stack\">");
            out.println("      <div class=\"aira-page-header\"><div>");
            out.println("        <h1 class=\"aira-page-title\">My reviews</h1>");
            out.println("        <p class=\"aira-page-intro\">Topic Reference review rounds you have been asked to"
                    + " review. The guide is the best place to comment; you can also leave your overall comment and"
                    + " answer the round's questions here. Times are shown in " + esc(zone.getId()) + ".</p>");
            out.println("      </div></div>");
            String notice = trim(request.getParameter("notice"));
            if (notice != null && error == null) {
                out.println("      <div class=\"aira-alert aira-alert--success\" role=\"status\"><p>" + esc(notice)
                        + "</p></div>");
            }
            if (error != null) {
                out.println("      <div class=\"aira-alert aira-alert--error\" role=\"alert\"><p>" + esc(error)
                        + "</p></div>");
            }
            MyReview focused = null;
            for (MyReview review : mine) {
                if (focusRound != null && focusRound.equals(review.round().id)) {
                    focused = review;
                }
            }
            if (focusRound != null && focused == null) {
                out.println("      <div class=\"aira-alert aira-alert--warning\" role=\"status\"><p>That review round"
                        + " is not on your list. It may have been cancelled, or you may be signed in with a different"
                        + " email address.</p></div>");
            }
            if (focused != null && respond != null && focused.round().active()) {
                confirmResponse(out, contextPath, csrf, focused, respond, zone);
            }
            if (mine.isEmpty()) {
                out.println("      <p>You are not on any review rounds.</p>");
            }
            List<MyReview> earlier = new ArrayList<>();
            for (MyReview review : mine) {
                if (review.round().active()) {
                    activeRound(out, contextPath, csrf, user, review, zone);
                } else {
                    earlier.add(review);
                }
            }
            if (!earlier.isEmpty()) {
                out.println("      <section class=\"aira-section-card\">");
                out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">"
                        + "Earlier review rounds</h2></div>");
                out.println("        <div class=\"aira-section-card__body\">");
                listTable(out, earlier, zone);
                out.println("        </div>");
                out.println("      </section>");
            }
            out.println("      <p><a class=\"aira-inline-link\" href=\"" + contextPath + "/account\">Back to My"
                    + " Account</a></p>");
            out.println("    </div>");
            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    /** The landing for an email's step-out or "I'll review" link: say what it does, then a button. */
    private void confirmResponse(PrintWriter out, String contextPath, String csrf, MyReview review, String respond,
            ZoneId zone) {
        String what = title(review);
        String question;
        String button;
        String value;
        switch (respond) {
            case "accept" -> {
                question = "Will you review " + what + "? Please review by " + ReviewTimes.full(review.round().closesAt,
                        zone) + ".";
                button = "I'll review";
                value = "accept";
            }
            case "opt_out_future" -> {
                question = "Remove you from future review rounds for " + review.topic().name + "? This also marks you"
                        + " as not reviewing this round. The topic team can still ask you again.";
                button = "Remove me from future review rounds";
                value = "opt_out_future";
            }
            default -> {
                question = "Not able to review " + what + " this time? You stay on the list for future rounds.";
                button = "Not able to review this time";
                value = "not_this_round";
            }
        }
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"confirm-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"confirm-title\">Please confirm</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        out.println("        <p>" + esc(question) + "</p>");
        out.println("        <div class=\"aira-cluster\">");
        responseForm(out, contextPath, csrf, review, value, button, true);
        out.println("          <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath + PATH
                + "?round=" + review.round().id + "#round-" + review.round().id + "\">Not now</a>");
        out.println("        </div>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private void activeRound(PrintWriter out, String contextPath, String csrf, User user, MyReview review,
            ZoneId zone) {
        RoundRow round = review.round();
        String key = review.document().documentKey;
        out.println("      <section class=\"aira-section-card\" id=\"round-" + round.id + "\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">"
                + esc(title(review)) + "</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        out.println("        <p>" + badge(review) + " " + esc(progress(review)) + "</p>");
        out.println("        <p>" + (ReviewRows.PAST_DUE.equals(round.state)
                ? "The review period ended on " + esc(ReviewTimes.full(round.closesAt, zone))
                        + ". Your review is still welcome."
                : "Please review by " + esc(ReviewTimes.full(round.closesAt, zone)) + ".") + "</p>");
        if (round.focus != null && !round.focus.isBlank()) {
            out.println("        <p><strong>Focus for this round:</strong> " + esc(round.focus) + "</p>");
        }
        out.println("        <p><a class=\"aira-button aira-button--primary\" href=\"" + esc(review.labelUrl()) + "\">Open "
                + esc(round.label) + " in the guide</a></p>");

        JSONArray questions = questions(user, key, round.id);
        if (questions != null && !questions.isEmpty()) {
            out.println("        <h3>Questions</h3>");
            out.println("        <p class=\"aira-meta\">" + esc(ReviewTimes.questionSentence(review.questions(),
                    review.requiredQuestions())) + "</p>");
            for (int i = 0; i < questions.length(); i++) {
                question(out, contextPath, csrf, review, questions.getJSONObject(i));
            }
        }

        out.println("        <h3>Your overall comment</h3>");
        if (review.summaryClosed()) {
            out.println("        <p class=\"aira-meta\">Your overall comment has been responded to and closed.</p>");
            out.println("        <blockquote>" + esc(review.summaryText()) + "</blockquote>");
        } else {
            out.println("        <form method=\"post\" action=\"" + contextPath + PATH + "\" class=\"aira-stack\">");
            hidden(out, csrf, key, round.id, "summary");
            if (review.summaryUpdatedAt() != null) {
                out.println("          <input type=\"hidden\" name=\"expectedUpdatedAt\" value=\""
                        + esc(review.summaryUpdatedAt()) + "\">");
            }
            out.println("          <div class=\"aira-field\">");
            out.println("            <label class=\"aira-label\" for=\"summary-" + round.id + "\">What should the"
                    + " author know about this version as a whole?</label>");
            out.println("            <textarea class=\"aira-textarea\" id=\"summary-" + round.id
                    + "\" name=\"text\" rows=\"6\" required>" + esc(review.summaryText()) + "</textarea>");
            out.println("            <p class=\"aira-field-help\">Your overall comment goes directly to "
                    + esc(review.authorName()) + ", the author for this round. Like every comment, anyone who can"
                    + " see the guide can read it." + (review.requiredQuestions() > 0
                            ? " Your review is complete once you have left it and answered every required question."
                            : "") + "</p>");
            out.println("          </div>");
            out.println("          <p><button type=\"submit\" class=\"aira-button aira-button--primary\">"
                    + (review.summaryCommentId() == null ? "Finish my review" : "Update my overall comment")
                    + "</button></p>");
            out.println("        </form>");
        }

        out.println("        <div class=\"aira-cluster\">");
        if (ReviewStatus.NOT_THIS_ROUND.equals(review.status()) || ReviewStatus.INVITED.equals(review.status())) {
            responseForm(out, contextPath, csrf, review, "accept", "I'll review", false);
        }
        if (!ReviewStatus.NOT_THIS_ROUND.equals(review.status())) {
            out.println("          <a class=\"aira-inline-link\" href=\"" + contextPath + PATH + "?round=" + round.id
                    + "&amp;respond=not_this_round\">Not able to review this time</a>");
        }
        out.println("          <a class=\"aira-inline-link\" href=\"" + contextPath + PATH + "?round=" + round.id
                + "&amp;respond=opt_out_future\">Remove me from future review rounds for this topic</a>");
        out.println("        </div>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private JSONArray questions(User user, String key, long roundId) {
        try {
            return reviews.questions(user, key, roundId).getJSONArray("questions");
        } catch (GuideApiException ex) {
            return null;
        }
    }

    private void question(PrintWriter out, String contextPath, String csrf, MyReview review, JSONObject question) {
        RoundRow round = review.round();
        long id = question.getLong("questionId");
        String type = question.optString("type").toUpperCase(Locale.ROOT);
        boolean resolved = ReviewRows.Q_RESOLVED.equals(question.optString("state"));
        JSONObject mine = question.optJSONObject("myAnswer");
        Map<String, String> names = new HashMap<>();
        JSONArray options = question.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            names.put(options.getJSONObject(i).optString("key"), options.getJSONObject(i).optString("text"));
        }
        String field = "q-" + id;
        out.println("        <article class=\"aira-stack aira-stack--compact topic-reference-guide\" id=\"question-"
                + id + "\">");
        out.println("          <p><strong>" + esc(question.optString("text")) + "</strong> "
                + (question.optBoolean("required") ? "<span class=\"aira-badge aira-badge--warning\">Required</span>"
                        : "<span class=\"aira-badge aira-badge--subtle\">Optional</span>")
                + (resolved ? " <span class=\"aira-badge aira-badge--success\">Resolved</span>" : "") + "</p>");
        String anchor = question.optString("anchor");
        out.println("          <p class=\"aira-meta\">" + (ReviewRows.DOCUMENT_ANCHOR.equals(anchor)
                ? "About the whole document"
                : "<a class=\"aira-inline-link\" href=\"" + contextPath + "/guide/open?doc="
                        + enc(review.document().documentKey) + "&amp;label=" + enc(round.label) + "&amp;anchor="
                        + enc(anchor) + "&amp;lens=review\">See it in the guide (#" + esc(anchor) + ")</a>") + "</p>");
        if (resolved) {
            out.println("          <p class=\"aira-meta\">The author resolved this question"
                    + (question.isNull("resolutionNote") ? "" : ": " + esc(question.optString("resolutionNote")))
                    + "</p>");
            out.println("          <p>Your answer: " + (mine == null ? "(not answered)"
                    : esc(GuideReviewRoundsPageServlet.answerText(mine, names))) + "</p>");
            out.println("        </article>");
            return;
        }
        out.println("          <form method=\"post\" action=\"" + contextPath + PATH + "\" class=\"aira-stack\">");
        hidden(out, csrf, review.document().documentKey, round.id, "answer");
        out.println("            <input type=\"hidden\" name=\"questionId\" value=\"" + id + "\">");
        out.println("            <input type=\"hidden\" name=\"type\" value=\"" + esc(type) + "\">");
        if (ReviewRows.SHORT_TEXT.equals(type)) {
            out.println("            <div class=\"aira-field\"><label class=\"aira-label\" for=\"" + field
                    + "\">Your answer</label><input class=\"aira-input\" id=\"" + field + "\" name=\"text\""
                    + " maxlength=\"200\" required value=\"" + esc(mine == null ? null : mine.optString("text", null))
                    + "\"></div>");
        } else if (ReviewRows.LONG_TEXT.equals(type)) {
            out.println("            <div class=\"aira-field\"><label class=\"aira-label\" for=\"" + field
                    + "\">Your answer</label><textarea class=\"aira-textarea\" id=\"" + field + "\" name=\"text\""
                    + " rows=\"4\" maxlength=\"4000\" required>" + esc(mine == null ? null
                            : mine.optString("text", null)) + "</textarea></div>");
        } else {
            boolean many = ReviewRows.CHOOSE_ANY.equals(type);
            List<String> chosen = new ArrayList<>();
            JSONArray mineChoices = mine == null ? null : mine.optJSONArray("choices");
            for (int i = 0; mineChoices != null && i < mineChoices.length(); i++) {
                chosen.add(mineChoices.getString(i));
            }
            out.println("            <fieldset class=\"aira-fieldset\">");
            out.println("              <legend class=\"aira-label\">Your answer" + (many ? " (choose any)" : "")
                    + "</legend>");
            String input = many ? "checkbox" : "radio";
            String css = many ? "aira-check" : "aira-radio";
            for (int i = 0; options != null && i < options.length(); i++) {
                String optionKey = options.getJSONObject(i).optString("key");
                out.println("              <label class=\"" + css + "\"><input type=\"" + input + "\" name=\"choice\""
                        + " value=\"" + esc(optionKey) + "\"" + (chosen.contains(optionKey) ? " checked" : "")
                        + (many ? "" : " required") + "> " + esc(options.getJSONObject(i).optString("text"))
                        + "</label>");
            }
            if (question.optBoolean("allowOther")) {
                out.println("              <label class=\"" + css + "\"><input type=\"" + input + "\" name=\"choice\""
                        + " value=\"other\"" + (chosen.contains("other") ? " checked" : "") + "> Other</label>");
                out.println("              <label class=\"aira-label\" for=\"" + field + "-other\">If other, what?"
                        + "</label><input class=\"aira-input\" id=\"" + field + "-other\" name=\"otherText\""
                        + " maxlength=\"200\" value=\"" + esc(mine == null ? null : mine.optString("otherText", null))
                        + "\">");
            }
            out.println("            </fieldset>");
        }
        out.println("            <div class=\"aira-field\"><label class=\"aira-label\" for=\"" + field
                + "-note\">Note (optional)</label><input class=\"aira-input\" id=\"" + field + "-note\" name=\"note\""
                + " maxlength=\"500\" value=\"" + esc(mine == null ? null : mine.optString("note", null)) + "\"></div>");
        out.println("            <div class=\"aira-cluster\">");
        out.println("              <button type=\"submit\" class=\"aira-button aira-button--secondary\">"
                + (mine == null ? "Save answer" : "Change answer") + "</button>");
        if (mine != null) {
            out.println("              <button type=\"submit\" form=\"clear-" + id + "\" class=\"aira-button"
                    + " aira-button--tertiary\">Clear my answer</button>");
        }
        out.println("            </div>");
        out.println("          </form>");
        if (mine != null) {
            out.println("          <form method=\"post\" action=\"" + contextPath + PATH + "\" id=\"clear-" + id
                    + "\" hidden>");
            hidden(out, csrf, review.document().documentKey, round.id, "clearAnswer");
            out.println("            <input type=\"hidden\" name=\"questionId\" value=\"" + id + "\">");
            out.println("          </form>");
        }
        out.println("        </article>");
    }

    /** The compact list used for earlier rounds here and on the account page. */
    static void listTable(PrintWriter out, List<MyReview> list, ZoneId zone) {
        out.println("        <div class=\"aira-table-wrap\"><table class=\"aira-table aira-table--compact\">");
        out.println("          <thead><tr><th scope=\"col\">Review</th><th scope=\"col\">Status</th>"
                + "<th scope=\"col\">Closes</th><th scope=\"col\">Guide</th></tr></thead>");
        out.println("          <tbody>");
        for (MyReview review : list) {
            out.println("            <tr><td>" + esc(title(review)) + "</td><td>" + badge(review) + "</td><td>"
                    + esc(ReviewTimes.shortTime(review.round().closesAt, zone)) + "</td><td><a class=\"aira-inline-link\""
                    + " href=\"" + esc(review.labelUrl()) + "\">Open " + esc(review.round().label) + "</a></td></tr>");
        }
        out.println("          </tbody>");
        out.println("        </table></div>");
    }

    private static void responseForm(PrintWriter out, String contextPath, String csrf, MyReview review, String value,
            String button, boolean primary) {
        out.println("          <form method=\"post\" action=\"" + contextPath + PATH + "\">");
        hidden(out, csrf, review.document().documentKey, review.round().id, "respond");
        out.println("            <input type=\"hidden\" name=\"response\" value=\"" + esc(value) + "\">");
        out.println("            <button type=\"submit\" class=\"aira-button" + (primary ? " aira-button--primary" : " aira-button--secondary")
                + "\">" + esc(button) + "</button>");
        out.println("          </form>");
    }

    private static void hidden(PrintWriter out, String csrf, String key, long roundId, String intent) {
        out.println("            <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
        out.println("            <input type=\"hidden\" name=\"doc\" value=\"" + esc(key) + "\">");
        out.println("            <input type=\"hidden\" name=\"roundId\" value=\"" + roundId + "\">");
        out.println("            <input type=\"hidden\" name=\"intent\" value=\"" + esc(intent) + "\">");
    }

    static String title(MyReview review) {
        return review.topic().name + " Topic Reference, Round " + review.round().number + " (" + review.round().label
                + ")";
    }

    static String badge(MyReview review) {
        String css = switch (review.status()) {
            case ReviewStatus.COMPLETE -> "success";
            case ReviewStatus.STARTED -> "info";
            case ReviewStatus.INVITED -> "warning";
            case ReviewStatus.NOT_THIS_ROUND -> "outline";
            default -> "subtle";
        };
        return "<span class=\"aira-badge aira-badge--" + css + "\">"
                + esc(ReviewTimes.statusLabel(review.status(), review.completedAfterClose())) + "</span>";
    }

    /** "4 comments, 2 of 3 required questions answered." */
    static String progress(MyReview review) {
        List<String> parts = new ArrayList<>();
        parts.add(ReviewTimes.count(review.commentCount(), "comment", "comments"));
        if (review.requiredQuestions() > 0) {
            parts.add(review.requiredAnswered() + " of " + review.requiredQuestions() + " required "
                    + (review.requiredQuestions() == 1 ? "question" : "questions") + " answered");
        } else if (review.questions() > 0) {
            parts.add(review.answered() + " of " + ReviewTimes.count(review.questions(), "question", "questions")
                    + " answered");
        }
        return String.join(", ", parts) + ".";
    }

    private static Long parseLong(String value) {
        try {
            return value == null ? null : Long.parseLong(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    static String esc(String value) {
        return GuideReviewRoundsPageServlet.esc(value);
    }
}
