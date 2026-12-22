package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.*;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdminBundleTemplateNavigationTest {

    private static String menu(AdminSection section, String activeHref) {
        var writer = new StringWriter();
        AdminSectionNavRenderer.render(new PrintWriter(writer), "/hub", section, activeHref);
        return writer.toString();
    }

    @Test
    void contextRowHasFiveSectionsInOrder() {
        assertEquals(List.of("Overview", "Topic Spaces", "People", "Messaging", "Platform"),
                Arrays.stream(AdminSection.values()).map(s -> s.label).toList());
        assertEquals("/admin", AdminSection.OVERVIEW.homeHref);
        assertEquals("/admin/emails", AdminSection.MESSAGING.homeHref);
        assertEquals("/admin/settings", AdminSection.PLATFORM.homeHref);
    }

    @Test
    void templatesAreDiscoverableInMessagingAndNotTopicSpaces() {
        String html = menu(AdminSection.MESSAGING, "/hub/admin/content/bundle-templates");
        assertTrue(html.contains("Communication Bundle Templates"));
        assertTrue(html.contains("href=\"/hub/admin/content/bundle-templates\" aria-current=\"page\""));
        assertFalse(menu(AdminSection.TOPIC_SPACES, "").contains("Communication Bundle Templates"));
    }

    @Test
    void checklistTemplatesSitNextToBundleTemplates() {
        String html = menu(AdminSection.MESSAGING, "/hub/admin/checklist-templates");
        assertTrue(html.contains("Templates"));
        assertTrue(html.contains("href=\"/hub/admin/checklist-templates\" aria-current=\"page\""));
        assertTrue(html.indexOf("Communication Bundle Templates") < html.indexOf("Checklist Templates"));
    }

    @Test
    void oldChecklistTemplateUrlsMapToTheAdminPages() {
        assertEquals("/admin/checklist-templates", AdminChecklistTemplatesServlet.newPath(""));
        assertEquals("/admin/checklist-templates/12", AdminChecklistTemplatesServlet.newPath("12"));
        assertEquals("/admin/checklist-templates/12/download",
                AdminChecklistTemplatesServlet.newPath("/12/download"));
        assertEquals("/admin/checklist-templates/feedback/SMALL_GROUP",
                AdminChecklistTemplatesServlet.newPath("feedback/SMALL_GROUP"));
        assertEquals(0, AdminChecklistTemplatesServlet.parts("/").length);
        assertArrayEquals(new String[] {"feedback", "INITIATIVE"},
                AdminChecklistTemplatesServlet.parts("/feedback/INITIATIVE/"));
    }

    @Test
    void messagingGathersEmailAndMeetingCommunications() {
        String html = menu(AdminSection.MESSAGING, "");
        assertTrue(html.contains("href=\"/hub/admin/emails\""));
        assertTrue(html.contains("href=\"/hub/admin/email-preview\""));
        assertTrue(html.contains("href=\"/hub/es/meeting-communications\""));
        String people = menu(AdminSection.PEOPLE, "");
        assertFalse(people.contains("/admin/emails"));
        assertFalse(people.contains("/admin/email-preview"));
        assertTrue(people.contains("/admin/users/admins"));
    }

    @Test
    void platformNoLongerHoldsAdminHome() {
        String html = menu(AdminSection.PLATFORM, "");
        assertFalse(html.contains("Admin Home"));
        assertFalse(html.contains("href=\"/hub/admin\""));
        assertTrue(html.contains("Artifact Storage Test"));
        assertFalse(html.contains("IG Topics"));
    }
}
