package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class TopicManageNavRendererTest {
    private static final TopicManageNavRenderer.TopicManageCounts NO_COUNTS = new TopicManageNavRenderer.TopicManageCounts(
            0, 0, 0, 0, 0, 0);

    @Test
    void starterPacketLinkHasItsOwnAccessFlag() {
        String html = render(null, null, NO_COUNTS, new TopicManageNavRenderer.RailOptions(false, false, true, null));
        assertTrue(html.contains("/es/starter-packets/42"));
        assertTrue(html.contains(">Starter Packet</span>"));
        assertFalse(html.contains("/es/topic-resources/42"));
        html = render(null, null, NO_COUNTS, new TopicManageNavRenderer.RailOptions(false, true, false, null));
        assertFalse(html.contains("/es/starter-packets/42"));
    }

    @Test
    void supportersLinkOnlyRenderedForAdmins() {
        assertTrue(render(NO_COUNTS, true).contains("/es/topic-manage/42/supporters"));
        assertFalse(render(NO_COUNTS, false).contains("/es/topic-manage/42/supporters"));
    }

    @Test
    void supportersCountShownWhenGreaterThanZero() {
        String html = render(new TopicManageNavRenderer.TopicManageCounts(0, 0, 0, 0, 0, 3), true);
        assertTrue(html.contains("Supporters"));
        assertTrue(html.contains(">3<"));
    }

    @Test
    void resourceEditorLinkFollowsItsAccessFlag() {
        assertTrue(render(NO_COUNTS, true).contains("/es/topic-resources/42"));
        assertTrue(render(NO_COUNTS, true).contains(">Orientation Resources</span>"));
        assertFalse(render(NO_COUNTS, true).contains("Manage Orientation"));
        assertFalse(render(NO_COUNTS, false).contains("/es/topic-resources/42"));
    }

    @Test
    void everyTopicManagementPageIsListedAndTheCurrentOneIsMarked() {
        var options = new TopicManageNavRenderer.RailOptions(false, true, true, null);
        for (TopicManagePage page : TopicManagePage.values()) {
            String html = render(null, page, NO_COUNTS, options);
            for (TopicManagePage other : TopicManagePage.values()) {
                assertTrue(html.contains("href=\"/hub" + other.pathPrefix + "42\""), other.name());
            }
            assertTrue(html.contains("href=\"/hub" + page.pathPrefix + "42\" aria-current=\"page\""), page.name());
            assertEquals(1, html.split("aria-current", -1).length - 1, page.name());
        }
        String html = render(TopicManageView.COMMENTS, null, NO_COUNTS, options);
        assertTrue(html.contains("href=\"/hub/es/topic-manage/42/comments\" aria-current=\"page\""));
        assertEquals(1, html.split("aria-current", -1).length - 1);
    }

    @Test
    void meetingPollsLinkOnlyWhenGiven() {
        assertFalse(render(NO_COUNTS, true).contains("Meeting Polls"));
        String html = render(null, null, NO_COUNTS, new TopicManageNavRenderer.RailOptions(false, true, true,
                "/hub/admin/spaces/abc/polls?series=5"));
        assertTrue(html.contains("href=\"/hub/admin/spaces/abc/polls?series=5\""));
        assertTrue(html.contains("Meeting Polls"));
    }

    private String render(TopicManageNavRenderer.TopicManageCounts counts, boolean isAdmin) {
        return render(null, null, counts, new TopicManageNavRenderer.RailOptions(isAdmin, isAdmin, false, null));
    }

    private String render(TopicManageView view, TopicManagePage page, TopicManageNavRenderer.TopicManageCounts counts,
            TopicManageNavRenderer.RailOptions options) {
        StringWriter writer = new StringWriter();
        PrintWriter out = new PrintWriter(writer);
        TopicManageNavRenderer.render(out, "/hub", 42L, view, page, true, counts, options);
        out.flush();
        return writer.toString();
    }
}
