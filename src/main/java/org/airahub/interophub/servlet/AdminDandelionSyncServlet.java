package org.airahub.interophub.servlet;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.DandelionSyncConfigDao;
import org.airahub.interophub.dao.DandelionSyncQueueDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.model.DandelionSyncConfig;
import org.airahub.interophub.model.DandelionSyncQueueItem;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;

/**
 * Dandelion Sync status across all Topic Spaces ({@code /admin/es/dandelion-sync}). Each space's settings and
 * queue are managed inside the space, at {@code /admin/spaces/{code}/dandelion-sync}
 * ({@link AdminSpaceDandelionSyncPage}); an old link with {@code esTopicSpaceId} redirects there.
 */
public class AdminDandelionSyncServlet extends HttpServlet {
    private static final String ACTIVE_HREF = "/admin/es/dandelion-sync";

    private final DandelionSyncConfigDao configDao;
    private final DandelionSyncQueueDao queueDao;
    private final EsTopicSpaceDao topicSpaceDao;

    public AdminDandelionSyncServlet() {
        this.configDao = new DandelionSyncConfigDao();
        this.queueDao = new DandelionSyncQueueDao();
        this.topicSpaceDao = new EsTopicSpaceDao();
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        String spacePath = spacePagePath(request);
        if (spacePath != null) {
            response.sendRedirect(request.getContextPath() + spacePath);
            return;
        }
        boolean unknownSpace = trimToNull(request.getParameter("esTopicSpaceId")) != null;
        renderSpaceList(request, response, unknownSpace ? "Topic Space was not found." : null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireAdmin(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        // Settings and queue actions post to the space's own page now; a stale form lands there without acting.
        String spacePath = spacePagePath(request);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + (spacePath != null ? spacePath : ACTIVE_HREF));
    }

    /** The space's own Dandelion Sync page, when the request names an existing space. */
    private String spacePagePath(HttpServletRequest request) {
        Long spaceId = parseId(trimToNull(request.getParameter("esTopicSpaceId")));
        if (spaceId == null) {
            return null;
        }
        return topicSpaceDao.findById(spaceId)
                .map(space -> AdminSpacesServlet.spaceHref(space.getSpaceCode(), AdminSpacesServlet.Tab.DANDELION_SYNC))
                .orElse(null);
    }

    private void renderSpaceList(HttpServletRequest request, HttpServletResponse response, String errorMessage)
            throws IOException {
        String contextPath = request.getContextPath();
        List<EsTopicSpace> spaces = topicSpaceDao.findAllOrdered();

        AdminShellRenderer.render(request, response, "Dandelion Sync - InteropHub", AdminSection.TOPIC_SPACES,
                ACTIVE_HREF, out -> {
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Dandelion Sync</h2>");
                    out.println(
                            "            <p class=\"aira-meta\">Each Topic Space syncs to its own Dandelion workspace with its own API key. Open a Topic Space to configure it.</p>");
                    if (errorMessage != null && !errorMessage.isBlank()) {
                        out.println("            <div class=\"aira-alert aira-alert--danger\"><p>"
                                + escapeHtml(errorMessage) + "</p></div>");
                    }

                    out.println("            <div class=\"aira-table-wrap\">");
                    out.println("            <table class=\"aira-table\">");
                    out.println(
                            "              <thead><tr><th>Topic Space</th><th>Sync Enabled</th><th>Pending</th><th>Failed</th></tr></thead>");
                    out.println("              <tbody>");
                    for (EsTopicSpace space : spaces) {
                        Optional<DandelionSyncConfig> config = configDao.findActiveForSpace(space.getEsTopicSpaceId());
                        Map<DandelionSyncQueueItem.QueueStatus, Long> counts =
                                queueDao.countByStatus(space.getEsTopicSpaceId());
                        boolean enabled = config.isPresent() && Boolean.TRUE.equals(config.get().getSyncEnabled());
                        out.println("                <tr>");
                        out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath
                                + AdminSpacesServlet.spaceHref(space.getSpaceCode(), AdminSpacesServlet.Tab.DANDELION_SYNC)
                                + "\">"
                                + escapeHtml(orEmpty(space.getSpaceName())) + "</a></td>");
                        out.println("                  <td>" + (enabled
                                ? "<span class=\"aira-badge aira-badge--success\">Yes</span>"
                                : "<span class=\"aira-badge aira-badge--subtle\">No</span>") + "</td>");
                        out.println("                  <td>"
                                + counts.getOrDefault(DandelionSyncQueueItem.QueueStatus.PENDING, 0L) + "</td>");
                        out.println("                  <td>"
                                + counts.getOrDefault(DandelionSyncQueueItem.QueueStatus.FAILED, 0L) + "</td>");
                        out.println("                </tr>");
                    }
                    if (spaces.isEmpty()) {
                        out.println("                <tr><td colspan=\"4\">No Topic Spaces found.</td></tr>");
                    }
                    out.println("              </tbody>");
                    out.println("            </table>");
                    out.println("            </div>");
                    out.println("          </section>");
                });
    }

    private Long parseId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String escapeHtml(String value) {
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
