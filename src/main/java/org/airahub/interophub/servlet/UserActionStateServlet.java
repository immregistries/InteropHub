package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.airahub.interophub.dao.UserActionStateDao;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.UserActionQueueService;
import org.airahub.interophub.service.UserActionSource;

/**
 * Records personal read/snooze state on one action in the combined action
 * queue (see UserActionQueueService), identified by {@code source} and
 * {@code key}. The action itself - whether it applies, its due date, and its
 * completion - is never stored here; this servlet only records what the
 * signed-in user has seen or chosen to hide. Snoozing (or reading) never
 * affects the shared obligation for anyone else.
 */
public class UserActionStateServlet extends HttpServlet {

    private final AuthFlowService authFlowService;
    private final UserActionQueueService queueService;
    private final UserActionStateDao stateDao;

    public UserActionStateServlet() {
        this.authFlowService = new AuthFlowService();
        this.queueService = new UserActionQueueService();
        this.stateDao = new UserActionStateDao();
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        String contextPath = request.getContextPath();

        Optional<User> userOpt = authFlowService.findAuthenticatedUser(request);
        if (userOpt.isEmpty()) {
            response.sendRedirect(contextPath + "/home");
            return;
        }
        Long userId = userOpt.get().getUserId();

        String sourceName = trimToNull(request.getParameter("source"));
        String key = trimToNull(request.getParameter("key"));
        String op = trimToNull(request.getParameter("op"));
        UserActionSource source = sourceName == null ? null : queueService.findSource(sourceName);
        if (source == null || key == null || op == null || !source.canHoldState(userId, key)) {
            // Unknown, malformed, or not this user's to act on: silently redirect
            // rather than leaking whether the underlying item exists.
            response.sendRedirect(contextPath + "/welcome");
            return;
        }

        String sourceId = source.source();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        switch (op) {
            case "read" -> stateDao.markRead(userId, sourceId, key, now);
            case "snoozeTomorrow" -> stateDao.snoozeUntil(userId, sourceId, key, now.plusDays(1));
            case "snoozeNextWeek" -> stateDao.snoozeUntil(userId, sourceId, key, now.plusDays(7));
            case "unsnooze" -> stateDao.snoozeUntil(userId, sourceId, key, null);
            default -> { }
        }

        String back = trimToNull(request.getParameter("return"));
        if (back != null && back.matches("/es/topic/[0-9]+")) {
            // A banner's snooze (Small Group design 5.2) returns to the topic page it was on.
            response.sendRedirect(contextPath + back);
            return;
        }
        response.sendRedirect(contextPath + "/welcome#" + UserActionQueueRenderer.SECTION_ID);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
