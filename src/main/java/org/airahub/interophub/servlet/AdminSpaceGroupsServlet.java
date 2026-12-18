package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacesServlet.escapeHtml;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicSpaceGroupDao;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceGroup;
import org.airahub.interophub.model.User;

/**
 * Topic Spaces &gt; Space Groups (docs/admin-reorganization-plan.md, section 3.4 and decision 5.4): the
 * admin-editable list of groups the space list is sorted into.
 * <ul>
 * <li>{@code /admin/space-groups}: the groups, with how many spaces each has, and a form to add one.</li>
 * <li>{@code /admin/space-groups/{id}}: rename a group, change its order or description; lists its spaces.</li>
 * <li>{@code /admin/space-groups/{id}/remove}: confirm, then remove; its spaces move to "No group".</li>
 * </ul>
 * A space's group is set on the space's Settings tab.
 */
public class AdminSpaceGroupsServlet extends HttpServlet {

    static final String HREF = "/admin/space-groups";
    static final String REMOVE = "remove";

    /** Where a request points: the list ({@code groupId == null}), one group, or its remove page. */
    record Route(Long groupId, boolean remove) {
        boolean isList() {
            return groupId == null;
        }
    }

    private final EsTopicSpaceGroupDao groupDao = new EsTopicSpaceGroupDao();
    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();

