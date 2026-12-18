package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.model.EsTopicSpaceGroup;
import org.junit.jupiter.api.Test;

class AdminSpaceGroupsServletTest {

    @Test
    void parsesListGroupAndRemovePages() {
        assertTrue(AdminSpaceGroupsServlet.parseRoute(null).isList());
        assertTrue(AdminSpaceGroupsServlet.parseRoute("/").isList());

        var edit = AdminSpaceGroupsServlet.parseRoute("/7");
        assertEquals(7L, edit.groupId());
        assertFalse(edit.remove());

        var remove = AdminSpaceGroupsServlet.parseRoute("/7/Remove/");
        assertEquals(7L, remove.groupId());
        assertTrue(remove.remove());
    }

    @Test
    void rejectsUnknownPaths() {
        assertNull(AdminSpaceGroupsServlet.parseRoute("/abc"));
        assertNull(AdminSpaceGroupsServlet.parseRoute("/0"));
        assertNull(AdminSpaceGroupsServlet.parseRoute("/7/edit"));
        assertNull(AdminSpaceGroupsServlet.parseRoute("/7/remove/now"));
    }

    @Test
    void saysWhereTheSpacesGoWhenAGroupIsRemoved() {
        assertEquals("No Topic Spaces are in this group.", AdminSpaceGroupsServlet.removeMessage(0));
        assertTrue(AdminSpaceGroupsServlet.removeMessage(1).startsWith("1 Topic Space is in this group and will"
                + " move to No group."));
        assertTrue(AdminSpaceGroupsServlet.removeMessage(3).startsWith("3 Topic Spaces are"));
    }

    @Test
    void aNewGroupGoesLast() {
        assertEquals(10, AdminSpaceGroupsServlet.newGroupDefaults(List.of()).getDisplayOrder());
        assertEquals(80, AdminSpaceGroupsServlet.newGroupDefaults(List.of(group(1L, "A", 70), group(2L, "B", 10)))
                .getDisplayOrder());
    }

    @Test
    void tableShowsCountsAndNoGroup() {
        StringWriter html = new StringWriter();
        AdminSpaceGroupsServlet.renderGroupTable(new PrintWriter(html, true), "/hub",
                List.of(group(1L, "Community & Partners", 50), group(2L, "Direction", 20)), Map.of(1L, 3L), 2);
        String out = html.toString();
        assertTrue(out.contains("href=\"/hub/admin/space-groups/1\">Community &amp; Partners</a>"));
        assertTrue(out.contains(">3</td>"));
        assertTrue(out.contains(">0</td>"));
        assertTrue(out.contains("<td>No group</td>"));
        assertTrue(out.contains(">2</td>"));
    }

    private static EsTopicSpaceGroup group(Long id, String name, int order) {
        EsTopicSpaceGroup group = new EsTopicSpaceGroup();
        group.setEsTopicSpaceGroupId(id);
        group.setGroupName(name);
        group.setDisplayOrder(order);
        return group;
    }
}
