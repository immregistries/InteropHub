package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.util.List;

/**
 * Renders the right-rail "menu" card for the active {@link AdminSection}.
 * This is the single shared source of the admin sub-navigation - every admin
 * servlet calls this instead of building or duplicating its own copy of the
 * menu, so the item list only ever needs updating in one place.
 */
final class AdminSectionNavRenderer {

        private AdminSectionNavRenderer() {
        }

        record NavItem(String label, String href) {
        }

        record NavGroup(String title, List<NavItem> items) {
        }

        static void render(PrintWriter out, String contextPath, AdminSection section, String activeHref) {
                renderRail(out, contextPath, section.label, section.label + " admin menu", groupsFor(section),
                                activeHref);
        }

        /**
         * Renders a right-rail menu card with any title and groups. Used for a
         * section's menu and for the menu inside one Topic Space
         * ({@code /admin/spaces/{code}}). Item hrefs are relative to the
         * context path; {@code activeHref} includes it.
         */
        static void renderRail(PrintWriter out, String contextPath, String title, String ariaLabel,
                        List<NavGroup> groups, String activeHref) {
                out.println("        <aside class=\"aira-right-rail\" aria-label=\"" + escapeHtml(ariaLabel) + "\">");
                out.println("          <section class=\"aira-section-card\">");
                out.println("            <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">"
                                + escapeHtml(title) + "</h2></div>");
                out.println("            <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
                for (NavGroup group : groups) {
                        if (group.title() != null) {
                                out.println("              <h3 class=\"aira-subsection-title\">"
                                                + escapeHtml(group.title())
                                                + "</h3>");
                        }
                        for (NavItem item : group.items()) {
                                String href = contextPath + item.href();
                                String ariaCurrent = href.equals(activeHref) ? " aria-current=\"page\"" : "";
                                out.println("              <a class=\"aira-recent-topic\" href=\"" + escapeHtml(href) + "\""
                                                + ariaCurrent
                                                + ">");
                                out.println("                <span class=\"aira-recent-topic__title\">"
                                                + escapeHtml(item.label())
                                                + "</span>");
                                out.println("              </a>");
                        }
                }
                out.println("            </div>");
                out.println("          </section>");
                out.println("        </aside>");
        }

        private static List<NavGroup> groupsFor(AdminSection section) {
                return switch (section) {
                        case OVERVIEW -> List.of(new NavGroup(null, List.of(
                                        new NavItem("Overview", "/admin"))));
                        case PLATFORM -> List.of(
                                        new NavGroup(null, List.of(
                                                        new NavItem("Hub Settings", "/admin/settings"),
                                                        new NavItem("App Registry", "/admin/apps"),
                                                        new NavItem("App Login Statistics", "/admin/app-login-stats"),
                                                        new NavItem("QR Generator", "/admin/qr"))),
                                        new NavGroup("Diagnostics", List.of(
                                                        new NavItem("Artifact Storage Test",
                                                                        "/admin/es/artifact-test"))));
                        case PEOPLE -> List.of(new NavGroup(null, List.of(
                                        new NavItem("Registered Users", "/admin/users"),
                                        new NavItem("Admins", "/admin/users/admins"),
                                        new NavItem("Space Roles", AdminSpaceRolesServlet.HREF))));
                        case MESSAGING -> List.of(
                                        new NavGroup(null, List.of(
                                                        new NavItem("Email Log", "/admin/emails"),
                                                        new NavItem("Email Preview", "/admin/email-preview"),
                                                        new NavItem("Meeting Communications",
                                                                        "/es/meeting-communications"))),
                                        new NavGroup("Templates", List.of(
                                                        new NavItem("Communication Bundle Templates",
                                                                        "/admin/content/bundle-templates"),
                                                        new NavItem("Checklist Templates",
                                                                        AdminChecklistTemplatesServlet.HREF))));
                        // Everything about one space (structure, topics, meetings, polls, survey assignments,
                        // campaigns, guides, its Dandelion Sync) lives inside that space's own rail at
                        // /admin/spaces/{code}; this menu keeps only what is shared by every space.
                        case TOPIC_SPACES -> List.of(
                                        new NavGroup(null, List.of(
                                                        new NavItem("Topic Spaces", "/admin/spaces"),
                                                        new NavItem("Space Groups", AdminSpaceGroupsServlet.HREF))),
                                        new NavGroup("Across all spaces", List.of(
                                                        new NavItem("Supporters", "/admin/es/supporters"),
                                                        new NavItem("Survey Library", "/admin/es/surveys"),
                                                        new NavItem("Guide Prefixes and Status", "/admin/es/guides"),
                                                        new NavItem("Dandelion Sync", "/admin/es/dandelion-sync"))));
                };
        }

        private static String escapeHtml(String value) {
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