    /** Parses the path after {@code /admin/space-groups}; null when it names no page. */
    static Route parseRoute(String pathInfo) {
        String path = pathInfo == null ? "" : pathInfo.trim();
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.isEmpty()) {
            return new Route(null, false);
        }
        String[] parts = path.split("/");
        if (parts.length > 2 || (parts.length == 2 && !REMOVE.equals(parts[1].toLowerCase(Locale.ROOT)))) {
            return null;
        }
        try {
            long id = Long.parseLong(parts[0]);
            return id > 0 ? new Route(id, parts.length == 2) : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static String groupHref(Long groupId) {
        return HREF + "/" + groupId;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        Route route = parseRoute(request.getPathInfo());
        if (route == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (route.isList()) {
            renderList(request, response, listNotice(request), null, null);
            return;
        }
        Optional<EsTopicSpaceGroup> group = groupDao.findById(route.groupId());
        if (group.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (route.remove()) {
            renderRemove(request, response, group.get());
        } else {
            renderEdit(request, response, group.get(), group.get(), null);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        request.setCharacterEncoding("UTF-8");
        Route route = parseRoute(request.getPathInfo());
        if (route == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String contextPath = request.getContextPath();
        if (route.isList()) {
            EsTopicSpaceGroup group = new EsTopicSpaceGroup();
            try {
                applyForm(request, group);
                groupDao.saveOrUpdate(group);
                response.sendRedirect(contextPath + HREF + "?added=1");
            } catch (IllegalArgumentException ex) {
                renderList(request, response, null, group, ex.getMessage());
            }
            return;
        }
        Optional<EsTopicSpaceGroup> existing = groupDao.findById(route.groupId());
        if (existing.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (route.remove()) {
            int moved = groupDao.removeGroup(route.groupId());
            response.sendRedirect(contextPath + HREF + "?removed=" + moved);
            return;
        }
        EsTopicSpaceGroup group = existing.get();
        try {
            applyForm(request, group);
            groupDao.saveOrUpdate(group);
            response.sendRedirect(contextPath + HREF + "?saved=1");
        } catch (IllegalArgumentException ex) {
            renderEdit(request, response, groupDao.findById(route.groupId()).orElse(group), group, ex.getMessage());
        }
    }

    /** Reads name, order and description into the group; throws with a message for the admin on bad input. */
    private void applyForm(HttpServletRequest request, EsTopicSpaceGroup group) {
        String name = trimToNull(request.getParameter("groupName"));
        String orderRaw = trimToNull(request.getParameter("displayOrder"));
        group.setGroupName(name);
        group.setDescription(trimToNull(request.getParameter("description")));
        Integer order = parseIntOrNull(orderRaw);
        group.setDisplayOrder(order);
        if (name == null) {
            throw new IllegalArgumentException("Group name is required.");
        }
        if (name.length() > 140) {
            throw new IllegalArgumentException("Group name can be at most 140 characters.");
        }
        if (order == null) {
            throw new IllegalArgumentException("Display order must be a whole number.");
        }
        Optional<EsTopicSpaceGroup> sameName = groupDao.findByName(name);
        if (sameName.isPresent()
                && !sameName.get().getEsTopicSpaceGroupId().equals(group.getEsTopicSpaceGroupId())) {
            throw new IllegalArgumentException("There is already a group named \"" + name + "\".");
        }
    }

    private String listNotice(HttpServletRequest request) {
        if (request.getParameter("added") != null) {
            return "Group added.";
        }
        if (request.getParameter("saved") != null) {
            return "Group saved.";
        }
        Integer removed = parseIntOrNull(request.getParameter("removed"));
        if (removed != null) {
            return "Group removed." + (removed == 0 ? ""
                    : " " + removed + (removed == 1 ? " Topic Space moved" : " Topic Spaces moved") + " to No group.");
        }
        return null;
    }

    // ---------------------------------------------------------------- pages

    private void renderList(HttpServletRequest request, HttpServletResponse response, String notice,
            EsTopicSpaceGroup failedAdd, String error) throws IOException {
        String cp = request.getContextPath();
        List<EsTopicSpaceGroup> groups = groupDao.findAllOrdered();
        Map<Long, Long> counts = groupDao.countSpacesByGroup();
        long ungrouped = topicSpaceDao.findAllOrdered().stream()
                .filter(space -> space.getEsTopicSpaceGroupId() == null).count();
        AdminShellRenderer.render(request, response, "Space Groups - InteropHub", AdminSection.TOPIC_SPACES, HREF,
                out -> {
                    out.println("          " + breadcrumbHtml(cp, null));
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Space Groups</h2>");
                    out.println("            <p class=\"aira-meta\">The Topic Space list is sorted into these groups,"
                            + " lowest order first. Set a space's group on its Settings tab.</p>");
                    AdminSpacePage.printSuccess(out, notice);
                    renderGroupTable(out, cp, groups, counts, ungrouped);
                    out.println("          </section>");

                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Add a group</h2>");
                    AdminSpacePage.printError(out, error);
                    EsTopicSpaceGroup values = failedAdd != null ? failedAdd : newGroupDefaults(groups);
                    printForm(out, cp + HREF, values, "Add Group");
                    out.println("          </section>");
                });
    }

    static void renderGroupTable(PrintWriter out, String cp, List<EsTopicSpaceGroup> groups, Map<Long, Long> counts,
            long ungrouped) {
        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\">");
        out.println("              <thead><tr><th>Order</th><th>Group</th><th>Description</th>"
                + "<th>Topic Spaces</th></tr></thead>");
        out.println("              <tbody>");
        for (EsTopicSpaceGroup group : groups) {
            long count = counts.getOrDefault(group.getEsTopicSpaceGroupId(), 0L);
            out.println("                <tr>");
            out.println("                  <td class=\"aira-table__cell--numeric\">" + group.getDisplayOrder() + "</td>");
            out.println("                  <td><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(cp + groupHref(group.getEsTopicSpaceGroupId())) + "\">"
                    + escapeHtml(group.getGroupName()) + "</a></td>");
            out.println("                  <td>" + escapeHtml(orEmpty(group.getDescription())) + "</td>");
            out.println("                  <td class=\"aira-table__cell--numeric\">" + count + "</td>");
            out.println("                </tr>");
        }
        if (groups.isEmpty()) {
            out.println("                <tr><td colspan=\"4\">No groups yet.</td></tr>");
        }
        out.println("                <tr><td></td><td>No group</td><td class=\"aira-meta\">Spaces without a"
                + " group are listed last.</td><td class=\"aira-table__cell--numeric\">" + ungrouped + "</td></tr>");
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
    }

    private void renderEdit(HttpServletRequest request, HttpServletResponse response, EsTopicSpaceGroup saved,
            EsTopicSpaceGroup values, String error) throws IOException {
        String cp = request.getContextPath();
        List<EsTopicSpace> spaces = spacesIn(saved.getEsTopicSpaceGroupId());
        AdminShellRenderer.render(request, response, saved.getGroupName() + " - Space Groups - InteropHub",
                AdminSection.TOPIC_SPACES, HREF, out -> {
                    out.println("          " + breadcrumbHtml(cp, saved.getGroupName()));
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(saved.getGroupName())
                            + "</h2>");
                    AdminSpacePage.printError(out, error);
                    printForm(out, cp + groupHref(saved.getEsTopicSpaceGroupId()), values, "Save");
                    out.println("          </section>");

                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Topic Spaces in this group</h2>");
                    if (spaces.isEmpty()) {
                        out.println("            <p class=\"aira-meta\">None yet. Set a space's group on its"
                                + " Settings tab.</p>");
                    } else {
                        out.println("            <ul>");
                        for (EsTopicSpace space : spaces) {
                            out.println("              <li><a class=\"aira-inline-link\" href=\""
                                    + escapeHtml(cp + AdminSpacesServlet.spaceHref(space.getSpaceCode(),
                                            AdminSpacesServlet.Tab.SETTINGS))
                                    + "\">" + escapeHtml(space.getSpaceName()) + "</a></li>");
                        }
                        out.println("            </ul>");
                    }
                    out.println("            <div class=\"aira-action-group\">");
                    out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                            + escapeHtml(cp + groupHref(saved.getEsTopicSpaceGroupId()) + "/" + REMOVE)
                            + "\">Remove group</a>");
                    out.println("            </div>");
                    out.println("          </section>");
                });
    }

    private void renderRemove(HttpServletRequest request, HttpServletResponse response, EsTopicSpaceGroup group)
            throws IOException {
        String cp = request.getContextPath();
        int count = spacesIn(group.getEsTopicSpaceGroupId()).size();
        AdminShellRenderer.render(request, response, "Remove " + group.getGroupName() + " - InteropHub",
                AdminSection.TOPIC_SPACES, HREF, out -> {
                    out.println("          " + breadcrumbHtml(cp, group.getGroupName()));
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Remove "
                            + escapeHtml(group.getGroupName()) + "?</h2>");
                    out.println("            <p>" + removeMessage(count) + "</p>");
                    out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                            + escapeHtml(cp + groupHref(group.getEsTopicSpaceGroupId()) + "/" + REMOVE) + "\">");
                    out.println("              <div class=\"aira-action-group\">");
                    out.println("                <button class=\"aira-button aira-button--danger\" type=\"submit\">"
                            + "Remove group</button>");
                    out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                            + escapeHtml(cp + groupHref(group.getEsTopicSpaceGroupId())) + "\">Cancel</a>");
                    out.println("              </div>");
                    out.println("            </form>");
                    out.println("          </section>");
                });
    }

