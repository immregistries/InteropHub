package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.AdminDashboardDao;
import org.airahub.interophub.dao.AdminDashboardDao.Attention;
import org.airahub.interophub.dao.AdminDashboardDao.Counts;
import org.airahub.interophub.dao.AdminDashboardDao.SpaceRef;
import org.airahub.interophub.model.User;

/**
 * The admin Overview ({@code /admin}): a "Needs attention" panel, a card per
 * admin area (Topic Spaces, People, Messaging, Platform) with linked counts,
 * and the most recently updated Topic Spaces.
 */
public class AdminHomeServlet extends HttpServlet {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final AdminDashboardDao dashboardDao = new AdminDashboardDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        String contextPath = request.getContextPath();
        AdminDashboardDao.Snapshot snapshot = dashboardDao.loadSnapshot(LocalDateTime.now());
        AdminShellRenderer.render(request, response, "Admin Overview - InteropHub", AdminSection.OVERVIEW, "/admin",
                out -> renderOverview(out, contextPath, snapshot));
    }

    static void renderOverview(PrintWriter out, String contextPath, AdminDashboardDao.Snapshot snapshot) {
        renderAttention(out, contextPath, snapshot.attention());
        renderAreaCards(out, contextPath, snapshot.counts());
        renderRecentSpaces(out, contextPath, snapshot.recentSpaces());
    }

    // ---------------------------------------------------------------- needs attention

    private static void renderAttention(PrintWriter out, String cp, Attention a) {
        out.println("          <section class=\"aira-panel\">");
        out.println("            <h2 class=\"aira-section-title\">Needs attention</h2>");
        if (a.isEmpty()) {
            out.println("            <p class=\"aira-status aira-status--success\">"
                    + "<span class=\"aira-status-dot\" aria-hidden=\"true\"></span>Nothing needs attention.</p>");
            out.println("          </section>");
            return;
        }
        out.println("            <div class=\"aira-stack aira-stack--compact\">");

        for (AdminDashboardDao.DraftCampaign c : a.draftCampaigns()) {
            String href = c.space() == null ? cp + AdminSpacesServlet.LIST_HREF
                    : cp + AdminSpacesServlet.spaceHref(c.space().code(), AdminSpacesServlet.Tab.CAMPAIGNS) + "/"
                            + AdminSpaceCampaignPages.campaignSuffix(c.campaignCode(), null);
            item(out, "warning", "Draft campaign",
                    link(href, orEmpty(c.campaignCode()) + " - " + orEmpty(c.campaignName())) + inSpace(c.space()));
        }

        for (AdminDashboardDao.SyncProblem p : a.syncProblems()) {
            String href = p.space() == null ? cp + "/admin/es/dandelion-sync"
                    : cp + AdminSpacesServlet.spaceHref(p.space().code(), AdminSpacesServlet.Tab.DANDELION_SYNC);
            String spaceName = p.space() == null ? "no Topic Space" : orEmpty(p.space().name());
            if (p.failed() > 0) {
                item(out, "danger", "Dandelion sync",
                        link(href, plural(p.failed(), "item", "items") + " failed") + " in " + escapeHtml(spaceName));
            }
            if (p.stalePending() > 0) {
                item(out, "warning", "Dandelion sync",
                        link(href, plural(p.stalePending(), "item", "items") + " still pending after "
                                + AdminDashboardDao.STALE_PENDING_SYNC_HOURS + " hour")
                                + " in " + escapeHtml(spaceName));
            }
        }

        String commsHref = cp + "/es/meeting-communications";
        if (a.failedCommunications() > 0) {
            item(out, "danger", "Meeting communications",
                    link(commsHref, plural(a.failedCommunications(), "communication", "communications") + " failed"));
        }
        if (a.overdueCommunications() > 0) {
            item(out, "warning", "Meeting communications",
                    link(commsHref, plural(a.overdueCommunications(), "communication", "communications")
                            + " still in draft or scheduled past the send time"));
        }

        if (a.failedSignInEmailCount() > 0) {
            StringBuilder detail = new StringBuilder(escapeHtml(plural(a.failedSignInEmailCount(), "email", "emails")
                    + " failed in the last " + AdminDashboardDao.RECENT_DAYS + " days: "));
            boolean first = true;
            for (AdminDashboardDao.FailedSignInEmail e : a.failedSignInEmails()) {
                if (!first) {
                    detail.append(", ");
                }
                first = false;
                detail.append(link(cp + "/admin/emails?email=" + enc(e.email()), orEmpty(e.email())));
                if (e.eventAt() != null) {
                    detail.append(" <span class=\"aira-meta\">(").append(escapeHtml(DATE_TIME.format(e.eventAt())))
                            .append(")</span>");
                }
            }
            if (a.failedSignInEmailCount() > a.failedSignInEmails().size()) {
                detail.append(", and more");
            }
            item(out, "danger", "Sign-in emails", detail.toString());
        }

        for (AdminDashboardDao.FailedCalendarInvites i : a.failedCalendarInvites()) {
            item(out, "danger", "Calendar invites",
                    link(EsMeetingWorkspaceServlet.workspaceUrl(cp, i.meetingId(), null),
                            orEmpty(i.meetingName()))
                            + ": " + escapeHtml(plural(i.count(), "invite", "invites")) + " refused by the mail server");
        }

        for (AdminDashboardDao.OpenReviewRound r : a.openReviewRounds()) {
            boolean pastDue = "PAST_DUE".equals(r.state());
            String href = cp + GuideReviewRoundsPageServlet.PATH + r.topicId() + "?document=" + enc(r.documentKey());
            String label = orEmpty(r.documentTitle())
                    + (r.roundLabel() == null || r.roundLabel().isBlank() ? "" : " - " + r.roundLabel());
            String closes = r.closesAt() == null ? "" : (pastDue ? ", closed " : ", closes ")
                    + DATE.format(r.closesAt());
            item(out, pastDue ? "danger" : "info", pastDue ? "Review round past due" : "Review round open",
                    link(href, label) + escapeHtml(closes));
        }

        out.println("            </div>");
        out.println("          </section>");
    }

    private static void item(PrintWriter out, String tone, String label, String detailHtml) {
        out.println("              <p><span class=\"aira-status aira-status--" + tone + "\">"
                + "<span class=\"aira-status-dot\" aria-hidden=\"true\"></span>" + escapeHtml(label) + "</span> "
                + detailHtml + "</p>");
    }

    // ---------------------------------------------------------------- area cards

    private static void renderAreaCards(PrintWriter out, String cp, Counts c) {
        out.println("          <div class=\"aira-card-grid\">");
        card(out, cp, AdminSection.TOPIC_SPACES, new String[][] {
                { String.valueOf(c.spaces()), "Topic Spaces", AdminSpacesServlet.LIST_HREF },
                { String.valueOf(c.topics()), "Topics", null },
                { String.valueOf(c.activeCampaigns()), "Active campaigns", null } });
        card(out, cp, AdminSection.PEOPLE, new String[][] {
                { String.valueOf(c.users()), "Registered users", "/admin/users" },
                { String.valueOf(c.newUsers()), "New in " + AdminDashboardDao.NEW_USER_DAYS + " days",
                        "/admin/users" },
                { String.valueOf(c.admins()), "Admins", "/admin/users/admins" },
                { String.valueOf(c.spaceAdmins()), "Space admins", AdminSpaceRolesServlet.HREF + "?role=ADMIN" },
                { String.valueOf(c.spaceMembers()), "Space members", AdminSpaceRolesServlet.HREF + "?role=MEMBER" } });
        card(out, cp, AdminSection.MESSAGING, new String[][] {
                { String.valueOf(c.emailsSentRecently()), "Emails sent, " + AdminDashboardDao.RECENT_DAYS + " days",
                        "/admin/emails" },
                { String.valueOf(c.scheduledCommunications()), "Scheduled communications",
                        "/es/meeting-communications" },
                { String.valueOf(c.draftBundles()), "Draft bundles", null } });
        card(out, cp, AdminSection.PLATFORM, new String[][] {
                { String.valueOf(c.apps()), "Registered apps", "/admin/apps" },
                { String.valueOf(c.appLoginsRecently()), "App logins, " + AdminDashboardDao.RECENT_DAYS + " days",
                        "/admin/app-login-stats" } },
                new String[][] { { "Hub Settings", "/admin/settings" },
                        { "Diagnostics", "/admin/es/artifact-test" } });
        out.println("          </div>");
    }

    private static void card(PrintWriter out, String cp, AdminSection section, String[][] stats) {
        card(out, cp, section, stats, new String[0][]);
    }

    private static void card(PrintWriter out, String cp, AdminSection section, String[][] stats, String[][] links) {
        out.println("            <article class=\"aira-card\">");
        out.println("              <div class=\"aira-card__header\"><h2 class=\"aira-card__title\">"
                + link(cp + section.homeHref, section.label) + "</h2></div>");
        out.println("              <div class=\"aira-card__body aira-stack aira-stack--compact\">");
        out.println("                <div class=\"aira-cluster\">");
        for (String[] stat : stats) {
            String inner = "<span class=\"aira-stat__value\">" + escapeHtml(stat[0])
                    + "</span><span class=\"aira-stat__label\">" + escapeHtml(stat[1]) + "</span>";
            if (stat[2] == null) {
                out.println("                  <span class=\"aira-stat\">" + inner + "</span>");
            } else {
                out.println("                  <a class=\"aira-stat\" href=\"" + escapeHtml(cp + stat[2]) + "\">"
                        + inner + "</a>");
            }
        }
        out.println("                </div>");
        if (links.length > 0) {
            StringBuilder html = new StringBuilder();
            for (String[] l : links) {
                if (html.length() > 0) {
                    html.append(" &middot; ");
                }
                html.append(link(cp + l[1], l[0]));
            }
            out.println("                <p>" + html + "</p>");
        }
        out.println("              </div>");
        out.println("            </article>");
    }

    // ---------------------------------------------------------------- recent spaces

    private static void renderRecentSpaces(PrintWriter out, String cp,
            java.util.List<AdminDashboardDao.RecentSpace> spaces) {
        out.println("          <section class=\"aira-panel\">");
        out.println("            <h2 class=\"aira-section-title\">Recent Topic Spaces</h2>");
        if (spaces.isEmpty()) {
            out.println("            <p class=\"aira-meta\">No Topic Spaces yet.</p>");
        } else {
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Topic Space</th><th>Topics</th><th>Members</th>"
                    + "<th>Last updated</th></tr></thead>");
            out.println("              <tbody>");
            for (AdminDashboardDao.RecentSpace s : spaces) {
                out.println("                <tr><td>"
                        + link(cp + AdminSpacesServlet.spaceHref(s.space().code(), AdminSpacesServlet.Tab.OVERVIEW),
                                orEmpty(s.space().name()))
                        + "</td><td>" + s.topics() + "</td><td>" + s.members() + "</td><td>"
                        + (s.updatedAt() == null ? "" : escapeHtml(DATE_TIME.format(s.updatedAt()))) + "</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
        }
        out.println("            <p>" + link(cp + AdminSpacesServlet.LIST_HREF, "All Topic Spaces") + "</p>");
        out.println("          </section>");
    }

    // ---------------------------------------------------------------- helpers

    private static String inSpace(SpaceRef space) {
        return space == null ? "" : " in " + escapeHtml(orEmpty(space.name()));
    }

    private static String plural(long n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static String link(String href, String text) {
        return "<a class=\"aira-inline-link\" href=\"" + escapeHtml(href) + "\">" + escapeHtml(text) + "</a>";
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    static String escapeHtml(String value) {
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

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
