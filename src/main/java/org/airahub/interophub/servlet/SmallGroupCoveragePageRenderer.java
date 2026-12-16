package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.service.ReviewTimes;
import org.airahub.interophub.service.SmallGroupCoverage;
import org.airahub.interophub.service.SmallGroupCoverage.Answer;
import org.airahub.interophub.service.SmallGroupCoverage.Meetings;
import org.airahub.interophub.service.SmallGroupCoverage.OrgState;
import org.airahub.interophub.service.SmallGroupCoverage.Person;
import org.airahub.interophub.service.SmallGroupCoverage.Reached;

/**
 * Small Group design, Section 8.2: the Coverage page. Has everyone been reached,
 * and what do they want? Counts at the top (each one a filter), filters, the
 * people, the roster's organizations, and the exports for the Smartsheet.
 */
final class SmallGroupCoveragePageRenderer {

    /** The answer filter value for the follow-up list (no answer yet, or following). */
    static final String FOLLOW_UP = "FOLLOW_UP";
    /** The organization filter value for people with no roster organization. */
    static final String NO_ORG = "none";

    /** The chosen filters; null means any. */
    record Filter(Reached reached, String answer, String org, OrgState orgState, Meetings meetings) {

        boolean any() {
            return reached != null || answer != null || org != null || meetings != null;
        }

        boolean matches(Person person) {
            if (meetings != null && person.meetings() != meetings) {
                return false;
            }
            if (reached != null && person.reached() != reached) {
                return false;
            }
            if (answer != null && (FOLLOW_UP.equals(answer) ? !person.answer().followUp()
                    : !person.answer().name().equals(answer))) {
                return false;
            }
            if (org != null && (NO_ORG.equals(org) ? person.orgId() != null
                    : person.orgId() == null || !person.orgId().toString().equals(org))) {
                return false;
            }
            return true;
        }
    }

    private SmallGroupCoveragePageRenderer() {
    }

    static void page(PrintWriter out, String smallGroupBase, EsSmallGroup group, SmallGroupCoverage.Report report,
            Filter filter) {
        String base = smallGroupBase + "/coverage";
        out.println("      <p><a class=\"aira-inline-link\" href=\"" + attr(smallGroupBase) + "\">"
                + esc(group.getSmallGroupName()) + "</a></p>");
        out.println("      <div class=\"aira-page-header\"><div>");
        out.println("        <h1 class=\"aira-page-title\">Coverage</h1>");
        out.println("        <p class=\"aira-page-intro\">Has everyone been reached, and what do they want? \"No answer"
                + " yet\" and \"Following\" are the follow-up list.</p>");
        out.println("      </div><div class=\"aira-cluster\">");
        out.println("        <a class=\"aira-button aira-button--secondary\" href=\"" + attr(base + "?export=people")
                + "\">Export people (CSV)</a>");
        out.println("        <a class=\"aira-button aira-button--secondary\" href=\""
                + attr(base + "?export=organizations") + "\">Export organizations (CSV)</a>");
        out.println("      </div></div>");

        people(out, base, report, filter);
        organizations(out, base, report, filter);
    }

