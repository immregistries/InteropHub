package org.airahub.interophub.servlet;

import java.io.IOException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The old Topic Spaces admin landing page ({@code /admin/es}). It only showed
 * two counts and pointed at the menu, so it now sends admins straight to the
 * Topic Space list. Kept so old links and bookmarks still work. Also catches
 * the retired IG Topics ({@code /admin/topics}) and Workspaces
 * ({@code /admin/workspaces}) admin pages.
 */
public class AdminEsServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (AdminAccessGuard.requireAdmin(request, response).isEmpty()) {
            return;
        }
        response.sendRedirect(request.getContextPath() + "/admin/spaces");
    }
}