    static String removeMessage(int spaceCount) {
        if (spaceCount == 0) {
            return "No Topic Spaces are in this group.";
        }
        return (spaceCount == 1 ? "1 Topic Space is" : spaceCount + " Topic Spaces are")
                + " in this group and will move to No group. You can give "
                + (spaceCount == 1 ? "it" : "them") + " a new group on "
                + (spaceCount == 1 ? "its" : "each space's") + " Settings tab.";
    }

    private void printForm(PrintWriter out, String action, EsTopicSpaceGroup values, String buttonLabel) {
        out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + escapeHtml(action) + "\">");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"groupName\">Group name (required)</label>");
        out.println("                <input class=\"aira-input\" id=\"groupName\" name=\"groupName\" type=\"text\""
                + " required maxlength=\"140\" value=\"" + escapeHtml(orEmpty(values.getGroupName())) + "\" />");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"displayOrder\">Display order (required)</label>");
        out.println("                <input class=\"aira-input\" id=\"displayOrder\" name=\"displayOrder\""
                + " type=\"number\" required value=\""
                + (values.getDisplayOrder() == null ? "" : values.getDisplayOrder()) + "\" />");
        out.println("                <p class=\"aira-meta\">Lowest first. Leave gaps (10, 20, 30) so a group can"
                + " go in between later.</p>");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"description\">Description</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"description\" name=\"description\""
                + " rows=\"2\">" + escapeHtml(orEmpty(values.getDescription())) + "</textarea>");
        out.println("                <p class=\"aira-meta\">What the group holds, in one line.</p>");
        out.println("              </div>");
        out.println("              <div class=\"aira-action-group\">");
        out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">"
                + escapeHtml(buttonLabel) + "</button>");
        out.println("              </div>");
        out.println("            </form>");
    }

    /** A new group goes last by default: ten past the highest order. */
    static EsTopicSpaceGroup newGroupDefaults(List<EsTopicSpaceGroup> groups) {
        int max = groups.stream().mapToInt(g -> g.getDisplayOrder() == null ? 0 : g.getDisplayOrder()).max()
                .orElse(0);
        EsTopicSpaceGroup group = new EsTopicSpaceGroup();
        group.setDisplayOrder(max + 10);
        return group;
    }

    /** Admin › Topic Spaces › Space Groups [› group]. The last part is the current page. */
    static String breadcrumbHtml(String cp, String groupName) {
        StringBuilder html = new StringBuilder("<nav class=\"aira-meta\" aria-label=\"Breadcrumb\">");
        html.append("<a href=\"").append(cp).append("/admin\">Admin</a> &rsaquo; ");
        html.append("<a href=\"").append(cp).append(AdminSpacesServlet.LIST_HREF).append("\">Topic Spaces</a> &rsaquo; ");
        if (groupName == null) {
            html.append("<span aria-current=\"page\">Space Groups</span>");
        } else {
            html.append("<a href=\"").append(cp).append(HREF).append("\">Space Groups</a> &rsaquo; ");
            html.append("<span aria-current=\"page\">").append(escapeHtml(groupName)).append("</span>");
        }
        return html.append("</nav>").toString();
    }

    private List<EsTopicSpace> spacesIn(Long groupId) {
        return topicSpaceDao.findAllOrdered().stream()
                .filter(space -> groupId.equals(space.getEsTopicSpaceGroupId()))
                .toList();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static Integer parseIntOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
