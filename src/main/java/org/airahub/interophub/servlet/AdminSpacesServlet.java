package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicSpaceGroupDao;
import org.airahub.interophub.dao.EsTopicSpaceMemberDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceGroup;
import org.airahub.interophub.model.EsTopicSpaceMember;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.EmailReason;
import org.airahub.interophub.service.EmailTemplates;
import org.airahub.interophub.service.HubLinkService;
import org.airahub.interophub.service.PersonInviteMailer;
import org.airahub.interophub.service.PersonNames;
import org.airahub.interophub.service.PersonPicker;
import org.airahub.interophub.service.PersonPickerService;
import org.airahub.interophub.service.TopicSpaceAccessService;
import org.airahub.interophub.service.TopicSpaceAutoMembershipService;
import org.airahub.interophub.service.TopicSpaceMemberPickerContext;

/**
 * Topic Space admin, with the space in the URL (docs/admin-reorganization-plan.md, section 3.2):
 * <ul>
 * <li>{@code /admin/spaces}: the space list, sorted into space groups ({@link AdminSpaceGroupsServlet}),
 * with a search filter.</li>
 * <li>{@code /admin/spaces/new}: create a space.</li>
 * <li>{@code /admin/spaces/{code}}: inside one space, with tabs {@code settings}, {@code members} and
 * {@code report}, the space's own right-rail menu and a breadcrumb.</li>
 * </ul>
 * The old {@code /admin/es/topic-spaces} URLs redirect here ({@link AdminEsTopicSpaceServlet}).
 * <p>
 * InteropHub admins see every space and every tab. A space's ADMIN members who aren't InteropHub admins
 * (plan section 3.2, decision 5.2) see only their own spaces and only {@link #SPACE_ADMIN_TABS}; they can edit
 * Settings except Active (visibility is set when the space is created), manage members, ADMINs included, and
 * manage the space's structure, topics, meeting series, polls and survey assignments. Import, Campaigns, Guides
 * and Dandelion Sync stay with InteropHub admins.
 */
public class AdminSpacesServlet extends HttpServlet {

    static final String LIST_HREF = "/admin/spaces";
    static final String NEW_CODE = "new";

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /**
     * The tabs inside one Topic Space, in menu order. {@code group} is the rail heading the tab sits under;
     * {@code maxRest} is how many path parts may follow the tab ({@code neighborhoods/12/edit} has two).
     */
    enum Tab {
        OVERVIEW("", "Overview", null, 0),
        SETTINGS("settings", "Settings", null, 0),
        MEMBERS("members", "Members & Roles", null, 0),
        NEIGHBORHOODS("neighborhoods", "Neighborhoods", "Structure", 2),
        STAGES("stages", "Stages", "Structure", 2),
        PATHS("paths", "Advancement Paths", "Structure", 2),
        BOARDS("boards", "Topic Boards", "Structure", 1),
        TOPICS("topics", "Topics", "Topics", 0),
        ADD_TOPIC("add-topic", "Add Topic", "Topics", 0),
        IMPORT("import", "Import", "Topics", 0),
        MEETINGS("meetings", "Meeting Series", "Meetings", 1),
        POLLS("polls", "Polls", "Meetings", 1),
        SURVEY_ASSIGNMENTS("survey-assignments", "Survey Assignments", "Meetings", 2),
        CAMPAIGNS("campaigns", "Campaigns", "Reviews", 2),
        GUIDES("guides", "Guides", "Guides", 0),
        DANDELION_SYNC("dandelion-sync", "Dandelion Sync", "Integrations", 0),
        REPORT("report", "Report", null, 0);

        final String slug;
        final String label;
        final String group;
        final int maxRest;

        Tab(String slug, String label, String group, int maxRest) {
            this.slug = slug;
            this.label = label;
            this.group = group;
            this.maxRest = maxRest;
        }

        static Tab fromSlug(String slug) {
            for (Tab tab : values()) {
                if (tab.slug.equals(slug)) {
                    return tab;
                }
            }
            return null;
        }
    }

    /**
     * Where a request points: the list ({@code code == null}), the create page, or a space, a tab and the path
     * parts after the tab ({@code rest}).
     */
    /** The tabs a space ADMIN member who isn't an InteropHub admin may open in their own space. */
    static final java.util.Set<Tab> SPACE_ADMIN_TABS = java.util.EnumSet.of(Tab.OVERVIEW, Tab.SETTINGS, Tab.MEMBERS,
            Tab.NEIGHBORHOODS, Tab.STAGES, Tab.PATHS, Tab.BOARDS, Tab.TOPICS, Tab.ADD_TOPIC, Tab.MEETINGS, Tab.POLLS,
            Tab.SURVEY_ASSIGNMENTS, Tab.REPORT);

    static final String NOT_SPACE_ADMIN_MESSAGE = "You must be an InteropHub admin, or an ADMIN of this Topic Space,"
            + " to open this page.";

    record Route(String code, Tab tab, List<String> rest) {
        Route(String code, Tab tab) {
            this(code, tab, List.of());
        }

        boolean isList() {
            return code == null;
        }

        boolean isNew() {
            return NEW_CODE.equals(code) && tab == Tab.OVERVIEW;
        }
    }

    private final EsTopicSpaceDao topicSpaceDao;
    private final EsTopicSpaceGroupDao groupDao = new EsTopicSpaceGroupDao();
    private final EsTopicSpaceMemberDao memberDao;
    private final EsTopicDao topicDao;
    private final EsMeetingDao meetingDao;
    private final UserDao userDao;
    private final TopicSpaceAccessService accessService = new TopicSpaceAccessService();
    private final TopicSpaceAutoMembershipService autoMembershipService;
    private final PersonPickerService pickerService = new PersonPickerService();
    private final PersonInviteMailer inviteMailer = new PersonInviteMailer();
    private final HubLinkService hubLinkService = new HubLinkService();
    private final Map<SpaceStructureKind<?>, AdminSpacePage.Handler> structurePages = Map.of(
            SpaceStructureKind.NEIGHBORHOODS, new AdminSpaceStructurePages<>(SpaceStructureKind.NEIGHBORHOODS),
            SpaceStructureKind.STAGES, new AdminSpaceStructurePages<>(SpaceStructureKind.STAGES),
            SpaceStructureKind.PATHS, new AdminSpaceStructurePages<>(SpaceStructureKind.PATHS));
    private final AdminSpacePage.Handler boardPages = new AdminSpaceBoardPages();
    private final AdminSpacePage.Handler topicPages = new AdminSpaceTopicPages();
    private final AdminSpacePage.Handler importPage = new AdminSpaceImportPage();
    private final AdminSpacePage.Handler dandelionSyncPage = new AdminSpaceDandelionSyncPage();
    private final AdminSpacePage.Handler meetingPages = new AdminSpaceMeetingPages();
    private final AdminSpacePage.Handler pollPages = new AdminSpacePollPages();
    private final AdminSpacePage.Handler surveyAssignmentPages = new AdminSpaceSurveyAssignmentPages();
    private final AdminSpacePage.Handler campaignPages = new AdminSpaceCampaignPages();
    private final AdminSpacePage.Handler guidesPage = new AdminSpaceGuidesPage();

    public AdminSpacesServlet() {
        this.topicSpaceDao = new EsTopicSpaceDao();
        this.memberDao = new EsTopicSpaceMemberDao();
        this.topicDao = new EsTopicDao();
        this.meetingDao = new EsMeetingDao();
        this.userDao = new UserDao();
        this.autoMembershipService = new TopicSpaceAutoMembershipService();
    }

    // ---------------------------------------------------------------- routing

