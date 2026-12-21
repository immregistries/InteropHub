package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ApiTime;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.EsNormalizer;
import org.airahub.interophub.service.GuideAnchors;
import org.airahub.interophub.service.GuideApiException;
import org.airahub.interophub.service.GuideHostingService;
import org.airahub.interophub.service.GuideLabelService;
import org.airahub.interophub.service.GuideRegistrationService;
import org.airahub.interophub.service.GuideReviewService;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.PersonPicker;
import org.airahub.interophub.service.PersonPickerService;
import org.airahub.interophub.service.ReviewRoundPickerContext;
import org.airahub.interophub.service.ReviewRows;
import org.airahub.interophub.service.ReviewRows.RoundRow;
import org.airahub.interophub.service.ReviewRows.SmallGroupRow;
import org.airahub.interophub.service.ReviewTimes;
import org.immregistries.aira.web.AiraPage;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The champion view of review rounds (docs/topic-reference-review-rounds-design.md
 * Sections 4, 9 and 10): start and edit rounds, the roster, questions with tallies
 * and answers, and the history of earlier rounds. Every rule stays in
 * {@link GuideReviewService}; this page only turns forms into its JSON bodies.
 *
 * <p>{@code /es/topic-guide-reviews/<topicId>?document=<documentKey>}
 */
public class GuideReviewRoundsPageServlet extends HttpServlet {
    static final String PATH = "/es/topic-guide-reviews/";