    private static void people(PrintWriter out, String base, SmallGroupCoverage.Report report, Filter filter) {
        List<Person> shown = new ArrayList<>();
        for (Person person : report.people()) {
            if (filter.matches(person)) {
                shown.add(person);
            }
        }
        out.println("      <section class=\"aira-table-panel\" aria-labelledby=\"people-title\">");
        out.println("        <div class=\"aira-table-panel__header\"><div>");
        out.println("          <h2 class=\"aira-table-panel__title\" id=\"people-title\">People</h2>");
        out.println("          <p class=\"aira-table-panel__description\">" + esc(filter.any()
                ? shown.size() + " of " + ReviewTimes.count(report.people().size(), "person", "people") + " shown."
                : ReviewTimes.count(report.people().size(), "person", "people") + ": everyone invited to this group,"
                        + " and participants added without an invitation.") + "</p>");
        out.println("        </div></div>");
        out.println("        <div class=\"aira-table-panel__body aira-stack aira-stack--compact\">");

        out.println("          <div class=\"aira-cluster\" aria-label=\"Counts\">");
        stat(out, base, report.people().size(), "Everyone", null, null);
        stat(out, base, report.followUps(), "To follow up", "answer", FOLLOW_UP);
        for (Map.Entry<Reached, Integer> entry : report.reachedCounts().entrySet()) {
            stat(out, base, entry.getValue(), entry.getKey().label(), "reached", entry.getKey().name());
        }
        for (Map.Entry<Answer, Integer> entry : report.answerCounts().entrySet()) {
            stat(out, base, entry.getValue(), entry.getKey().label(), "answer", entry.getKey().name());
        }
        Map<Meetings, Integer> meetingCounts = report.meetingCounts();
        for (Map.Entry<Meetings, Integer> entry : meetingCounts.entrySet()) {
            stat(out, base, entry.getValue(), "Meetings: " + entry.getKey().label(), "meetings",
                    entry.getKey().name());
        }
        out.println("          </div>");

        out.println("          <form class=\"aira-toolbar\" method=\"get\" action=\"" + attr(base) + "\">");
        out.println("            <div class=\"aira-field-row\">");
        out.println("              <div class=\"aira-field\"><label class=\"aira-label\" for=\"reached\">Reached"
                + "</label>");
        out.println("                <select class=\"aira-select\" id=\"reached\" name=\"reached\">");
        option(out, "", "Any", filter.reached() == null);
        for (Reached reached : Reached.values()) {
            option(out, reached.name(), reached.label(), reached == filter.reached());
        }
        out.println("                </select></div>");
        out.println("              <div class=\"aira-field\"><label class=\"aira-label\" for=\"answer\">Answer</label>");
        out.println("                <select class=\"aira-select\" id=\"answer\" name=\"answer\">");
        option(out, "", "Any", filter.answer() == null);
        option(out, FOLLOW_UP, "To follow up (no answer yet or following)", FOLLOW_UP.equals(filter.answer()));
        for (Answer answer : Answer.values()) {
            option(out, answer.name(), answer.label(), answer.name().equals(filter.answer()));
        }
        out.println("                </select></div>");
        out.println("              <div class=\"aira-field\"><label class=\"aira-label\" for=\"meetings\">Meetings"
                + " (Group)</label>");
        out.println("                <select class=\"aira-select\" id=\"meetings\" name=\"meetings\">");
        option(out, "", "Any", filter.meetings() == null);
        for (Meetings meetings : Meetings.values()) {
            option(out, meetings.name(), meetings.label(), meetings == filter.meetings());
        }
        out.println("                </select></div>");
        out.println("              <div class=\"aira-field\"><label class=\"aira-label\" for=\"org\">Organization"
                + "</label>");
        out.println("                <select class=\"aira-select\" id=\"org\" name=\"org\">");
        option(out, "", "Any", filter.org() == null);
        option(out, NO_ORG, "No organization on the roster", NO_ORG.equals(filter.org()));
        List<SmallGroupCoverage.Organization> byName = new ArrayList<>(report.organizations());
        byName.sort(java.util.Comparator.comparing(o -> o.org().name() == null ? ""
                : o.org().name().toLowerCase(java.util.Locale.ROOT)));
        for (SmallGroupCoverage.Organization organization : byName) {
            String id = organization.org().id().toString();
            option(out, id, organization.org().name(), id.equals(filter.org()));
        }
        out.println("                </select></div>");
        out.println("            </div>");
        out.println("            <div class=\"aira-cluster\"><button class=\"aira-button aira-button--secondary\""
                + " type=\"submit\">Filter</button>" + (filter.any() ? " <a class=\"aira-inline-link\" href=\""
                        + attr(base) + "\">Show everyone</a>" : "") + "</div>");
        out.println("          </form>");

        if (shown.isEmpty()) {
            out.println("          <p class=\"aira-meta\">" + (report.people().isEmpty()
                    ? "No one has been invited yet." : "No one matches these filters.") + "</p>");
        } else {
            out.println("          <div class=\"aira-table-wrap\"><table class=\"aira-table aira-table--compact\">"
                    + "<thead><tr><th scope=\"col\">Person</th><th scope=\"col\">Organization</th>"
                    + "<th scope=\"col\">Reached</th><th scope=\"col\">Answer</th><th scope=\"col\">Meetings</th>"
                    + "<th scope=\"col\">How they came</th>"
                    + "<th scope=\"col\">Next steps</th></tr></thead><tbody>");
            for (Person person : shown) {
                String name = person.name() == null || person.name().isBlank() ? person.email() : person.name();
                out.println("            <tr><th scope=\"row\" class=\"aira-table__cell--primary\">" + esc(name)
                        + (person.email() != null && !person.email().equals(name)
                                ? "<br><span class=\"aira-meta\">" + esc(person.email()) + "</span>" : "")
                        + "</th><td>" + esc(person.organization() == null ? "" : person.organization())
                        + (person.rosterStatus() == null ? ""
                                : "<br><span class=\"aira-meta\">Roster: " + esc(person.rosterStatus()) + "</span>")
                        + "</td><td>" + esc(person.reached().label()) + when(person.reachedAt())
                        + "</td><td><span class=\"aira-badge " + answerBadge(person.answer()) + "\">"
                        + esc(person.answer().label()) + "</span>" + when(person.answeredAt())
                        + "</td><td>" + meetingsCell(person)
                        + "</td><td>" + esc(person.source())
                        + "</td><td>" + (person.kickoff() == null ? "" : "Kickoff round: " + esc(person.kickoff()))
                        + (person.invites() == null ? "" : (person.kickoff() == null ? "" : "<br>")
                                + esc(person.invites()))
                        + "</td></tr>");
            }
            out.println("          </tbody></table></div>");
        }
        out.println("        </div>");
        out.println("      </section>");
    }