    /**
     * Parses the path after {@code /admin/spaces}. Returns null when the path names no page
     * (too many parts, or an unknown tab).
     */
    static Route parseRoute(String pathInfo) {
        String path = pathInfo == null ? "" : pathInfo.trim();
        while (path.startsWith("/")) {
            path = path.substring(1);
        }
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.isEmpty()) {
            return new Route(null, null);
        }
        String[] parts = path.split("/");
        String code = parts[0].toLowerCase(Locale.ROOT);
        if (parts.length == 1) {
            return new Route(code, Tab.OVERVIEW);
        }
        if (NEW_CODE.equals(code)) {
            return null;
        }
        Tab tab = Tab.fromSlug(parts[1].toLowerCase(Locale.ROOT));
        if (tab == null || tab == Tab.OVERVIEW || parts.length - 2 > tab.maxRest) {
            return null;
        }
        List<String> rest = new ArrayList<>();
        for (int i = 2; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                return null;
            }
            rest.add(parts[i]);
        }
        return new Route(code, tab, List.copyOf(rest));
    }

    /** Path (without context path) of a tab inside a space. */
    static String spaceHref(String spaceCode, Tab tab) {
        String base = LIST_HREF + "/" + URLEncoder.encode(spaceCode == null ? "" : spaceCode, StandardCharsets.UTF_8)
                .replace("+", "%20");
        return tab == null || tab.slug.isEmpty() ? base : base + "/" + tab.slug;
    }

    /** The right-rail menu shown inside a space: the tabs, under their group headings. */
    static List<AdminSectionNavRenderer.NavGroup> spaceRailGroups(String spaceCode) {
        return spaceRailGroups(spaceCode, true);
    }

    /** The space rail; without {@code globalAdmin}, only the tabs a space ADMIN member may open. */
    static List<AdminSectionNavRenderer.NavGroup> spaceRailGroups(String spaceCode, boolean globalAdmin) {
        List<AdminSectionNavRenderer.NavGroup> groups = new ArrayList<>();
        String currentGroup = null;
        List<AdminSectionNavRenderer.NavItem> items = new ArrayList<>();
        for (Tab tab : Tab.values()) {
            if (!globalAdmin && !SPACE_ADMIN_TABS.contains(tab)) {
                continue;
            }
            if (!items.isEmpty() && !java.util.Objects.equals(currentGroup, tab.group)) {
                groups.add(new AdminSectionNavRenderer.NavGroup(currentGroup, items));
                items = new ArrayList<>();
            }
            currentGroup = tab.group;
            items.add(new AdminSectionNavRenderer.NavItem(tab.label, spaceHref(spaceCode, tab)));
        }
        groups.add(new AdminSectionNavRenderer.NavGroup(currentGroup, items));
        groups.add(new AdminSectionNavRenderer.NavGroup("Topic Spaces", List.of(
                new AdminSectionNavRenderer.NavItem(globalAdmin ? "All Topic Spaces" : "My Topic Spaces", LIST_HREF))));
        return groups;
    }

    /** Admin › Topic Spaces › space › tab. The last part is the current page and isn't a link. */
    static String breadcrumbHtml(String contextPath, String spaceName, String spaceCode, Tab tab) {
        return breadcrumbHtml(contextPath, spaceName, spaceCode, tab, null);
    }

    /**
     * Admin › Topic Spaces › space › tab › leaf, for a page under a tab (such as one neighborhood). With no
     * leaf, the tab is the current page.
     */
    static String breadcrumbHtml(String contextPath, String spaceName, String spaceCode, Tab tab, String leaf) {
        return breadcrumbHtml(contextPath, spaceName, spaceCode, tab, leaf, true);
    }

    /** The breadcrumb; without {@code globalAdmin} it starts at Topic Spaces (the admin Overview is closed). */
    static String breadcrumbHtml(String contextPath, String spaceName, String spaceCode, Tab tab, String leaf,
            boolean globalAdmin) {
        StringBuilder html = new StringBuilder();
        html.append("<nav class=\"aira-meta\" aria-label=\"Breadcrumb\">");
        if (globalAdmin) {
            html.append("<a href=\"").append(contextPath).append("/admin\">Admin</a> &rsaquo; ");
        }
        html.append("<a href=\"").append(contextPath).append(LIST_HREF).append("\">Topic Spaces</a> &rsaquo; ");
        if (spaceCode == null) {
            html.append("<span aria-current=\"page\">").append(escapeHtml(spaceName)).append("</span>");
        } else {
            html.append("<a href=\"").append(escapeHtml(contextPath + spaceHref(spaceCode, Tab.OVERVIEW)))
                    .append("\">").append(escapeHtml(spaceName)).append("</a> &rsaquo; ");
            if (leaf == null || tab == Tab.OVERVIEW) {
                html.append("<span aria-current=\"page\">").append(escapeHtml(tab.label)).append("</span>");
            } else {
                html.append("<a href=\"").append(escapeHtml(contextPath + spaceHref(spaceCode, tab)))
                        .append("\">").append(escapeHtml(tab.label)).append("</a> &rsaquo; ");
                html.append("<span aria-current=\"page\">").append(escapeHtml(leaf)).append("</span>");
            }
        }
        html.append("</nav>");
        return html.toString();
    }

    /** The handler for a tab that has its own page class, or null for the tabs drawn here. */
    private AdminSpacePage.Handler handlerFor(Tab tab) {
        return switch (tab) {
            case NEIGHBORHOODS -> structurePages.get(SpaceStructureKind.NEIGHBORHOODS);
            case STAGES -> structurePages.get(SpaceStructureKind.STAGES);
            case PATHS -> structurePages.get(SpaceStructureKind.PATHS);
            case BOARDS -> boardPages;
            case TOPICS, ADD_TOPIC -> topicPages;
            case IMPORT -> importPage;
            case DANDELION_SYNC -> dandelionSyncPage;
            case MEETINGS -> meetingPages;
            case POLLS -> pollPages;
            case SURVEY_ASSIGNMENTS -> surveyAssignmentPages;
            case CAMPAIGNS -> campaignPages;
            case GUIDES -> guidesPage;
            default -> null;
        };
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireSignedIn(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        boolean globalAdmin = AdminAccessGuard.isGlobalAdmin(adminUser.get());

        Route route = parseRoute(request.getPathInfo());
        if (route == null) {
            if (!globalAdmin) {
                AdminAccessGuard.renderForbidden(request, response, NOT_SPACE_ADMIN_MESSAGE);
                return;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (route.isList()) {
            List<EsTopicSpace> spaces = globalAdmin ? topicSpaceDao.findAllOrdered() : administeredSpaces(adminUser.get());
            if (!globalAdmin && spaces.isEmpty()) {
                AdminAccessGuard.renderForbidden(request, response);
                return;
            }
            renderList(request, response, spaces, globalAdmin);
            return;
        }
        if (route.isNew()) {
            if (!globalAdmin) {
                AdminAccessGuard.renderForbidden(request, response);
                return;
            }
            EsTopicSpace blank = new EsTopicSpace();
            blank.setDisplayOrder(0);
            blank.setIsActive(Boolean.TRUE);
            blank.setVisibility(EsTopicSpace.Visibility.PUBLIC);
            renderCreateForm(request, response, blank, null);
            return;
        }

        EsTopicSpace topicSpace = findSpaceFor(request, response, route, adminUser.get(), globalAdmin);
        if (topicSpace == null) {
            return;
        }

        AdminSpacePage.Handler handler = handlerFor(route.tab());
        if (handler != null) {
            handler.get(new AdminSpacePage(request, response, topicSpace, adminUser.get(), route.tab(), route.rest(),
                    globalAdmin));
            return;
        }
        switch (route.tab()) {
            case OVERVIEW -> renderOverview(request, response, topicSpace, overviewMessage(request), globalAdmin);
            case SETTINGS -> renderSettings(request, response, topicSpace, settingsMessage(request), null, globalAdmin);
            case MEMBERS -> renderMembers(request, response, topicSpace, membersMessage(request), false, globalAdmin);
            case REPORT -> renderReport(request, response, topicSpace, globalAdmin);
            default -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> adminUser = AdminAccessGuard.requireSignedIn(request, response);
        if (adminUser.isEmpty()) {
            return;
        }
        boolean globalAdmin = AdminAccessGuard.isGlobalAdmin(adminUser.get());

        Route route = parseRoute(request.getPathInfo());
        if (route == null || route.isList()) {
            if (!globalAdmin) {
                AdminAccessGuard.renderForbidden(request, response, NOT_SPACE_ADMIN_MESSAGE);
                return;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        if (route.isNew()) {
            if (!globalAdmin) {
                AdminAccessGuard.renderForbidden(request, response);
                return;
            }
            handleSave(request, response, new EsTopicSpace(), true, true);
            return;
        }

        EsTopicSpace topicSpace = findSpaceFor(request, response, route, adminUser.get(), globalAdmin);
        if (topicSpace == null) {
            return;
        }

        AdminSpacePage.Handler handler = handlerFor(route.tab());
        if (handler != null) {
            handler.post(new AdminSpacePage(request, response, topicSpace, adminUser.get(), route.tab(), route.rest(),
                    globalAdmin));
            return;
        }
        if (route.tab() == Tab.SETTINGS) {
            handleSave(request, response, topicSpace, false, globalAdmin);
            return;
        }
        if (route.tab() == Tab.MEMBERS) {
            String action = trimToNull(request.getParameter("action"));
            if ("addMember".equalsIgnoreCase(action)) {
                handleAddMember(request, response, topicSpace, adminUser.get(), globalAdmin);
                return;
            }
            if ("removeMember".equalsIgnoreCase(action)) {
                handleChangeMemberStatus(request, response, topicSpace, adminUser.get(),
                        EsTopicSpaceMember.MemberStatus.REMOVED, globalAdmin);
                return;
            }
            if ("restoreMember".equalsIgnoreCase(action)) {
                handleChangeMemberStatus(request, response, topicSpace, adminUser.get(),
                        EsTopicSpaceMember.MemberStatus.ACTIVE, globalAdmin);
                return;
            }
        }
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    // ---------------------------------------------------------------- who may open what

    /**
     * Whether a user may open a tab of a space: InteropHub admins any tab of any space; a space's ADMIN members
     * only {@link #SPACE_ADMIN_TABS} of that space.
     */
    static boolean mayOpen(boolean globalAdmin, boolean spaceAdmin, Tab tab) {
        return globalAdmin || (spaceAdmin && SPACE_ADMIN_TABS.contains(tab));
    }

    /** The spaces a user is an active ADMIN member of, in list order. */
    private List<EsTopicSpace> administeredSpaces(User user) {
        return topicSpaceDao.findAllOrdered().stream()
                .filter(space -> accessService.canAdministerSpace(user, space.getEsTopicSpaceId()))
                .toList();
    }

    /**
     * The space a route names, if the user may open that tab of it; otherwise answers the request (not found,
     * or access denied) and returns null. Someone who isn't an InteropHub admin and doesn't administer the space
     * is told only that they can't open it, whether or not it exists.
     */
    private EsTopicSpace findSpaceFor(HttpServletRequest request, HttpServletResponse response, Route route,
            User user, boolean globalAdmin) throws IOException {
        EsTopicSpace topicSpace = topicSpaceDao.findBySpaceCode(route.code()).orElse(null);
        if (globalAdmin) {
            if (topicSpace == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Topic Space was not found.");
            }
            return topicSpace;
        }
        boolean spaceAdmin = topicSpace != null
                && accessService.canAdministerSpace(user, topicSpace.getEsTopicSpaceId());
        if (!mayOpen(false, spaceAdmin, route.tab())) {
            AdminAccessGuard.renderForbidden(request, response, NOT_SPACE_ADMIN_MESSAGE);
            return null;
        }
        return topicSpace;
    }

    // ---------------------------------------------------------------- messages after a redirect

    private String overviewMessage(HttpServletRequest request) {
        if (request.getParameter("created") == null) {
            return null;
        }
        return withAutoAdded(request, "Topic Space created.");
    }

    private String settingsMessage(HttpServletRequest request) {
        if (request.getParameter("saved") == null) {
            return null;
        }
        return withAutoAdded(request, "Settings saved.");
    }

    private String membersMessage(HttpServletRequest request) {
        String notice = trimToNull(request.getParameter("memberNotice"));
        if (notice != null) {
            return notice;
        }
        return request.getParameter("memberSaved") != null ? "Membership updated." : null;
    }

    private String withAutoAdded(HttpServletRequest request, String message) {
        Integer autoAdded = parseIntOrNull(request.getParameter("autoAdded"));
        if (autoAdded == null) {
            return message;
        }
        return message + " " + autoAdded
                + (autoAdded == 1 ? " existing user was" : " existing users were")
                + " added automatically by email domain.";
    }

    // ---------------------------------------------------------------- saving

    private void handleSave(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            boolean creating, boolean globalAdmin) throws IOException {
        String contextPath = request.getContextPath();
        String spaceCode = trimToNull(request.getParameter("spaceCode"));
        String spaceName = trimToNull(request.getParameter("spaceName"));
        String description = trimToNull(request.getParameter("description"));
        String displayOrderRaw = trimToNull(request.getParameter("displayOrder"));
        // Only InteropHub admins turn a space on or off; for a space ADMIN member it stays as it is.
        boolean isActive = globalAdmin ? request.getParameter("isActive") != null
                : Boolean.TRUE.equals(topicSpace.getIsActive());
        String visibilityRaw = trimToNull(request.getParameter("visibility"));
        String autoDomainsRaw = trimToNull(request.getParameter("autoMemberEmailDomains"));
        Long groupId = parseGroupId(request.getParameter("spaceGroupId"));
        String stageConcept = trimToNull(request.getParameter("stageConceptDescription"));
        String pathConcept = trimToNull(request.getParameter("pathConceptDescription"));

        try {
            topicSpace.setStageConceptDescription(stageConcept);
            topicSpace.setPathConceptDescription(pathConcept);
            topicSpace.setSpaceName(required(spaceName, "Topic Space name"));
            if (groupId != null && groupDao.findById(groupId).isEmpty()) {
                throw new IllegalArgumentException("That space group no longer exists. Choose another.");
            }
            topicSpace.setEsTopicSpaceGroupId(groupId);
            topicSpace.setDescription(description);
            topicSpace.setDisplayOrder(parseRequiredInt(displayOrderRaw, "Display order"));
            topicSpace.setIsActive(isActive);

            if (creating) {
                String normalizedCode = normalizeCode(required(spaceCode, "Topic Space code"));
                if (NEW_CODE.equals(normalizedCode)) {
                    throw new IllegalArgumentException("Topic Space code \"new\" is reserved. Choose another code.");
                }
                if (topicSpaceDao.findBySpaceCode(normalizedCode).isPresent()) {
                    throw new IllegalArgumentException("Topic Space code is already in use.");
                }
                topicSpace.setSpaceCode(normalizedCode);
                topicSpace.setVisibility(parseVisibility(required(visibilityRaw, "Visibility")));
            }

            // Auto-membership only means something for a private space.
            String autoDomains = TopicSpaceAutoMembershipService.normalizeDomainList(autoDomainsRaw);
            if (autoDomains != null && topicSpace.getVisibility() != EsTopicSpace.Visibility.PRIVATE) {
                throw new IllegalArgumentException("Automatic membership domains can only be set on a PRIVATE"
                        + " Topic Space.");
            }
            topicSpace.setAutoMemberEmailDomains(autoDomains);

            topicSpace = topicSpaceDao.saveOrUpdate(topicSpace);
            String autoAddedParam = "";
            if (autoDomains != null) {
                autoAddedParam = "&autoAdded=" + autoMembershipService.backfillSpace(topicSpace);
            }
            if (creating) {
                response.sendRedirect(contextPath + spaceHref(topicSpace.getSpaceCode(), Tab.OVERVIEW)
                        + "?created=1" + autoAddedParam);
            } else {
                response.sendRedirect(contextPath + spaceHref(topicSpace.getSpaceCode(), Tab.SETTINGS)
                        + "?saved=1" + autoAddedParam);
            }
        } catch (Exception ex) {
            if (creating) {
                topicSpace.setSpaceCode(spaceCode);
            }
            topicSpace.setSpaceName(spaceName);
            topicSpace.setDescription(description);
            topicSpace.setDisplayOrder(parseIntOrNull(displayOrderRaw));
            topicSpace.setIsActive(isActive);
            topicSpace.setAutoMemberEmailDomains(autoDomainsRaw);
            topicSpace.setEsTopicSpaceGroupId(groupId);
            topicSpace.setStageConceptDescription(stageConcept);
            topicSpace.setPathConceptDescription(pathConcept);
            if (creating && visibilityRaw != null) {
                try {
                    topicSpace.setVisibility(parseVisibility(visibilityRaw));
                } catch (Exception ignored) {
                }
            }
            if (creating) {
                renderCreateForm(request, response, topicSpace, ex.getMessage());
            } else {
                // The space's name in the breadcrumb and rail comes from the saved row, not the failed edit.
                EsTopicSpace saved = topicSpaceDao.findById(topicSpace.getEsTopicSpaceId()).orElse(topicSpace);
                renderSettings(request, response, saved, null, new FailedEdit(topicSpace, ex.getMessage()),
                        globalAdmin);
            }
        }
    }

    /** A settings form that didn't save: the values typed and why. */
    private record FailedEdit(EsTopicSpace values, String error) {
    }

    /**
     * Adds the people chosen in the universal person picker
     * (docs/tasks/universal-person-picker.md) as members with the chosen
     * role. People with no account get a pending one; "Notify them" sends
     * the TOPIC_SPACE_MEMBER_ADDED email.
     */
    private void handleAddMember(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            User adminUser, boolean globalAdmin) throws IOException {
        Long spaceId = topicSpace.getEsTopicSpaceId();
        String roleRaw = trimToNull(request.getParameter("memberRole"));
        boolean notify = request.getParameter("notifyMembers") != null;
        try {
            EsTopicSpaceMember.MemberRole role = parseMemberRole(required(roleRaw, "Member role"));
            List<PersonPicker.Person> people = PersonPicker.parse(request.getParameterMap());
            if (people.isEmpty()) {
                throw new IllegalArgumentException("Choose at least one person to add.");
            }
            TopicSpaceMemberPickerContext context = new TopicSpaceMemberPickerContext();
            List<PersonPicker.Outcome> outcomes = new ArrayList<>();
            for (PersonPickerService.Prepared item : pickerService.prepare(context, spaceId, people, adminUser)) {
                if (item.ready()) {
                    addMember(topicSpace, item.account(), role, adminUser, notify);
                }
                outcomes.add(item.outcome());
            }
            String notice = PersonPicker.summarize(outcomes, context.rosterLabel());
            response.sendRedirect(request.getContextPath() + spaceHref(topicSpace.getSpaceCode(), Tab.MEMBERS)
                    + "?memberNotice=" + URLEncoder.encode(notice, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            renderMembers(request, response, topicSpace, ex.getMessage(), true, globalAdmin);
        }
    }

    private void addMember(EsTopicSpace topicSpace, User user, EsTopicSpaceMember.MemberRole role, User adminUser,
            boolean notify) {
        Long spaceId = topicSpace.getEsTopicSpaceId();
        EsTopicSpaceMember member = memberDao.findBySpaceIdAndUserId(spaceId, user.getUserId()).orElse(null);
        if (member == null) {
            member = new EsTopicSpaceMember();
            member.setEsTopicSpaceId(spaceId);
            member.setUserId(user.getUserId());
            member.setMemberStatus(EsTopicSpaceMember.MemberStatus.ACTIVE);
        } else {
            // Re-adding someone who was removed: reuse their row and record who brought them back.
            member.setMemberStatus(EsTopicSpaceMember.MemberStatus.ACTIVE);
            member.setStatusChangedAt(LocalDateTime.now());
            member.setStatusChangedByUserId(adminUser.getUserId());
        }
        member.setRole(role);
        member.setMemberSource(EsTopicSpaceMember.MemberSource.MANUAL);
        memberDao.saveOrUpdate(member);
        if (notify) {
            String recipientName = PersonNames.display(user.getDisplayName(), user.getFirstName(), user.getLastName(),
                    null, null, null);
            String spaceLink = hubLinkService.buildLink("/es/topics?space="
                    + URLEncoder.encode(orEmpty(topicSpace.getSpaceCode()), StandardCharsets.UTF_8));
            boolean unverified = !Boolean.TRUE.equals(user.getEmailVerified());
            inviteMailer.send(EmailReason.TOPIC_SPACE_MEMBER_ADDED, user,
                    EmailTemplates.topicSpaceMemberAddedSubject(topicSpace.getSpaceName()),
                    EmailTemplates.topicSpaceMemberAddedBody(
                            "Unnamed contact".equals(recipientName) ? null : recipientName,
                            topicSpace.getSpaceName(), adminUser.getFullName(), spaceLink,
                            hubLinkService.buildLink("/home"), unverified));
        }
    }

    /**
     * Remove (REMOVED) or restore (ACTIVE) a membership. Rows are never deleted, so a removal also stops
     * auto-membership by email domain from adding the person back.
     */
    private void handleChangeMemberStatus(HttpServletRequest request, HttpServletResponse response,
            EsTopicSpace topicSpace, User adminUser, EsTopicSpaceMember.MemberStatus newStatus, boolean globalAdmin)
            throws IOException {
        Long spaceId = topicSpace.getEsTopicSpaceId();
        Long memberId = parseId(trimToNull(request.getParameter("esTopicSpaceMemberId")));
        EsTopicSpaceMember member = memberId == null ? null : memberDao.findById(memberId).orElse(null);
        if (member == null || !spaceId.equals(member.getEsTopicSpaceId())) {
            renderMembers(request, response, topicSpace, "Membership record was not found.", true, globalAdmin);
            return;
        }

        if (member.getMemberStatus() != newStatus) {
            member.setMemberStatus(newStatus);
            member.setStatusChangedAt(LocalDateTime.now());
            member.setStatusChangedByUserId(adminUser.getUserId());
            memberDao.saveOrUpdate(member);
        }
        response.sendRedirect(request.getContextPath() + spaceHref(topicSpace.getSpaceCode(), Tab.MEMBERS)
                + "?memberSaved=1");
    }

    // ---------------------------------------------------------------- the space list

    /** One heading on the space list: a group's name and its spaces in list order. */
    record SpaceSection(String name, List<EsTopicSpace> spaces) {
    }

    static final String NO_GROUP = "No group";

    /**
     * Sorts the spaces (already in list order) into the groups' order. Groups with no spaces are left out;
     * spaces with no group, or a group that is gone, come last under "No group".
     */
    static List<SpaceSection> groupSpaces(List<EsTopicSpaceGroup> groups, List<EsTopicSpace> spaces) {
        Map<Long, List<EsTopicSpace>> byGroup = new LinkedHashMap<>();
        for (EsTopicSpaceGroup group : groups) {
            byGroup.put(group.getEsTopicSpaceGroupId(), new ArrayList<>());
        }
        List<EsTopicSpace> ungrouped = new ArrayList<>();
        for (EsTopicSpace space : spaces) {
            List<EsTopicSpace> bucket = space.getEsTopicSpaceGroupId() == null ? null
                    : byGroup.get(space.getEsTopicSpaceGroupId());
            (bucket == null ? ungrouped : bucket).add(space);
        }
        List<SpaceSection> sections = new ArrayList<>();
        for (EsTopicSpaceGroup group : groups) {
            List<EsTopicSpace> inGroup = byGroup.get(group.getEsTopicSpaceGroupId());
            if (!inGroup.isEmpty()) {
                sections.add(new SpaceSection(group.getGroupName(), List.copyOf(inGroup)));
            }
        }
        if (!ungrouped.isEmpty()) {
            sections.add(new SpaceSection(NO_GROUP, List.copyOf(ungrouped)));
        }
        return sections;
    }

    private void renderList(HttpServletRequest request, HttpServletResponse response, List<EsTopicSpace> spaces,
            boolean globalAdmin) throws IOException {
        String contextPath = request.getContextPath();
        List<SpaceSection> sections = groupSpaces(groupDao.findAllOrdered(), spaces);
        String title = "Topic Spaces Admin - InteropHub";
        String script = "<script src=\"" + contextPath + "/js/table-filter.js\" defer></script>";

        AdminShellRenderer.ContentRenderer body = out -> {
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Topic Spaces</h2>");
                    if (globalAdmin) {
                        out.println("            <p class=\"aira-meta\">Open a Topic Space to manage its settings,"
                                + " members and roles. Spaces are listed by group.</p>");
                        out.println("            <div class=\"aira-action-group\">");
                        out.println("              <a class=\"aira-button aira-button--primary\" href=\"" + contextPath
                                + LIST_HREF + "/" + NEW_CODE + "\">Add Topic Space</a>");
                        out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                                + contextPath + AdminSpaceGroupsServlet.HREF + "\">Space Groups</a>");
                        out.println("            </div>");
                    } else {
                        out.println("            <p class=\"aira-meta\">The Topic Spaces you are an ADMIN of. Open one"
                                + " to manage its settings, members and roles.</p>");
                    }

                    out.println("            <div class=\"aira-field\">");
                    out.println("              <label for=\"spaceFilter\">Find a Topic Space</label>");
                    out.println("              <input class=\"aira-input\" id=\"spaceFilter\" type=\"search\""
                            + " autocomplete=\"off\" placeholder=\"Name, code or group\""
                            + " data-table-filter=\"spaceTable\" data-filter-status=\"spaceFilterStatus\" />");
                    out.println("              <p class=\"aira-meta\" id=\"spaceFilterStatus\" aria-live=\"polite\">"
                            + spaces.size() + (spaces.size() == 1 ? " Topic Space" : " Topic Spaces") + "</p>");
                    out.println("            </div>");

                    out.println("            <div class=\"aira-table-wrap\">");
                    out.println("            <table class=\"aira-table\" id=\"spaceTable\">");
                    out.println("              <thead>");
                    out.println("                <tr>");
                    out.println("                  <th>Name</th>");
                    out.println("                  <th>Code</th>");
                    out.println("                  <th>Visibility</th>");
                    out.println("                  <th>Active</th>");
                    out.println("                  <th>Topics</th>");
                    out.println("                  <th>Meetings</th>");
                    out.println("                  <th>Members</th>");
                    out.println("                </tr>");
                    out.println("              </thead>");
                    out.println("              <tbody>");
                    for (SpaceSection section : sections) {
                        out.println("                <tr data-filter-group>");
                        out.println("                  <th colspan=\"7\" scope=\"colgroup\"><strong>"
                                + escapeHtml(section.name()) + "</strong></th>");
                        out.println("                </tr>");
                        for (EsTopicSpace space : section.spaces()) {
                            printSpaceRow(out, contextPath, space, section.name());
                        }
                    }
                    if (spaces.isEmpty()) {
                        out.println("                <tr><td colspan=\"7\">No Topic Spaces found.</td></tr>");
                    } else {
                        out.println("                <tr data-filter-empty hidden><td colspan=\"7\">No Topic Spaces"
                                + " match.</td></tr>");
                    }
                    out.println("              </tbody>");
                    out.println("            </table>");
                    out.println("            </div>");
                    out.println("          </section>");
                };
        if (globalAdmin) {
            AdminShellRenderer.render(request, response, title, AdminSection.TOPIC_SPACES, LIST_HREF, null, script,
                    body);
        } else {
            AdminShellRenderer.renderWithRail(request, response, title, InteropAiraPageFactory.spaceAdminContext(),
                    null, script, body, out -> AdminSectionNavRenderer.renderRail(out, contextPath, "Topic Spaces",
                            "Your Topic Spaces", spaceAdminListRail(spaces), contextPath + LIST_HREF));
        }
    }

    /** Rail on a space ADMIN member's space list: their spaces. */
    private static List<AdminSectionNavRenderer.NavGroup> spaceAdminListRail(List<EsTopicSpace> spaces) {
        List<AdminSectionNavRenderer.NavItem> items = new ArrayList<>();
        items.add(new AdminSectionNavRenderer.NavItem("My Topic Spaces", LIST_HREF));
        for (EsTopicSpace space : spaces) {
            items.add(new AdminSectionNavRenderer.NavItem(orEmpty(space.getSpaceName()),
                    spaceHref(space.getSpaceCode(), Tab.OVERVIEW)));
        }
        return List.of(new AdminSectionNavRenderer.NavGroup(null, items));
    }

    private void printSpaceRow(PrintWriter out, String contextPath, EsTopicSpace space, String groupName) {
        long topicCount = topicDao.countBySpaceId(space.getEsTopicSpaceId());
        long meetingCount = meetingDao.countBySpaceId(space.getEsTopicSpaceId());
        long memberCount = memberDao.findAllBySpaceId(space.getEsTopicSpaceId()).size();
        String filterText = (orEmpty(space.getSpaceName()) + " " + orEmpty(space.getSpaceCode()) + " " + groupName)
                .toLowerCase(Locale.ROOT);
        out.println("                <tr data-filter-text=\"" + escapeHtml(filterText) + "\">");
        out.println("                  <td><a class=\"aira-inline-link\" href=\""
                + escapeHtml(contextPath + spaceHref(space.getSpaceCode(), Tab.OVERVIEW))
                + "\">" + escapeHtml(orEmpty(space.getSpaceName())) + "</a></td>");
        out.println("                  <td>" + escapeHtml(orEmpty(space.getSpaceCode())) + "</td>");
        out.println("                  <td>" + escapeHtml(visibilityName(space)) + "</td>");
        out.println("                  <td>" + activeBadge(Boolean.TRUE.equals(space.getIsActive())) + "</td>");
        out.println("                  <td>" + topicCount + "</td>");
        out.println("                  <td>" + meetingCount + "</td>");
        out.println("                  <td>" + memberCount + "</td>");
        out.println("                </tr>");
    }

    // ---------------------------------------------------------------- inside a space

    private void renderSpacePage(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            Tab tab, String trailingHtml, boolean globalAdmin, AdminShellRenderer.ContentRenderer body)
            throws IOException {
        renderInSpace(request, response, topicSpace, tab, null, trailingHtml, globalAdmin, body);
    }

    /** Draws a page inside a space: admin shell, breadcrumb (ending in {@code leaf} if given) and space rail. */
    static void renderInSpace(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            Tab tab, String leaf, String trailingHtml, AdminShellRenderer.ContentRenderer body) throws IOException {
        renderInSpace(request, response, topicSpace, tab, leaf, trailingHtml, true, body);
    }

    /**
     * Same, for an InteropHub admin ({@code globalAdmin}) or for a space ADMIN member, who gets the space-admin
     * context row, a breadcrumb without the admin Overview and a rail with only the tabs they may open.
     */
    static void renderInSpace(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            Tab tab, String leaf, String trailingHtml, boolean globalAdmin, AdminShellRenderer.ContentRenderer body)
            throws IOException {
        String contextPath = request.getContextPath();
        String spaceCode = topicSpace.getSpaceCode();
        String spaceName = orEmpty(topicSpace.getSpaceName());
        String title = (leaf == null ? "" : leaf + " - ") + tab.label + " - " + spaceName + " - InteropHub";
        AdminShellRenderer.renderWithRail(request, response, title,
                globalAdmin ? InteropAiraPageFactory.adminContext(AdminSection.TOPIC_SPACES)
                        : InteropAiraPageFactory.spaceAdminContext(),
                null, trailingHtml,
                out -> {
                    out.println("          " + breadcrumbHtml(contextPath, spaceName, spaceCode, tab, leaf,
                            globalAdmin));
                    body.render(out);
                },
                out -> AdminSectionNavRenderer.renderRail(out, contextPath, spaceName, spaceName + " admin menu",
                        spaceRailGroups(spaceCode, globalAdmin), contextPath + spaceHref(spaceCode, tab)));
    }

    private void renderOverview(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            String message, boolean globalAdmin) throws IOException {
        String contextPath = request.getContextPath();
        Long spaceId = topicSpace.getEsTopicSpaceId();
        boolean isPrivate = topicSpace.getVisibility() == EsTopicSpace.Visibility.PRIVATE;
        long topicCount = topicDao.countBySpaceId(spaceId);
        long meetingCount = meetingDao.countBySpaceId(spaceId);
        List<EsTopicSpaceMember> members = memberDao.findAllBySpaceId(spaceId);
        long adminCount = members.stream()
                .filter(member -> member.getRole() == EsTopicSpaceMember.MemberRole.ADMIN)
                .count();

        renderSpacePage(request, response, topicSpace, Tab.OVERVIEW, null, globalAdmin, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(orEmpty(topicSpace.getSpaceName()))
                    + "</h2>");
            printSuccess(out, message);
            if (trimToNull(topicSpace.getDescription()) != null) {
                out.println("            <p>" + escapeHtml(topicSpace.getDescription()) + "</p>");
            }
            out.println("            <p><strong>Code:</strong> " + escapeHtml(orEmpty(topicSpace.getSpaceCode()))
                    + "</p>");
            out.println("            <p><strong>Visibility:</strong> " + escapeHtml(visibilityName(topicSpace))
                    + "</p>");
            String groupName = topicSpace.getEsTopicSpaceGroupId() == null ? NO_GROUP
                    : groupDao.findById(topicSpace.getEsTopicSpaceGroupId()).map(EsTopicSpaceGroup::getGroupName)
                            .orElse(NO_GROUP);
            out.println("            <p><strong>Group:</strong> " + escapeHtml(groupName) + "</p>");
            if (isPrivate) {
                String domains = trimToNull(topicSpace.getAutoMemberEmailDomains());
                out.println("            <p><strong>Automatic membership domains:</strong> "
                        + (domains != null ? escapeHtml(domains) : "None (members are added one at a time)")
                        + "</p>");
            }
            out.println("            <p><strong>Active:</strong> "
                    + activeBadge(Boolean.TRUE.equals(topicSpace.getIsActive())) + "</p>");
            out.println("            <p><strong>Display order:</strong> " + orZero(topicSpace.getDisplayOrder())
                    + "</p>");
            out.println("            <p><strong>Topics:</strong> " + topicCount
                    + " &middot; <strong>Meetings:</strong> " + meetingCount
                    + " &middot; <strong>Members:</strong> " + members.size()
                    + " (" + adminCount + (adminCount == 1 ? " admin" : " admins") + ")</p>");
            out.println("            <p class=\"aira-meta\">Created " + escapeHtml(formatDate(topicSpace.getCreatedAt()))
                    + " &middot; Updated " + escapeHtml(formatDate(topicSpace.getUpdatedAt())) + "</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(buildPublicTopicsUrl(contextPath, topicSpace)) + "\">Open public view</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(contextPath + spaceHref(topicSpace.getSpaceCode(), Tab.SETTINGS))
                    + "\">Edit settings</a>");
            out.println("            </div>");
            out.println("          </section>");

        });
    }

    private void renderSettings(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            String message, FailedEdit failedEdit, boolean globalAdmin) throws IOException {
        EsTopicSpace values = failedEdit == null ? topicSpace : failedEdit.values();
        renderSpacePage(request, response, topicSpace, Tab.SETTINGS, null, globalAdmin, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Settings</h2>");
            printSuccess(out, message);
            printError(out, failedEdit == null ? null : failedEdit.error());
            printSpaceForm(out, request.getContextPath(),
                    request.getContextPath() + spaceHref(topicSpace.getSpaceCode(), Tab.SETTINGS),
                    values, false, globalAdmin);
            out.println("          </section>");
        });
    }

    private void renderCreateForm(HttpServletRequest request, HttpServletResponse response, EsTopicSpace values,
            String errorMessage) throws IOException {
        String contextPath = request.getContextPath();
        AdminShellRenderer.render(request, response, "Add Topic Space - InteropHub", AdminSection.TOPIC_SPACES,
                LIST_HREF, out -> {
                    out.println("          " + breadcrumbHtml(contextPath, "Add Topic Space", null, null));
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Add Topic Space</h2>");
                    printError(out, errorMessage);
                    printSpaceForm(out, contextPath, contextPath + LIST_HREF + "/" + NEW_CODE, values, true, true);
                    out.println("          </section>");
                });
    }

    private void printSpaceForm(PrintWriter out, String contextPath, String action, EsTopicSpace topicSpace,
            boolean creating, boolean globalAdmin) {
        out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(action) + "\" method=\"post\">");

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"spaceCode\">Topic Space Code" + (creating ? " (required)" : "")
                + "</label>");
        if (creating) {
            out.println("                <input class=\"aira-input\" id=\"spaceCode\" name=\"spaceCode\" type=\"text\""
                    + " required value=\"" + escapeHtml(orEmpty(topicSpace.getSpaceCode())) + "\" />");
            out.println("                <p class=\"aira-meta\">Used in links, such as /admin/spaces/your-code."
                    + " Letters, numbers and dashes; it can't be changed later.</p>");
        } else {
            out.println("                <input class=\"aira-input\" id=\"spaceCode\" type=\"text\" disabled"
                    + " value=\"" + escapeHtml(orEmpty(topicSpace.getSpaceCode())) + "\" />");
        }
        out.println("              </div>");

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"spaceName\">Topic Space Name (required)</label>");
        out.println("                <input class=\"aira-input\" id=\"spaceName\" name=\"spaceName\" type=\"text\""
                + " required value=\"" + escapeHtml(orEmpty(topicSpace.getSpaceName())) + "\" />");
        out.println("              </div>");

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"spaceGroupId\">Group</label>");
        out.println("                <select class=\"aira-select\" id=\"spaceGroupId\" name=\"spaceGroupId\">");
        out.println("                  <option value=\"\""
                + (topicSpace.getEsTopicSpaceGroupId() == null ? " selected" : "") + ">No group</option>");
        for (EsTopicSpaceGroup group : groupDao.findAllOrdered()) {
            boolean selected = group.getEsTopicSpaceGroupId().equals(topicSpace.getEsTopicSpaceGroupId());
            out.println("                  <option value=\"" + group.getEsTopicSpaceGroupId() + "\""
                    + (selected ? " selected" : "") + ">" + escapeHtml(group.getGroupName()) + "</option>");
        }
        out.println("                </select>");
        if (globalAdmin) {
            out.println("                <p class=\"aira-meta\">Where this space is listed among the Topic Spaces."
                    + " Add, rename or reorder groups on <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(contextPath) + AdminSpaceGroupsServlet.HREF + "\">Space Groups</a>.</p>");
        } else {
            out.println("                <p class=\"aira-meta\">Where this space is listed among the Topic Spaces."
                    + " An InteropHub admin manages the list of groups.</p>");
        }
        out.println("              </div>");

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"description\">Description</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"description\" name=\"description\""
                + " rows=\"4\">" + escapeHtml(orEmpty(topicSpace.getDescription())) + "</textarea>");
        out.println("              </div>");

        out.println("              <fieldset class=\"aira-fieldset\" id=\"stage-path-meanings\">");
        out.println("                <legend>What stages and paths mean</legend>");
        out.println("                <p class=\"aira-meta\">Shown above the stage and path filters on this space's"
                + " public topics page. Leave blank to use the standard description (shown greyed out).</p>");
        printConceptField(out, "stageConceptDescription", "Stage meaning",
                topicSpace.getStageConceptDescription(), EsTopicSpace.DEFAULT_STAGE_CONCEPT_DESCRIPTION);
        printConceptField(out, "pathConceptDescription", "Advancement path meaning",
                topicSpace.getPathConceptDescription(), EsTopicSpace.DEFAULT_PATH_CONCEPT_DESCRIPTION);
        out.println("              </fieldset>");

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"visibility\">Visibility" + (creating ? " (required)" : "")
                + "</label>");
        if (creating) {
            out.println("                <select class=\"aira-select\" id=\"visibility\" name=\"visibility\">");
            out.println("                  <option value=\"PUBLIC\""
                    + (topicSpace.getVisibility() == EsTopicSpace.Visibility.PUBLIC ? " selected" : "")
                    + ">PUBLIC</option>");
            out.println("                  <option value=\"PRIVATE\""
                    + (topicSpace.getVisibility() == EsTopicSpace.Visibility.PRIVATE ? " selected" : "")
                    + ">PRIVATE</option>");
            out.println("                </select>");
        } else {
            out.println("                <input class=\"aira-input\" id=\"visibility\" type=\"text\" disabled value=\""
                    + escapeHtml(visibilityName(topicSpace)) + "\" />");
        }
        out.println("              </div>");

        if (creating || topicSpace.getVisibility() == EsTopicSpace.Visibility.PRIVATE) {
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"autoMemberEmailDomains\">Automatic membership domains"
                    + (creating ? " (private spaces only)" : "") + "</label>");
            out.println("                <input class=\"aira-input\" id=\"autoMemberEmailDomains\""
                    + " name=\"autoMemberEmailDomains\" type=\"text\""
                    + " placeholder=\"immregistries.org, cdc.gov\" value=\""
                    + escapeHtml(orEmpty(topicSpace.getAutoMemberEmailDomains())) + "\" />");
            out.println("                <p class=\"aira-meta\">Anyone with a verified email at one of these"
                    + " domains becomes a MEMBER automatically: existing users when you save, and new users"
                    + " when they sign in. People who were removed are never added back. Leave blank to"
                    + " add members only by hand. Clearing this list doesn't remove anyone.</p>");
            out.println("              </div>");
        }

        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"displayOrder\">Display Order (required)</label>");
        out.println("                <input class=\"aira-input\" id=\"displayOrder\" name=\"displayOrder\""
                + " type=\"number\" required value=\"" + orZero(topicSpace.getDisplayOrder()) + "\" />");
        out.println("              </div>");

        out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"isActive\""
                + (Boolean.TRUE.equals(topicSpace.getIsActive()) ? " checked" : "") + (globalAdmin ? "" : " disabled")
                + " /> Active</label>");
        if (!globalAdmin) {
            out.println("              <p class=\"aira-meta\">An InteropHub admin sets whether this space is active"
                    + " and its visibility.</p>");
        }

        out.println("              <div class=\"aira-action-group\">");
        out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">"
                + (creating ? "Add Topic Space" : "Save") + "</button>");
        out.println("              </div>");
        out.println("            </form>");
    }

    private static void printConceptField(PrintWriter out, String name, String label, String value,
            String defaultText) {
        out.println("                <div class=\"aira-field\">");
        out.println("                  <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                  <textarea class=\"aira-textarea\" id=\"" + name + "\" name=\"" + name + "\""
                + " rows=\"3\" placeholder=\"" + escapeHtml(defaultText) + "\">" + escapeHtml(orEmpty(value))
                + "</textarea>");
        out.println("                </div>");
    }

    private void renderMembers(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            String message, boolean isError, boolean globalAdmin) throws IOException {
        String contextPath = request.getContextPath();
        String membersAction = contextPath + spaceHref(topicSpace.getSpaceCode(), Tab.MEMBERS);
        List<EsTopicSpaceMember> members = memberDao.findAllBySpaceId(topicSpace.getEsTopicSpaceId());
        List<EsTopicSpaceMember> removedMembers = memberDao.findRemovedBySpaceId(topicSpace.getEsTopicSpaceId());
        List<EsTopicSpaceMember> allRows = new ArrayList<>(members);
        allRows.addAll(removedMembers);
        Map<Long, User> usersById = loadUsersByMembers(allRows);
        boolean hasAutoDomains = topicSpace.getVisibility() == EsTopicSpace.Visibility.PRIVATE
                && trimToNull(topicSpace.getAutoMemberEmailDomains()) != null;

        renderSpacePage(request, response, topicSpace, Tab.MEMBERS, PersonPickerRenderer.scriptTag(contextPath),
                globalAdmin, out -> {
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Members &amp; Roles</h2>");
                    if (isError) {
                        printError(out, message);
                    } else {
                        printSuccess(out, message);
                    }
                    out.println("            <p class=\"aira-meta\">MEMBER grants access to this Topic Space when it's"
                            + " private (no effect on public spaces). ADMIN can manage this space's content and topics,"
                            + " and is notified by email about a topic's activity when that topic itself has no"
                            + " dedicated champion/support contact."
                            + (hasAutoDomains
                                    ? " People with a verified email at an automatic membership domain are added"
                                            + " when they sign in. Removing someone keeps them out: they won't be"
                                            + " added back automatically."
                                    : "")
                            + "</p>");
                    out.println("            <div class=\"aira-table-wrap\">");
                    out.println("            <table class=\"aira-table\">");
                    out.println("              <thead><tr>");
                    out.println("                <th>Email</th><th>Name</th><th>Role</th><th>Source</th><th>Added</th>"
                            + "<th>Action</th>");
                    out.println("              </tr></thead>");
                    out.println("              <tbody>");
                    for (EsTopicSpaceMember member : members) {
                        User user = usersById.get(member.getUserId());
                        out.println("                <tr>");
                        out.println("                  <td>" + escapeHtml(user == null ? "" : orEmpty(user.getEmail()))
                                + "</td>");
                        out.println("                  <td>"
                                + escapeHtml(user == null ? "" : orEmpty(user.getFullName())) + "</td>");
                        out.println("                  <td>"
                                + escapeHtml(member.getRole() == null ? "" : member.getRole().name()) + "</td>");
                        out.println("                  <td>" + escapeHtml(sourceLabel(member)) + "</td>");
                        out.println("                  <td>" + escapeHtml(formatDate(member.getCreatedAt())) + "</td>");
                        out.println("                  <td>");
                        printMemberAction(out, membersAction, "removeMember", member,
                                "aira-button--danger", "Remove");
                        out.println("                  </td>");
                        out.println("                </tr>");
                    }
                    if (members.isEmpty()) {
                        out.println("                <tr><td colspan=\"6\">No members added.</td></tr>");
                    }
                    out.println("              </tbody>");
                    out.println("            </table>");
                    out.println("            </div>");

                    if (!removedMembers.isEmpty()) {
                        renderRemovedMembers(out, membersAction, removedMembers, usersById);
                    }

                    out.println("            <h3 class=\"aira-subsection-title\">Add Members</h3>");
                    out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(membersAction)
                            + "\" method=\"post\">");
                    out.println("              <input type=\"hidden\" name=\"action\" value=\"addMember\" />");
                    PersonPickerRenderer.render(out, contextPath, new PersonPickerRenderer.Config(
                            TopicSpaceMemberPickerContext.KEY, topicSpace.getEsTopicSpaceId(), "memberPicker",
                            true, "People to add", null));
                    out.println("              <div class=\"aira-field\">");
                    out.println("                <label for=\"memberRole\">Role</label>");
                    out.println("                <select class=\"aira-select\" id=\"memberRole\" name=\"memberRole\">");
                    out.println("                  <option value=\"MEMBER\">MEMBER</option>");
                    out.println("                  <option value=\"ADMIN\">ADMIN</option>");
                    out.println("                </select>");
                    out.println("              </div>");
                    out.println("              <label class=\"aira-radio\"><input type=\"checkbox\""
                            + " name=\"notifyMembers\" checked /> Notify them by email</label>");
                    out.println("              <div class=\"aira-action-group\">");
                    out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">"
                            + "Add Members</button>");
                    out.println("              </div>");
                    out.println("            </form>");
                    out.println("          </section>");
                });
    }

    private void printMemberAction(PrintWriter out, String membersAction, String action, EsTopicSpaceMember member,
            String buttonClass, String buttonLabel) {
        out.println("                    <form method=\"post\" action=\"" + escapeHtml(membersAction) + "\">");
        out.println("                      <input type=\"hidden\" name=\"action\" value=\"" + action + "\" />");
        out.println("                      <input type=\"hidden\" name=\"esTopicSpaceMemberId\" value=\""
                + member.getEsTopicSpaceMemberId() + "\" />");
        out.println("                      <button class=\"aira-button " + buttonClass + " aira-button--small\""
                + " type=\"submit\">" + buttonLabel + "</button>");
        out.println("                    </form>");
    }

    private void renderRemovedMembers(PrintWriter out, String membersAction, List<EsTopicSpaceMember> removedMembers,
            Map<Long, User> usersById) {
        out.println("            <h3 class=\"aira-subsection-title\">Removed</h3>");
        out.println("            <p class=\"aira-meta\">These people no longer have access and won't be added back"
                + " automatically. Restore gives them access again with their previous role.</p>");
        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\">");
        out.println("              <thead><tr>");
        out.println("                <th>Email</th><th>Name</th><th>Role</th><th>Source</th>"
                + "<th>Removed</th><th>Removed By</th><th>Action</th>");
        out.println("              </tr></thead>");
        out.println("              <tbody>");
        for (EsTopicSpaceMember member : removedMembers) {
            User user = usersById.get(member.getUserId());
            User removedBy = member.getStatusChangedByUserId() == null ? null
                    : usersById.computeIfAbsent(member.getStatusChangedByUserId(),
                            id -> userDao.findById(id).orElse(null));
            out.println("                <tr>");
            out.println("                  <td>" + escapeHtml(user == null ? "" : orEmpty(user.getEmail())) + "</td>");
            out.println("                  <td>" + escapeHtml(user == null ? "" : orEmpty(user.getFullName())) + "</td>");
            out.println("                  <td>" + escapeHtml(member.getRole() == null ? "" : member.getRole().name())
                    + "</td>");
            out.println("                  <td>" + escapeHtml(sourceLabel(member)) + "</td>");
            out.println("                  <td>" + escapeHtml(formatDate(member.getStatusChangedAt())) + "</td>");
            out.println("                  <td>" + escapeHtml(removedBy == null ? "" : orEmpty(removedBy.getEmail()))
                    + "</td>");
            out.println("                  <td>");
            printMemberAction(out, membersAction, "restoreMember", member, "aira-button--secondary", "Restore");
            out.println("                  </td>");
            out.println("                </tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
    }

    private void renderReport(HttpServletRequest request, HttpServletResponse response, EsTopicSpace topicSpace,
            boolean globalAdmin) throws IOException {
        List<EsTopic> topics = topicDao.findAllOrderByTopicName().stream()
                .filter(topic -> topicSpace.getEsTopicSpaceId() != null
                        && topicSpace.getEsTopicSpaceId().equals(topic.getEsTopicSpaceId()))
                .toList();

        renderSpacePage(request, response, topicSpace, Tab.REPORT, null, globalAdmin, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Topic Narrative Report</h2>");
            out.println("            <p><strong>Topic Space:</strong> " + escapeHtml(orEmpty(topicSpace.getSpaceName()))
                    + "</p>");
            out.println("            <p><strong>Generated:</strong> " + escapeHtml(formatDate(LocalDateTime.now()))
                    + "</p>");
            out.println("            <p class=\"aira-meta\">This is an alphabetical, human-readable list of topics.</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <button class=\"aira-button aira-button--secondary\" type=\"button\""
                    + " onclick=\"window.print()\">Print This Report</button>");
            out.println("            </div>");

            if (topics.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No topics were found for this Topic Space.</p>");
            } else {
                for (EsTopic topic : topics) {
                    out.println("            <section class=\"aira-panel\">");
                    out.println("              <h3 class=\"aira-subsection-title\">"
                            + escapeHtml(orEmpty(topic.getTopicName())) + "</h3>");
                    if (topic.getStatus() != null && topic.getStatus() != EsTopic.EsTopicStatus.ACTIVE) {
                        out.println("              <p><strong>Status:</strong> " + escapeHtml(topic.getStatus().name())
                                + "</p>");
                    }
                    out.println("              <p>" + escapeHtml(orEmpty(topic.getDescription())) + "</p>");
                    out.println("            </section>");
                }
            }
            out.println("          </section>");
        });
    }

    // ---------------------------------------------------------------- helpers

    private void printSuccess(PrintWriter out, String message) {
        if (message != null && !message.isBlank()) {
            out.println("            <div class=\"aira-alert aira-alert--success\"><p>" + escapeHtml(message)
                    + "</p></div>");
        }
    }

    private void printError(PrintWriter out, String message) {
        if (message != null && !message.isBlank()) {
            out.println("            <div class=\"aira-alert aira-alert--danger\"><p><strong>Could not save:</strong> "
                    + escapeHtml(message) + "</p></div>");
        }
    }

    private Map<Long, User> loadUsersByMembers(List<EsTopicSpaceMember> members) {
        List<Long> userIds = members.stream()
                .map(EsTopicSpaceMember::getUserId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        Map<Long, User> usersById = new LinkedHashMap<>();
        if (userIds.isEmpty()) {
            return usersById;
        }
        for (User user : userDao.findByIds(userIds)) {
            usersById.put(user.getUserId(), user);
        }
        return usersById;
    }

    private String sourceLabel(EsTopicSpaceMember member) {
        return member.getMemberSource() == null ? "" : member.getMemberSource().getLabel();
    }

    private static String visibilityName(EsTopicSpace space) {
        return space.getVisibility() == null ? "" : space.getVisibility().name();
    }

    private Long parseId(String value) {
        try {
            return Long.valueOf(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private int parseRequiredInt(String raw, String label) {
        Integer value = parseIntOrNull(raw);
        if (value == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value;
    }

    private Integer parseIntOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    /** The group chosen on the space form: a group id, or null for "No group" (or anything unreadable). */
    static Long parseGroupId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(raw.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String required(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return value;
    }

    private String normalizeCode(String value) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            return null;
        }
        String cleaned = normalized.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+", "")
                .replaceAll("-+$", "");
        if (cleaned.isBlank()) {
            throw new IllegalArgumentException("Topic Space code must contain letters or numbers.");
        }
        return cleaned;
    }

    private EsTopicSpace.Visibility parseVisibility(String value) {
        try {
            return EsTopicSpace.Visibility.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Visibility must be PUBLIC or PRIVATE.");
        }
    }

    private EsTopicSpaceMember.MemberRole parseMemberRole(String value) {
        try {
            return EsTopicSpaceMember.MemberRole.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new IllegalArgumentException("Member role must be MEMBER or ADMIN.");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private int orZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private String formatDate(LocalDateTime value) {
        return value == null ? "" : DATE_FORMAT.format(value);
    }

    private String buildPublicTopicsUrl(String contextPath, EsTopicSpace topicSpace) {
        String spaceCode = trimToNull(topicSpace.getSpaceCode());
        return contextPath + "/spaces/"
                + URLEncoder.encode(spaceCode == null ? "" : spaceCode, StandardCharsets.UTF_8).replace("+", "%20")
                + "/topics";
    }

    private String activeBadge(boolean active) {
        if (active) {
            return "<span class=\"aira-badge aira-badge--success\">Yes</span>";
        }
        return "<span class=\"aira-badge aira-badge--subtle\">No</span>";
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
}
