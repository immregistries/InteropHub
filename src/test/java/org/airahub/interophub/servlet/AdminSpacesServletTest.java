package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class AdminSpacesServletTest {

    @Test
    void spaceAdminsOpenAllButImportCampaignsGuidesAndDandelionSync() {
        var closed = java.util.EnumSet.of(AdminSpacesServlet.Tab.IMPORT, AdminSpacesServlet.Tab.CAMPAIGNS,
                AdminSpacesServlet.Tab.GUIDES, AdminSpacesServlet.Tab.DANDELION_SYNC);
        for (AdminSpacesServlet.Tab tab : AdminSpacesServlet.Tab.values()) {
            assertTrue(AdminSpacesServlet.mayOpen(true, false, tab), "global admin " + tab);
            assertFalse(AdminSpacesServlet.mayOpen(false, false, tab), "not an admin " + tab);
            assertEquals(!closed.contains(tab), AdminSpacesServlet.mayOpen(false, true, tab), "space admin " + tab);
        }
    }

    @Test
    void spaceAdminRailShowsOnlyTheirTabs() {
        var groups = AdminSpacesServlet.spaceRailGroups("cdc", false);
        var hrefs = groups.stream().flatMap(g -> g.items().stream()).map(i -> i.href()).toList();
        assertEquals(java.util.List.of("/admin/spaces/cdc", "/admin/spaces/cdc/settings", "/admin/spaces/cdc/members",
                "/admin/spaces/cdc/neighborhoods", "/admin/spaces/cdc/stages", "/admin/spaces/cdc/paths",
                "/admin/spaces/cdc/boards", "/admin/spaces/cdc/topics", "/admin/spaces/cdc/add-topic",
                "/admin/spaces/cdc/meetings", "/admin/spaces/cdc/polls", "/admin/spaces/cdc/survey-assignments",
                "/admin/spaces/cdc/report", "/admin/spaces"), hrefs);
        var headings = groups.stream().map(g -> g.title()).toList();
        assertEquals(java.util.Arrays.asList(null, "Structure", "Topics", "Meetings", null, "Topic Spaces"), headings);
    }

    @Test
    void spaceAdminBreadcrumbStartsAtTopicSpaces() {
        String html = AdminSpacesServlet.breadcrumbHtml("/hub", "CDC", "cdc", AdminSpacesServlet.Tab.SETTINGS, null,
                false);
        assertFalse(html.contains("href=\"/hub/admin\""));
        assertTrue(html.startsWith("<nav class=\"aira-meta\" aria-label=\"Breadcrumb\"><a href=\"/hub/admin/spaces\">"));
    }

    @Test
    void publicSpacePageLinksToItsAdminPagesOnlyForItsAdmins() {
        assertEquals("<a class=\"aira-button aira-button--secondary\" href=\"/hub/admin/spaces/cdc\">Admin this space</a>",
                EsTopicsServlet.adminSpaceLink("/hub", "cdc", true));
        assertNull(EsTopicsServlet.adminSpaceLink("/hub", "cdc", false));
    }

    @Test
    void parsesListNewSpaceAndTabs() {
        assertTrue(AdminSpacesServlet.parseRoute(null).isList());
        assertTrue(AdminSpacesServlet.parseRoute("/").isList());
        assertTrue(AdminSpacesServlet.parseRoute("/new").isNew());

        var overview = AdminSpacesServlet.parseRoute("/emerging-standards");
        assertEquals("emerging-standards", overview.code());
        assertEquals(AdminSpacesServlet.Tab.OVERVIEW, overview.tab());
        assertFalse(overview.isNew());

        var members = AdminSpacesServlet.parseRoute("/Emerging-Standards/members/");
        assertEquals("emerging-standards", members.code());
        assertEquals(AdminSpacesServlet.Tab.MEMBERS, members.tab());
        assertEquals(AdminSpacesServlet.Tab.SETTINGS, AdminSpacesServlet.parseRoute("/cdc/settings").tab());
        assertEquals(AdminSpacesServlet.Tab.REPORT, AdminSpacesServlet.parseRoute("/cdc/report").tab());
    }

    @Test
    void rejectsUnknownPaths() {
        assertNull(AdminSpacesServlet.parseRoute("/cdc/nope"));
        assertNull(AdminSpacesServlet.parseRoute("/cdc/settings/extra"));
        assertNull(AdminSpacesServlet.parseRoute("/new/settings"));
        assertNull(AdminSpacesServlet.parseRoute("/cdc/topics/12"));
        assertNull(AdminSpacesServlet.parseRoute("/cdc/neighborhoods/12/edit/more"));
        assertNull(AdminSpacesServlet.parseRoute("/cdc/boards/12/edit"));
    }

    @Test
    void parsesPagesUnderATab() {
        var list = AdminSpacesServlet.parseRoute("/cdc/neighborhoods");
        assertEquals(AdminSpacesServlet.Tab.NEIGHBORHOODS, list.tab());
        assertTrue(list.rest().isEmpty());

        var edit = AdminSpacesServlet.parseRoute("/cdc/stages/12/edit");
        assertEquals(AdminSpacesServlet.Tab.STAGES, edit.tab());
        assertEquals(java.util.List.of("12", "edit"), edit.rest());

        assertEquals(java.util.List.of("new"), AdminSpacesServlet.parseRoute("/cdc/paths/new").rest());
        assertEquals(java.util.List.of("7"), AdminSpacesServlet.parseRoute("/cdc/boards/7").rest());
        assertEquals(AdminSpacesServlet.Tab.ADD_TOPIC, AdminSpacesServlet.parseRoute("/cdc/add-topic").tab());
        assertEquals(AdminSpacesServlet.Tab.IMPORT, AdminSpacesServlet.parseRoute("/cdc/import").tab());
        assertEquals(AdminSpacesServlet.Tab.DANDELION_SYNC,
                AdminSpacesServlet.parseRoute("/cdc/dandelion-sync").tab());
    }

    @Test
    void buildsTabHrefs() {
        assertEquals("/admin/spaces/cdc", AdminSpacesServlet.spaceHref("cdc", AdminSpacesServlet.Tab.OVERVIEW));
        assertEquals("/admin/spaces/cdc/members",
                AdminSpacesServlet.spaceHref("cdc", AdminSpacesServlet.Tab.MEMBERS));
    }

    @Test
    void spaceRailListsTabsAndMarksTheCurrentOne() {
        var writer = new StringWriter();
        AdminSectionNavRenderer.renderRail(new PrintWriter(writer), "/hub", "CDC", "CDC admin menu",
                AdminSpacesServlet.spaceRailGroups("cdc"), "/hub/admin/spaces/cdc/settings");
        String html = writer.toString();
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc\">"));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/settings\" aria-current=\"page\""));
        assertTrue(html.contains("Members &amp; Roles"));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/report\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces\""));
        assertTrue(html.contains(">Structure</h3>"));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/neighborhoods\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/boards\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/add-topic\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/import\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/dandelion-sync\""));
        assertTrue(html.indexOf("Neighborhoods") < html.indexOf("Topic Boards"));
        assertTrue(html.indexOf("Dandelion Sync") < html.indexOf(">Report<"));
    }

    @Test
    void railGroupsFollowTheTabOrder() {
        var groups = AdminSpacesServlet.spaceRailGroups("cdc");
        assertEquals(java.util.Arrays.asList(null, "Structure", "Topics", "Meetings", "Reviews", "Guides",
                "Integrations", null, "Topic Spaces"),
                groups.stream().map(AdminSectionNavRenderer.NavGroup::title).toList());
    }

    @Test
    void breadcrumbEndsWithTheCurrentTab() {
        String html = AdminSpacesServlet.breadcrumbHtml("/hub", "A & B", "a-b", AdminSpacesServlet.Tab.MEMBERS);
        assertTrue(html.contains("<a href=\"/hub/admin\">Admin</a>"));
        assertTrue(html.contains("<a href=\"/hub/admin/spaces\">Topic Spaces</a>"));
        assertTrue(html.contains("<a href=\"/hub/admin/spaces/a-b\">A &amp; B</a>"));
        assertTrue(html.contains("<span aria-current=\"page\">Members &amp; Roles</span>"));
    }

    @Test
    void breadcrumbLinksTheTabWhenOnAPageUnderIt() {
        String html = AdminSpacesServlet.breadcrumbHtml("/hub", "CDC", "cdc", AdminSpacesServlet.Tab.STAGES,
                "Edit Draft");
        assertTrue(html.contains("<a href=\"/hub/admin/spaces/cdc/stages\">Stages</a>"));
        assertTrue(html.contains("<span aria-current=\"page\">Edit Draft</span>"));
    }

    @Test
    void oldSpaceScopedUrlsRedirectInsideTheSpace() {
        assertEquals("/admin/spaces",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/neighborhoods", null, null, null));
        assertEquals("/admin/spaces/cdc/neighborhoods",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/neighborhoods", "cdc", null, null));
        assertEquals("/admin/spaces/cdc/neighborhoods/new",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/neighborhoods", "cdc", null, "new"));
        assertEquals("/admin/spaces/cdc/stages/4",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/stages", "cdc", 4L, null));
        assertEquals("/admin/spaces/cdc/paths/4/edit",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/paths", "cdc", 4L, "edit"));
        assertEquals("/admin/spaces/cdc/boards/9",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/topic-boards", "cdc", 9L, "edit"));
        assertEquals("/admin/spaces/cdc/topics",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/topics", "cdc", null, null));
        assertEquals("/admin/spaces/cdc/add-topic",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es/topics", "cdc", null, "new"));
        assertEquals("/admin/spaces/cdc/import",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es-topic-import", "cdc", null, null));
        assertEquals("/admin/spaces",
                AdminEsLegacyRedirectServlet.legacyPath("/admin/es-topic-import", null, null, null));
    }

    @Test
    void bulkBlockParsesNameAndDescription() {
        var lines = AdminSpaceStructurePages.parseBlock("Draft: First stage\n\n  Final :  Done \nNo text:", "Stage");
        assertEquals(3, lines.size());
        assertEquals("Draft", lines.get(0).name());
        assertEquals("First stage", lines.get(0).description());
        assertEquals("Final", lines.get(1).name());
        assertEquals("Done", lines.get(1).description());
        assertNull(lines.get(2).description());
        var ex = assertThrows(IllegalArgumentException.class,
                () -> AdminSpaceStructurePages.parseBlock("no colon here", "Stage"));
        assertTrue(ex.getMessage().contains("'Stage: Description'"));
    }

    @Test
    void generatedCodesAreUniqueInTheSpace() {
        var used = new java.util.HashSet<>(java.util.Set.of("advanced-access"));
        assertEquals("advanced-access-2",
                AdminSpaceStructurePages.generateUniqueCode("Advanced Access", "neighborhood", used));
        assertEquals("advanced-access-3",
                AdminSpaceStructurePages.generateUniqueCode("Advanced  Access!", "neighborhood", used));
        assertEquals("advancement-path",
                AdminSpaceStructurePages.generateUniqueCode("???", "advancement path", used));
    }

    @Test
    void topicFiltersMatchStageAndPath() {
        assertTrue(AdminSpaceTopicPages.matchesDefinition(null, 3L));
        assertTrue(AdminSpaceTopicPages.matchesDefinition("none", null));
        assertFalse(AdminSpaceTopicPages.matchesDefinition("none", 3L));
        assertTrue(AdminSpaceTopicPages.matchesDefinition("3", 3L));
        assertFalse(AdminSpaceTopicPages.matchesDefinition("3", null));
    }

    @Test
    void oldUrlsRedirectToTheNewPages() {
        assertEquals("/admin/spaces", AdminEsTopicSpaceServlet.redirectPath(null, null));
        assertEquals("/admin/spaces/new", AdminEsTopicSpaceServlet.redirectPath("new", null));
        assertEquals("/admin/spaces/cdc", AdminEsTopicSpaceServlet.redirectPath(null, "cdc"));
        assertEquals("/admin/spaces/cdc/settings", AdminEsTopicSpaceServlet.redirectPath("edit", "cdc"));
        assertEquals("/admin/spaces/cdc/report", AdminEsTopicSpaceServlet.redirectPath("report", "cdc"));
    }

    @Test
    void headerTopicSpacesOpensTheSpaceList() {
        assertEquals("/admin/spaces", AdminSection.TOPIC_SPACES.homeHref);
    }

    @Test
    void parsesMeetingCampaignAndGuidePages() {
        assertEquals(AdminSpacesServlet.Tab.MEETINGS, AdminSpacesServlet.parseRoute("/cdc/meetings").tab());
        assertEquals(java.util.List.of("12"), AdminSpacesServlet.parseRoute("/cdc/meetings/12").rest());
        assertEquals(java.util.List.of("new"), AdminSpacesServlet.parseRoute("/cdc/meetings/new").rest());
        assertNull(AdminSpacesServlet.parseRoute("/cdc/meetings/12/edit"));
        assertEquals(java.util.List.of("3"), AdminSpacesServlet.parseRoute("/cdc/polls/3").rest());
        assertEquals(java.util.List.of("5", "results"),
                AdminSpacesServlet.parseRoute("/cdc/survey-assignments/5/results").rest());
        // Campaign codes keep their case; the space code and tab are lowercased.
        AdminSpacesServlet.Route display = AdminSpacesServlet.parseRoute("/CDC/Campaigns/DD26/display");
        assertEquals("cdc", display.code());
        assertEquals(AdminSpacesServlet.Tab.CAMPAIGNS, display.tab());
        assertEquals(java.util.List.of("DD26", "display"), display.rest());
        assertNull(AdminSpacesServlet.parseRoute("/cdc/campaigns/DD26/display/more"));
        assertEquals(AdminSpacesServlet.Tab.GUIDES, AdminSpacesServlet.parseRoute("/cdc/guides").tab());
        assertNull(AdminSpacesServlet.parseRoute("/cdc/guides/x"));
    }

    @Test
    void spaceRailHasMeetingsReviewsAndGuides() {
        java.io.StringWriter buffer = new java.io.StringWriter();
        AdminSectionNavRenderer.renderRail(new java.io.PrintWriter(buffer), "/hub", "CDC", "CDC admin menu",
                AdminSpacesServlet.spaceRailGroups("cdc"), "/hub/admin/spaces/cdc/campaigns");
        String html = buffer.toString();
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/meetings\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/polls\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/survey-assignments\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/campaigns\" aria-current=\"page\""));
        assertTrue(html.contains("href=\"/hub/admin/spaces/cdc/guides\""));
    }

    @Test
    void campaignPagesEncodeTheCode() {
        assertEquals("DD26", AdminSpaceCampaignPages.campaignSuffix("DD26", null));
        assertEquals("DD26/results", AdminSpaceCampaignPages.campaignSuffix("DD26", "results"));
        assertEquals("A%20B%2FC/edit", AdminSpaceCampaignPages.campaignSuffix("A B/C", "edit"));
    }

    @Test
    void movedMeetingAndCampaignUrlsRedirectInsideTheSpace() {
        assertEquals("/admin/spaces", AdminEsLegacyRedirectServlet.targetPath(null, null));
        assertEquals("/admin/spaces", AdminEsLegacyRedirectServlet.targetPath(null,
                new AdminEsLegacyRedirectServlet.Target(null, AdminSpacesServlet.Tab.MEETINGS, "4", null)));
        assertEquals("/admin/spaces/cdc/meetings/4", AdminEsLegacyRedirectServlet.targetPath("cdc",
                new AdminEsLegacyRedirectServlet.Target(1L, AdminSpacesServlet.Tab.MEETINGS, "4", null)));
        assertEquals("/admin/spaces/cdc/meetings/new?topicId=9", AdminEsLegacyRedirectServlet.targetPath("cdc",
                new AdminEsLegacyRedirectServlet.Target(1L, AdminSpacesServlet.Tab.MEETINGS, "new", "topicId=9")));
        assertEquals("/admin/spaces/cdc/polls?series=4", AdminEsLegacyRedirectServlet.targetPath("cdc",
                new AdminEsLegacyRedirectServlet.Target(1L, AdminSpacesServlet.Tab.POLLS, null, "series=4")));
        assertEquals("/admin/spaces/cdc/campaigns/DD26/display?auto=1",
                AdminEsLegacyRedirectServlet.targetPath("cdc", new AdminEsLegacyRedirectServlet.Target(1L,
                        AdminSpacesServlet.Tab.CAMPAIGNS, "DD26/display", "auto=1")));
        assertEquals("edit", AdminEsLegacyRedirectServlet.campaignSubPage("/admin/es/campaigns/edit"));
        assertEquals("results", AdminEsLegacyRedirectServlet.campaignSubPage("/admin/es/review-results"));
        assertEquals("display", AdminEsLegacyRedirectServlet.campaignSubPage("/admin/es/registrations"));
        assertNull(AdminEsLegacyRedirectServlet.campaignSubPage("/admin/es/campaigns/detail"));
        assertTrue(AdminEsLegacyRedirectServlet.MOVED_IN_PART_2.contains("/admin/es/meeting-poll"));
    }

    @Test
    void topicSpacesMenuKeepsOnlyWhatIsSharedByEverySpace() {
        java.io.StringWriter buffer = new java.io.StringWriter();
        AdminSectionNavRenderer.render(new java.io.PrintWriter(buffer), "/hub", AdminSection.TOPIC_SPACES,
                "/hub/admin/spaces");
        String html = buffer.toString();
        assertTrue(html.contains("Across all spaces"));
        assertTrue(html.contains("href=\"/hub/admin/es/supporters\""));
        assertTrue(html.contains("href=\"/hub/admin/es/surveys\""));
        assertTrue(html.contains("href=\"/hub/admin/es/guides\""));
        assertFalse(html.contains("/admin/es/campaigns"));
        assertFalse(html.contains("/admin/es/meetings"));
        assertFalse(html.contains("/admin/es/registrations"));
    }

    @Test
    void groupsSpacesInGroupOrderWithNoGroupLast() {
        var running = group(3L, "Running AIRA");
        var about = group(1L, "About AIRA");
        var direction = group(2L, "Direction");
        var ops = space("ops", 3L);
        var root = space("about-aira", 1L);
        var test = space("test", null);
        var orphan = space("orphan", 99L);
        var testing = space("testing", 3L);

        var sections = AdminSpacesServlet.groupSpaces(java.util.List.of(about, direction, running),
                java.util.List.of(ops, test, root, orphan, testing));

        assertEquals(java.util.List.of("About AIRA", "Running AIRA", AdminSpacesServlet.NO_GROUP),
                sections.stream().map(AdminSpacesServlet.SpaceSection::name).toList());
        assertEquals(java.util.List.of(ops, testing), sections.get(1).spaces());
        assertEquals(java.util.List.of(test, orphan), sections.get(2).spaces());
        assertTrue(AdminSpacesServlet.groupSpaces(java.util.List.of(about), java.util.List.of()).isEmpty());
    }

    @Test
    void readsTheGroupChoice() {
        assertNull(AdminSpacesServlet.parseGroupId(""));
        assertNull(AdminSpacesServlet.parseGroupId(null));
        assertNull(AdminSpacesServlet.parseGroupId("x"));
        assertNull(AdminSpacesServlet.parseGroupId("0"));
        assertEquals(4L, AdminSpacesServlet.parseGroupId(" 4 "));
    }

    private static org.airahub.interophub.model.EsTopicSpaceGroup group(Long id, String name) {
        var group = new org.airahub.interophub.model.EsTopicSpaceGroup();
        group.setEsTopicSpaceGroupId(id);
        group.setGroupName(name);
        return group;
    }

    private static org.airahub.interophub.model.EsTopicSpace space(String code, Long groupId) {
        var space = new org.airahub.interophub.model.EsTopicSpace();
        space.setSpaceCode(code);
        space.setSpaceName(code);
        space.setEsTopicSpaceGroupId(groupId);
        return space;
    }
}
