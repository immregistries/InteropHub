package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Links back to a Topic Space's topics list that keep the person in the space
 * they were in. There is no default space: without a {@code space} parameter the
 * person goes to the Topic Spaces list on the home page to choose one.
 */
final class TopicSpaceLinks {

    /** The Topic Spaces list on the home page ({@link WelcomeServlet}). */
    static final String TOPIC_SPACES_PATH = "/welcome#" + InteropAiraPageFactory.TOPIC_SPACES_SECTION_ID;

    private TopicSpaceLinks() {
    }

    /** Context-path-prefixed topics list for the request's {@code space} parameter, or the Topic Spaces list. */
    static String topicsHref(HttpServletRequest request) {
        return request.getContextPath() + topicsPath(request.getParameter("space"));
    }

    static String topicsPath(String spaceCode) {
        String code = spaceCode == null ? "" : spaceCode.trim();
        if (code.isEmpty()) {
            return TOPIC_SPACES_PATH;
        }
        return "/es/topics?space=" + URLEncoder.encode(code, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
