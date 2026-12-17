package org.airahub.interophub.servlet;

import java.io.IOException;
import java.util.Locale;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicBoardDefinitionDao;
import org.airahub.interophub.dao.EsTopicPathDefinitionDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicStageDefinitionDao;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopicBoardDefinition;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;

/**
 * The old space-scoped admin URLs, which moved inside {@code /admin/spaces/{code}} (admin reorganization
 * Phase 2): {@code /admin/es/neighborhoods}, {@code /admin/es/stages}, {@code /admin/es/paths},
 * {@code /admin/es/topic-boards}, {@code /admin/es/topics} and {@code /admin/es-topic-import}. Old links and
 * bookmarks go to the matching page in the space named by their space parameter ({@code esTopicSpaceId} or
 * {@code space}) or by the item they name; with no space, to the space list. A stale form post lands on the
 * same page without saving.
 */
public class AdminEsLegacyRedirectServlet extends HttpServlet {

    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();
    private final EsNeighborhoodDao neighborhoodDao = new EsNeighborhoodDao();
    private final EsTopicStageDefinitionDao stageDao = new EsTopicStageDefinitionDao();
    private final EsTopicPathDefinitionDao pathDao = new EsTopicPathDefinitionDao();
    private final EsTopicBoardDefinitionDao boardDao = new EsTopicBoardDefinitionDao();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        response.sendRedirect(request.getContextPath() + resolve(request));
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + resolve(request));
    }

    private String resolve(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        Long itemId = parseId(request.getParameter(itemParam(servletPath)));
        Long spaceId = parseId(request.getParameter("esTopicSpaceId"));
        if (spaceId == null) {
            spaceId = parseId(request.getParameter("space"));
        }
        if (spaceId == null && itemId != null) {
            spaceId = itemSpaceId(servletPath, itemId);
        }
        String spaceCode = spaceId == null ? null
                : topicSpaceDao.findById(spaceId).map(EsTopicSpace::getSpaceCode).orElse(null);
        return legacyPath(servletPath, spaceCode, itemId, request.getParameter("mode"));
    }

    /** The query parameter that names one item on an old page, or null for pages without items. */
    static String itemParam(String servletPath) {
        return switch (servletPath) {
            case "/admin/es/neighborhoods" -> "esNeighborhoodId";
            case "/admin/es/stages" -> "esTopicStageDefinitionId";
            case "/admin/es/paths" -> "esTopicPathDefinitionId";
            case "/admin/es/topic-boards" -> "esTopicBoardDefinitionId";
            default -> "-";
        };
    }

    private Long itemSpaceId(String servletPath, Long itemId) {
        return switch (servletPath) {
            case "/admin/es/neighborhoods" ->
                neighborhoodDao.findById(itemId).map(EsNeighborhood::getEsTopicSpaceId).orElse(null);
            case "/admin/es/stages" ->
                stageDao.findById(itemId).map(EsTopicStageDefinition::getEsTopicSpaceId).orElse(null);
            case "/admin/es/paths" ->
                pathDao.findById(itemId).map(EsTopicPathDefinition::getEsTopicSpaceId).orElse(null);
            case "/admin/es/topic-boards" ->
                boardDao.findById(itemId).map(EsTopicBoardDefinition::getEsTopicSpaceId).orElse(null);
            default -> null;
        };
    }

    /**
     * The new path (without context path) for an old URL, given its space's code (null if it named none), the
     * item it named (if any) and its {@code mode} parameter.
     */
    static String legacyPath(String servletPath, String spaceCode, Long itemId, String mode) {
        if (spaceCode == null || spaceCode.isBlank()) {
            return AdminSpacesServlet.LIST_HREF;
        }
        String normalizedMode = mode == null ? "" : mode.trim().toLowerCase(Locale.ROOT);
        AdminSpacesServlet.Tab tab = switch (servletPath) {
            case "/admin/es/neighborhoods" -> AdminSpacesServlet.Tab.NEIGHBORHOODS;
            case "/admin/es/stages" -> AdminSpacesServlet.Tab.STAGES;
            case "/admin/es/paths" -> AdminSpacesServlet.Tab.PATHS;
            case "/admin/es/topic-boards" -> AdminSpacesServlet.Tab.BOARDS;
            case "/admin/es/topics" -> "new".equals(normalizedMode)
                    ? AdminSpacesServlet.Tab.ADD_TOPIC
                    : AdminSpacesServlet.Tab.TOPICS;
            case "/admin/es-topic-import" -> AdminSpacesServlet.Tab.IMPORT;
            default -> AdminSpacesServlet.Tab.OVERVIEW;
        };
        String base = AdminSpacesServlet.spaceHref(spaceCode, tab);
        if (tab.maxRest == 0) {
            return base;
        }
        if (itemId != null) {
            boolean edit = "edit".equals(normalizedMode) && tab != AdminSpacesServlet.Tab.BOARDS;
            return base + "/" + itemId + (edit ? "/edit" : "");
        }
        return "new".equals(normalizedMode) ? base + "/new" : base;
    }

    private static Long parseId(String value) {
        try {
            return value == null ? null : Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
