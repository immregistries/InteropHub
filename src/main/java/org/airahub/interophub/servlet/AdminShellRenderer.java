package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.immregistries.aira.web.AiraPage;

/**
 * Shared shell for every admin page: the standard AIRA header, the dark
 * "Overview | Topic Spaces | People | Messaging | Platform" context-nav row, and the
 * right-rail admin menu (via {@link AdminSectionNavRenderer}) for whichever
 * {@link AdminSection} is active. Callers supply only their own main-content
 * markup - the menu is never duplicated per page.
 */
final class AdminShellRenderer {

    private AdminShellRenderer() {
    }

    static void render(HttpServletRequest request, HttpServletResponse response, String documentTitle,
            AdminSection section, String activeHref, ContentRenderer contentRenderer) throws IOException {
        render(request, response, documentTitle, section, activeHref, null, null, contentRenderer);
    }

    /**
     * Same as above, plus an optional page-specific local stylesheet and
     * markup (typically a script tag) written after the content.
     */
    static void render(HttpServletRequest request, HttpServletResponse response, String documentTitle,
            AdminSection section, String activeHref, String localStylesheet, String trailingHtml,
            ContentRenderer contentRenderer) throws IOException {
        String contextPath = request.getContextPath();
        renderWithRail(request, response, documentTitle, section, localStylesheet, trailingHtml, contentRenderer,
                out -> AdminSectionNavRenderer.render(out, contextPath, section, contextPath + activeHref));
    }

    /**
     * Same shell, but the caller draws the right rail. Used inside one Topic
     * Space ({@code /admin/spaces/{code}}), where the rail is that space's
     * menu instead of the section's menu.
     */
    static void renderWithRail(HttpServletRequest request, HttpServletResponse response, String documentTitle,
            AdminSection section, String localStylesheet, String trailingHtml, ContentRenderer contentRenderer,
            ContentRenderer railRenderer) throws IOException {
        renderWithRail(request, response, documentTitle, InteropAiraPageFactory.adminContext(section),
                localStylesheet, trailingHtml, contentRenderer, railRenderer);
    }

    /**
     * Same shell with a given context-nav row. A Topic Space's ADMIN member who isn't an InteropHub admin gets
     * {@link InteropAiraPageFactory#spaceAdminContext()}: only the links they can use.
     */
    static void renderWithRail(HttpServletRequest request, HttpServletResponse response, String documentTitle,
            org.immregistries.aira.web.AiraContextConfig context, String localStylesheet, String trailingHtml,
            ContentRenderer contentRenderer, ContentRenderer railRenderer) throws IOException {
        String contextPath = request.getContextPath();
        var builder = InteropAiraPageFactory.base(request, documentTitle)
                .applicationSubtitle("Admin")
                .mainClass("aira-main")
                .context(context);
        if (localStylesheet != null) {
            builder.addLocalStylesheet(localStylesheet);
        }
        AiraPage page = builder.build();

        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--wide aira-stack\">");
            out.println("      <div class=\"aira-right-rail-layout\">");
            out.println("        <div class=\"aira-stack\">");
            contentRenderer.render(out);
            out.println("        </div>");
            railRenderer.render(out);
            out.println("      </div>");
            out.println("    </div>");
            if (trailingHtml != null) {
                out.println(trailingHtml);
            }
            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    @FunctionalInterface
    interface ContentRenderer {
        void render(PrintWriter out) throws IOException;
    }
}
