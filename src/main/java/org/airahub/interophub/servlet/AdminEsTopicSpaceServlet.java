package org.airahub.interophub.servlet;

import java.io.IOException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.model.EsTopicSpace;

/**
 * The old Topic Space admin URL ({@code /admin/es/topic-spaces}). Topic Space admin moved to
 * {@code /admin/spaces} ({@link AdminSpacesServlet}); this sends old links and bookmarks to the matching
 * new page:
 * <ul>
 * <li>{@code ?mode=new} goes to {@code /admin/spaces/new};</li>
 * <li>{@code ?esTopicSpaceId=N} goes to the space's Overview, {@code &mode=edit} to its Settings and
 * {@code &mode=report} to its Report;</li>
 * <li>anything else goes to the space list.</li>
 * </ul>
 */
public class AdminEsTopicSpaceServlet extends HttpServlet {

    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        String spaceCode = null;
        Long spaceId = parseId(request.getParameter("esTopicSpaceId"));
        if (spaceId != null) {
            spaceCode = topicSpaceDao.findById(spaceId).map(EsTopicSpace::getSpaceCode).orElse(null);
        }
        response.sendRedirect(request.getContextPath() + redirectPath(request.getParameter("mode"), spaceCode));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        // Forms post to /admin/spaces now; a stale form lands on the list rather than saving.
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + AdminSpacesServlet.LIST_HREF);
    }

    /** The new path (without context path) for an old URL's {@code mode} and the space's code, if any. */
    static String redirectPath(String mode, String spaceCode) {
        String normalizedMode = mode == null ? "" : mode.trim().toLowerCase();
        if (spaceCode == null || spaceCode.isBlank()) {
            return "new".equals(normalizedMode)
                    ? AdminSpacesServlet.LIST_HREF + "/" + AdminSpacesServlet.NEW_CODE
                    : AdminSpacesServlet.LIST_HREF;
        }
        AdminSpacesServlet.Tab tab = switch (normalizedMode) {
            case "edit" -> AdminSpacesServlet.Tab.SETTINGS;
            case "report" -> AdminSpacesServlet.Tab.REPORT;
            default -> AdminSpacesServlet.Tab.OVERVIEW;
        };
        return AdminSpacesServlet.spaceHref(spaceCode, tab);
    }

    private static Long parseId(String value) {
        try {
            return value == null ? null : Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