    private final AuthFlowService authFlowService = new AuthFlowService();
    private final GuideRegistrationService registration = new GuideRegistrationService();
    private final GuideReviewService reviews = new GuideReviewService();
    private final GuideLabelService labels = new GuideLabelService();
    private final GuideHostingService hosting = new GuideHostingService();
    private final PersonPickerService pickerService = new PersonPickerService();
    private final UserDao userDao = new UserDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Viewer viewer = viewer(request, response);
        if (viewer != null) {
            render(request, response, viewer, null, null);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!CsrfTokenSupport.isValid(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN,
                    "Invalid request token. Reload the page and try again.");
            return;
        }
        Viewer viewer = viewer(request, response);
        if (viewer == null) {
            return;
        }
        if (viewer.document == null) {
            render(request, response, viewer, "No Topic Reference is registered for this topic.", null);
            return;
        }
        String intent = request.getParameter("intent");
        String key = viewer.document.documentKey;
        ZoneId zone = ReviewTimes.zone(viewer.user);
        try {
            String notice = switch (intent == null ? "" : intent) {
                case "create" -> create(request, viewer, zone);
                case "update" -> update(request, viewer, zone);
                case "addReviewers" -> addReviewers(request, viewer);
                case "grantAndAdd" -> {
                    JSONObject body = new JSONObject().put("grantSpaceAccess", true).put("addReviewers",
                            new JSONArray().put(new JSONObject().put("userId", requiredLong(request, "userId"))));
                    JSONObject result = reviews.patchRound(viewer.user, null, key, requiredLong(request, "roundId"),
                            body, false);
                    yield result.optInt("addedCount") > 0 ? "Space access given and the reviewer added."
                            : "Nobody was added." + skippedNote(result.optJSONArray("skipped"));
                }
                case "removeReviewer" -> {
                    JSONObject body = new JSONObject().put("removeReviewers",
                            new JSONArray().put(requiredLong(request, "userId")));
                    reviews.patchRound(viewer.user, null, key, requiredLong(request, "roundId"), body, false);
                    yield "Reviewer removed from the round.";
                }
                case "cancel" -> {
                    reviews.patchRound(viewer.user, null, key, requiredLong(request, "roundId"),
                            new JSONObject().put("state", "CANCELLED"), false);
                    yield "Review round cancelled.";
                }
                case "addQuestion" -> {
                    JSONObject body = questionBody(request, true, false);
                    GuideReviewService.RoundResult result = reviews.createQuestion(viewer.user, null, key,
                            requiredLong(request, "roundId"), body, false);
                    yield "Question added." + reopenedNote(result.body());
                }
                case "editQuestion" -> {
                    boolean locked = "true".equals(request.getParameter("locked"));
                    JSONObject body = questionBody(request, !locked, true);
                    expected(request, body);
                    reviews.patchQuestion(viewer.user, null, key, requiredLong(request, "roundId"),
                            requiredLong(request, "questionId"), body, false);
                    yield "Question saved.";
                }
                case "setRequired" -> {
                    JSONObject body = new JSONObject().put("required", "true".equals(request.getParameter("required")));
                    expected(request, body);
                    JSONObject result = reviews.patchQuestion(viewer.user, null, key, requiredLong(request, "roundId"),
                            requiredLong(request, "questionId"), body, false);
                    yield (body.getBoolean("required") ? "The question is now required." : "The question is now optional.")
                            + reopenedNote(result);
                }
                case "withdraw" -> {
                    JSONObject body = new JSONObject().put("state", "WITHDRAWN");
                    expected(request, body);
                    reviews.patchQuestion(viewer.user, null, key, requiredLong(request, "roundId"),
                            requiredLong(request, "questionId"), body, false);
                    yield "Question withdrawn. Reviewers no longer see it; its answers are kept here.";
                }
                case "resolve" -> {
                    JSONObject body = new JSONObject().put("state", "RESOLVED")
                            .put("resolutionNote", text(request, "resolutionNote"));
                    expected(request, body);
                    reviews.patchQuestion(viewer.user, null, key, requiredLong(request, "roundId"),
                            requiredLong(request, "questionId"), body, false);
                    yield "Question resolved.";
                }
                case "reopen" -> {
                    JSONObject body = new JSONObject().put("state", "OPEN");
                    expected(request, body);
                    JSONObject result = reviews.patchQuestion(viewer.user, null, key, requiredLong(request, "roundId"),
                            requiredLong(request, "questionId"), body, false);
                    yield "Question reopened." + reopenedNote(result);
                }
                default -> throw GuideApiException.invalidRequest("That action is not available.");
            };
            redirect(request, response, viewer, notice);
        } catch (GuideApiException ex) {
            render(request, response, viewer, friendly(ex.getMessage()), intent);
        } catch (IllegalArgumentException ex) {
            render(request, response, viewer, ex.getMessage(), intent);
        }
    }

    // ------------------------------------------------------------------
    // Form handling
    // ------------------------------------------------------------------

    private String create(HttpServletRequest request, Viewer viewer, ZoneId zone) {
        String key = viewer.document.documentKey;
        boolean openNow = "open".equals(request.getParameter("when"));
        JSONObject body = new JSONObject();
        body.put("label", text(request, "label"));
        String startsAt = ReviewTimes.inputToApi(request.getParameter("startsAt"), zone);
        if (!openNow) {
            if (startsAt == null) {
                throw new IllegalArgumentException("To save the round as Planned, choose when it starts.");
            }
            if (!ApiTime.parse(startsAt).isAfter(LocalDateTime.now())) {
                throw new IllegalArgumentException(
                        "To save the round as Planned, choose a start time in the future, or choose Open now.");
            }
            body.put("startsAt", startsAt);
        }
        putTime(body, "remindAt", ReviewTimes.inputToApi(request.getParameter("remindAt"), zone));
        String closesAt = ReviewTimes.inputToApi(request.getParameter("closesAt"), zone);
        if (closesAt == null) {
            throw new IllegalArgumentException("Choose when the round closes.");
        }
        body.put("closesAt", closesAt);
        String focus = trim(request.getParameter("focus"));
        if (focus != null) {
            body.put("focus", focus);
        }
        Long author = optionalLong(request, "roundAuthorUserId");
        if (author != null) {
            body.put("roundAuthorUserId", author);
        }
        String mode = trim(request.getParameter("confirmMode"));
        if (mode != null) {
            body.put("confirmMode", mode);
        }
        JSONArray copy = new JSONArray();
        for (String raw : values(request, "copyQuestionId")) {
            copy.put(Long.parseLong(raw));
        }
        body.put("copyQuestionIds", copy);
        JSONArray reviewers = new JSONArray();
        List<Long> chosen = new ArrayList<>();
        for (String raw : values(request, "carry")) {
            long id = Long.parseLong(raw);
            if (!chosen.contains(id)) {
                chosen.add(id);
                reviewers.put(new JSONObject().put("userId", id));
            }
        }
        body.put("reviewers", reviewers);
        JSONArray groups = smallGroups(request);
        if (!groups.isEmpty()) {
            body.put("smallGroups", groups);
        }
        // Check the round before the picker creates accounts or grants space access.
        reviews.createRound(viewer.user, null, key, new JSONObject(body.toString()), true);
        Picked picked = picked(request, viewer, true);
        for (Long id : picked.userIds) {
            if (!chosen.contains(id)) {
                chosen.add(id);
                reviewers.put(new JSONObject().put("userId", id));
            }
        }
        body.put("reviewers", reviewers);
        GuideReviewService.RoundResult result = reviews.createRound(viewer.user, null, key, body, false);
        JSONObject round = result.body();
        String state = round.optString("state", "");
        StringBuilder notice = new StringBuilder("Round " + round.optInt("roundNumber") + " ");
        notice.append(ReviewRows.PLANNED.equals(state) ? "is planned." : "is open. Reviewers are being notified.");
        notice.append(skippedNote(round.optJSONArray("skipped")));
        if (picked.message != null) {
            notice.append(' ').append(picked.message);
        }
        return notice.toString();
    }

    private String update(HttpServletRequest request, Viewer viewer, ZoneId zone) {
        long roundId = requiredLong(request, "roundId");
        RoundRow round = reviews.roundFor(viewer.user, viewer.document.documentKey, roundId);
        JSONObject body = new JSONObject();
        expected(request, body);
        boolean planned = ReviewRows.PLANNED.equals(round.state);
        if (planned) {
            String label = trim(request.getParameter("label"));
            if (label != null && !label.equals(round.label)) {
                body.put("label", label);
            }
            String startsAt = ReviewTimes.inputToApi(request.getParameter("startsAt"), zone);
            if (startsAt != null && !ApiTime.sameInstant(round.startsAt, startsAt)) {
                body.put("startsAt", startsAt);
            }
        }
        String remindAt = ReviewTimes.inputToApi(request.getParameter("remindAt"), zone);
        if (remindAt != null && !sameMinute(round.remindAt, remindAt)) {
            body.put("remindAt", remindAt);
        }
        String closesAt = ReviewTimes.inputToApi(request.getParameter("closesAt"), zone);
        if (closesAt != null && !sameMinute(round.closesAt, closesAt)) {
            body.put("closesAt", closesAt);
        }
        String focus = trim(request.getParameter("focus"));
        if (!java.util.Objects.equals(focus, round.focus)) {
            body.put("focus", focus == null ? JSONObject.NULL : focus);
        }
        Long author = optionalLong(request, "roundAuthorUserId");
        if (author != null && author != round.authorUserId) {
            body.put("roundAuthorUserId", author);
        }
        if (body.keySet().stream().allMatch("expectedUpdatedAt"::equals)) {
            return "Nothing changed.";
        }
        JSONObject result = reviews.patchRound(viewer.user, null, viewer.document.documentKey, roundId, body, false);
        String state = result.optString("state", "");
        return ReviewRows.OPEN.equals(state) && planned ? "Round saved and opened." : "Round saved.";
    }

    private String addReviewers(HttpServletRequest request, Viewer viewer) {
        long roundId = requiredLong(request, "roundId");
        reviews.roundFor(viewer.user, viewer.document.documentKey, roundId);
        JSONArray groups = smallGroups(request);
        Picked picked = picked(request, viewer, false);
        if (picked.userIds.isEmpty() && groups.isEmpty()) {
            return picked.message == null ? "Choose people or a Small Group to add." : picked.message;
        }
        JSONObject body = new JSONObject();
        if (!picked.userIds.isEmpty()) {
            JSONArray add = new JSONArray();
            for (Long id : picked.userIds) {
                add.put(new JSONObject().put("userId", id));
            }
            body.put("addReviewers", add);
        }
        if (!groups.isEmpty()) {
            body.put("addSmallGroups", groups);
        }
        JSONObject result = reviews.patchRound(viewer.user, null, viewer.document.documentKey, roundId, body, false);
        String notice = ReviewTimes.count(result.optInt("addedCount"), "reviewer", "reviewers") + " added."
                + skippedNote(result.optJSONArray("skipped"));
        return picked.message == null ? notice : notice + " " + picked.message;
    }

    private record Picked(List<Long> userIds, String message) {
    }

    /** The Small Group audience chosen in the form, as the API's {@code [{smallGroupId, level}]}. */
    private static JSONArray smallGroups(HttpServletRequest request) {
        JSONArray groups = new JSONArray();
        String raw = trim(request.getParameter("smallGroupId"));
        if (raw == null) {
            return groups;
        }
        long id;
        try {
            id = Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Choose a Small Group from the list.");
        }
        String level = trim(request.getParameter("smallGroupLevel"));
        groups.put(new JSONObject().put("smallGroupId", id).put("level", level == null ? "both" : level));
        return groups;
    }

    /**
     * The people chosen in the picker, through the picker's own rules: pending
     * accounts, the private-space gate, and confirmed whole-space access. When
     * starting a round, people already on the current round are still wanted.
     */
    private Picked picked(HttpServletRequest request, Viewer viewer, boolean creating) {
        List<PersonPicker.Person> people = PersonPicker.parse(request.getParameterMap());
        if (people.isEmpty()) {
            return new Picked(List.of(), null);
        }
        ReviewRoundPickerContext context = new ReviewRoundPickerContext();
        List<Long> ids = new ArrayList<>();
        List<PersonPicker.Outcome> outcomes = new ArrayList<>();
        for (PersonPickerService.Prepared prepared : pickerService.prepare(context, viewer.document.id(), people,
                viewer.user)) {
            if (prepared.ready()) {
                ids.add(prepared.account().getUserId());
                outcomes.add(prepared.outcome());
            } else if (creating && prepared.outcome().status() == PersonPicker.AddStatus.ALREADY_IN) {
                Long id = existingId(prepared.person());
                if (id != null) {
                    ids.add(id);
                    outcomes.add(new PersonPicker.Outcome(prepared.outcome().label(), PersonPicker.AddStatus.READY,
                            null));
                }
            } else {
                outcomes.add(prepared.outcome());
            }
        }
        List<PersonPicker.Outcome> problems = outcomes.stream()
                .filter(o -> o.status() != PersonPicker.AddStatus.READY).toList();
        return new Picked(ids, problems.isEmpty() ? null : PersonPicker.summarize(problems, context.rosterLabel()));
    }

    private Long existingId(PersonPicker.Person person) {
        if (person.userId() != null) {
            return person.userId();
        }
        String email = EsNormalizer.normalizeEmail(person.email());
        return email == null ? null : userDao.findByEmailNormalized(email).map(User::getUserId).orElse(null);
    }

    /** The JSON body of 12.5 (create) or 12.6 (edit) from the question form. */
    private static JSONObject questionBody(HttpServletRequest request, boolean content, boolean editing) {
        JSONObject body = new JSONObject();
        String place = trim(request.getParameter("place"));
        if ("other".equals(place)) {
            place = trim(request.getParameter("otherAnchor"));
            if (place == null) {
                throw new IllegalArgumentException("Type the anchor name for the question's place in the guide.");
            }
        }
        if (place == null) {
            place = ReviewRows.DOCUMENT_ANCHOR;
        }
        if (!editing || !place.equals(trim(request.getParameter("currentAnchor")))) {
            body.put("anchor", place);
        }
        if (content) {
            body.put("text", text(request, "text"));
            String type = trim(request.getParameter("type"));
            body.put("type", type == null ? "" : type.toLowerCase(Locale.ROOT));
            boolean choice = "choose_one".equalsIgnoreCase(type) || "choose_any".equalsIgnoreCase(type);
            if (choice) {
                JSONArray options = new JSONArray();
                String raw = request.getParameter("options");
                if (raw != null) {
                    for (String line : raw.split("\\r?\\n")) {
                        if (!line.isBlank()) {
                            options.put(line.trim());
                        }
                    }
                }
                body.put("options", options);
                body.put("allowOther", request.getParameter("allowOther") != null);
            }
        }
        if (!editing) {
            body.put("required", request.getParameter("required") != null);
        }
        return body;
    }

    private static String reopenedNote(JSONObject result) {
        JSONArray reopened = result == null ? null : result.optJSONArray("reopenedReviewers");
        if (reopened == null || reopened.isEmpty()) {
            return "";
        }
        return " " + ReviewTimes.count(reopened.length(), "reviewer who had finished is", "reviewers who had finished are")
                + " asked to answer it.";
    }

    private static String skippedNote(JSONArray skipped) {
        if (skipped == null || skipped.isEmpty()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < skipped.length(); i++) {
            JSONObject skip = skipped.getJSONObject(i);
            String name = skip.optString("displayName", "");
            String reason = switch (skip.optString("reason")) {
                case "not_space_member" -> "needs space access: not a member of this private topic space;"
                        + " ask a space admin to add them";
                case "opted_out_future" -> "removed themselves from future review rounds on this topic";
                case "not_in_group" -> "cannot read this work group only guide";
                default -> "account not found";
            };
            names.add((name.isBlank() ? "Someone" : name) + " (" + reason + ")");
        }
        return " Not added: " + String.join("; ", names) + ".";
    }

    /** Field names in the service's messages, as the form names them. */
    static String friendly(String message) {
        if (message == null) {
            return "That did not work.";
        }
        String text = message.replace("Type must be yes_no, choose_one, choose_any, short_text, or long_text.",
                "Choose the kind of answer.")
                .replace("Only choose_one and choose_any questions have options.",
                        "Only the choice answers have options.")
                .replace("startsAt", "the start time").replace("remindAt", "the reminder time")
                .replace("closesAt", "the close time").replace("roundAuthorUserId", "the round author")
                .replace("resolutionNote", "the resolution note");
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private void render(HttpServletRequest request, HttpServletResponse response, Viewer viewer, String error,
            String failedIntent) throws IOException {
        String contextPath = request.getContextPath();
        ZoneId zone = ReviewTimes.zone(viewer.user);
        EsTopic topicEntity = TopicManageRail.findTopic(viewer.topic.id);
        AiraPage page = InteropAiraPageFactory.base(request, "Review rounds - InteropHub")
                .applicationSubtitle("Topic management")
                .mainClass("aira-main")
                .context(TopicManageRail.topicsContext(topicEntity))
                .build();
        response.setContentType("text/html;charset=UTF-8");
        String csrf = CsrfTokenSupport.getOrCreateToken(request);
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--wide aira-stack\">");
            TopicManageRail.openLayout(out);
            out.println("      <h1 class=\"aira-page-title\">Review rounds</h1>");
            out.println("      <p class=\"aira-meta\"><a class=\"aira-inline-link\" href=\"" + contextPath + "/es/topic/"
                    + viewer.topic.id + "\">" + esc(viewer.topic.name) + "</a> (" + esc(viewer.topic.code) + ")"
                    + " · Times are shown in " + esc(zone.getId()) + ".</p>");
            String notice = trim(request.getParameter("notice"));
            if (notice != null && error == null) {
                out.println("      <div class=\"aira-alert aira-alert--success\" role=\"status\"><p>" + esc(notice)
                        + "</p></div>");
            }
            if (error != null) {
                out.println("      <div class=\"aira-alert aira-alert--error\" role=\"alert\"><p>" + esc(error)
                        + "</p></div>");
            }
            if (viewer.document == null) {
                out.println("      <p>No Topic Reference is registered for this topic.</p>");
            } else {
                documentChooser(out, contextPath, viewer);
                Page state = new Page(viewer, contextPath, zone, csrf, request, failedIntent);
                body(out, state);
            }
            if (topicEntity != null) {
                TopicManageRail.closeLayout(out, contextPath, viewer.user, topicEntity,
                        TopicManagePage.GUIDE_REVIEWS);
            } else {
                out.println("        </div>");
                out.println("      </div>");
            }
            out.println("    </div>");
            out.println(PersonPickerRenderer.scriptTag(contextPath));
            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    /** What every part of the page needs. */
    private final class Page {
        final Viewer viewer;
        final String contextPath;
        final ZoneId zone;
        final String csrf;
        final HttpServletRequest request;
        final String failedIntent;
        final String action;
        final String key;
        final Map<String, List<GuideAnchors.Heading>> anchors = new HashMap<>();

        Page(Viewer viewer, String contextPath, ZoneId zone, String csrf, HttpServletRequest request,
                String failedIntent) {
            this.viewer = viewer;
            this.contextPath = contextPath;
            this.zone = zone;
            this.csrf = csrf;
            this.request = request;
            this.failedIntent = failedIntent;
            this.action = contextPath + PATH + viewer.topic.id;
            this.key = viewer.document.documentKey;
        }

        private List<SmallGroupRow> groups;

        /** The Small Groups the champion can add reviewers from (Small Group design 6.2). */
        List<SmallGroupRow> groups() {
            if (groups == null) {
                try {
                    groups = reviews.smallGroupChoices(viewer.user, key);
                } catch (RuntimeException ex) {
                    groups = List.of();
                }
            }
            return groups;
        }

        List<GuideAnchors.Heading> anchors(String label) {
            return anchors.computeIfAbsent(label, l -> {
                try {
                    return GuideAnchors.headings(hosting.open(viewer.user, key, l));
                } catch (RuntimeException ex) {
                    return List.of();
                }
            });
        }

        /** A value the champion typed before an error, so the form keeps it. */
        String kept(String name, String fallback) {
            if (failedIntent == null) {
                return fallback;
            }
            String value = request.getParameter(name);
            return value == null ? fallback : value;
        }
    }

    private void documentChooser(PrintWriter out, String contextPath, Viewer viewer) {
        if (viewer.documents.size() <= 1) {
            return;
        }
        out.println("      <ul class=\"aira-chip-list\">");
        for (DocumentRow candidate : viewer.documents) {
            boolean current = candidate.documentKey.equals(viewer.document.documentKey);
            out.println("        <li><a class=\"aira-chip\" href=\"" + contextPath + PATH + viewer.topic.id
                    + "?document=" + enc(candidate.documentKey) + "\"" + (current ? " aria-current=\"page\"" : "")
                    + ">" + esc(candidate.title == null || candidate.title.isBlank() ? candidate.documentKey
                            : candidate.title) + "</a></li>");
        }
        out.println("      </ul>");
    }

    private void body(PrintWriter out, Page page) {
        JSONArray rounds = reviews.rounds(page.viewer.user, page.key).getJSONArray("rounds");
        JSONObject active = null;
        JSONObject planned = null;
        List<JSONObject> history = new ArrayList<>();
        for (int i = 0; i < rounds.length(); i++) {
            JSONObject round = rounds.getJSONObject(i);
            String state = round.optString("state");
            if (ReviewRows.PLANNED.equals(state) && planned == null) {
                planned = round;
            } else if ((ReviewRows.OPEN.equals(state) || ReviewRows.PAST_DUE.equals(state)) && active == null) {
                active = round;
            } else {
                history.add(round);
            }
        }
        out.println("      <p><a class=\"aira-inline-link\" href=\"" + page.contextPath + "/guide/open?doc="
                + enc(page.key) + "\">Open the guide</a> · <a class=\"aira-inline-link\" href=\"" + page.contextPath
                + "/es/topic-guide-comments/" + page.viewer.topic.id + "?document=" + enc(page.key)
                + "\">Manage comments</a></p>");
        if (!page.viewer.document.active) {
            out.println("      <div class=\"aira-alert aira-alert--warning\"><p>This guide registration is inactive."
                    + " Rounds can be read here; new rounds and questions are refused until it is active again.</p></div>");
        }
        if (active == null && planned == null && history.isEmpty()) {
            out.println("      <p>This guide has had no review rounds yet. A review round asks chosen reviewers to"
                    + " read one version of the guide by a date, tracks who has finished, and can ask them questions.</p>");
        }
        if (active != null) {
            round(out, page, active, true);
        }
        if (planned != null) {
            round(out, page, planned, true);
        } else if (page.viewer.document.active) {
            startForm(out, page, active != null ? active : (history.isEmpty() ? null : newestNotCancelled(history)));
        }
        if (!history.isEmpty()) {
            out.println("      <section class=\"aira-stack\" aria-labelledby=\"review-history-title\">");
            out.println("        <h2 class=\"aira-section-title\" id=\"review-history-title\">Earlier rounds</h2>");
            for (JSONObject round : history) {
                out.println("        <details class=\"aira-section-card\">");
                out.println("          <summary class=\"aira-section-card__header\"><span class=\"aira-section-card__title\">"
                        + esc(roundTitle(round)) + "</span> " + stateBadge(round.optString("state")) + "</summary>");
                out.println("          <div class=\"aira-section-card__body aira-stack\">");
                roundBody(out, page, round, false);
                out.println("          </div>");
                out.println("        </details>");
            }
            out.println("      </section>");
        }
    }

    private static JSONObject newestNotCancelled(List<JSONObject> history) {
        for (JSONObject round : history) {
            if (!ReviewRows.CANCELLED.equals(round.optString("state"))) {
                return round;
            }
        }
        return null;
    }

    private void round(PrintWriter out, Page page, JSONObject round, boolean current) {
        String id = "round-" + round.optLong("roundId");
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"" + id + "-title\" id=\"" + id + "\">");
        out.println("        <div class=\"aira-section-card__header\">");
        out.println("          <div class=\"aira-cluster\"><h2 class=\"aira-section-card__title\" id=\"" + id
                + "-title\">" + esc(roundTitle(round)) + "</h2>" + stateBadge(round.optString("state")) + "</div>");
        out.println("        </div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        roundBody(out, page, round, current);
        out.println("        </div>");
        out.println("      </section>");
    }

    private static String roundTitle(JSONObject round) {
        return "Round " + round.optInt("roundNumber") + " · " + round.optString("label");
    }

    private static String stateBadge(String state) {
        String variant = switch (state) {
            case ReviewRows.OPEN -> "success";
            case ReviewRows.PAST_DUE -> "warning";
            case ReviewRows.PLANNED -> "info";
            case ReviewRows.CANCELLED -> "danger";
            default -> "subtle";
        };
        return "<span class=\"aira-badge aira-badge--" + variant + "\">" + esc(ReviewTimes.roundStateLabel(state))
                + "</span>";
    }

    private void roundBody(PrintWriter out, Page page, JSONObject round, boolean current) {
        long roundId = round.optLong("roundId");
        String state = round.optString("state");
        boolean planned = ReviewRows.PLANNED.equals(state);
        boolean finished = ReviewRows.SUPERSEDED.equals(state) || ReviewRows.CANCELLED.equals(state);
        JSONObject counts = round.getJSONObject("counts");

        out.println("          <dl class=\"aira-stack aira-stack--compact\">");
        meta(out, planned ? "Opens" : "Opened", planned ? time(round.optString("startsAt", null), page.zone)
                : time(round.optString("openedAt", null), page.zone));
        meta(out, "Reminder", time(round.optString("remindAt", null), page.zone));
        meta(out, "Closes", time(round.optString("closesAt", null), page.zone));
        if (!round.isNull("supersededAt")) {
            meta(out, "Superseded", time(round.optString("supersededAt", null), page.zone));
        }
        if (!round.isNull("cancelledAt")) {
            meta(out, "Cancelled", time(round.optString("cancelledAt", null), page.zone));
        }
        meta(out, "Round author", round.getJSONObject("roundAuthor").optString("displayName"));
        meta(out, "Confirmation", "everyone".equalsIgnoreCase(round.optString("confirmMode"))
                ? "Everyone was asked to confirm" : "Only new reviewers were asked to confirm");
        if (!round.isNull("focus")) {
            meta(out, "Focus", round.optString("focus"));
        }
        JSONArray sources = round.optJSONArray("smallGroups");
        if (sources != null && !sources.isEmpty()) {
            meta(out, "From Small Groups", sourcesLine(sources));
        }
        out.println("          </dl>");
        out.println("          <p class=\"aira-meta\">" + esc(summaryLine(counts)) + "</p>");

        roster(out, page, round, current && !finished);
        if (current && !finished) {
            groupGaps(out, page, roundId);
        }

        JSONArray questions = reviews.questions(page.viewer.user, page.key, roundId).getJSONArray("questions");
        questions(out, page, round, questions, finished);

        if (!finished && !planned && current) {
            activity(out, page, roundId);
        }
        if (current && !finished) {
            if (page.viewer.document.active) {
                addQuestionForm(out, page, round, questions);
            }
            addReviewersForm(out, page, roundId);
            editForm(out, page, round);
            cancelForm(out, page, roundId, planned);
        }
    }

    /** People in the round's Small Group audiences who are not on it, and why (Small Group design 6.3). */
    private void groupGaps(PrintWriter out, Page page, long roundId) {
        List<GuideReviewService.GroupGap> gaps;
        boolean canGrant;
        try {
            gaps = reviews.groupGaps(page.viewer.user, page.key, roundId);
            canGrant = !gaps.isEmpty() && reviews.canGrantSpaceAccess(page.viewer.user, page.key);
        } catch (RuntimeException ex) {
            return;
        }
        if (gaps.isEmpty()) {
            return;
        }
        out.println("          <h3>From its Small Groups, not on the round</h3>");
        out.println("          <ul class=\"aira-stack aira-stack--compact\">");
        for (GuideReviewService.GroupGap gap : gaps) {
            String why = switch (gap.reason()) {
                case "opted_out_future" -> "Removed themselves from future review rounds on this topic. Add them by"
                        + " hand only if they agree; they will be asked to confirm.";
                case "not_in_group" -> "Cannot read this work group only guide.";
                default -> "Needs space access: not a member of this private topic space."
                        + (canGrant ? "" : " Ask a space admin to add them.");
            };
            out.println("            <li><strong>" + esc(gap.displayName()) + "</strong> (" + esc(gap.groupName())
                    + "): " + esc(why));
            if (canGrant && "not_space_member".equals(gap.reason())) {
                out.println("              <form class=\"aira-inline-form\" method=\"post\" action=\"" + page.action
                        + "\">");
                hidden(out, page, roundId);
                out.println("              <input type=\"hidden\" name=\"userId\" value=\"" + gap.userId() + "\">");
                out.println("              <button class=\"aira-button aira-button--small\" type=\"submit\""
                        + " name=\"intent\" value=\"grantAndAdd\">Give space access and add</button>");
                out.println("              </form>");
            }
            out.println("            </li>");
        }
        out.println("          </ul>");
    }

    static String sourcesLine(JSONArray sources) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < sources.length(); i++) {
            JSONObject source = sources.getJSONObject(i);
            String level = switch (source.optString("level")) {
                case "group" -> "Group";
                case "reviewer" -> "Reviewers";
                default -> "Both";
            };
            parts.add(source.optString("name") + " (" + level + ")");
        }
        return String.join(", ", parts);
    }

    static String summaryLine(JSONObject counts) {
        List<String> parts = new ArrayList<>();
        parts.add(ReviewTimes.count(counts.optInt("reviewers"), "reviewer", "reviewers"));
        List<String> statuses = new ArrayList<>();
        addCount(statuses, counts.optInt("complete"), "complete");
        addCount(statuses, counts.optInt("started"), "started");
        addCount(statuses, counts.optInt("notStarted"), "not started");
        addCount(statuses, counts.optInt("invited"), "invited");
        addCount(statuses, counts.optInt("notThisRound"), "stepped out");
        String head = parts.get(0) + (statuses.isEmpty() ? "" : ": " + String.join(", ", statuses));
        List<String> line = new ArrayList<>();
        line.add(head);
        line.add(ReviewTimes.count(counts.optInt("comments"), "comment", "comments"));
        line.add(ReviewTimes.count(counts.optInt("openSummaries"), "open overall review", "open overall reviews"));
        if (counts.optInt("questions") > 0 || counts.optInt("resolvedQuestions") > 0) {
            line.add(ReviewTimes.count(counts.optInt("questions"), "open question", "open questions") + " ("
                    + counts.optInt("requiredQuestions") + " required), " + counts.optInt("resolvedQuestions")
                    + " resolved");
        }
        return String.join(" · ", line);
    }

    private static void addCount(List<String> parts, int n, String label) {
        if (n > 0) {
            parts.add(n + " " + label);
        }
    }

    private static void meta(PrintWriter out, String term, String value) {
        out.println("            <div class=\"aira-cluster\"><dt class=\"aira-meta\">" + esc(term) + "</dt><dd>"
                + esc(value) + "</dd></div>");
    }

    private void roster(PrintWriter out, Page page, JSONObject round, boolean editable) {
        JSONArray reviewers = round.getJSONArray("reviewers");
        if (reviewers.isEmpty()) {
            out.println("          <p class=\"aira-meta\">No reviewers yet.</p>");
            return;
        }
        int required = round.getJSONObject("counts").optInt("requiredQuestions");
        out.println("          <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table aira-table--compact\">");
        out.println("              <caption class=\"aira-visually-hidden\">Reviewers in " + esc(roundTitle(round))
                + "</caption>");
        out.println("              <thead><tr><th scope=\"col\">Reviewer</th><th scope=\"col\">Status</th>"
                + "<th scope=\"col\" class=\"aira-table__cell--numeric\">Comments</th>"
                + (required > 0 ? "<th scope=\"col\">Required answered</th>" : "")
                + "<th scope=\"col\">Last activity</th><th scope=\"col\">Overall comment</th>"
                + (editable ? "<th scope=\"col\"><span class=\"aira-visually-hidden\">Actions</span></th>" : "")
                + "</tr></thead>");
        out.println("              <tbody>");
        for (int i = 0; i < reviewers.length(); i++) {
            JSONObject row = reviewers.getJSONObject(i);
            JSONObject user = row.getJSONObject("user");
            String status = row.optString("status");
            List<String> notes = new ArrayList<>();
            if (row.optBoolean("optedOutOfFuture")) {
                notes.add("asked not to be included in future rounds");
            }
            if (row.optBoolean("carriedForward")) {
                notes.add("carried forward");
            }
            out.println("                <tr>");
            out.println("                  <th scope=\"row\" class=\"aira-table__cell--primary\">"
                    + esc(user.optString("displayName")) + (user.isNull("organization") ? ""
                            : "<br><span class=\"aira-meta\">" + esc(user.optString("organization")) + "</span>")
                    + (notes.isEmpty() ? "" : "<br><span class=\"aira-meta\">" + esc(String.join("; ", notes))
                            + "</span>")
                    + "</th>");
            out.println("                  <td>" + statusBadge(status, row.optBoolean("completedAfterClose")) + "</td>");
            out.println("                  <td class=\"aira-table__cell--numeric\">" + row.optInt("commentCount")
                    + "</td>");
            if (required > 0) {
                out.println("                  <td>" + row.optInt("requiredAnswered") + " of " + required + "</td>");
            }
            out.println("                  <td class=\"aira-table__cell--date\">"
                    + esc(shortTime(row.optString("lastActivityAt", null), page.zone)) + "</td>");
            if (row.isNull("summaryCommentId")) {
                out.println("                  <td class=\"aira-meta\">None yet</td>");
            } else {
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + page.contextPath
                        + "/guide/open?doc=" + enc(page.key) + "&amp;comment=" + row.optLong("summaryCommentId")
                        + "\">Read</a></td>");
            }
            if (editable) {
                out.println("                  <td class=\"aira-table__cell--actions\">");
                if (!user.isNull("userId")) {
                    out.println("                    <form method=\"post\" action=\"" + page.action + "\">");
                    hidden(out, page, round.optLong("roundId"));
                    out.println("                      <input type=\"hidden\" name=\"userId\" value=\""
                            + user.optLong("userId") + "\">");
                    out.println("                      <button class=\"aira-button aira-button--secondary aira-button--small\""
                            + " type=\"submit\" name=\"intent\" value=\"removeReviewer\">Remove</button>");
                    out.println("                    </form>");
                }
                out.println("                  </td>");
            }
            out.println("                </tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("          </div>");
    }

    private static String statusBadge(String status, boolean afterClose) {
        String variant = switch (status) {
            case "COMPLETE" -> "success";
            case "STARTED" -> "info";
            case "NOT_THIS_ROUND" -> "subtle";
            default -> "outline";
        };
        return "<span class=\"aira-badge aira-badge--" + variant + "\">" + esc(ReviewTimes.statusLabel(status, afterClose))
                + "</span>";
    }

    // ------------------------------------------------------------------
    // Questions (rounds design 9 and 10)
    // ------------------------------------------------------------------

    private void questions(PrintWriter out, Page page, JSONObject round, JSONArray questions, boolean finished) {
        if (questions.isEmpty()) {
            return;
        }
        long roundId = round.optLong("roundId");
        out.println("          <h3 class=\"aira-subsection-title\">Questions</h3>");
        out.println("          <p class=\"aira-meta\">In the order they were asked. The guide shows them in reading order.</p>");
        for (int i = 0; i < questions.length(); i++) {
            JSONObject question = questions.getJSONObject(i);
            question(out, page, round, roundId, question, finished);
        }
    }

    private void question(PrintWriter out, Page page, JSONObject round, long roundId, JSONObject question,
            boolean finished) {
        String state = question.optString("state");
        boolean open = ReviewRows.Q_OPEN.equals(state);
        boolean withdrawn = ReviewRows.Q_WITHDRAWN.equals(state);
        long questionId = question.optLong("questionId");
        out.println("          <article class=\"aira-stack aira-stack--compact topic-reference-guide\" id=\"question-"
                + questionId + "\">");
        out.println("            <div class=\"aira-cluster\">");
        out.println("              <h4 class=\"aira-subsection-title\">" + esc(question.optString("text")) + "</h4>");
        out.println("              <span class=\"aira-badge aira-badge--" + (question.optBoolean("required") ? "warning"
                : "subtle") + "\">" + (question.optBoolean("required") ? "Required" : "Optional") + "</span>");
        if (!open) {
            out.println("              <span class=\"aira-badge aira-badge--" + (withdrawn ? "danger" : "success") + "\">"
                    + (withdrawn ? "Withdrawn" : "Resolved") + "</span>");
        }
        out.println("            </div>");
        out.println("            <p class=\"aira-meta\">" + esc(place(question)) + " · "
                + esc(ReviewTimes.typeLabel(question.optString("type")))
                + (question.optBoolean("allowOther") ? " with Other" : "")
                + (question.isNull("copiedFromQuestionId") ? "" : " · copied from the previous round") + "</p>");
        if (!question.isNull("resolutionNote")) {
            out.println("            <p><strong>Resolution:</strong> " + esc(question.optString("resolutionNote")) + "</p>");
        }
        JSONObject tally = question.optJSONObject("tally");
        if (tally != null) {
            out.println("            <p>" + esc(tallyLine(question, tally)) + "</p>");
            answers(out, page, question);
        }
        questionControls(out, page, round, roundId, question, finished);
        out.println("          </article>");
    }

    private static String place(JSONObject question) {
        String anchor = question.optString("anchor");
        if (ReviewRows.DOCUMENT_ANCHOR.equals(anchor)) {
            return "Whole document";
        }
        String snippet = question.isNull("snippet") ? null : question.optString("snippet");
        return "At #" + anchor + (snippet == null || snippet.isBlank() ? "" : " (\"" + snippet + "\")");
    }

    /** "Yes 4, No 1, not answered 2", or "3 text answers, not answered 2". */
    static String tallyLine(JSONObject question, JSONObject tally) {
        List<String> parts = new ArrayList<>();
        String type = question.optString("type").toUpperCase(Locale.ROOT);
        if (ReviewRows.SHORT_TEXT.equals(type) || ReviewRows.LONG_TEXT.equals(type)) {
            parts.add(ReviewTimes.count(tally.optInt("answered"), "text answer", "text answers"));
        } else {
            Map<String, String> names = new LinkedHashMap<>();
            JSONArray options = question.optJSONArray("options");
            for (int i = 0; options != null && i < options.length(); i++) {
                names.put(options.getJSONObject(i).optString("key"), options.getJSONObject(i).optString("text"));
            }
            names.put("other", "Other");
            JSONArray choices = tally.optJSONArray("choices");
            for (int i = 0; choices != null && i < choices.length(); i++) {
                JSONObject choice = choices.getJSONObject(i);
                String key = choice.optString("key");
                parts.add(names.getOrDefault(key, key) + " " + choice.optInt("count"));
            }
        }
        parts.add("not answered " + tally.optInt("notAnswered"));
        return String.join(", ", parts);
    }

    private void answers(PrintWriter out, Page page, JSONObject question) {
        JSONArray answers = question.optJSONArray("answers");
        JSONArray missing = question.optJSONArray("notAnsweredBy");
        if ((answers == null || answers.isEmpty()) && (missing == null || missing.isEmpty())) {
            return;
        }
        Map<String, String> names = new HashMap<>();
        JSONArray options = question.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            names.put(options.getJSONObject(i).optString("key"), options.getJSONObject(i).optString("text"));
        }
        out.println("            <details>");
        out.println("              <summary>Answers by reviewer</summary>");
        out.println("              <ul class=\"aira-stack aira-stack--compact\">");
        for (int i = 0; answers != null && i < answers.length(); i++) {
            JSONObject answer = answers.getJSONObject(i);
            out.println("                <li><strong>" + esc(answer.getJSONObject("user").optString("displayName"))
                    + ":</strong> " + esc(answerText(answer, names))
                    + (answer.isNull("note") ? "" : " <span class=\"aira-meta\">Note: " + esc(answer.optString("note"))
                            + "</span>")
                    + " <span class=\"aira-meta\">" + esc(shortTime(answer.optString("updatedAt", null), page.zone))
                    + "</span></li>");
        }
        out.println("              </ul>");
        if (missing != null && !missing.isEmpty()) {
            List<String> people = new ArrayList<>();
            for (int i = 0; i < missing.length(); i++) {
                people.add(missing.getJSONObject(i).optString("displayName"));
            }
            out.println("              <p class=\"aira-meta\">Not answered yet: " + esc(String.join(", ", people)) + "</p>");
        }
        out.println("            </details>");
    }

    static String answerText(JSONObject answer, Map<String, String> optionNames) {
        if (!answer.isNull("text")) {
            return answer.optString("text");
        }
        List<String> parts = new ArrayList<>();
        JSONArray choices = answer.optJSONArray("choices");
        for (int i = 0; choices != null && i < choices.length(); i++) {
            String key = choices.getString(i);
            if ("yes".equals(key) && !optionNames.containsKey(key)) {
                parts.add("Yes");
            } else if ("no".equals(key) && !optionNames.containsKey(key)) {
                parts.add("No");
            } else if ("other".equals(key)) {
                parts.add("Other: " + answer.optString("otherText", ""));
            } else {
                parts.add(optionNames.getOrDefault(key, key));
            }
        }
        return parts.isEmpty() ? "(no options chosen)" : String.join("; ", parts);
    }

    private void questionControls(PrintWriter out, Page page, JSONObject round, long roundId, JSONObject question,
            boolean finished) {
        String state = question.optString("state");
        if (ReviewRows.Q_WITHDRAWN.equals(state)) {
            return;
        }
        long questionId = question.optLong("questionId");
        String updatedAt = question.optString("updatedAt", "");
        boolean open = ReviewRows.Q_OPEN.equals(state);
        out.println("            <div class=\"aira-cluster\">");
        if (open) {
            out.println("              <details>");
            out.println("                <summary>Resolve</summary>");
            out.println("                <form class=\"aira-stack aira-stack--compact\" method=\"post\" action=\""
                    + page.action + "\">");
            questionHidden(out, page, roundId, questionId, updatedAt);
            out.println("                  <div class=\"aira-field\"><label class=\"aira-label\" for=\"resolve-"
                    + questionId + "\">Resolution note</label>");
            out.println("                  <input class=\"aira-input\" id=\"resolve-" + questionId
                    + "\" name=\"resolutionNote\" maxlength=\"500\" required placeholder=\"Decided: option B.\"></div>");
            out.println("                  <p class=\"aira-field-help\">Reviewers see the note with the question."
                    + " A resolved question takes no more answers and can be reopened.</p>");
            out.println("                  <p><button class=\"aira-button aira-button--primary aira-button--small\""
                    + " type=\"submit\" name=\"intent\" value=\"resolve\">Resolve</button></p>");
            out.println("                </form>");
            out.println("              </details>");
        } else if (!finished) {
            smallForm(out, page, roundId, questionId, updatedAt, "reopen", "Reopen", null);
        }
        if (!finished && open) {
            boolean required = question.optBoolean("required");
            smallForm(out, page, roundId, questionId, updatedAt, "setRequired",
                    required ? "Make optional" : "Make required",
                    "<input type=\"hidden\" name=\"required\" value=\"" + (!required) + "\">");
        }
        if (!finished) {
            out.println("              <details>");
            out.println("                <summary>Withdraw</summary>");
            out.println("                <form class=\"aira-stack aira-stack--compact\" method=\"post\" action=\""
                    + page.action + "\">");
            questionHidden(out, page, roundId, questionId, updatedAt);
            out.println("                  <p>Withdraw this question? Reviewers stop seeing it; its answers stay here."
                    + " To change a question someone has answered, withdraw it and ask a new one.</p>");
            out.println("                  <p><button class=\"aira-button aira-button--secondary aira-button--small\""
                    + " type=\"submit\" name=\"intent\" value=\"withdraw\">Withdraw</button></p>");
            out.println("                </form>");
            out.println("              </details>");
            editQuestionForm(out, page, round, roundId, question);
        }
        out.println("            </div>");
    }

    private void smallForm(PrintWriter out, Page page, long roundId, long questionId, String updatedAt, String intent,
            String label, String extra) {
        out.println("              <form method=\"post\" action=\"" + page.action + "\">");
        questionHidden(out, page, roundId, questionId, updatedAt);
        if (extra != null) {
            out.println("                " + extra);
        }
        out.println("                <button class=\"aira-button aira-button--secondary aira-button--small\""
                + " type=\"submit\" name=\"intent\" value=\"" + intent + "\">" + esc(label) + "</button>");
        out.println("              </form>");
    }

    private void editQuestionForm(PrintWriter out, Page page, JSONObject round, long roundId, JSONObject question) {
        long questionId = question.optLong("questionId");
        boolean locked = question.optBoolean("locked");
        String prefix = "q" + questionId + "-";
        out.println("              <details>");
        out.println("                <summary>" + (locked ? "Move" : "Edit") + "</summary>");
        out.println("                <form class=\"aira-stack aira-stack--compact\" method=\"post\" action=\""
                + page.action + "\">");
        questionHidden(out, page, roundId, questionId, question.optString("updatedAt", ""));
        out.println("                  <input type=\"hidden\" name=\"locked\" value=\"" + locked + "\">");
        out.println("                  <input type=\"hidden\" name=\"currentAnchor\" value=\""
                + esc(question.optString("anchor")) + "\">");
        placeField(out, page, round.optString("label"), prefix, question.optString("anchor"));
        if (locked) {
            out.println("                  <p class=\"aira-field-help\">Someone has answered, so the wording, kind of"
                    + " answer and options are locked. The place can still change.</p>");
        } else {
            questionContentFields(out, prefix, question.optString("text"), question.optString("type"),
                    optionLines(question), question.optBoolean("allowOther"));
        }
        out.println("                  <p><button class=\"aira-button aira-button--primary aira-button--small\""
                + " type=\"submit\" name=\"intent\" value=\"editQuestion\">Save question</button></p>");
        out.println("                </form>");
        out.println("              </details>");
    }

    private static String optionLines(JSONObject question) {
        String type = question.optString("type").toUpperCase(Locale.ROOT);
        if (!ReviewRows.CHOOSE_ONE.equals(type) && !ReviewRows.CHOOSE_ANY.equals(type)) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        JSONArray options = question.optJSONArray("options");
        for (int i = 0; options != null && i < options.length(); i++) {
            lines.add(options.getJSONObject(i).optString("text"));
        }
        return String.join("\n", lines);
    }

    private void addQuestionForm(PrintWriter out, Page page, JSONObject round, JSONArray questions) {
        long roundId = round.optLong("roundId");
        int live = 0;
        for (int i = 0; i < questions.length(); i++) {
            if (!ReviewRows.Q_WITHDRAWN.equals(questions.getJSONObject(i).optString("state"))) {
                live++;
            }
        }
        if (live >= 20) {
            out.println("          <p class=\"aira-meta\">This round has 20 questions, the most a round can have.</p>");
            return;
        }
        boolean reopen = "addQuestion".equals(page.failedIntent)
                && String.valueOf(roundId).equals(page.request.getParameter("roundId"));
        String prefix = "new" + roundId + "-";
        out.println("          <details" + (reopen ? " open" : "") + ">");
        out.println("            <summary>Ask a question</summary>");
        out.println("            <form class=\"aira-stack\" method=\"post\" action=\"" + page.action + "\">");
        hidden(out, page, roundId);
        out.println("              <p class=\"aira-field-help\">One countable answer from each reviewer, at the place in"
                + " the guide it is about. Reviewers see each other's answers only after answering.</p>");
        placeField(out, page, round.optString("label"), prefix,
                reopen ? page.kept("place", ReviewRows.DOCUMENT_ANCHOR) : ReviewRows.DOCUMENT_ANCHOR);
        questionContentFields(out, prefix, reopen ? page.kept("text", "") : "",
                reopen ? page.kept("type", "yes_no") : "yes_no", reopen ? page.kept("options", "") : "",
                reopen && page.request.getParameter("allowOther") != null);
        boolean required = reopen && page.request.getParameter("required") != null;
        out.println("              <label class=\"aira-check\"><input type=\"checkbox\" name=\"required\""
                + (required ? " checked" : "") + "> Required: a reviewer is not finished until they answer it</label>");
        out.println("              <p><button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"intent\""
                + " value=\"addQuestion\">Add question</button></p>");
        out.println("            </form>");
        out.println("          </details>");
    }

    private void placeField(PrintWriter out, Page page, String label, String prefix, String current) {
        List<GuideAnchors.Heading> headings = page.anchors(label);
        boolean known = ReviewRows.DOCUMENT_ANCHOR.equals(current)
                || headings.stream().anyMatch(h -> h.anchor().equals(current));
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "place\">Place in the guide</label>");
        out.println("                <select class=\"aira-select\" id=\"" + prefix + "place\" name=\"place\">");
        out.println("                  <option value=\"_document\"" + (ReviewRows.DOCUMENT_ANCHOR.equals(current)
                ? " selected" : "") + ">Whole document</option>");
        for (GuideAnchors.Heading heading : headings) {
            String indent = "  ".repeat(Math.max(0, heading.level() - 2));
            out.println("                  <option value=\"" + esc(heading.anchor()) + "\""
                    + (heading.anchor().equals(current) ? " selected" : "") + ">" + indent + esc(heading.text())
                    + "</option>");
        }
        out.println("                  <option value=\"other\"" + (!known ? " selected" : "")
                + ">Another anchor (type it below)</option>");
        out.println("                </select>");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "other\">Anchor name, if another</label>");
        out.println("                <input class=\"aira-input\" id=\"" + prefix + "other\" name=\"otherAnchor\""
                + " maxlength=\"100\" value=\"" + (known ? "" : esc(current)) + "\">");
        out.println("                <p class=\"aira-field-help\">" + (headings.isEmpty()
                ? "This version is not hosted on InteropHub, so its sections cannot be listed. Use a heading's id or an"
                        + " explicit anchor from the guide."
                : "The sections listed come from " + esc(label) + " as hosted on InteropHub.") + "</p>");
        out.println("              </div>");
    }

    private static void questionContentFields(PrintWriter out, String prefix, String text, String type, String options,
            boolean allowOther) {
        String current = type == null ? "yes_no" : type.toLowerCase(Locale.ROOT);
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "text\">Question</label>");
        out.println("                <input class=\"aira-input\" id=\"" + prefix + "text\" name=\"text\" maxlength=\"300\""
                + " required value=\"" + esc(text) + "\">");
        out.println("                <p class=\"aira-field-help\">One sentence, at most 300 characters.</p>");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "type\">Answer</label>");
        out.println("                <select class=\"aira-select\" id=\"" + prefix + "type\" name=\"type\">");
        for (String[] choice : new String[][] {{"yes_no", "Yes or no"}, {"choose_one", "Choose one option"},
                {"choose_any", "Choose any options (checkboxes)"}, {"short_text", "Short text (one line)"},
                {"long_text", "Long text"}}) {
            out.println("                  <option value=\"" + choice[0] + "\"" + (choice[0].equals(current)
                    ? " selected" : "") + ">" + choice[1] + "</option>");
        }
        out.println("                </select>");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "options\">Options, one per line</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"" + prefix + "options\" name=\"options\""
                + " rows=\"4\">" + esc(options) + "</textarea>");
        out.println("                <p class=\"aira-field-help\">For the choice answers only: 2 to 12 options, each at"
                + " most 200 characters.</p>");
        out.println("              </div>");
        out.println("              <label class=\"aira-check\"><input type=\"checkbox\" name=\"allowOther\""
                + (allowOther ? " checked" : "") + "> Add an \"Other\" option with a text box (choice answers only)</label>");
    }

    private static void questionHidden(PrintWriter out, Page page, long roundId, long questionId, String updatedAt) {
        out.println("                  <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(page.csrf) + "\">");
        out.println("                  <input type=\"hidden\" name=\"document\" value=\"" + esc(page.key) + "\">");
        out.println("                  <input type=\"hidden\" name=\"roundId\" value=\"" + roundId + "\">");
        out.println("                  <input type=\"hidden\" name=\"questionId\" value=\"" + questionId + "\">");
        if (updatedAt != null && !updatedAt.isBlank()) {
            out.println("                  <input type=\"hidden\" name=\"expectedUpdatedAt\" value=\"" + esc(updatedAt)
                    + "\">");
        }
    }

    private static void hidden(PrintWriter out, Page page, Long roundId) {
        out.println("              <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(page.csrf) + "\">");
        out.println("              <input type=\"hidden\" name=\"document\" value=\"" + esc(page.key) + "\">");
        if (roundId != null) {
            out.println("              <input type=\"hidden\" name=\"roundId\" value=\"" + roundId + "\">");
        }
    }

    // ------------------------------------------------------------------
    // New comments since yesterday (rounds design 9)
    // ------------------------------------------------------------------

    private void activity(PrintWriter out, Page page, long roundId) {
        RoundRow round = reviews.roundFor(page.viewer.user, page.key, roundId);
        GuideReviewService.Activity activity = reviews.activitySince(round, LocalDateTime.now().minusDays(1));
        out.println("          <h3 class=\"aira-subsection-title\">New comments since yesterday</h3>");
        if (activity.isEmpty()) {
            out.println("          <p class=\"aira-meta\">No new comments or answers in the last day.</p>");
            return;
        }
        out.println("          <ul class=\"aira-stack aira-stack--compact\">");
        for (GuideReviewService.CommentLine comment : activity.comments()) {
            String where = ReviewRows.DOCUMENT_ANCHOR.equals(comment.anchor()) ? "Whole document"
                    : comment.anchor() == null ? "Not placed" : "#" + comment.anchor();
            out.println("            <li><a class=\"aira-inline-link\" href=\"" + page.contextPath + "/guide/open?doc="
                    + enc(page.key) + "&amp;comment=" + comment.commentId() + "\">" + esc(where) + "</a> · "
                    + (comment.reply() ? "reply from " : "") + esc(comment.author()) + ": " + esc(excerpt(comment.text()))
                    + "</li>");
        }
        for (GuideReviewService.AnswerLine answer : activity.answers()) {
            out.println("            <li><a class=\"aira-inline-link\" href=\"#question-" + answer.questionId()
                    + "\">Answer</a> · " + esc(answer.author()) + " on \"" + esc(excerpt(answer.questionText()))
                    + "\": " + esc(excerpt(answer.answer()))
                    + (answer.note() == null ? "" : " <span class=\"aira-meta\">Note: " + esc(excerpt(answer.note()))
                            + "</span>") + "</li>");
        }
        out.println("          </ul>");
    }

    private static String excerpt(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > 140 ? flat.substring(0, 137) + "..." : flat;
    }

    // ------------------------------------------------------------------
    // Round forms: start, edit, add reviewers, cancel
    // ------------------------------------------------------------------

    private void startForm(PrintWriter out, Page page, JSONObject previous) {
        ZoneId zone = page.zone;
        boolean reopen = "create".equals(page.failedIntent);
        LocalDateTime now = LocalDateTime.now().withSecond(0).withNano(0);
        LocalDateTime close = now.plusDays(7);
        LocalDateTime remind = close.minusDays(2);
        Map<Long, List<String>> signals = reviews.signalNotes(page.viewer.document.id());

        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"start-round-title\">");
        out.println("        <details" + (reopen || previous == null ? " open" : "") + ">");
        out.println("          <summary class=\"aira-section-card__header\"><span class=\"aira-section-card__title\""
                + " id=\"start-round-title\">Start a review round</span></summary>");
        out.println("          <form class=\"aira-section-card__body aira-stack\" method=\"post\" action=\""
                + page.action + "\">");
        hidden(out, page, null);

        // 1. Label
        JSONArray known = labelList(page.viewer.user, page.key);
        String chosenLabel = page.kept("label", currentLabel(known));
        out.println("          <div class=\"aira-field\">");
        out.println("            <label class=\"aira-label\" for=\"start-label\">Version to review</label>");
        out.println("            <select class=\"aira-select\" id=\"start-label\" name=\"label\" required>");
        for (int i = 0; i < known.length(); i++) {
            String label = known.getJSONObject(i).optString("label");
            out.println("              <option value=\"" + esc(label) + "\"" + (label.equals(chosenLabel) ? " selected" : "")
                    + ">" + esc(label) + "</option>");
        }
        out.println("            </select>");
        out.println("            <p class=\"aira-field-help\">It needs a hosted upload or a registered URL, and comments"
                + " must be open on it.</p>");
        out.println("          </div>");

        // 2. Times
        out.println("          <fieldset class=\"aira-fieldset aira-stack aira-stack--compact\">");
        out.println("            <legend>When</legend>");
        String when = page.kept("when", "open");
        out.println("            <label class=\"aira-radio\"><input type=\"radio\" name=\"when\" value=\"open\""
                + ("open".equals(when) ? " checked" : "") + "> Open now</label>");
        out.println("            <label class=\"aira-radio\"><input type=\"radio\" name=\"when\" value=\"plan\""
                + ("plan".equals(when) ? " checked" : "") + "> Save as Planned, opening at the start time</label>");
        timeField(out, "start-starts", "startsAt", "Start (for a planned round)",
                page.kept("startsAt", ReviewTimes.inputValue(now.plusDays(1), zone)));
        timeField(out, "start-remind", "remindAt", "Reminder", page.kept("remindAt", ReviewTimes.inputValue(remind, zone)));
        timeField(out, "start-close", "closesAt", "Close", page.kept("closesAt", ReviewTimes.inputValue(close, zone)));
        out.println("            <p class=\"aira-field-help\">In " + esc(zone.getId()) + ". Reviewers see the close"
                + " time in their own time zone.</p>");
        out.println("          </fieldset>");

        // 3. Round author
        authorField(out, page, "start-author", page.viewer.user.getUserId());

        // 4. Focus
        out.println("          <div class=\"aira-field\">");
        out.println("            <label class=\"aira-label\" for=\"start-focus\">Round focus (optional)</label>");
        out.println("            <textarea class=\"aira-textarea\" id=\"start-focus\" name=\"focus\" maxlength=\"1000\""
                + " rows=\"3\">" + esc(page.kept("focus", "")) + "</textarea>");
        out.println("            <p class=\"aira-field-help\">Shown to reviewers in the guide and the emails: what"
                + " \"ready\" means for this round.</p>");
        out.println("          </div>");

        // 5. Reviewers: carry-forward and the picker
        out.println("          <fieldset class=\"aira-fieldset aira-stack aira-stack--compact\">");
        out.println("            <legend>Reviewers</legend>");
        if (previous != null) {
            carryForward(out, page, previous, signals, reopen);
        }
        PersonPickerRenderer.render(out, page.contextPath, new PersonPickerRenderer.Config(ReviewRoundPickerContext.KEY,
                page.viewer.document.id(), "startPicker", true, "Add reviewers",
                pickerService.gate(new ReviewRoundPickerContext(), page.viewer.document.id(), page.viewer.user)));
        smallGroupField(out, page, "start");
        out.println("          </fieldset>");

        // 6. Confirmation
        String defaultMode = defaultConfirmMode(previous);
        String mode = page.kept("confirmMode", defaultMode);
        out.println("          <fieldset class=\"aira-fieldset aira-stack aira-stack--compact\">");
        out.println("            <legend>Confirmation</legend>");
        out.println("            <label class=\"aira-radio\"><input type=\"radio\" name=\"confirmMode\" value=\"new_only\""
                + ("new_only".equals(mode) ? " checked" : "") + "> Ask only new reviewers to confirm</label>");
        out.println("            <label class=\"aira-radio\"><input type=\"radio\" name=\"confirmMode\" value=\"everyone\""
                + ("everyone".equals(mode) ? " checked" : "") + "> Ask everyone to confirm</label>");
        out.println("            <p class=\"aira-field-help\">" + ("new_only".equals(defaultMode)
                ? "The last round closed less than 90 days ago, so carried-forward reviewers get a short notice by default."
                : "The last round closed 90 or more days ago (or there was none), so everyone is asked to confirm by default.")
                + "</p>");
        out.println("          </fieldset>");

        // 7. Questions to copy
        if (previous != null) {
            copyQuestions(out, page, previous, reopen);
        }
        out.println("          <p class=\"aira-field-help\">You can add questions once the round is saved.</p>");
        out.println("          <p><button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"intent\""
                + " value=\"create\">Start the round</button></p>");
        out.println("          </form>");
        out.println("        </details>");
        out.println("      </section>");
    }

    private void carryForward(PrintWriter out, Page page, JSONObject previous, Map<Long, List<String>> signals,
            boolean reopen) {
        JSONArray reviewers = previous.getJSONArray("reviewers");
        List<String> kept = reopen ? values(page.request, "carry") : null;
        boolean any = false;
        for (int i = 0; i < reviewers.length(); i++) {
            JSONObject row = reviewers.getJSONObject(i);
            JSONObject user = row.getJSONObject("user");
            if (user.isNull("userId") || row.optBoolean("optedOutOfFuture")) {
                continue; // "Remove me from future review rounds": not offered at all (rounds design 4, step 5)
            }
            if (!any) {
                out.println("            <p class=\"aira-meta\">From " + esc(roundTitle(previous))
                        + ". People who stepped out of it are listed but not checked.</p>");
                any = true;
            }
            long userId = user.optLong("userId");
            boolean checked = kept != null ? kept.contains(String.valueOf(userId))
                    : !"NOT_THIS_ROUND".equals(row.optString("status"));
            List<String> notes = signals.getOrDefault(userId, List.of());
            out.println("            <label class=\"aira-check\"><input type=\"checkbox\" name=\"carry\" value=\"" + userId
                    + "\"" + (checked ? " checked" : "") + "> " + esc(user.optString("displayName"))
                    + (notes.isEmpty() ? "" : " <span class=\"aira-meta\">" + esc(String.join("; ", notes)) + "</span>")
                    + "</label>");
        }
        if (!any) {
            out.println("            <p class=\"aira-meta\">No one from " + esc(roundTitle(previous))
                    + " can be carried forward.</p>");
        }
    }

    private void copyQuestions(PrintWriter out, Page page, JSONObject previous, boolean reopen) {
        JSONArray questions = reviews.questions(page.viewer.user, page.key, previous.optLong("roundId"))
                .getJSONArray("questions");
        List<JSONObject> offered = new ArrayList<>();
        for (int i = 0; i < questions.length(); i++) {
            if (!ReviewRows.Q_WITHDRAWN.equals(questions.getJSONObject(i).optString("state"))) {
                offered.add(questions.getJSONObject(i));
            }
        }
        if (offered.isEmpty()) {
            return;
        }
        List<String> kept = reopen ? values(page.request, "copyQuestionId") : null;
        out.println("          <fieldset class=\"aira-fieldset aira-stack aira-stack--compact\">");
        out.println("            <legend>Questions to copy from " + esc(roundTitle(previous)) + "</legend>");
        for (JSONObject question : offered) {
            long id = question.optLong("questionId");
            boolean checked = kept != null ? kept.contains(String.valueOf(id))
                    : ReviewRows.Q_OPEN.equals(question.optString("state"));
            out.println("            <label class=\"aira-check\"><input type=\"checkbox\" name=\"copyQuestionId\" value=\""
                    + id + "\"" + (checked ? " checked" : "") + "> " + esc(question.optString("text"))
                    + " <span class=\"aira-meta\">" + (question.optBoolean("required") ? "Required" : "Optional")
                    + (ReviewRows.Q_RESOLVED.equals(question.optString("state")) ? " · resolved" : "") + "</span></label>");
        }
        out.println("            <p class=\"aira-field-help\">Copies start with no answers.</p>");
        out.println("          </fieldset>");
    }

    /** Rounds design 4, step 6, as the service decides it. */
    static String defaultConfirmMode(JSONObject previous) {
        if (previous == null || previous.isNull("closesAt")) {
            return "everyone";
        }
        LocalDateTime closed = ApiTime.parse(previous.getString("closesAt"));
        return closed.isAfter(LocalDateTime.now().minusDays(90)) ? "new_only" : "everyone";
    }

    private static String currentLabel(JSONArray labels) {
        for (int i = 0; i < labels.length(); i++) {
            if ("current".equalsIgnoreCase(labels.getJSONObject(i).optString("display"))) {
                return labels.getJSONObject(i).optString("label");
            }
        }
        return labels.isEmpty() ? null : labels.getJSONObject(labels.length() - 1).optString("label");
    }

    private void authorField(PrintWriter out, Page page, String id, long selected) {
        List<GuideReviewService.AuthorChoice> choices = reviews.authorChoices(page.viewer.user, page.key, selected);
        long chosen = selected;
        String kept = page.kept("roundAuthorUserId", null);
        if (kept != null) {
            try {
                chosen = Long.parseLong(kept);
            } catch (NumberFormatException ignored) {
                // keep the default
            }
        }
        out.println("          <div class=\"aira-field\">");
        out.println("            <label class=\"aira-label\" for=\"" + id + "\">Round author</label>");
        out.println("            <select class=\"aira-select\" id=\"" + id + "\" name=\"roundAuthorUserId\">");
        for (GuideReviewService.AuthorChoice choice : choices) {
            out.println("              <option value=\"" + choice.userId() + "\"" + (choice.userId() == chosen
                    ? " selected" : "") + ">" + esc(choice.displayName()) + "</option>");
        }
        out.println("            </select>");
        out.println("            <p class=\"aira-field-help\">A champion or staff member of the topic. Overall comments"
                + " and the round's emails go to them.</p>");
        out.println("          </div>");
    }

    private static void timeField(PrintWriter out, String id, String name, String label, String value) {
        out.println("            <div class=\"aira-field\">");
        out.println("              <label class=\"aira-label\" for=\"" + id + "\">" + esc(label) + "</label>");
        out.println("              <input class=\"aira-input\" type=\"datetime-local\" id=\"" + id + "\" name=\"" + name
                + "\" value=\"" + esc(value) + "\">");
        out.println("            </div>");
    }

    private void editForm(PrintWriter out, Page page, JSONObject round) {
        long roundId = round.optLong("roundId");
        boolean planned = ReviewRows.PLANNED.equals(round.optString("state"));
        boolean reopen = "update".equals(page.failedIntent)
                && String.valueOf(roundId).equals(page.request.getParameter("roundId"));
        String prefix = "edit" + roundId + "-";
        out.println("          <details" + (reopen ? " open" : "") + ">");
        out.println("            <summary>Edit the round</summary>");
        out.println("            <form class=\"aira-stack\" method=\"post\" action=\"" + page.action + "\">");
        hidden(out, page, roundId);
        out.println("              <input type=\"hidden\" name=\"expectedUpdatedAt\" value=\""
                + esc(round.optString("updatedAt", "")) + "\">");
        if (planned) {
            JSONArray known = labelList(page.viewer.user, page.key);
            String chosen = reopen ? page.kept("label", round.optString("label")) : round.optString("label");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label class=\"aira-label\" for=\"" + prefix + "label\">Version to review</label>");
            out.println("                <select class=\"aira-select\" id=\"" + prefix + "label\" name=\"label\">");
            for (int i = 0; i < known.length(); i++) {
                String label = known.getJSONObject(i).optString("label");
                out.println("                  <option value=\"" + esc(label) + "\"" + (label.equals(chosen)
                        ? " selected" : "") + ">" + esc(label) + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");
            timeField(out, prefix + "starts", "startsAt", "Start", value(page, reopen, "startsAt",
                    round.optString("startsAt", null)));
        }
        timeField(out, prefix + "remind", "remindAt", "Reminder", value(page, reopen, "remindAt",
                round.optString("remindAt", null)));
        timeField(out, prefix + "close", "closesAt", "Close", value(page, reopen, "closesAt",
                round.optString("closesAt", null)));
        if (!planned) {
            out.println("              <p class=\"aira-field-help\">Moving the close time later reopens a past-due"
                    + " round. The version and start cannot change once the round has opened.</p>");
        }
        authorField(out, page, prefix + "author", round.getJSONObject("roundAuthor").optLong("userId"));
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"" + prefix + "focus\">Round focus</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"" + prefix + "focus\" name=\"focus\""
                + " maxlength=\"1000\" rows=\"3\">" + esc(reopen ? page.kept("focus", "")
                        : round.isNull("focus") ? "" : round.optString("focus")) + "</textarea>");
        out.println("              </div>");
        out.println("              <p><button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"intent\""
                + " value=\"update\">Save the round</button></p>");
        out.println("            </form>");
        out.println("          </details>");
    }

    private static String value(Page page, boolean reopen, String name, String apiTime) {
        if (reopen) {
            return page.kept(name, "");
        }
        return apiTime == null ? "" : ReviewTimes.inputValue(ApiTime.parse(apiTime), page.zone);
    }

    /**
     * Add people from a Small Group (Small Group design 6.2): a group and Group,
     * Reviewers or Both. {@code ?smallGroup=} and {@code ?level=} choose them ahead.
     */
    private void smallGroupField(PrintWriter out, Page page, String prefix) {
        List<SmallGroupRow> groups = page.groups();
        if (groups.isEmpty()) {
            return;
        }
        String chosen = page.kept("smallGroupId", Optional.ofNullable(trim(page.request.getParameter("smallGroup")))
                .orElse(""));
        String level = page.kept("smallGroupLevel", Optional.ofNullable(trim(page.request.getParameter("level")))
                .orElse("both")).toLowerCase(Locale.ROOT);
        out.println("          <fieldset class=\"aira-fieldset aira-stack aira-stack--compact\">");
        out.println("            <legend>Add people from a Small Group</legend>");
        out.println("            <div class=\"aira-field\">");
        out.println("              <label class=\"aira-label\" for=\"" + prefix + "-group\">Small Group</label>");
        out.println("              <select class=\"aira-select\" id=\"" + prefix + "-group\" name=\"smallGroupId\">");
        out.println("                <option value=\"\">None</option>");
        for (SmallGroupRow group : groups) {
            String id = String.valueOf(group.id());
            String label = group.name() + (group.initiativeName().isBlank() ? "" : " (" + group.initiativeName() + ")")
                    + ": " + ReviewTimes.count((int) group.count(ReviewRows.LEVEL_GROUP), "in the Group", "in the Group")
                    + ", " + ReviewTimes.count((int) group.count(ReviewRows.LEVEL_REVIEWER), "Reviewer", "Reviewers");
            out.println("                <option value=\"" + id + "\"" + (id.equals(chosen) ? " selected" : "") + ">"
                    + esc(label) + "</option>");
        }
        out.println("              </select>");
        out.println("            </div>");
        for (String[] option : new String[][] {{"both", "Both"}, {"group", "Group"}, {"reviewer", "Reviewers"}}) {
            out.println("            <label class=\"aira-radio\"><input type=\"radio\" name=\"smallGroupLevel\" value=\""
                    + option[0] + "\"" + (option[0].equals(level) ? " checked" : "") + "> " + option[1] + "</label>");
        }
        out.println("            <p class=\"aira-field-help\">The group's active participants at that level are added"
                + " as Not started: choosing Group or Reviewer was already a yes to reviewing, so they get the"
                + " round-open notice, not an invitation. People who removed themselves from future review rounds on"
                + " this topic are not added. While the round is planned or open, people who join the group later"
                + " are added too.</p>");
        out.println("          </fieldset>");
    }

    private void addReviewersForm(PrintWriter out, Page page, long roundId) {
        out.println("          <details>");
        out.println("            <summary>Add reviewers</summary>");
        out.println("            <form class=\"aira-stack\" method=\"post\" action=\"" + page.action + "\">");
        hidden(out, page, roundId);
        PersonPickerRenderer.render(out, page.contextPath, new PersonPickerRenderer.Config(ReviewRoundPickerContext.KEY,
                page.viewer.document.id(), "addPicker" + roundId, true, "Reviewers to add",
                pickerService.gate(new ReviewRoundPickerContext(), page.viewer.document.id(), page.viewer.user)));
        smallGroupField(out, page, "add" + roundId);
        out.println("              <p class=\"aira-field-help\">People added to an open round get an invitation or the"
                + " round-open notice right away, as at opening.</p>");
        out.println("              <p><button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"intent\""
                + " value=\"addReviewers\">Add to the round</button></p>");
        out.println("            </form>");
        out.println("          </details>");
    }

    private void cancelForm(PrintWriter out, Page page, long roundId, boolean planned) {
        out.println("          <details>");
        out.println("            <summary>Cancel the round</summary>");
        out.println("            <form class=\"aira-stack aira-stack--compact\" method=\"post\" action=\"" + page.action
                + "\">");
        hidden(out, page, roundId);
        out.println("              <p>" + (planned ? "Cancel this planned round? It never opens and nobody is told."
                : "Cancel this round? Reviewers stop seeing it in the guide and their reminders stop. Their comments"
                        + " stay.") + "</p>");
        out.println("              <p><button class=\"aira-button aira-button--secondary\" type=\"submit\" name=\"intent\""
                + " value=\"cancel\">Cancel the round</button></p>");
        out.println("            </form>");
        out.println("          </details>");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private JSONArray labelList(User user, String documentKey) {
        try {
            return labels.list(user, documentKey).getJSONArray("labels");
        } catch (GuideApiException ex) {
            return new JSONArray();
        }
    }

    private static String time(String apiTime, ZoneId zone) {
        if (apiTime == null || apiTime.isBlank() || "null".equals(apiTime)) {
            return "";
        }
        return ReviewTimes.full(ApiTime.parse(apiTime), zone);
    }

    private static String shortTime(String apiTime, ZoneId zone) {
        if (apiTime == null || apiTime.isBlank() || "null".equals(apiTime)) {
            return "";
        }
        return ReviewTimes.shortTime(ApiTime.parse(apiTime), zone);
    }

    /** Equal to the minute: a datetime-local field carries no seconds. */
    private static boolean sameMinute(LocalDateTime stored, String apiTime) {
        if (stored == null) {
            return false;
        }
        LocalDateTime other = ApiTime.parse(apiTime);
        return stored.withSecond(0).withNano(0).equals(other.withSecond(0).withNano(0));
    }

    private static void putTime(JSONObject body, String field, String apiTime) {
        if (apiTime != null) {
            body.put(field, apiTime);
        }
    }

    private static void expected(HttpServletRequest request, JSONObject body) {
        String expected = trim(request.getParameter("expectedUpdatedAt"));
        if (expected != null) {
            body.put("expectedUpdatedAt", expected);
        }
    }

    private static List<String> values(HttpServletRequest request, String name) {
        String[] raw = request.getParameterValues(name);
        List<String> values = new ArrayList<>();
        if (raw != null) {
            for (String value : raw) {
                if (value != null && value.trim().matches("\\d{1,18}")) {
                    values.add(value.trim());
                }
            }
        }
        return values;
    }

    private static long requiredLong(HttpServletRequest request, String name) {
        Long value = optionalLong(request, name);
        if (value == null) {
            throw GuideApiException.invalidRequest("That item was not found. Reload the page and try again.");
        }
        return value;
    }

    private static Long optionalLong(HttpServletRequest request, String name) {
        String raw = trim(request.getParameter(name));
        if (raw == null || !raw.matches("\\d{1,18}")) {
            return null;
        }
        return Long.parseLong(raw);
    }

    private static String text(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null ? "" : value.trim();
    }

    private void redirect(HttpServletRequest request, HttpServletResponse response, Viewer viewer, String notice)
            throws IOException {
        response.sendRedirect(request.getContextPath() + PATH + viewer.topic.id + "?document="
                + enc(viewer.document.documentKey) + "&notice=" + enc(notice));
    }

    private Viewer viewer(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contextPath = request.getContextPath();
        Long topicId = topicId(request.getPathInfo());
        if (topicId == null) {
            response.sendRedirect(TopicSpaceLinks.topicsHref(request));
            return null;
        }
        Optional<User> authenticated = authFlowService.findAuthenticatedUser(request);
        if (authenticated.isEmpty()) {
            response.sendRedirect(contextPath + "/es/topic/" + topicId);
            return null;
        }
        User user = authenticated.get();
        TopicRow topic = registration.viewableTopic(user, topicId);
        if (topic == null || !registration.canEdit(user, topic)) {
            response.sendRedirect(contextPath + "/es/topic/" + topicId);
            return null;
        }
        List<DocumentRow> documents = registration.documentsForTopic(topicId);
        return new Viewer(user, topic, documents, selected(documents, trim(request.getParameter("document"))));
    }

    private static DocumentRow selected(List<DocumentRow> documents, String requested) {
        DocumentRow firstActive = null;
        for (DocumentRow document : documents) {
            if (requested != null && requested.equals(document.documentKey)) {
                return document;
            }
            if (firstActive == null && document.active) {
                firstActive = document;
            }
        }
        if (firstActive != null) {
            return firstActive;
        }
        return documents.isEmpty() ? null : documents.get(0);
    }

    private static Long topicId(String pathInfo) {
        if (pathInfo == null || pathInfo.isBlank() || "/".equals(pathInfo)) {
            return null;
        }
        String raw = pathInfo.startsWith("/") ? pathInfo.substring(1) : pathInfo;
        int slash = raw.indexOf('/');
        if (slash >= 0) {
            raw = raw.substring(0, slash);
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String trim(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private record Viewer(User user, TopicRow topic, List<DocumentRow> documents, DocumentRow document) {
    }
}
