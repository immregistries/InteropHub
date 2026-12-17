package org.airahub.interophub.servlet;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsCampaignDao;
import org.airahub.interophub.dao.EsNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingPollDao;
import org.airahub.interophub.dao.EsTopicMeetingSurveyDao;
import org.airahub.interophub.dao.EsTopicBoardDefinitionDao;
import org.airahub.interophub.dao.EsTopicPathDefinitionDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicStageDefinitionDao;
import org.airahub.interophub.model.EsCampaign;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingPoll;
import org.airahub.interophub.model.EsTopicMeetingSurvey;
import org.airahub.interophub.model.EsTopicBoardDefinition;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;

/**
 * The old space-scoped admin URLs, which moved inside {@code /admin/spaces/{code}} (admin reorganization
 * Phase 2): {@code /admin/es/neighborhoods}, {@code /admin/es/stages}, {@code /admin/es/paths},
 * {@code /admin/es/topic-boards}, {@code /admin/es/topics} and {@code /admin/es-topic-import} (part 1), and
 * {@code /admin/es/meetings}, {@code meeting-polls}, {@code meeting-poll}, {@code meeting-survey},
 * {@code survey-results}, {@code campaigns} (with {@code /detail}, {@code /edit}, {@code /create}),
 * {@code review-results} and {@code registrations} (part 2). Old links and bookmarks go to the matching page in
 * the space named by their space parameter ({@code esTopicSpaceId} or {@code space}) or by the item they name;
 * with no space, to the space list. A stale form post lands on the same page without saving.
 */
public class AdminEsLegacyRedirectServlet extends HttpServlet {

    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();
    private final EsNeighborhoodDao neighborhoodDao = new EsNeighborhoodDao();
    private final EsTopicStageDefinitionDao stageDao = new EsTopicStageDefinitionDao();
    private final EsTopicPathDefinitionDao pathDao = new EsTopicPathDefinitionDao();
    private final EsTopicBoardDefinitionDao boardDao = new EsTopicBoardDefinitionDao();
    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsTopicMeetingDao seriesDao = new EsTopicMeetingDao();
    private final EsTopicMeetingPollDao pollDao = new EsTopicMeetingPollDao();
    private final EsTopicMeetingSurveyDao assignmentDao = new EsTopicMeetingSurveyDao();
    private final EsCampaignDao campaignDao = new EsCampaignDao();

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
        if (MOVED_IN_PART_2.contains(servletPath)) {
            Target target = movedTarget(request);
            String spaceCode = target == null || target.spaceId() == null ? null
                    : topicSpaceDao.findById(target.spaceId()).map(EsTopicSpace::getSpaceCode).orElse(null);
            return targetPath(spaceCode, target);
        }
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

    /** Old pages moved in Phase 2, part 2 (meetings, polls, survey assignments, campaigns). */
    static final java.util.Set<String> MOVED_IN_PART_2 = java.util.Set.of(
            "/admin/es/meetings", "/admin/es/meeting-polls", "/admin/es/meeting-poll", "/admin/es/meeting-survey",
            "/admin/es/survey-results", "/admin/es/campaigns", "/admin/es/campaigns/detail",
            "/admin/es/campaigns/edit", "/admin/es/campaigns/create", "/admin/es/review-results",
            "/admin/es/registrations");

    /**
     * Where an old page moved to: a space (by id), a tab, the path after the tab and a query string (each may be
     * null).
     */
    record Target(Long spaceId, AdminSpacesServlet.Tab tab, String suffix, String query) {
    }

    /** The new path (without context path) for a target, given its space's code; with no space, the space list. */
    static String targetPath(String spaceCode, Target target) {
        if (target == null || spaceCode == null || spaceCode.isBlank()) {
            return AdminSpacesServlet.LIST_HREF;
        }
        String path = AdminSpacesServlet.spaceHref(spaceCode, target.tab());
        if (target.suffix() != null && !target.suffix().isEmpty()) {
            path += "/" + target.suffix();
        }
        if (target.query() != null && !target.query().isEmpty()) {
            path += "?" + target.query();
        }
        return path;
    }

