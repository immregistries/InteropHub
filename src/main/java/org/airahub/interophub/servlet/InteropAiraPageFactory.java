package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.MeetingAction;
import org.airahub.interophub.model.User;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.EsTopicViewHistoryService;
import org.airahub.interophub.service.InitiativeService;
import org.airahub.interophub.service.MeetingActionQueueService;
import org.airahub.interophub.service.PublicUrlService;
import org.airahub.interophub.service.TopicSpaceAccessService;
import org.immregistries.aira.web.AiraAccountConfig;
import org.immregistries.aira.web.AiraContextConfig;
import org.immregistries.aira.web.AiraDefaults;
import org.immregistries.aira.web.AiraEnvironmentConfig;
import org.immregistries.aira.web.AiraLogo;
import org.immregistries.aira.web.AiraNavigationItem;
import org.immregistries.aira.web.AiraPage;
import org.immregistries.aira.web.AiraSearchConfig;

final class InteropAiraPageFactory {
    private static final String APPLICATION_NAME = "InteropHub";
    private static final String HOME_HREF = "/home";
    private static final String ACTION_QUEUE_HREF = "/welcome";
    private static final String ACTION_QUEUE_LABEL = "Action needed";
    private static final String ACCOUNT_HREF = "/account";
    private static final String ADMIN_HREF = "/admin";
    private static final String SEARCH_ACTION = "/search";
    private static final String SEARCH_PARAMETER = "q";
    private static final String SEARCH_LABEL = "Search InteropHub";
    private static final String SEARCH_PLACEHOLDER = "Search topics or meetings";
    private static final String HEADER_SEARCH_SCRIPT_PATH = "/js/header-search.js";
    private static final String LOCAL_ENV_LABEL = "Local";
    private static final String LOCAL_ENV_DESCRIPTION = "Running in localhost mode";
    private static final String SIGNED_IN_USER_FALLBACK = "Signed in user";
    private static final String WELCOME_CONTEXT_TITLE = "Interoperability Hub";
    private static final int MAX_WELCOME_SPACE_ITEMS = 5;
    private static final String EMERGING_STANDARDS_SPACE_CODE = "emerging-standards";
    private static final int RECENT_TOPIC_VIEWS_SCANNED = 50;
    private static final String ALL_TOPIC_SPACES_LABEL = "All Topic Spaces";
    /** The full list on the home page; {@code WelcomeServlet} gives that section this id. */
    static final String TOPIC_SPACES_SECTION_ID = "topic-spaces";
    private static final String ALL_TOPIC_SPACES_HREF = "/welcome#" + TOPIC_SPACES_SECTION_ID;

    private static final Logger LOGGER = Logger.getLogger(InteropAiraPageFactory.class.getName());
    private static final String INITIATIVES_NAV_ACTIVE = "initiativesNavActive";
    private static final String LAST_TOPIC_SPACE_CODE_SESSION_KEY = "interophub.lastTopicSpaceCode";
    private static final ThreadLocal<HttpServletRequest> PAGE_REQUEST = new ThreadLocal<>();
    private static final AuthFlowService AUTH_FLOW_SERVICE = new AuthFlowService();
    private static final PublicUrlService PUBLIC_URL_SERVICE = new PublicUrlService();
    private static final EsTopicSpaceDao TOPIC_SPACE_DAO = new EsTopicSpaceDao();
    private static final TopicSpaceAccessService TOPIC_SPACE_ACCESS_SERVICE = new TopicSpaceAccessService();
    private static final MeetingActionQueueService MEETING_ACTION_QUEUE_SERVICE = new MeetingActionQueueService();
    private static final EsTopicViewHistoryService TOPIC_VIEW_HISTORY_SERVICE = new EsTopicViewHistoryService();

    private InteropAiraPageFactory() {
    }

    static AiraPage.Builder base(HttpServletRequest request, String documentTitle) {
        Optional<User> authenticatedUser = AUTH_FLOW_SERVICE.findAuthenticatedUser(request);
        return base(request, documentTitle, authenticatedUser, PUBLIC_URL_SERVICE.isLocalhostMode());
    }

    /** Like {@link #base(HttpServletRequest, String)}, with the localhost-mode flag supplied by the caller (no database read). */
    static AiraPage.Builder base(HttpServletRequest request, String documentTitle, boolean localhostMode) {
        Optional<User> authenticatedUser = AUTH_FLOW_SERVICE.findAuthenticatedUser(request);
        return base(request, documentTitle, authenticatedUser, localhostMode);
    }

