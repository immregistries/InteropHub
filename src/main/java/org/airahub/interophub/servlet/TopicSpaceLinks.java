package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Links back to a Topic Space's topics list that keep the person in the space
 * they were in. A bare {@code /es/topics} opens the default space (Emerging
 * Standards), so fallback and "not found" paths use this instead: it carries the
 * request's {@code space} parameter when there is one.
 */
final class TopicSpaceLinks {

    private TopicSpaceLinks() {
    }

    /** Context-path-prefixed topics list for the request's {@code space} parameter, if any. */
    static String topicsHref(HttpServletRequest request) {
        return request.getContextPath() + topicsPath(request.getParameter("space"));
    }

    static String topicsPath(String spaceCode) {
        String code = spaceCode == null ? "" : spaceCode.trim();
        if (code.isEmpty()) {
            return "/es/topics";
        }
        return "/es/topics?space=" + URLEncoder.encode(code, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