    private Target movedTarget(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        return switch (servletPath) {
            case "/admin/es/meetings" -> {
                Long seriesId = parseId(request.getParameter("meetingId"));
                if (seriesId != null) {
                    yield new Target(seriesSpaceId(seriesId), AdminSpacesServlet.Tab.MEETINGS,
                            String.valueOf(seriesId), null);
                }
                Long topicId = parseId(request.getParameter("topicId"));
                Long spaceId = topicId == null ? null
                        : topicDao.findById(topicId).map(EsTopic::getEsTopicSpaceId).orElse(null);
                yield new Target(spaceId, AdminSpacesServlet.Tab.MEETINGS,
                        "new".equals(request.getParameter("action")) ? "new" : null,
                        "new".equals(request.getParameter("action")) && topicId != null ? "topicId=" + topicId : null);
            }
            case "/admin/es/meeting-polls" -> seriesTarget(parseId(request.getParameter("esTopicMeetingId")),
                    AdminSpacesServlet.Tab.POLLS, null);
            case "/admin/es/meeting-poll" -> {
                Long pollId = parseId(request.getParameter("pollId"));
                EsTopicMeetingPoll poll = pollId == null ? null : pollDao.findById(pollId).orElse(null);
                yield poll == null ? null
                        : new Target(seriesSpaceId(poll.getEsTopicMeetingId()), AdminSpacesServlet.Tab.POLLS,
                                String.valueOf(pollId), null);
            }
            case "/admin/es/meeting-survey", "/admin/es/survey-results" -> {
                Long assignmentId = parseId(request.getParameter("assignmentId"));
                if (assignmentId != null) {
                    EsTopicMeetingSurvey assignment = assignmentDao.findById(assignmentId).orElse(null);
                    yield assignment == null ? null
                            : new Target(seriesSpaceId(assignment.getEsTopicMeetingId()),
                                    AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS, assignmentId
                                            + ("/admin/es/survey-results".equals(servletPath) ? "/results" : ""),
                                    null);
                }
                yield seriesTarget(parseId(request.getParameter("meetingId")),
                        AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS,
                        "new".equals(request.getParameter("action")) ? "new" : null);
            }
            case "/admin/es/campaigns/detail", "/admin/es/campaigns/edit", "/admin/es/review-results",
                    "/admin/es/registrations" -> {
                String code = request.getParameter("campaignCode");
                EsCampaign campaign = code == null ? null
                        : campaignDao.findByCampaignCode(code.trim()).orElse(null);
                yield campaign == null ? null
                        : new Target(campaign.getEsTopicSpaceId(), AdminSpacesServlet.Tab.CAMPAIGNS,
                                AdminSpaceCampaignPages.campaignSuffix(campaign.getCampaignCode(),
                                        campaignSubPage(servletPath)),
                                "/admin/es/registrations".equals(servletPath) ? displayQuery(request) : null);
            }
            default -> null;
        };
    }

    /** The page under a campaign that an old campaign URL names, or null for the campaign's own page. */
    static String campaignSubPage(String servletPath) {
        return switch (servletPath) {
            case "/admin/es/campaigns/edit" -> "edit";
            case "/admin/es/review-results" -> "results";
            case "/admin/es/registrations" -> "display";
            default -> null;
        };
    }

    /** The display settings an old registrations-display link carried (auto refresh and name limit). */
    private static String displayQuery(HttpServletRequest request) {
        StringBuilder query = new StringBuilder();
        for (String name : new String[] { "auto", "nameLimit" }) {
            String value = request.getParameter(name);
            if (value != null && !value.isBlank()) {
                query.append(query.length() == 0 ? "" : "&").append(name).append("=")
                        .append(URLEncoder.encode(value.trim(), StandardCharsets.UTF_8));
            }
        }
        return query.toString();
    }

    /** A series' page list (polls or survey assignments) narrowed to that series, in the series' space. */
    private Target seriesTarget(Long seriesId, AdminSpacesServlet.Tab tab, String suffix) {
        if (seriesId == null) {
            return null;
        }
        return new Target(seriesSpaceId(seriesId), tab, suffix, "series=" + seriesId);
    }

    /** The space of a meeting series: the space its host topic is in. */
    private Long seriesSpaceId(Long seriesId) {
        return seriesDao.findById(seriesId)
                .map(EsTopicMeeting::getEsTopicId)
                .flatMap(topicDao::findById)
                .map(EsTopic::getEsTopicSpaceId)
                .orElse(null);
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
