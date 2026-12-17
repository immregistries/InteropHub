package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.AdminDashboardDao;
import org.airahub.interophub.dao.AdminDashboardDao.SpaceRole;
import org.airahub.interophub.model.EsTopicSpaceMember;
import org.airahub.interophub.model.User;

/**
 * People &gt; Space roles ({@code /admin/space-roles}): a read-only list of
 * who is an ADMIN or MEMBER of which Topic Space (active memberships only).
 * Memberships are changed on each space's Members &amp; Roles tab.
 * {@code ?role=ADMIN} or {@code ?role=MEMBER} narrows the list.
 */
public class AdminSpaceRolesServlet extends HttpServlet {

    static final String HREF = "/admin/space-roles";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final AdminDashboardDao dashboardDao = new AdminDashboardDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        String contextPath = request.getContextPath();
        String role = parseRole(request.getParameter("role"));
        List<SpaceRole> roles = dashboardDao.findActiveSpaceRoles().stream()
                .filter(r -> role == null || role.equals(r.role()))
                .toList();
        AdminShellRenderer.render(request, response, "Space Roles - InteropHub", AdminSection.PEOPLE, HREF, null,
                "<script src=\"" + contextPath + "/js/table-filter.js\" defer></script>",
                out -> renderPage(out, contextPath, role, roles));
    }

    static String parseRole(String value) {
        if (value == null) {
            return null;
        }
        for (EsTopicSpaceMember.MemberRole r : EsTopicSpaceMember.MemberRole.values()) {
            if (r.name().equalsIgnoreCase(value.trim())) {
                return r.name();
            }
        }
        return null;
    }

    static void renderPage(PrintWriter out, String cp, String role, List<SpaceRole> roles) {
        out.println("          <section class=\"aira-panel\">");
        out.println("            <h2 class=\"aira-section-title\">Space roles</h2>");
        out.println("            <p class=\"aira-meta\">Who is an admin or member of each Topic Space. To change a"
                + " membership, open the space's Members &amp; Roles tab.</p>");

        out.println("            <p>" + roleLink(cp, null, "All", role) + " &middot; "
                + roleLink(cp, "ADMIN", "Admins", role) + " &middot; "
                + roleLink(cp, "MEMBER", "Members", role) + "</p>");

        out.println("            <div class=\"aira-field\">");
        out.println("              <label for=\"roleFilter\">Find a person or space</label>");
        out.println("              <input class=\"aira-input\" id=\"roleFilter\" type=\"search\" autocomplete=\"off\""
                + " placeholder=\"Name, email or space\""
                + " data-table-filter=\"roleTable\" data-filter-status=\"roleFilterStatus\" />");
        out.println("              <p class=\"aira-meta\" id=\"roleFilterStatus\" aria-live=\"polite\">"
                + roles.size() + (roles.size() == 1 ? " membership" : " memberships") + "</p>");
        out.println("            </div>");

        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\" id=\"roleTable\">");
        out.println("              <thead><tr><th>Person</th><th>Email</th><th>Topic Space</th><th>Role</th>"
                + "<th>Added</th><th>Since</th></tr></thead>");
        out.println("              <tbody>");
        for (SpaceRole r : roles) {
            String person = r.personName() == null ? orEmpty(r.email()) : r.personName();
            String spaceName = r.space() == null ? "" : orEmpty(r.space().name());
            String filterText = (person + " " + orEmpty(r.email()) + " " + spaceName).toLowerCase(Locale.ROOT);
            String membersHref = r.space() == null ? cp + AdminSpacesServlet.LIST_HREF
                    : cp + AdminSpacesServlet.spaceHref(r.space().code(), AdminSpacesServlet.Tab.MEMBERS);
            out.println("                <tr data-filter-text=\"" + esc(filterText) + "\">");
            out.println("                  <td><a class=\"aira-inline-link\" href=\""
                    + esc(cp + "/admin/users/detail?userId=" + r.userId()) + "\">" + esc(person) + "</a></td>");
            out.println("                  <td>" + esc(r.email()) + "</td>");
            out.println("                  <td><a class=\"aira-inline-link\" href=\"" + esc(membersHref) + "\">"
                    + esc(spaceName) + "</a></td>");
            out.println("                  <td><span class=\"aira-badge"
                    + ("ADMIN".equals(r.role()) ? " aira-badge--info" : " aira-badge--subtle") + "\">"
                    + esc(r.role()) + "</span></td>");
            out.println("                  <td>" + esc(sourceLabel(r.source())) + "</td>");
            out.println("                  <td>" + (r.since() == null ? "" : esc(DATE.format(r.since()))) + "</td>");
            out.println("                </tr>");
        }
        if (roles.isEmpty()) {
            out.println("                <tr><td colspan=\"6\">No space memberships found.</td></tr>");
        } else {
            out.println("                <tr data-filter-empty hidden><td colspan=\"6\">No memberships match.</td></tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
        out.println("          </section>");
    }

    private static String roleLink(String cp, String value, String label, String current) {
        boolean active = value == null ? current == null : value.equals(current);
        if (active) {
            return "<strong aria-current=\"page\">" + esc(label) + "</strong>";
        }
        String href = cp + HREF + (value == null ? "" : "?role=" + value);
        return "<a class=\"aira-inline-link\" href=\"" + esc(href) + "\">" + esc(label) + "</a>";
    }

    static String sourceLabel(String source) {
        if (source == null) {
            return "";
        }
        try {
            return EsTopicSpaceMember.MemberSource.valueOf(source).getLabel();
        } catch (IllegalArgumentException ex) {
            return source;
        }
    }

    private static String esc(String value) {
        return AdminHomeServlet.escapeHtml(value);
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
