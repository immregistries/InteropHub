package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;

/**
 * One request for a page inside a Topic Space ({@code /admin/spaces/{code}/{tab}/...}): the space, the tab,
 * the path parts after the tab, and the helpers every page inside a space uses (links that keep the space,
 * the shell with breadcrumb and space rail, alerts). The space comes from the URL, so a page never asks for it.
 */
final class AdminSpacePage {

    /** A page handler for one tab (or a family of tabs) inside a space. */
    interface Handler {
        void get(AdminSpacePage page) throws IOException;

        void post(AdminSpacePage page) throws IOException;
    }

    final HttpServletRequest request;
    final HttpServletResponse response;
    final EsTopicSpace space;
    final User adminUser;
    final AdminSpacesServlet.Tab tab;
    /** Path parts after the tab, such as {@code ["12", "edit"]}. */
    final List<String> rest;
    /**
     * Whether the viewer is an InteropHub admin. If not, they are an ADMIN member of this space, and the page
     * leaves out links to pages only InteropHub admins can open.
     */
    final boolean globalAdmin;

    AdminSpacePage(HttpServletRequest request, HttpServletResponse response, EsTopicSpace space, User adminUser,
            AdminSpacesServlet.Tab tab, List<String> rest) {
        this(request, response, space, adminUser, tab, rest, true);
    }

    AdminSpacePage(HttpServletRequest request, HttpServletResponse response, EsTopicSpace space, User adminUser,
            AdminSpacesServlet.Tab tab, List<String> rest, boolean globalAdmin) {
        this.globalAdmin = globalAdmin;
        this.request = request;
        this.response = response;
        this.space = space;
        this.adminUser = adminUser;
        this.tab = tab;
        this.rest = rest == null ? List.of() : rest;
    }

    Long spaceId() {
        return space.getEsTopicSpaceId();
    }

    String spaceName() {
        return orEmpty(space.getSpaceName());
    }

    String contextPath() {
        return request.getContextPath();
    }

    /** Full href (with context path) of a tab in this space. */
    String href(AdminSpacesServlet.Tab target) {
        return contextPath() + AdminSpacesServlet.spaceHref(space.getSpaceCode(), target);
    }

    /** Full href of a page under a tab, such as {@code href(NEIGHBORHOODS, "12/edit")}. */
    String href(AdminSpacesServlet.Tab target, String suffix) {
        return suffix == null || suffix.isEmpty() ? href(target) : href(target) + "/" + suffix;
    }

    void redirect(AdminSpacesServlet.Tab target, String suffix, String query) throws IOException {
        response.sendRedirect(href(target, suffix) + (query == null || query.isEmpty() ? "" : "?" + query));
    }

    void notFound() throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** Draws the page in the admin shell, with the breadcrumb and the space rail; {@code leaf} names a sub-page. */
    void render(String leaf, String trailingHtml, AdminShellRenderer.ContentRenderer body) throws IOException {
        AdminSpacesServlet.renderInSpace(request, response, space, tab, leaf, trailingHtml, globalAdmin, body);
    }

    /** The posted value of a request parameter, trimmed, or null. */
    String param(String name) {
        return trimToNull(request.getParameter(name));
    }

    // ---------------------------------------------------------------- shared HTML helpers

    static void printSuccess(PrintWriter out, String message) {
        if (message != null && !message.isBlank()) {
            out.println("            <div class=\"aira-alert aira-alert--success\"><p>" + escapeHtml(message)
                    + "</p></div>");
        }
    }

    static void printError(PrintWriter out, String message) {
        if (message != null && !message.isBlank()) {
            out.println("            <div class=\"aira-alert aira-alert--danger\"><p><strong>Could not save:</strong> "
                    + escapeHtml(message) + "</p></div>");
        }
    }

    static String activeBadge(boolean active) {
        if (active) {
            return "<span class=\"aira-badge aira-badge--success\">Yes</span>";
        }
        return "<span class=\"aira-badge aira-badge--subtle\">No</span>";
    }

    static Long parseLong(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static Integer parseIntOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    static String required(String value, String label) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return normalized;
    }

    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    static String escapeHtml(String value) {
        return AdminSpacesServlet.escapeHtml(value);
    }
}