    static AiraPage.Builder base(HttpServletRequest request, String documentTitle, Optional<User> authenticatedUser,
            boolean localhostMode) {
        PAGE_REQUEST.set(request);
        AiraPage.Builder builder = AiraPage.builder()
                .applicationName(APPLICATION_NAME)
                .applicationVersion(InteropVersionResolver.getApplicationVersion())
                .documentTitle(documentTitle)
                .contextPath(request.getContextPath())
                .identityHref(HOME_HREF)
                .logo(new AiraLogo(AiraDefaults.DEFAULT_LOGO_PATH, AiraDefaults.DEFAULT_LOGO_ALT_TEXT))
                .account(buildAccountConfig(authenticatedUser == null ? Optional.empty() : authenticatedUser))
                .search(new AiraSearchConfig(SEARCH_ACTION, SEARCH_PARAMETER, SEARCH_LABEL, SEARCH_PLACEHOLDER));

        if (localhostMode) {
            builder.environment(new AiraEnvironmentConfig(LOCAL_ENV_LABEL, LOCAL_ENV_DESCRIPTION));
        }

        authenticatedUser.map(User::getUserId).ifPresent(userId -> {
            int needsAttentionCount = countNeedsAttention(userId);
            if (needsAttentionCount > 0) {
                builder.addGlobalAction(ACTION_QUEUE_LABEL, ACTION_QUEUE_HREF, "danger", needsAttentionCount);
            }
        });

        return builder;
    }

