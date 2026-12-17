package org.airahub.interophub.servlet;

/**
 * The 5 top-level areas of the admin experience, shown as a dark context-nav
 * row (mirroring the "Topics | Meetings" pattern used elsewhere) on every
 * admin page. {@link AdminSectionNavRenderer} renders the right-rail menu for
 * whichever section is active.
 */
enum AdminSection {
    OVERVIEW("Overview", "/admin"),
    TOPIC_SPACES("Topic Spaces", "/admin/spaces"),
    PEOPLE("People", "/admin/users"),
    MESSAGING("Messaging", "/admin/emails"),
    PLATFORM("Platform", "/admin/settings");

    final String label;
    final String homeHref;

    AdminSection(String label, String homeHref) {
        this.label = label;
        this.homeHref = homeHref;
    }
}