    private static void organizations(PrintWriter out, String base, SmallGroupCoverage.Report report,
            Filter filter) {
        out.println("      <section class=\"aira-table-panel\" aria-labelledby=\"orgs-title\">");
        out.println("        <div class=\"aira-table-panel__header\"><div>");
        out.println("          <h2 class=\"aira-table-panel__title\" id=\"orgs-title\">Organizations on the roster</h2>");
        out.println("          <p class=\"aira-table-panel__description\">Whether any of each organization's contacts"
                + " has been reached or has answered.</p>");
        out.println("        </div></div>");
        out.println("        <div class=\"aira-table-panel__body aira-stack aira-stack--compact\">");
        if (report.organizations().isEmpty()) {
            out.println("          <p class=\"aira-meta\">The initiative roster has no organizations yet.</p>");
        } else {
            out.println("          <div class=\"aira-cluster\" aria-label=\"Organization counts\">");
            stat(out, base, report.organizations().size(), "All organizations", null, null, "#orgs-title");
            for (Map.Entry<OrgState, Integer> entry : report.orgCounts().entrySet()) {
                stat(out, base, entry.getValue(), entry.getKey().label(), "orgState", entry.getKey().name(),
                        "#orgs-title");
            }
            out.println("          </div>");
            out.println("          <div class=\"aira-table-wrap\"><table class=\"aira-table aira-table--compact\">"
                    + "<thead><tr><th scope=\"col\">Organization</th><th scope=\"col\">Roster status</th>"
                    + "<th scope=\"col\">Contacts on the roster</th><th scope=\"col\">Reached</th>"
                    + "<th scope=\"col\">Answered</th><th scope=\"col\">Coverage</th></tr></thead><tbody>");
            int shown = 0;
            for (SmallGroupCoverage.Organization organization : report.organizations()) {
                if (filter.orgState() != null && organization.state() != filter.orgState()) {
                    continue;
                }
                shown++;
                out.println("            <tr><th scope=\"row\" class=\"aira-table__cell--primary\"><a"
                        + " class=\"aira-inline-link\" href=\"" + attr(base + "?org=" + organization.org().id())
                        + "\">" + esc(organization.org().name()) + "</a></th><td>"
                        + esc(organization.org().rosterStatus() == null ? "" : organization.org().rosterStatus())
                        + "</td><td>" + organization.contacts() + "</td><td>" + organization.reached() + "</td><td>"
                        + organization.answered() + (organization.answers().isEmpty() ? ""
                                : "<br><span class=\"aira-meta\">" + esc(organization.answers()) + "</span>")
                        + "</td><td><span class=\"aira-badge " + stateBadge(organization.state()) + "\">"
                        + esc(organization.state().label()) + "</span></td></tr>");
            }
            if (shown == 0) {
                out.println("            <tr><td colspan=\"6\">No organizations match.</td></tr>");
            }
            out.println("          </tbody></table></div>");
        }
        out.println("        </div>");
        out.println("      </section>");
    }

    /** "Can't attend 3 of 6", flagged when they'll miss two or more. */
    static String meetingsCell(Person person) {
        if (person.meetings() == null) {
            return "";
        }
        String text = esc(person.meetingsDetail());
        return person.meetings() == Meetings.MISS_MANY
                ? "<span class=\"aira-badge aira-badge--warning\">" + text + "</span>" : text;
    }

    private static void stat(PrintWriter out, String base, int value, String label, String param, String code) {
        stat(out, base, value, label, param, code, "");
    }

    private static void stat(PrintWriter out, String base, int value, String label, String param, String code,
            String fragment) {
        String href = base + (param == null ? "" : "?" + param + "=" + code) + fragment;
        out.println("            <a class=\"aira-stat\" href=\"" + attr(href) + "\"><span class=\"aira-stat__value\">"
                + value + "</span><span class=\"aira-stat__label\">" + esc(label) + "</span></a>");
    }

    private static void option(PrintWriter out, String value, String label, boolean selected) {
        out.println("                  <option value=\"" + attr(value) + "\"" + (selected ? " selected" : "") + ">"
                + esc(label) + "</option>");
    }

    private static String when(LocalDateTime at) {
        return at == null ? "" : "<br><span class=\"aira-meta\">" + esc(ReviewTimes.date(at)) + "</span>";
    }

    static String answerBadge(Answer answer) {
        return switch (answer) {
            case GROUP, REVIEWER -> "aira-badge--success";
            case FOLLOWING -> "aira-badge--info";
            case NONE -> "aira-badge--warning";
            default -> "aira-badge--subtle";
        };
    }

    static String stateBadge(OrgState state) {
        return switch (state) {
            case ANSWERED -> "aira-badge--success";
            case NO_ANSWER -> "aira-badge--warning";
            case NEEDS_CONTACT -> "aira-badge--danger";
        };
    }

    private static String esc(String value) {
        return InitiativeHtml.esc(value);
    }

    private static String attr(String value) {
        return InitiativeHtml.esc(value);
    }
}
