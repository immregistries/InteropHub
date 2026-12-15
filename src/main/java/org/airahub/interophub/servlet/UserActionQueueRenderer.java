package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.model.UserAction;

/**
 * Renders the combined action queue on the authenticated welcome page
 * (docs/interophub-meeting-cadence-design.md's "authenticated home page",
 * generalized in docs/topic-reference-review-rounds-design.md Section 7):
 * Needs attention / Upcoming / Snoozed sections, backed by
 * UserActionQueueService.getVisibleActions - never rendered from separately
 * stored completion state, so the queue can't drift from reality.
 */
final class UserActionQueueRenderer {

    /** Anchor of the queue section on /welcome. */
    static final String SECTION_ID = "action-queue";

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    private UserActionQueueRenderer() {
    }

    static void render(PrintWriter out, String contextPath, List<UserAction> actions, LocalDateTime nowUtc) {
        if (actions.isEmpty()) {
            return;
        }
        List<UserAction> needsAttention = new ArrayList<>();
        List<UserAction> upcoming = new ArrayList<>();
        List<UserAction> snoozed = new ArrayList<>();
        for (UserAction action : actions) {
            if (action.isSnoozed(nowUtc)) {
                snoozed.add(action);
            } else if (action.needsAttention()) {
                needsAttention.add(action);
            } else {
                upcoming.add(action);
            }
        }

        out.println("          <section id=\"" + SECTION_ID + "\" class=\"aira-stack aira-stack--compact\">");
        renderGroup(out, contextPath, "Needs attention", "aira-table-panel--danger", needsAttention, true, nowUtc);
        renderGroup(out, contextPath, "Upcoming", null, upcoming, false, nowUtc);
        renderGroup(out, contextPath, "Snoozed", null, snoozed, false, nowUtc);
        out.println("          </section>");
    }

    private static void renderGroup(PrintWriter out, String contextPath, String title, String accentClass,
            List<UserAction> group, boolean showSnoozeControls, LocalDateTime nowUtc) {
        if (group.isEmpty()) {
            return;
        }
        String panelClass = accentClass == null ? "aira-table-panel" : "aira-table-panel " + accentClass;
        out.println("            <div class=\"" + panelClass + "\">");
        out.println("              <div class=\"aira-table-panel__header\">");
        out.println("                <div><h2 class=\"aira-table-panel__title\">" + title
                + "</h2></div>");
        out.println("              </div>");
        out.println("              <div class=\"aira-table-panel__body\">");
        out.println("                <div class=\"aira-choice-list\">");
        for (UserAction action : group) {
            renderRow(out, contextPath, action, nowUtc);
        }
        out.println("                </div>");
        out.println("              </div>");
        out.println("            </div>");
    }

    private static void renderRow(PrintWriter out, String contextPath, UserAction action, LocalDateTime nowUtc) {
        out.println("                  <div class=\"aira-choice-row\">");
        out.println("                    <div class=\"aira-choice-row__control\">");
        if (action.isUnread()) {
            out.println(
                    "                      <span class=\"aira-status-dot\" style=\"color: var(--aira-info);\" title=\"Unread\" aria-hidden=\"true\"></span>");
        }
        out.println("                    </div>");
        out.println("                    <div>");
        out.println("                      <p class=\"aira-choice-row__title\">" + escapeHtml(action.getTitle())
                + "</p>");
        out.println("                      <p class=\"aira-choice-row__meta\">" + escapeHtml(action.getContext())
                + "</p>");
        out.println("                      <p class=\"aira-choice-row__meta\">" + dueBadge(action, nowUtc) + "</p>");
        out.println("                      <div class=\"aira-choice-row__actions aira-inline-form\">");
        out.println("                        <a class=\"aira-button aira-button--primary aira-button--small\" href=\""
                + contextPath + action.getHref() + "\">" + escapeHtml(action.getLinkLabel()) + "</a>");
        renderStateForm(out, contextPath, action, "read", "Mark read", action.isUnread());
        if (action.isSnoozed(nowUtc)) {
            renderStateForm(out, contextPath, action, "unsnooze", "Unsnooze", true);
        } else {
            renderStateForm(out, contextPath, action, "snoozeTomorrow", "Snooze until tomorrow", true);
            renderStateForm(out, contextPath, action, "snoozeNextWeek", "Snooze until next week", true);
        }
        out.println("                      </div>");
        out.println("                    </div>");
        out.println("                  </div>");
    }

    private static void renderStateForm(PrintWriter out, String contextPath, UserAction action, String op,
            String label, boolean show) {
        if (!show) {
            return;
        }
        out.println("                        <form class=\"aira-inline-form\" method=\"post\" action=\""
                + contextPath + "/action-queue/state\">");
        out.println("                          <input type=\"hidden\" name=\"source\" value=\""
                + escapeHtml(action.getSource()) + "\">");
        out.println("                          <input type=\"hidden\" name=\"key\" value=\""
                + escapeHtml(action.getSourceKey()) + "\">");
        out.println("                          <input type=\"hidden\" name=\"op\" value=\"" + op + "\">");
        out.println(
                "                          <button type=\"submit\" class=\"aira-button aira-button--tertiary aira-button--small\">"
                        + escapeHtml(label) + "</button>");
        out.println("                        </form>");
    }

    private static String dueBadge(UserAction action, LocalDateTime nowUtc) {
        if (action.isSnoozed(nowUtc)) {
            return "<span class=\"aira-badge aira-badge--subtle\">Snoozed until " + formatDate(action.getSnoozedUntil())
                    + "</span>";
        }
        if (action.isOverdue()) {
            return "<span class=\"aira-badge aira-badge--danger\">Overdue since " + formatDate(action.getDueAt())
                    + "</span>";
        }
        if (action.getDueAt() == null) {
            return "<span class=\"aira-badge aira-badge--info\">Waiting for you</span>";
        }
        return "<span class=\"aira-badge aira-badge--info\">Due " + formatDate(action.getDueAt()) + "</span>";
    }

    /**
     * A meeting action's dueAt is a wall-clock value in the meeting's own timezone
     * (see MeetingActionQueueService); UserAction doesn't carry that timezone
     * id, so rather than falsely relabeling it into another zone this renders
     * the date portion as-is - a reasonable MVP display since the meeting's own
     * time is what a reader familiar with that meeting would expect. Converting
     * per-viewer (like MeetingTimeFormatter does for scheduledStart) is a
     * possible later refinement, not required for correctness here.
     */
    private static String formatDate(LocalDateTime value) {
        return value == null ? "" : value.format(DATE_FMT);
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
