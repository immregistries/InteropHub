package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ApiTime;
import org.airahub.interophub.service.GuideRegistrationService;
import org.airahub.interophub.service.GuideReviewService;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.ReviewRows;
import org.airahub.interophub.service.ReviewTimes;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * The Review rounds card on the topic page (rounds design Section 9), for people
 * who can edit the topic: each guide's open or planned round with its counts, and
 * a link to the full champion view on {@link GuideReviewRoundsPageServlet}.
 */
final class ReviewRoundsSummarySection {
    private static final Logger LOGGER = Logger.getLogger(ReviewRoundsSummarySection.class.getName());

    private ReviewRoundsSummarySection() {
    }

    static void render(PrintWriter out, String contextPath, User viewer, long topicId) {
        try {
            GuideReviewService reviews = new GuideReviewService();
            ZoneId zone = ReviewTimes.zone(viewer);
            StringBuilder body = new StringBuilder();
            boolean anyGuide = false;
            for (DocumentRow document : new GuideRegistrationService().documentsForTopic(topicId)) {
                if (document == null || !document.active) {
                    continue;
                }
                anyGuide = true;
                JSONArray rounds = reviews.rounds(viewer, document.documentKey).getJSONArray("rounds");
                String href = contextPath + GuideReviewRoundsPageServlet.PATH + topicId + "?document="
                        + URLEncoder.encode(document.documentKey, StandardCharsets.UTF_8);
                for (int i = 0; i < rounds.length(); i++) {
                    JSONObject round = rounds.getJSONObject(i);
                    String state = round.optString("state");
                    boolean active = ReviewRows.OPEN.equals(state) || ReviewRows.PAST_DUE.equals(state);
                    if (!active && !ReviewRows.PLANNED.equals(state)) {
                        continue;
                    }
                    String when = ReviewRows.PLANNED.equals(state)
                            ? "Opens " + ReviewTimes.full(ApiTime.parse(round.getString("startsAt")), zone)
                            : (ReviewRows.OPEN.equals(state) ? "Open until " : "Closed ")
                                    + ReviewTimes.full(ApiTime.parse(round.getString("closesAt")), zone);
                    body.append("              <a class=\"aira-recent-topic\" href=\"").append(esc(href)).append("#round-")
                            .append(round.optLong("roundId")).append("\">\n");
                    body.append("                <span class=\"aira-recent-topic__title\">")
                            .append(esc((document.title == null || document.title.isBlank() ? "" : document.title + ": ")
                                    + "Round " + round.optInt("roundNumber") + " · " + round.optString("label") + " · "
                                    + ReviewTimes.roundStateLabel(state)))
                            .append("</span>\n");
                    body.append("                <span class=\"aira-recent-topic__meta\">").append(esc(when)).append(" · ")
                            .append(esc(GuideReviewRoundsPageServlet.summaryLine(round.getJSONObject("counts"))))
                            .append("</span>\n");
                    body.append("              </a>\n");
                }
            }
            if (!anyGuide) {
                return;
            }
            out.println("          <section class=\"aira-section-card\" aria-labelledby=\"review-rounds-title\">");
            out.println("            <div class=\"aira-section-card__header\">");
            out.println("              <div class=\"aira-cluster\"><h2 class=\"aira-section-card__title\""
                    + " id=\"review-rounds-title\">Review rounds</h2>"
                    + "<span class=\"aira-badge aira-badge--subtle\">Editors only</span></div>");
            out.println("              <a class=\"aira-section-card__action\" href=\"" + contextPath
                    + GuideReviewRoundsPageServlet.PATH + topicId + "\">"
                    + (body.length() == 0 ? "Start a review round" : "Manage review rounds") + "</a>");
            out.println("            </div>");
            out.println("            <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
            if (body.length() == 0) {
                out.println("              <p class=\"aira-meta\">No review round is open or planned.</p>");
            } else {
                out.print(body);
            }
            out.println("            </div>");
            out.println("          </section>");
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Review rounds section failed for topic " + topicId, ex);
        }
    }

    private static String esc(String value) {
        return GuideReviewRoundsPageServlet.esc(value);
    }
}
