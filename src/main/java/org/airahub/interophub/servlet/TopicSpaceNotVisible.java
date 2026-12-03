package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;

/**
 * What to do when a page is asked for a Topic Space the viewer cannot see.
 * Pages must not quietly show a different space (they used to fall back to
 * Emerging Standards, which looked like the navigation lost the space):
 * a signed-out visitor asked for an existing space is sent to sign in and
 * then brought back to this page; anyone else gets "not found".
 */
final class TopicSpaceNotVisible {

    private TopicSpaceNotVisible() {
    }

    static void respond(HttpServletRequest request, HttpServletResponse response, User viewer, String spaceCode,
            AuthFlowService authFlowService, EsTopicSpaceDao topicSpaceDao) throws IOException {
        if (viewer == null && spaceExists(spaceCode, topicSpaceDao)) {
            authFlowService.rememberInternalRequestedUrl(request);
            response.sendRedirect(request.getContextPath() + "/home");
            return;
        }
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private static boolean spaceExists(String spaceCode, EsTopicSpaceDao topicSpaceDao) {
        if (spaceCode == null || spaceCode.isBlank()) {
            return false;
        }
        return topicSpaceDao.findBySpaceCode(spaceCode.trim())
                .filter(space -> Boolean.TRUE.equals(space.getIsActive()))
                .isPresent();
    }
}
