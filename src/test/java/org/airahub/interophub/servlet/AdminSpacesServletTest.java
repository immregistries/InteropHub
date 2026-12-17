package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class AdminSpacesServletTest {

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
}
