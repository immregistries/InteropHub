package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.MeetingCalendarFile;
import org.airahub.interophub.service.PublicUrlService;
import org.airahub.interophub.service.TopicSpaceAccessService;

/**
 * "Add to my calendar": the {@code .ics} download for one meeting, at
 * {@code /es/meeting-calendar?meetingId=N} (Small Group design Section 7.2).
 * Anyone who can see the meeting page can download it, signed in or not.
 */
public class EsMeetingCalendarServlet extends HttpServlet {

    private final AuthFlowService authFlowService;
    private final EsMeetingDao meetingDao;
    private final TopicSpaceAccessService topicSpaceAccessService;
    private final PublicUrlService publicUrlService;

    public EsMeetingCalendarServlet() {
        this.authFlowService = new AuthFlowService();
        this.meetingDao = new EsMeetingDao();
        this.topicSpaceAccessService = new TopicSpaceAccessService();
        this.publicUrlService = new PublicUrlService();
    }

    /** The download link for a meeting, for pages that offer it. */
    public static String href(String contextPath, Long meetingId) {
        return contextPath + "/es/meeting-calendar?meetingId=" + meetingId;
    }

    /** Whether a page should offer the download: the meeting has a start time. */
    public static boolean offered(EsMeeting meeting) {
        return meeting != null && meeting.getScheduledStart() != null;
    }

    /**
     * Whether a list should offer the download: not cancelled, finished or closed,
     * and not yet over (by its own clock).
     */
    public static boolean offeredInList(EsMeeting meeting) {
        if (!offered(meeting)) {
            return false;
        }
        EsMeeting.MeetingStatus status = meeting.getStatus();
        if (status == EsMeeting.MeetingStatus.CANCELLED || status == EsMeeting.MeetingStatus.COMPLETED
                || status == EsMeeting.MeetingStatus.CLOSED) {
            return false;
        }
        java.time.LocalDateTime end = meeting.getScheduledEnd() != null ? meeting.getScheduledEnd()
                : meeting.getScheduledStart().plusHours(1);
        String zone = meeting.getTimezoneId() == null || meeting.getTimezoneId().isBlank()
                ? org.airahub.interophub.service.MeetingTimeFormatter.DEFAULT_TIMEZONE
                : meeting.getTimezoneId().trim();
        try {
            return end.isAfter(java.time.LocalDateTime.now(java.time.ZoneId.of(zone)));
        } catch (Exception ex) {
            return true;
        }
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Long meetingId = parseId(request.getParameter("meetingId"));
        EsMeeting meeting = meetingId == null ? null : meetingDao.findById(meetingId).orElse(null);
        User user = meeting == null ? null : findUserKeepingReturnPage(request);
        if (meeting == null || !topicSpaceAccessService.canViewMeeting(user, meeting) || !offered(meeting)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Meeting not found.");
            return;
        }
        String ics = MeetingCalendarFile.forDownload(meeting, publicUrlService.resolveExternalBaseUrl(),
                Instant.now());
        String fileName = MeetingCalendarFile.fileName(meeting);
        response.setContentType("text/calendar; charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + fileName
                + "\"; filename*=UTF-8''" + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        response.setHeader("Cache-Control", "no-store");
        byte[] bytes = ics.getBytes(StandardCharsets.UTF_8);
        response.setContentLength(bytes.length);
        response.getOutputStream().write(bytes);
    }

    /**
     * The signed-in user, if any. A download is never a page to come back to after
     * signing in, so the page remembered for that is left as it was.
     */
    private User findUserKeepingReturnPage(HttpServletRequest request) {
        HttpSession before = request.getSession(false);
        Object remembered = before == null ? null
                : before.getAttribute(AuthFlowService.ATTR_INTERNAL_REQUESTED_URL);
        User user = authFlowService.findAuthenticatedUser(request).orElse(null);
        HttpSession after = request.getSession(false);
        if (user == null && after != null) {
            if (remembered == null) {
                after.removeAttribute(AuthFlowService.ATTR_INTERNAL_REQUESTED_URL);
            } else {
                after.setAttribute(AuthFlowService.ATTR_INTERNAL_REQUESTED_URL, remembered);
            }
        }
        return user;
    }

    private static Long parseId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