    /**
     * Count of unsnoozed due-or-overdue meeting-cadence actions, for the header
     * badge shown on every authenticated page (docs/interophub-meeting-cadence-design.md).
     * Upcoming (not-yet-due) and snoozed actions are excluded - this is a
     * "needs attention now" signal, not a full backlog count.
     */
    private static int countNeedsAttention(Long userId) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        int count = 0;
        for (MeetingAction action : MEETING_ACTION_QUEUE_SERVICE.getVisibleMeetingActions(userId)) {
            if (action.isOverdue() && !action.isSnoozed(now)) {
                count++;
            }
        }
        return count;
    }

    /**
     * The {@code <script>} tag that wires up the header search-as-you-type
     * combobox behavior. {@link AiraPage} has no hook for injecting a script
     * tag into every page, so each servlet that renders a full page must print
     * this into its own body content before calling {@code page.writeEnd(out)}.
     */
    static String headerSearchScriptTag(String contextPath) {
        String path = contextPath == null ? "" : contextPath;
        return "    <script src=\"" + path + HEADER_SEARCH_SCRIPT_PATH + "\" defer></script>";
    }

    static AiraContextConfig topicsMeetingsContext(String contextLabel, String spaceCode, boolean topicsActive,
            boolean meetingsActive) {
        return topicsMeetingsContext(contextLabel, spaceCode, topicsActive, meetingsActive, false);
    }

    static AiraContextConfig topicsMeetingsContext(String contextLabel, String spaceCode, boolean topicsActive,
            boolean meetingsActive, boolean supportersActive) {
        return buildTopicsMeetingsContext(contextLabel, spaceCode, topicsActive, meetingsActive, supportersActive,
                true);
    }

    private static AiraContextConfig buildTopicsMeetingsContext(String contextLabel, String spaceCode,
            boolean topicsActive, boolean meetingsActive, boolean supportersActive, boolean rememberSpace) {
        String label = trimToNull(contextLabel);
        if (label == null) {
            label = "InteropHub";
        }
        String topicsHref = "/es/topics";
        String meetingsHref = "/es/meetings";
        String titleHref = null;
        String normalizedSpaceCode = trimToNull(spaceCode);
        if (normalizedSpaceCode != null) {
            String encodedSpaceCode = URLEncoder.encode(normalizedSpaceCode, StandardCharsets.UTF_8)
                    .replace("+", "%20");
            topicsHref += "?space=" + encodedSpaceCode;
            meetingsHref += "?space=" + encodedSpaceCode;
            // The Topic Space name in the context header leads back to that space's home.
            titleHref = "/spaces/" + encodedSpaceCode + "/topics";
        }
        List<AiraNavigationItem> items = new ArrayList<>();
        items.add(new AiraNavigationItem("Topics", topicsHref, topicsActive));
        items.add(new AiraNavigationItem("Meetings", meetingsHref, meetingsActive));
        // Supporters is currently Emerging-Standards-specific presentation of a
        // system-wide model (see docs/add-supporters.md) - only that Topic Space
        // gets the nav entry, not every Topic Space using this shared context.
        if (EMERGING_STANDARDS_SPACE_CODE.equalsIgnoreCase(normalizedSpaceCode)) {
            items.add(new AiraNavigationItem("Supporters", "/es/supporters", supportersActive));
        }
        HttpServletRequest request = PAGE_REQUEST.get();
        if (request != null && showInitiativesNav(request)) {
            boolean initiativesActive = Boolean.TRUE.equals(request.getAttribute(INITIATIVES_NAV_ACTIVE));
            items.add(new AiraNavigationItem("Initiatives", "/es/initiatives", initiativesActive));
            if (rememberSpace && normalizedSpaceCode != null) {
                rememberTopicSpace(request, normalizedSpaceCode);
            }
        }
        return new AiraContextConfig(label, titleHref, items);
    }

    /**
     * Initiatives do not belong to a Topic Space, so their pages draw the blue
     * bar of the space the person was last in. Topics and Meetings then take
     * them back where they came from instead of to Emerging Standards. With no
     * remembered space (or one they can no longer see), the Emerging Standards
     * bar is used, titled "InteropHub" and not linked to a space.
     */
    static AiraContextConfig initiativesContext() {
        EsTopicSpace lastSpace = rememberedTopicSpace(PAGE_REQUEST.get());
        if (lastSpace != null) {
            return buildTopicsMeetingsContext(lastSpace.getSpaceName(), lastSpace.getSpaceCode(), false, false,
                    false, false);
        }
        AiraContextConfig emergingStandards = buildTopicsMeetingsContext("InteropHub",
                EMERGING_STANDARDS_SPACE_CODE, false, false, false, false);
        return new AiraContextConfig(emergingStandards.title(), emergingStandards.navigationItems());
    }

    /** Only stored for people who see the Initiatives link: they are the only ones who read it back. */
    private static void rememberTopicSpace(HttpServletRequest request, String spaceCode) {
        try {
            request.getSession(true).setAttribute(LAST_TOPIC_SPACE_CODE_SESSION_KEY, spaceCode);
        } catch (IllegalStateException ex) {
            // The response is already committed; the next page will remember it.
        }
    }

    private static EsTopicSpace rememberedTopicSpace(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        try {
            jakarta.servlet.http.HttpSession session = request.getSession(false);
            Object code = session == null ? null : session.getAttribute(LAST_TOPIC_SPACE_CODE_SESSION_KEY);
            if (!(code instanceof String spaceCode)) {
                return null;
            }
            EsTopicSpace space = TOPIC_SPACE_DAO.findBySpaceCode(spaceCode)
                    .filter(candidate -> Boolean.TRUE.equals(candidate.getIsActive()))
                    .orElse(null);
            User user = AUTH_FLOW_SERVICE.findAuthenticatedUser(request).orElse(null);
            return space != null && TOPIC_SPACE_ACCESS_SERVICE.canViewSpace(user, space) ? space : null;
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not read the remembered Topic Space; using Emerging Standards", ex);
            return null;
        }
    }

    static void markInitiativesNavActive(HttpServletRequest request) {
        request.setAttribute(INITIATIVES_NAV_ACTIVE, Boolean.TRUE);
    }

    private static boolean showInitiativesNav(HttpServletRequest request) {
        try {
            User user = AUTH_FLOW_SERVICE.findAuthenticatedUser(request).orElse(null);
            return new InitiativeService().canSeeNavigation(user);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not decide whether to show Initiatives in the navigation", ex);
            return false;
        }
    }

    /**
     * Context navigation listing public topic spaces, for pre-authentication pages
     * (sign-in, register, magic-link confirmation) so a visitor can browse public
     * spaces before signing in. Mirrors what {@code WelcomeServlet} shows an
     * anonymous visitor.
     */
    static AiraContextConfig publicTopicSpacePickerContext() {
        List<EsTopicSpace> publicSpaces = TOPIC_SPACE_ACCESS_SERVICE.filterVisibleSpaces(null,
                TOPIC_SPACE_DAO.findAllActiveOrdered());
        return topicSpacePickerContext(publicSpaces);
    }

    /**
     * Context navigation for a signed-in person: the Topic Spaces they used most
     * recently come first (from their topic view history), and the remaining
     * visible spaces fill the menu in their usual order. With many Topic Spaces
     * a fixed first-five list hid the ones people actually work in.
     *
     * @param visibleTopicSpaces spaces this person may see, in default order
     */
    static AiraContextConfig topicSpacePickerContextForUser(Long userId, List<EsTopicSpace> visibleTopicSpaces) {
        return topicSpacePickerContext(orderByRecentUse(visibleTopicSpaces, recentTopicSpaceIds(userId)));
    }

    /**
     * Puts the spaces named in {@code recentSpaceIds} first, in that order, then
     * the rest of {@code visibleTopicSpaces} in their given order. Ids of spaces
     * not in the visible list are ignored, so history never reveals a space the
     * person can no longer see.
     */
    static List<EsTopicSpace> orderByRecentUse(List<EsTopicSpace> visibleTopicSpaces, List<Long> recentSpaceIds) {
        Map<Long, EsTopicSpace> visibleById = new LinkedHashMap<>();
        List<EsTopicSpace> withoutId = new ArrayList<>();
        for (EsTopicSpace space : visibleTopicSpaces) {
            if (space.getEsTopicSpaceId() == null) {
                withoutId.add(space);
            } else {
                visibleById.putIfAbsent(space.getEsTopicSpaceId(), space);
            }
        }
        List<EsTopicSpace> ordered = new ArrayList<>();
        for (Long spaceId : recentSpaceIds) {
            EsTopicSpace space = visibleById.remove(spaceId);
            if (space != null) {
                ordered.add(space);
            }
        }
        for (EsTopicSpace space : visibleTopicSpaces) {
            if (space.getEsTopicSpaceId() != null && visibleById.remove(space.getEsTopicSpaceId()) != null) {
                ordered.add(space);
            }
        }
        ordered.addAll(withoutId);
        return ordered;
    }

    /** Topic Space ids from the person's recent topic views, most recent first, without repeats. */
    private static List<Long> recentTopicSpaceIds(Long userId) {
        if (userId == null) {
            return List.of();
        }
        try {
            Set<Long> spaceIds = new LinkedHashSet<>();
            for (EsTopicViewHistoryService.RecentlyViewedTopic view : TOPIC_VIEW_HISTORY_SERVICE
                    .findRecentAuthenticatedTopicViews(userId, RECENT_TOPIC_VIEWS_SCANNED)) {
                if (view.topicSpaceId() != null) {
                    spaceIds.add(view.topicSpaceId());
                }
            }
            return new ArrayList<>(spaceIds);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not read recent Topic Spaces; using the default menu order", ex);
            return List.of();
        }
    }

    static AiraContextConfig topicSpacePickerContext(List<EsTopicSpace> orderedTopicSpaces) {
        List<AiraNavigationItem> items = new ArrayList<>();
        boolean moreSpaces = false;
        for (EsTopicSpace topicSpace : orderedTopicSpaces) {
            String spaceCode = trimToNull(topicSpace.getSpaceCode());
            if (spaceCode == null) {
                continue;
            }
            if (items.size() >= MAX_WELCOME_SPACE_ITEMS) {
                moreSpaces = true;
                break;
            }
            String spaceName = trimToNull(topicSpace.getSpaceName());
            items.add(new AiraNavigationItem(
                    spaceName == null ? "Topic Space" : spaceName,
                    "/spaces/" + URLEncoder.encode(spaceCode, StandardCharsets.UTF_8).replace("+", "%20")
                            + "/topics",
                    false));
        }
        if (moreSpaces) {
            items.add(new AiraNavigationItem(ALL_TOPIC_SPACES_LABEL, ALL_TOPIC_SPACES_HREF, false));
        }
        return new AiraContextConfig(WELCOME_CONTEXT_TITLE, items);
    }

    private static AiraAccountConfig buildAccountConfig(Optional<User> authenticatedUser) {
        if (authenticatedUser.isPresent()) {
            User user = authenticatedUser.get();
            if (AUTH_FLOW_SERVICE.isAdminUser(user)) {
                return new AiraAccountConfig(resolveUserDisplayName(user), "Admin", ADMIN_HREF);
            }
            return new AiraAccountConfig(resolveUserDisplayName(user), "Account", ACCOUNT_HREF);
        }
        return new AiraAccountConfig("", "Sign in", HOME_HREF);
    }

    /**
     * Dark context-nav row for the 4 top-level admin areas, shown on every
     * admin page (mirrors {@link #topicsMeetingsContext}). Also includes a
     * plain "Account" link back to the personal account page, since admins no
     * longer see that in the global header once it shows "Admin" instead.
     */
    static AiraContextConfig adminContext(AdminSection activeSection) {
        List<AiraNavigationItem> items = new ArrayList<>();
        for (AdminSection section : AdminSection.values()) {
            items.add(new AiraNavigationItem(section.label, section.homeHref, section == activeSection));
        }
        items.add(new AiraNavigationItem("Account", ACCOUNT_HREF, false));
        return new AiraContextConfig("Admin", items);
    }

    private static String resolveUserDisplayName(User user) {
        if (user == null) {
            return SIGNED_IN_USER_FALLBACK;
        }

        String firstName = trimToNull(user.getFirstName());
        String lastName = trimToNull(user.getLastName());
        if (firstName != null && lastName != null) {
            return firstName + " " + lastName;
        }

        String email = trimToNull(user.getEmail());
        if (email != null) {
            return email;
        }

        return SIGNED_IN_USER_FALLBACK;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
