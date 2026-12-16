package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.ViewerTimeZones;

/**
 * {@code POST /timezone}: sets the viewer's time zone (Small Group design
 * Section 7A). Signed in, it is saved to the profile; otherwise it is kept for
 * the visit. {@code detected=1} is the page's script reporting the browser's
 * zone when none is set yet: it answers 204 when the page should reload to show
 * it and 200 when there is nothing to change. Otherwise it returns to
 * {@code returnTo}, an InteropHub path.
 */
public class TimeZoneServlet extends HttpServlet {

    private final AuthFlowService authFlowService = new AuthFlowService();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        boolean detected = "1".equals(request.getParameter("detected"));
        String zoneId = ViewerTimeZones.normalize(request.getParameter("timezoneId"));
        String returnTo = safeReturn(request.getContextPath(), request.getParameter("returnTo"));
        if (!CsrfTokenSupport.isValid(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Your session has expired. Reload the page.");
            return;
        }
        if (!ViewerTimeZones.isValid(zoneId)) {
            if (detected) {
                response.setStatus(HttpServletResponse.SC_OK);
            } else {
                response.sendRedirect(returnTo);
            }
            return;
        }
        User viewer = authFlowService.findAuthenticatedUser(request).orElse(null);
        HttpSession session = request.getSession(true);
        if (detected) {
            ViewerTimeZones.Choice current = TimeZoneLine.resolve(request, viewer);
            if (current.source() != ViewerTimeZones.Source.DEFAULT) {
                response.setStatus(HttpServletResponse.SC_OK);
                return;
            }
        }
        if (viewer != null) {
            viewer.setTimezoneId(zoneId);
            new UserDao().saveOrUpdate(viewer);
            if (detected) {
                session.setAttribute(TimeZoneLine.SESSION_DETECTED_NOTICE, zoneId);
            }
        }
        session.setAttribute(TimeZoneLine.SESSION_ZONE, zoneId);
        if (detected) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }
        session.setAttribute(TimeZoneLine.SESSION_SAVED_NOTICE, zoneId);
        response.sendRedirect(returnTo);
    }

    /** {@code returnTo} when it is a path inside InteropHub, else the home page. */
    static String safeReturn(String contextPath, String returnTo) {
        String home = contextPath + "/home";
        if (returnTo == null || returnTo.length() > 2000) {
            return home;
        }
        String value = returnTo.trim();
        if (!value.startsWith(contextPath + "/") || value.startsWith("//") || value.contains("\\")
                || value.contains("\r") || value.contains("\n")) {
            return home;
        }
        return value;
    }
}
