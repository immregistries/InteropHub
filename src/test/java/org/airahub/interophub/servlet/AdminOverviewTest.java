package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.util.List;
import org.airahub.interophub.dao.AdminDashboardDao;
import org.airahub.interophub.dao.AdminDashboardDao.*;
import org.junit.jupiter.api.Test;

class AdminOverviewTest {

    private static final SpaceRef ES = new SpaceRef("emerging-standards", "Emerging Standards");
    private static final Counts COUNTS = new Counts(15, 240, 1, 123, 4, 9, 7, 178, 192, 1, 3, 6, 50);

    private static Attention emptyAttention() {
        return new Attention(List.of(), List.of(), 0, 0, 0, List.of(), List.of(), List.of());
    }

    private static String render(Attention attention, List<RecentSpace> recent) {
        StringWriter sw = new StringWriter();
        AdminHomeServlet.renderOverview(new PrintWriter(sw), "/hub", new Snapshot(attention, COUNTS, recent));
        return sw.toString();
    }

    @Test
    void showsAllClearWhenNothingNeedsAttention() {
        String html = render(emptyAttention(), List.of());
        assertTrue(html.contains("Nothing needs attention."));
        assertTrue(html.contains("No Topic Spaces yet."));
    }

    @Test
    void listsNeedsAttentionItemsWithLinks() {
        Attention a = new Attention(
                List.of(new DraftCampaign("CDC-2026", "CDC <Review>", ES)),
                List.of(new SyncProblem(ES, 9, 0), new SyncProblem(null, 0, 2)),
                1, 2, 1,
                List.of(new FailedSignInEmail("a@b.org", LocalDateTime.of(2026, 12, 16, 9, 5), "boom")),
                List.of(new FailedCalendarInvites(42L, "Monthly call", 3)),
                List.of(new OpenReviewRound(7L, "guide-key", "Guide", "Round 2", "PAST_DUE",
                        LocalDateTime.of(2026, 12, 1, 0, 0))));
        assertFalse(a.isEmpty());
        String html = render(a, List.of());

        assertTrue(html.contains("/hub/admin/spaces/emerging-standards/campaigns/"));
        assertTrue(html.contains("CDC-2026 - CDC &lt;Review&gt;"), "campaign name is escaped");
        assertTrue(html.contains("/hub/admin/spaces/emerging-standards/dandelion-sync"));
        assertTrue(html.contains("9 items failed"));
        assertTrue(html.contains("/hub/admin/es/dandelion-sync"), "sync without a space goes to the global list");
        assertTrue(html.contains("2 items still pending after 1 hour"));
        assertTrue(html.contains("1 communication failed"));
        assertTrue(html.contains("2 communications still in draft"));
        assertTrue(html.contains("/hub/admin/emails?email=a%40b.org"));
        assertTrue(html.contains("meetingId=42"));
        assertTrue(html.contains("/hub/es/topic-guide-reviews/7?document=guide-key"));
        assertTrue(html.contains("Review round past due"));
        assertFalse(html.contains("Nothing needs attention."));
    }

    @Test
    void rendersAreaCardsAndRecentSpaces() {
        String html = render(emptyAttention(),
                List.of(new RecentSpace(ES, LocalDateTime.of(2026, 12, 17, 8, 0), 120, 40)));
        assertTrue(html.contains("aira-card-grid"));
        for (String area : List.of("Topic Spaces", "People", "Messaging", "Platform")) {
            assertTrue(html.contains(">" + area + "</a></h2>"), area);
        }
        assertTrue(html.contains("/hub/admin/space-roles?role=ADMIN"));
        assertTrue(html.contains("<span class=\"aira-stat__value\">178</span>"));
        assertTrue(html.contains("/hub/admin/spaces/emerging-standards\">Emerging Standards</a>"));
        assertTrue(html.contains("2026-12-17 08:00"));
    }

    @Test
    void spaceRolesPageListsMembershipsAndFilters() {
        assertEquals("ADMIN", AdminSpaceRolesServlet.parseRole("admin"));
        assertNull(AdminSpaceRolesServlet.parseRole("owner"));
        assertEquals("Auto-added by email domain", AdminSpaceRolesServlet.sourceLabel("AUTO_DOMAIN"));

        StringWriter sw = new StringWriter();
        AdminSpaceRolesServlet.renderPage(new PrintWriter(sw), "/hub", "ADMIN", List.of(new SpaceRole(5L, null,
                "x@y.org", ES, "ADMIN", "MANUAL", LocalDateTime.of(2026, 1, 2, 3, 4))));
        String html = sw.toString();
        assertTrue(html.contains("/hub/admin/users/detail?userId=5\">x@y.org</a>"), "falls back to email");
        assertTrue(html.contains("/hub/admin/spaces/emerging-standards/members"));
        assertTrue(html.contains("<strong aria-current=\"page\">Admins</strong>"));
        assertTrue(html.contains("Added by admin"));
        assertTrue(html.contains("1 membership"));
    }

    @Test
    void personNameFallsBackToFirstAndLast() {
        assertEquals("Ann Lee", AdminDashboardDao.personName(null, "Ann", "Lee"));
        assertEquals("Display", AdminDashboardDao.personName("Display", "Ann", "Lee"));
        assertNull(AdminDashboardDao.personName(" ", null, null));
    }
}
