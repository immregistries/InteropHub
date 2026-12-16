package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import org.airahub.interophub.service.MeetingTimeFormatter;
import org.airahub.interophub.service.ViewerTimeZones;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.logging.Level;
import java.util.logging.Logger;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Part;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsAgendaItemPresenterDao;
import org.airahub.interophub.dao.EsMeetingAgendaAttachmentDao;
import org.airahub.interophub.dao.EsMeetingAgendaItemDao;
import org.airahub.interophub.dao.EsMeetingAttendanceDao;
import org.airahub.interophub.dao.EsMeetingCommunicationDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicNoteDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsAgendaItemPresenter;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAgendaItem;
import org.airahub.interophub.model.EsMeetingAttendance;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicNote;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.MeetingRoleType;
import org.airahub.interophub.model.RecordedOutcomeType;
import org.airahub.interophub.model.TopicNoteStatus;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AgendaActivityService;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.MeetingAuthorizationService;
import org.airahub.interophub.service.MeetingActionQueueService;
import org.airahub.interophub.service.MeetingAttachmentService;
import org.airahub.interophub.service.MeetingLifecycleService;
import org.airahub.interophub.service.MeetingRoleService;
import org.airahub.interophub.service.MeetingWindowRules;
import org.airahub.interophub.service.TopicNoteDocumentSupport;
import org.airahub.interophub.service.TopicSpaceAccessService;
import org.json.JSONObject;
import org.immregistries.aira.web.AiraPage;

public class EsMeetingWorkspaceServlet extends HttpServlet {
    private static final Logger LOGGER = Logger.getLogger(EsMeetingWorkspaceServlet.class.getName());
    private final MeetingAttachmentService attachmentService = new MeetingAttachmentService();
    private final EsMeetingAgendaAttachmentDao attachmentDao = new EsMeetingAgendaAttachmentDao();

    public static final String WORKSPACE_PATH = "/es/meeting-workspace";

    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy, h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter ZONE_FMT = DateTimeFormatter.ofPattern("zzz", Locale.ENGLISH);

    private final AuthFlowService authFlowService;
    private final MeetingAuthorizationService meetingAuthorizationService;
    private final TopicSpaceAccessService topicSpaceAccessService;
    private final EsMeetingDao meetingDao;
    private final EsTopicMeetingDao topicMeetingDao;
    private final EsMeetingAgendaItemDao agendaItemDao;
    private final EsAgendaItemPresenterDao presenterDao;
    private final EsTopicDao topicDao;
    private final EsTopicNoteDao noteDao;
    private final EsTopicSpaceDao topicSpaceDao;
    private final EsMeetingAttendanceDao attendanceDao;
    private final UserDao userDao;
    private final MeetingLifecycleService meetingLifecycleService;
    private final MeetingRoleService meetingRoleService;
    private final TopicNoteDocumentSupport topicNoteDocumentSupport;
    private final AgendaActivityService agendaActivityService;
    private final EsMeetingCommunicationDao communicationDao;

    public EsMeetingWorkspaceServlet() {
        this.authFlowService = new AuthFlowService();
        this.meetingAuthorizationService = new MeetingAuthorizationService();
        this.topicSpaceAccessService = new TopicSpaceAccessService();
        this.meetingDao = new EsMeetingDao();
        this.topicMeetingDao = new EsTopicMeetingDao();
        this.agendaItemDao = new EsMeetingAgendaItemDao();
        this.presenterDao = new EsAgendaItemPresenterDao();
        this.topicDao = new EsTopicDao();
        this.noteDao = new EsTopicNoteDao();
        this.topicSpaceDao = new EsTopicSpaceDao();
        this.attendanceDao = new EsMeetingAttendanceDao();
        this.userDao = new UserDao();
        this.meetingLifecycleService = new MeetingLifecycleService();
        this.meetingRoleService = new MeetingRoleService();
        this.topicNoteDocumentSupport = new TopicNoteDocumentSupport();
        this.agendaActivityService = new AgendaActivityService();
        this.communicationDao = new EsMeetingCommunicationDao();
    }

    @Override
    public void init() {
        attachmentService.storage().local().setDeploymentPath(getServletContext().getRealPath("/"));
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Long meetingId = parseId(request.getParameter("meetingId"));
        if (meetingId == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "meetingId is required.");
            return;
        }

        User user = authFlowService.findAuthenticatedUser(request).orElse(null);
        EsMeeting meeting = meetingDao.findById(meetingId).orElse(null);
        if (meeting == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Meeting was not found.");
            return;
        }
        if (!topicSpaceAccessService.canViewMeeting(user, meeting)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "You do not have access to this meeting workspace.");
            return;
        }

        Long selectedItemId = parseId(request.getParameter("itemId"));
        String feedbackMessage = resolveFeedbackMessage(request);
        String errorMessage = trimToNull(request.getParameter("err"));
        boolean notesNoticePending = user != null
                && meetingAuthorizationService.canManageMeetingCommunications(user.getUserId(), meeting)
                && MeetingActionQueueService.isNotesAvailableNoticePending(meeting,
                        communicationDao.findByMeetingId(meetingId), java.time.Instant.now());
        String suggestBanner = notesNoticePending ? buildNotesNoticeBanner(request.getContextPath(), meetingId) : null;
        String csrfToken = CsrfTokenSupport.getOrCreateToken(request);
        WorkspaceView view = buildWorkspaceView(meeting, selectedItemId, user, feedbackMessage, errorMessage,
                suggestBanner, csrfToken);
        // Live chair/scribe reassignment is a during-the-meeting action, not the normal
        // pre-meeting planning mechanism (that's the designated chair/scribe, edited on
        // the agenda page) - only offered while the session is actually running, and
        // only to whoever could already control this meeting.
        boolean canAssignLiveRoles = meeting.getStatus() == EsMeeting.MeetingStatus.IN_SESSION
                && meetingAuthorizationService.canControlMeeting(user != null ? user.getUserId() : null, meeting);
        List<User> assignableUsers = canAssignLiveRoles ? userDao.findAllOrderByName() : List.of();
        String attachmentPanel = view.selectedItem() == null ? "" : attachmentPanel(
                request, meeting, user, view.selectedItem().agendaItemId(), view.selectedItem().title());
        EsTopicSpace meetingSpace = meeting.getEsTopicSpaceId() == null ? null
                : topicSpaceDao.findById(meeting.getEsTopicSpaceId()).orElse(null);
        String meetingSpaceName = meetingSpace == null ? "Meeting Workspace" : meetingSpace.getSpaceName();
        String meetingSpaceCode = meetingSpace == null ? null : meetingSpace.getSpaceCode();

        response.setContentType("text/html; charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            AiraPage page = InteropAiraPageFactory
                    .base(request, escapeHtml(view.meeting().getMeetingName()) + " - Meeting Workspace")
                    .applicationSubtitle("Meeting Workspace")
                    .pageHeading(view.meeting().getMeetingName())
                    .pageIntro(buildWorkspaceIntro(view))
                    .mainClass("aira-main interophub-meeting-workspace-main")
                    .addLocalStylesheet("/css/meeting-workspace.css")
                    .context(InteropAiraPageFactory.topicsMeetingsContext(
                            meetingSpaceName,
                            meetingSpaceCode,
                            false,
                            true))
                    .build();

            page.writeStart(out);
            renderWorkspaceContent(out, request.getContextPath(), view, assignableUsers, attachmentPanel);
            out.println("<script src=\"" + request.getContextPath()
                    + "/js/meeting-workspace-attachments.js\"></script>");
            out.println(InteropAiraPageFactory.headerSearchScriptTag(request.getContextPath()));
            page.writeEnd(out);
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            handlePost(request, response);
        } catch (IllegalStateException ex) {
            LOGGER.log(Level.WARNING, "Workspace multipart request rejected", ex);
            attachmentError(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "Request rejected. Choose a file no larger than 25 MiB and reload before retrying.");
        }
    }

    private void handlePost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");

        Long meetingId = parseId(request.getParameter("meetingId"));
        if (meetingId == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "meetingId is required.");
            return;
        }

        Long selectedItemId = parseId(request.getParameter("itemId"));
        User user = authFlowService.findAuthenticatedUser(request).orElse(null);
        EsMeeting meeting = meetingDao.findById(meetingId).orElse(null);
        if (meeting == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Meeting was not found.");
            return;
        }
        if (!meetingAuthorizationService.canControlMeeting(user != null ? user.getUserId() : null, meeting)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "You do not have access to this meeting workspace.");
            return;
        }

        String action = trimToNull(request.getParameter("action"));
        if (action == null) {
            redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, null);
            return;
        }
        if ("uploadAttachment".equals(action) || "removeAttachment".equals(action)) {
            handleAttachment(request, response, user, meeting, selectedItemId, action);
            return;
        }

        try {
            if ("startSession".equals(action)) {
                meetingLifecycleService.startMeeting(meetingId, user.getUserId());
                redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, "started=1");
                return;
            }
            if ("endMeeting".equals(action)) {
                meetingLifecycleService.completeMeeting(meetingId, user.getUserId());
                redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, "ended=1");
                return;
            }
            if ("assignRole".equals(action)) {
                MeetingRoleType roleType = parseMeetingRoleType(request.getParameter("roleType"));
                Long assigneeUserId = parseId(request.getParameter("userId"));
                if (roleType == null || assigneeUserId == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "roleType and userId are required.");
                    return;
                }
                if (roleType == MeetingRoleType.CHAIR) {
                    meetingRoleService.assignChair(meetingId, assigneeUserId, user.getUserId());
                } else {
                    meetingRoleService.assignScribe(meetingId, assigneeUserId, user.getUserId());
                }
                redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, "roleAssigned=1");
                return;
            }
            if ("publishNotes".equals(action)) {
                meetingLifecycleService.publishNotesForReview(meetingId, user.getUserId());
                redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, "notesPublished=1");
                return;
            }
            if ("closeMeeting".equals(action)) {
                meetingLifecycleService.closeMeeting(meetingId, user.getUserId());
                redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, "closed=1");
                return;
            }
            if ("markCovered".equals(action)) {
                if (selectedItemId == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "itemId is required.");
                    return;
                }
                agendaItemDao.markCovered(selectedItemId);
                Long nextItemId = findNextActiveAgendaItemId(meetingId, selectedItemId);
                if (nextItemId != null) {
                    agendaActivityService.activateAgendaItem(meetingId, nextItemId, user.getUserId());
                } else {
                    agendaActivityService.clearCurrentAgendaItem(meetingId, user.getUserId());
                }
                redirectWorkspace(response, request.getContextPath(), meetingId,
                        nextItemId != null ? nextItemId : selectedItemId, "covered=1");
                return;
            }
            redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId, null);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            String errorMessage = ex.getMessage() != null ? ex.getMessage() : "Meeting action could not be completed.";
            redirectWorkspace(response, request.getContextPath(), meetingId, selectedItemId,
                    "err=" + URLEncoder.encode(errorMessage, java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private void handleAttachment(HttpServletRequest request, HttpServletResponse response, User user,
            EsMeeting meeting, Long itemId, String action) throws IOException {
        List<Part> uploadParts = List.of();
        try {
            if (!CsrfTokenSupport.isValid(request)) {
                attachmentError(request, response, HttpServletResponse.SC_FORBIDDEN,
                        "Invalid request token. Reload the workspace and try again.");
                return;
            }
            if ("uploadAttachment".equals(action)) {
                uploadParts = request.getParts().stream()
                        .filter(candidate -> candidate.getSubmittedFileName() != null).toList();
                if (uploadParts.size() != 1 || !"attachmentFile".equals(uploadParts.get(0).getName())) {
                    throw new IllegalArgumentException("Upload exactly one image, PDF or PowerPoint at a time.");
                }
                Part part = uploadParts.get(0);
                if (part.getSize() == 0) {
                    throw new IllegalArgumentException("Choose a non-empty image, PDF or PowerPoint.");
                }
                try (var input = part.getInputStream()) {
                    attachmentService.upload(user, meeting.getEsMeetingId(), itemId, input,
                            part.getSubmittedFileName(), part.getContentType());
                }
            } else {
                attachmentService.detach(user, meeting.getEsMeetingId(), itemId,
                        parseId(request.getParameter("attachmentId")));
            }
            String message = "uploadAttachment".equals(action) ? "Attachment uploaded." : "Attachment removed from item.";
            if (wantsAttachmentJson(request)) {
                EsMeeting latestMeeting = meetingDao.findById(meeting.getEsMeetingId()).orElseThrow();
                EsMeetingAgendaItem item = agendaItemDao.findById(itemId).orElseThrow();
                String title = effectiveAgendaTitle(item, null);
                response.setContentType("application/json;charset=UTF-8");
                response.setHeader("Cache-Control", "no-store");
                response.getWriter().print(new JSONObject().put("message", message)
                        .put("html", attachmentPanel(request, latestMeeting, user, itemId, title)));
            } else {
                redirectWorkspace(response, request.getContextPath(), meeting.getEsMeetingId(), itemId,
                        "attachmentSaved=1");
            }
        } catch (SecurityException ex) {
            LOGGER.log(Level.WARNING, "Meeting attachment access denied", ex);
            attachmentError(request, response, HttpServletResponse.SC_FORBIDDEN, ex.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            LOGGER.log(Level.WARNING, "Meeting attachment rejected", ex);
            attachmentError(request, response, HttpServletResponse.SC_BAD_REQUEST, ex.getMessage());
        } catch (IOException | ServletException | RuntimeException ex) {
            LOGGER.log(Level.SEVERE, "Meeting attachment operation failed", ex);
            attachmentError(request, response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Attachment operation failed. Check the file format, 25 MiB limit, storage permissions and server log.");
        } finally {
            for (Part part : uploadParts) {
                try {
                    part.delete();
                } catch (IOException ex) {
                    LOGGER.log(Level.WARNING, "Meeting multipart cleanup failed", ex);
                }
            }
        }
    }

    private String attachmentPanel(HttpServletRequest request, EsMeeting meeting, User user, Long itemId,
            String title) {
        EsMeetingAgendaItem item = agendaItemDao.findById(itemId).orElse(null);
        boolean canModify = user != null && topicSpaceAccessService.canViewMeeting(user, meeting)
                && meetingAuthorizationService.canControlMeeting(user.getUserId(), meeting);
        try {
            MeetingAttachmentService.requireEditableTarget(meeting, item, meeting.getEsMeetingId(), itemId);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            canModify = false;
        }
        return MeetingAttachmentRenderer.workspace(request.getContextPath(), meeting.getEsMeetingId(),
                itemId, title, CsrfTokenSupport.getOrCreateToken(request),
                attachmentDao.findActiveByMeetingId(meeting.getEsMeetingId()).getOrDefault(itemId, List.of()),
                canModify, canModify ? attachmentService.storage().writeProblem(null) : null);
    }

    private static boolean wantsAttachmentJson(HttpServletRequest request) {
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("application/json");
    }

    private static void attachmentError(HttpServletRequest request, HttpServletResponse response, int status,
            String message) throws IOException {
        if (wantsAttachmentJson(request)) {
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            response.getWriter().print(new JSONObject().put("error", message));
        } else {
            response.sendError(status, message);
        }
    }

    private static String buildWorkspaceIntro(WorkspaceView view) {
        String schedule = trimToNull(view.scheduleText());
        String status = trimToNull(view.meetingStatusLabel());
        if (schedule == null && status == null) {
            return "Read-only workspace overview for this meeting.";
        }
        if (schedule == null) {
            return "Status: " + status + ".";
        }
        if (status == null) {
            return schedule;
        }
        return schedule + " · " + status;
    }

    static void renderWorkspaceContent(PrintWriter out, String contextPath, WorkspaceView view) {
        renderWorkspaceContent(out, contextPath, view, List.of());
    }

    static void renderWorkspaceContent(PrintWriter out, String contextPath, WorkspaceView view,
            List<User> assignableUsers) {
        renderWorkspaceContent(out, contextPath, view, assignableUsers, "");
    }

    static void renderWorkspaceContent(PrintWriter out, String contextPath, WorkspaceView view,
            List<User> assignableUsers, String attachmentPanel) {
        out.println("    <div class=\"aira-container--wide aira-stack aira-stack--compact\">");
        if (view.feedbackMessage() != null && !"Session started.".equals(view.feedbackMessage())
                && !"Meeting ended.".equals(view.feedbackMessage())) {
            out.println("      <div class=\"aira-alert aira-alert--success\" role=\"status\">"
                    + escapeHtml(view.feedbackMessage()) + "</div>");
        }
        if (view.errorMessage() != null) {
            out.println("      <div class=\"aira-alert aira-alert--danger\" role=\"alert\">"
                    + escapeHtml(view.errorMessage()) + "</div>");
        }
        if (view.suggestBanner() != null) {
            out.println("      <div class=\"aira-alert aira-alert--info\"><p>" + view.suggestBanner() + "</p></div>");
        }
        out.println("      <div class=\"aira-sidebar-layout\">");
        out.println("        <aside class=\"aira-sidebar\">");
        out.println("          <section class=\"aira-panel\">");
        out.println("            <h3 class=\"aira-sidebar-title\">Agenda</h3>");
        if (view.agendaItems().isEmpty()) {
            out.println(
                    "            <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">No agenda items were found for this meeting.</p></div>");
        } else {
            out.println("            <nav class=\"aira-sidebar-nav\" aria-label=\"Agenda items\">");
            for (AgendaItemView item : view.agendaItems()) {
                out.println("              <a class=\"aira-sidebar-link\" href=\""
                        + escapeHtml(workspaceUrl(contextPath, view.meeting().getEsMeetingId(), item.agendaItemId()))
                        + "\"" + (item.selected() ? " aria-current=\"page\"" : "") + ">");
                out.println(
                        "                <span><strong>" + escapeHtml(item.title()) + "</strong></span>");
                if (item.topicName() != null && !item.topicName().isBlank()) {
                    out.println(
                            "                <span class=\"aira-meta\">" + escapeHtml(item.topicName()) + "</span>");
                }
                if (item.startTimeLabel() != null && !item.startTimeLabel().isBlank()) {
                    out.println("                <span class=\"aira-meta\">Starts "
                            + escapeHtml(item.startTimeLabel()) + "</span>");
                }
                if (item.presenterSummary() != null && !item.presenterSummary().isBlank()) {
                    out.println("                <span class=\"aira-meta\">" + escapeHtml(item.presenterSummary())
                            + "</span>");
                }
                if (item.noteResponsibilityLabel() != null && !item.noteResponsibilityLabel().isBlank()) {
                    out.println(
                            "                <span class=\"aira-meta\">" + escapeHtml(item.noteResponsibilityLabel())
                                    + "</span>");
                }
                out.println("              </a>");
            }
            out.println("            </nav>");
        }
        out.println("          </section>");

        out.println("          <section class=\"aira-panel\">");
        out.println("            <h3 class=\"aira-section-title\">Meeting Activity</h3>");
        out.println("            <div class=\"aira-stack aira-stack--compact\">");
        out.println("              <a class=\"aira-link\" href=\""
                + escapeHtml((contextPath == null ? "" : contextPath) + "/es/agenda?meetingId="
                        + view.meeting().getEsMeetingId())
                + "\">View Agenda</a>");
        out.println("              <a class=\"aira-link\" href=\""
                + escapeHtml((contextPath == null ? "" : contextPath) + "/es/meeting-attendance?meetingId="
                        + view.meeting().getEsMeetingId())
                + "\">Manage Attendance</a>");
        out.println(
                "              <button class=\"aira-button aira-button--secondary\" type=\"button\" disabled>Next topic</button>");
        out.println("            </div>");
        out.println("            <p><strong>" + view.attendeeCount() + "</strong> registered attendee"
                + (view.attendeeCount() == 1 ? "" : "s") + "</p>");
        out.println("            <p class=\"aira-meta\">Open notes: " + view.openNoteCount() + "</p>");
        out.println("          </section>");
        out.println("        </aside>");

        out.println("        <div class=\"aira-stack aira-stack--compact\">");
        out.println("          <section class=\"aira-panel\">");
        if (view.selectedItem() != null) {
            out.println("            <div class=\"aira-cluster aira-cluster--between\">");
            out.println("              <div class=\"aira-stack aira-stack--compact\">");
            out.println("                <h2 class=\"aira-section-title\">" + escapeHtml(view.selectedItem().title())
                    + "</h2>");
            if (view.selectedItem().topicName() != null && !view.selectedItem().topicName().isBlank()) {
                out.println("                <p class=\"aira-meta\">Topic: "
                        + escapeHtml(view.selectedItem().topicName()) + "</p>");
            }
            out.println("              </div>");
            out.println("              <div class=\"aira-stack aira-stack--compact\">");
            if (view.selectedItem().timeRangeLabel() != null && !view.selectedItem().timeRangeLabel().isBlank()) {
                out.println("                <div>" + escapeHtml(view.selectedItem().timeRangeLabel()) + "</div>");
            } else if (view.selectedItem().timeMinutes() != null) {
                out.println("                <div>" + view.selectedItem().timeMinutes() + " minutes</div>");
            }
            out.println("              </div>");
            out.println("            </div>");
            if (view.selectedItem().presenterSummary() != null && !view.selectedItem().presenterSummary().isBlank()) {
                out.println("            <p class=\"aira-meta\">Presenters: "
                        + escapeHtml(view.selectedItem().presenterSummary()) + "</p>");
            }
            if (view.selectedItem().noteResponsibilityLabel() != null
                    && !view.selectedItem().noteResponsibilityLabel().isBlank()) {
                out.println("            <p class=\"aira-meta\">"
                        + escapeHtml(view.selectedItem().noteResponsibilityLabel())
                        + "</p>");
            }
            if (view.selectedItem().agendaMarkdown() != null && !view.selectedItem().agendaMarkdown().isBlank()) {
                out.println("            <p>" + formatAgendaDetailsHtml(view.selectedItem().agendaMarkdown()) + "</p>");
            } else {
                out.println(
                        "            <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">No agenda notes were provided for this item.</p></div>");
            }
            out.println("          </section>");

            out.println("          <section class=\"aira-grid\">");
            renderTopicNotePanel(out, contextPath, view);

            out.println("            <article class=\"aira-panel\">");
            out.println("              <h3 class=\"aira-section-title\">Meeting Controls</h3>");
            out.println("              <div class=\"aira-grid\">");
            out.println("                <form method=\"post\" action=\""
                    + escapeHtml((contextPath == null ? "" : contextPath) + WORKSPACE_PATH)
                    + "\" class=\"aira-stack aira-stack--compact\">");
            out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                    + view.meeting().getEsMeetingId() + "\" />");
            if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
                out.println("                  <input type=\"hidden\" name=\"itemId\" value=\""
                        + view.selectedItem().agendaItemId() + "\" />");
            }
            out.println("                  <input type=\"hidden\" name=\"action\" value=\"startSession\" />");
            out.println("                  <button class=\"aira-button aira-button--primary\" type=\"submit\""
                    + (view.canStartSession() ? "" : " disabled")
                    + ">Start session</button>");
            renderDisabledReason(out, view.canStartSession(), view.startSessionHelpText());
            out.println("                </form>");
            boolean canMarkCovered = view.canEndMeeting() && view.selectedItem() != null
                    && view.selectedItem().agendaItemId() != null;
            out.println("                <form method=\"post\" action=\""
                    + escapeHtml((contextPath == null ? "" : contextPath) + WORKSPACE_PATH)
                    + "\" class=\"aira-stack aira-stack--compact\">");
            out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                    + view.meeting().getEsMeetingId() + "\" />");
            if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
                out.println("                  <input type=\"hidden\" name=\"itemId\" value=\""
                        + view.selectedItem().agendaItemId() + "\" />");
            }
            out.println("                  <input type=\"hidden\" name=\"action\" value=\"markCovered\" />");
            out.println("                  <button class=\"aira-button aira-button--tertiary\" type=\"submit\""
                    + (canMarkCovered ? "" : " disabled")
                    + ">Mark item covered</button>");
            out.println("                </form>");
            out.println("                <form method=\"post\" action=\""
                    + escapeHtml((contextPath == null ? "" : contextPath) + WORKSPACE_PATH)
                    + "\" class=\"aira-stack aira-stack--compact\">");
            out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                    + view.meeting().getEsMeetingId() + "\" />");
            if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
                out.println("                  <input type=\"hidden\" name=\"itemId\" value=\""
                        + view.selectedItem().agendaItemId() + "\" />");
            }
            out.println("                  <input type=\"hidden\" name=\"action\" value=\"endMeeting\" />");
            out.println("                  <button class=\"aira-button aira-button--danger\" type=\"submit\""
                    + (view.canEndMeeting() ? "" : " disabled")
                    + ">End meeting</button>");
            renderDisabledReason(out, view.canEndMeeting(), view.endMeetingHelpText());
            out.println("                </form>");
            out.println("                <form method=\"post\" action=\""
                    + escapeHtml((contextPath == null ? "" : contextPath) + WORKSPACE_PATH)
                    + "\" class=\"aira-stack aira-stack--compact\">");
            out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                    + view.meeting().getEsMeetingId() + "\" />");
            if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
                out.println("                  <input type=\"hidden\" name=\"itemId\" value=\""
                        + view.selectedItem().agendaItemId() + "\" />");
            }
            out.println("                  <input type=\"hidden\" name=\"action\" value=\"publishNotes\" />");
            out.println("                  <button class=\"aira-button aira-button--secondary\" type=\"submit\""
                    + (view.canPublishNotes() ? "" : " disabled")
                    + ">Publish notes for review</button>");
            renderDisabledReason(out, view.canPublishNotes(), view.publishNotesHelpText());
            out.println("                </form>");
            out.println("                <form method=\"post\" action=\""
                    + escapeHtml((contextPath == null ? "" : contextPath) + WORKSPACE_PATH)
                    + "\" class=\"aira-stack aira-stack--compact\">");
            out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                    + view.meeting().getEsMeetingId() + "\" />");
            if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
                out.println("                  <input type=\"hidden\" name=\"itemId\" value=\""
                        + view.selectedItem().agendaItemId() + "\" />");
            }
            out.println("                  <input type=\"hidden\" name=\"action\" value=\"closeMeeting\" />");
            out.println("                  <button class=\"aira-button aira-button--danger\" type=\"submit\""
                    + (view.canCloseMeeting() ? "" : " disabled")
                    + ">Close meeting</button>");
            renderDisabledReason(out, view.canCloseMeeting(), view.closeMeetingHelpText());
            out.println("                </form>");
            out.println("              </div>");
            out.println("              <section data-meeting-attachments class=\"aira-stack aira-stack--compact\">"
                    + attachmentPanel + "</section>");
            out.println("              <div class=\"aira-stack aira-stack--compact\" style=\"margin-top: 1rem;\">");
            out.println("                <h4 class=\"aira-section-title\">Roles</h4>");
            out.println("                <table class=\"aira-table\">");
            out.println(
                    "                  <thead><tr><th>Role</th><th>Person assigned</th><th>Action</th></tr></thead>");
            out.println("                  <tbody>");
            boolean hasVisibleRole = false;
            for (RoleSummary role : view.roleSummaries()) {
                if (!shouldRenderRoleSummary(role)) {
                    continue;
                }
                hasVisibleRole = true;
                out.println("                    <tr>");
                out.println("                      <td>" + escapeHtml(role.label()) + "</td>");
                out.println("                      <td>" + escapeHtml(role.name()) + "</td>");
                out.println("                      <td>" + renderRoleAssignControl(contextPath, view, role,
                        assignableUsers) + "</td>");
                out.println("                    </tr>");
            }
            if (!hasVisibleRole) {
                out.println(
                        "                    <tr><td colspan=\"3\" class=\"aira-meta\">No assigned roles to display.</td></tr>");
            }
            out.println("                  </tbody>");
            out.println("                </table>");
            out.println("              </div>");
            out.println("            </article>");
            out.println("          </section>");
        } else {
            out.println("            <h3 class=\"aira-section-title\">Selected agenda item</h3>");
            out.println(
                    "            <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">No agenda item is available for this meeting.</p></div>");
            out.println("          </section>");
        }

        out.println("        </div>");
        out.println("      </div>");
        out.println("    </div>");
        out.println("    <script src=\"" + escapeHtml((contextPath == null ? "" : contextPath)
                + "/js/meeting-workspace-notes.js") + "\"></script>");
    }

    WorkspaceView buildWorkspaceView(EsMeeting meeting, Long requestedSelectedItemId, User user,
            String feedbackMessage, String errorMessage, String suggestBanner, String csrfToken) {
        List<EsMeetingAgendaItem> agendaItems = agendaItemDao.findByMeetingIdOrdered(meeting.getEsMeetingId()).stream()
                .filter(item -> item.getStatus() != EsMeetingAgendaItem.AgendaItemStatus.CANCELLED)
                .sorted(Comparator.comparingInt(EsMeetingWorkspaceServlet::agendaOrder)
                        .thenComparingLong(item -> item.getEsMeetingAgendaItemId() == null ? Long.MAX_VALUE
                                : item.getEsMeetingAgendaItemId()))
                .toList();

        List<Long> agendaItemIds = agendaItems.stream()
                .map(EsMeetingAgendaItem::getEsMeetingAgendaItemId)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, List<EsAgendaItemPresenter>> presentersByItemId = presenterDao.findByAgendaItemIds(agendaItemIds)
                .stream()
                .collect(Collectors.groupingBy(EsAgendaItemPresenter::getEsMeetingAgendaItemId,
                        LinkedHashMap::new, Collectors.toList()));

        List<Long> topicIds = agendaItems.stream()
                .map(EsMeetingAgendaItem::getEsTopicId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> topicNames = topicDao.findTopicNamesByTopicIds(topicIds);
        Map<Long, AgendaTimeRange> agendaTimes = computeAgendaTimes(agendaItems, meeting, MeetingTimeFormatter.resolveViewerZone(user));

        Map<Long, EsTopicNote> notesByAgendaItemId = new LinkedHashMap<>();
        for (Long agendaItemId : agendaItemIds) {
            noteDao.findByAgendaItemId(agendaItemId).ifPresent(note -> notesByAgendaItemId.put(agendaItemId, note));
        }

        Map<Long, User> resolvedUsers = resolveMeetingUsers(meeting);

        // "Chair"/"Scribe" are the designated (pre-planned) responsibilities, edited
        // on the agenda page. "Current chair"/"Current scribe" only appear when a
        // live in-session reassignment has actually diverged from that plan -
        // otherwise the Chair/Scribe row already tells the whole story, and a
        // second identical row would just be noise (docs/interophub-meeting-cadence-design.md
        // -adjacent chair/scribe follow-up).
        List<RoleSummary> roleSummaries = new ArrayList<>();
        roleSummaries.add(new RoleSummary("Chair", userLabel(resolvedUsers.get(meeting.getDesignatedChairUserId())),
                roleMeta(meeting.getDesignatedChairUserId(),
                        resolvedUsers.containsKey(meeting.getDesignatedChairUserId()))));
        if (meeting.getCurrentChairUserId() != null
                && !meeting.getCurrentChairUserId().equals(meeting.getDesignatedChairUserId())) {
            roleSummaries.add(new RoleSummary("Current chair",
                    userLabel(resolvedUsers.get(meeting.getCurrentChairUserId())),
                    roleMeta(meeting.getCurrentChairUserId(),
                            resolvedUsers.containsKey(meeting.getCurrentChairUserId()))));
        }
        roleSummaries.add(new RoleSummary("Scribe", userLabel(resolvedUsers.get(meeting.getDesignatedScribeUserId())),
                roleMeta(meeting.getDesignatedScribeUserId(),
                        resolvedUsers.containsKey(meeting.getDesignatedScribeUserId()))));
        if (meeting.getCurrentScribeUserId() != null
                && !meeting.getCurrentScribeUserId().equals(meeting.getDesignatedScribeUserId())) {
            roleSummaries.add(new RoleSummary("Current scribe",
                    userLabel(resolvedUsers.get(meeting.getCurrentScribeUserId())),
                    roleMeta(meeting.getCurrentScribeUserId(),
                            resolvedUsers.containsKey(meeting.getCurrentScribeUserId()))));
        }
        roleSummaries.add(new RoleSummary("Created by", userLabel(resolvedUsers.get(meeting.getCreatedByUserId())),
                roleMeta(meeting.getCreatedByUserId(), resolvedUsers.containsKey(meeting.getCreatedByUserId()))));

        List<Long> noteEditorUserIds = notesByAgendaItemId.values().stream()
                .map(EsTopicNote::getActiveEditorUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, User> noteEditors = noteEditorUserIds.isEmpty()
                ? Map.of()
                : userDao.findByIds(noteEditorUserIds).stream()
                        .filter(resolved -> resolved.getUserId() != null)
                        .collect(Collectors.toMap(User::getUserId, Function.identity(), (left, right) -> left,
                                LinkedHashMap::new));

        List<AgendaItemView> agendaViews = new ArrayList<>();
        for (EsMeetingAgendaItem item : agendaItems) {
            List<EsAgendaItemPresenter> presenters = presentersByItemId.getOrDefault(item.getEsMeetingAgendaItemId(),
                    List.of());
            EsTopicNote openNote = notesByAgendaItemId.get(item.getEsMeetingAgendaItemId());
            String topicName = topicNames.get(item.getEsTopicId());
            AgendaTimeRange agendaTime = agendaTimes.get(item.getEsMeetingAgendaItemId());
            agendaViews.add(new AgendaItemView(
                    item.getEsMeetingAgendaItemId(),
                    item.getDisplayOrder(),
                    effectiveAgendaTitle(item, topicName),
                    topicName,
                    agendaStatusLabel(item.getStatus()),
                    agendaStatusClass(item.getStatus()),
                    presenterSummary(presenters),
                    item.getTimeMinutes(),
                    item.getAgendaMarkdown(),
                    false,
                    openNote != null ? noteSummary(openNote) : null,
                    openNote != null ? topicNoteStatusLabel(openNote.getStatus()) : null,
                    agendaResponsibilityLabel(openNote, noteEditors),
                    agendaTime != null ? agendaTime.startTimeLabel() : null,
                    agendaTime != null ? agendaTime.endTimeLabel() : null,
                    agendaTime != null ? agendaTime.timeRangeLabel() : null));
        }

        Long selectedItemId = selectedAgendaItemId(meeting, agendaViews, requestedSelectedItemId);
        List<AgendaItemView> selectedMarked = new ArrayList<>(agendaViews.size());
        AgendaItemView selectedItem = null;
        for (AgendaItemView view : agendaViews) {
            boolean isSelected = Objects.equals(view.agendaItemId(), selectedItemId);
            AgendaItemView current = new AgendaItemView(view.agendaItemId(), view.displayOrder(), view.title(),
                    view.topicName(), view.statusLabel(), view.statusClass(), view.presenterSummary(),
                    view.timeMinutes(),
                    view.agendaMarkdown(), isSelected, view.noteSummary(), view.noteStatusLabel(),
                    view.noteResponsibilityLabel(),
                    view.startTimeLabel(), view.endTimeLabel(), view.timeRangeLabel());
            selectedMarked.add(current);
            if (isSelected) {
                selectedItem = current;
            }
        }

        if (selectedItem == null && !selectedMarked.isEmpty()) {
            selectedItem = selectedMarked.get(0);
            selectedMarked.set(0, new AgendaItemView(selectedItem.agendaItemId(), selectedItem.displayOrder(),
                    selectedItem.title(), selectedItem.topicName(), selectedItem.statusLabel(),
                    selectedItem.statusClass(),
                    selectedItem.presenterSummary(), selectedItem.timeMinutes(), selectedItem.agendaMarkdown(), true,
                    selectedItem.noteSummary(), selectedItem.noteStatusLabel(), selectedItem.noteResponsibilityLabel(),
                    selectedItem.startTimeLabel(),
                    selectedItem.endTimeLabel(), selectedItem.timeRangeLabel()));
        }

        List<EsMeetingAttendance> attendance = attendanceDao.findByEsMeetingId(meeting.getEsMeetingId());

        EsTopicMeeting topicMeeting = topicMeetingDao.findById(meeting.getEsTopicMeetingId()).orElse(null);
        String seriesName = topicMeeting != null ? topicMeeting.getMeetingName() : "Meeting";
        String seriesDescription = topicMeeting != null ? topicMeeting.getMeetingDescription() : null;
        String scheduleText = formatMeetingSchedule(meeting, MeetingTimeFormatter.resolveViewerZone(user));
        String meetingStatusLabel = meetingStatusLabel(meeting.getStatus());
        String meetingStatusClass = meetingStatusClass(meeting.getStatus());
        boolean canStartSession = (meeting.getStatus() == EsMeeting.MeetingStatus.FINALIZED
                || meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED)
                && MeetingWindowRules.isMeetingStartWindowOpen(meeting);
        boolean canEndMeeting = meeting.getStatus() == EsMeeting.MeetingStatus.IN_SESSION;
        boolean canPublishNotes = meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED
                && meeting.getNotesPublishedAt() == null;
        // Only for a meeting that never got underway and is now overdue - the
        // "forgotten meeting" fallback from docs/interophub-meeting-cadence-design.md
        // Step 3. An IN_SESSION meeting past its end time should use "End meeting"
        // instead (it has content worth completing properly, not force-closing).
        boolean canCloseMeeting = MeetingWindowRules.isPastScheduledEnd(meeting)
                && meeting.getStatus() != EsMeeting.MeetingStatus.IN_SESSION
                && meeting.getStatus() != EsMeeting.MeetingStatus.COMPLETED
                && meeting.getStatus() != EsMeeting.MeetingStatus.CLOSED
                && meeting.getStatus() != EsMeeting.MeetingStatus.CANCELLED;

        NotePanelView notePanel = buildNotePanelView(meeting, topicMeeting, selectedItem, user, csrfToken, noteEditors);

        return new WorkspaceView(meeting, topicMeeting, seriesName, seriesDescription, scheduleText,
                meetingStatusLabel, meetingStatusClass, roleSummaries, selectedMarked, selectedItem,
                attendance.size(), (int) notesByAgendaItemId.values().stream()
                        .filter(note -> note.getStatus() == TopicNoteStatus.OPEN)
                        .count(),
                userLabel(resolvedUsers.get(meeting.getCreatedByUserId())),
                canStartSession,
                canEndMeeting,
                canPublishNotes,
                canCloseMeeting,
                startSessionHelpText(meeting, canStartSession),
                endMeetingHelpText(meeting, canEndMeeting),
                publishNotesHelpText(meeting, canPublishNotes),
                closeMeetingHelpText(meeting, canCloseMeeting),
                feedbackMessage,
                errorMessage,
                suggestBanner,
                notePanel);
    }

    static Long selectedAgendaItemId(EsMeeting meeting, List<AgendaItemView> agendaItems,
            Long requestedSelectedItemId) {
        if (agendaItems == null || agendaItems.isEmpty()) {
            return null;
        }
        if (requestedSelectedItemId != null) {
            for (AgendaItemView item : agendaItems) {
                if (Objects.equals(item.agendaItemId(), requestedSelectedItemId)) {
                    return requestedSelectedItemId;
                }
            }
        }
        if (meeting != null && meeting.getCurrentAgendaItemId() != null) {
            for (AgendaItemView item : agendaItems) {
                if (Objects.equals(item.agendaItemId(), meeting.getCurrentAgendaItemId())) {
                    return meeting.getCurrentAgendaItemId();
                }
            }
        }
        return agendaItems.get(0).agendaItemId();
    }

    static List<AgendaItemView> sortAgendaItems(List<AgendaItemView> agendaItems) {
        if (agendaItems == null) {
            return List.of();
        }
        return agendaItems.stream()
                .sorted(Comparator.comparingInt(EsMeetingWorkspaceServlet::viewOrder)
                        .thenComparingLong(item -> item.agendaItemId() == null ? Long.MAX_VALUE : item.agendaItemId()))
                .toList();
    }

    static String agendaStatusLabel(EsMeetingAgendaItem.AgendaItemStatus status) {
        if (status == null) {
            return "Draft";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case PROPOSED -> "Proposed";
            case ACCEPTED -> "Accepted";
            case NEEDS_REVISION -> "Needs revision";
            case POSTPONED -> "Postponed";
            case COVERED -> "Covered";
            case NOT_COVERED -> "Not covered";
            case CANCELLED -> "Cancelled";
        };
    }

    static String agendaStatusClass(EsMeetingAgendaItem.AgendaItemStatus status) {
        if (status == null) {
            return "aira-badge--subtle";
        }
        return switch (status) {
            case DRAFT -> "aira-badge--subtle";
            case PROPOSED -> "aira-badge--info";
            case ACCEPTED -> "aira-badge--success";
            case NEEDS_REVISION -> "aira-badge--warning";
            case POSTPONED -> "aira-badge--warning";
            case COVERED -> "aira-badge--success";
            case NOT_COVERED -> "aira-badge--danger";
            case CANCELLED -> "aira-badge--danger";
        };
    }

    static String meetingStatusLabel(EsMeeting.MeetingStatus status) {
        if (status == null) {
            return "Unknown";
        }
        return switch (status) {
            case DRAFT -> "Draft";
            case PROPOSED -> "Proposed";
            case FINALIZED -> "Finalized";
            case IN_SESSION -> "In session";
            case COMPLETED -> "Completed";
            case CLOSED -> "Closed";
            case CANCELLED -> "Cancelled";
        };
    }

    static String meetingStatusClass(EsMeeting.MeetingStatus status) {
        if (status == null) {
            return "aira-badge--subtle";
        }
        return switch (status) {
            case DRAFT -> "aira-badge--subtle";
            case PROPOSED -> "aira-badge--info";
            case FINALIZED -> "aira-badge--success";
            case IN_SESSION -> "aira-badge--info";
            case COMPLETED -> "aira-badge--outline";
            case CLOSED -> "aira-badge--outline";
            case CANCELLED -> "aira-badge--danger";
        };
    }

    static String topicNoteStatusLabel(TopicNoteStatus status) {
        if (status == null) {
            return "Open";
        }
        return switch (status) {
            case OPEN -> "Open";
            case FINALIZED -> "Finalized";
        };
    }

    static boolean canStartSession(EsMeeting meeting, boolean startWindowOpen) {
        return meeting != null
                && meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED
                && startWindowOpen;
    }

    static String effectiveAgendaTitle(EsMeetingAgendaItem item, String topicName) {
        String title = item != null ? trimToNull(item.getTitle()) : null;
        if (title != null) {
            return title;
        }
        if (topicName != null && !topicName.isBlank()) {
            return topicName;
        }
        return "Agenda item";
    }

    static String workspaceUrl(String contextPath, Long meetingId, Long itemId) {
        String base = (contextPath == null ? "" : contextPath) + WORKSPACE_PATH + "?meetingId=" + meetingId;
        if (itemId != null) {
            return base + "&itemId=" + itemId;
        }
        return base;
    }

    private static String resolveFeedbackMessage(HttpServletRequest request) {
        if ("1".equals(request.getParameter("started"))) {
            return "Session started.";
        }
        if ("1".equals(request.getParameter("ended"))) {
            return "Meeting ended.";
        }
        if ("1".equals(request.getParameter("notesPublished"))) {
            return "Notes published for review.";
        }
        if ("1".equals(request.getParameter("closed"))) {
            return "Meeting closed.";
        }
        if ("1".equals(request.getParameter("roleAssigned"))) {
            return "Role updated.";
        }
        return null;
    }

    /**
     * Prompts for the NOTES_AVAILABLE communication for as long as it's still
     * owed (notes published, no active notice, edit window open - see
     * MeetingActionQueueService.isNotesAvailableNoticePending), not just on the
     * redirect right after publishing. Otherwise, once the user navigated away,
     * the workspace offered no path to finish the home page's PUBLISH_NOTES
     * action (docs/interophub-meeting-cadence-design.md Step 4: "one action,
     * not separate content and communication actions").
     */
    static String buildNotesNoticeBanner(String contextPath, Long meetingId) {
        String link = (contextPath == null ? "" : contextPath)
                + MeetingActionQueueService.notesAvailableCommunicationHref(meetingId);
        return "Notes are published, but the notes-available notice hasn't been scheduled yet. <a href=\""
                + escapeHtml(link) + "\">Send Notes Available communication</a>";
    }

    /**
     * Explains a disabled meeting control in place, so a greyed-out button never
     * leaves the user guessing why. Enabled buttons stay unannotated to keep the
     * controls panel uncluttered.
     */
    private static void renderDisabledReason(PrintWriter out, boolean enabled, String reason) {
        if (enabled || reason == null || reason.isBlank()) {
            return;
        }
        out.println("                  <p class=\"aira-meta\">" + escapeHtml(reason) + "</p>");
    }

    private static void redirectWorkspace(HttpServletResponse response, String contextPath, Long meetingId,
            Long selectedItemId, String querySuffix) throws IOException {
        StringBuilder url = new StringBuilder(workspaceUrl(contextPath, meetingId, selectedItemId));
        if (querySuffix != null && !querySuffix.isBlank()) {
            url.append("&").append(querySuffix);
        }
        response.sendRedirect(url.toString());
    }

    /**
     * Finds the next agenda item after {@code afterItemId} in display order,
     * skipping cancelled and postponed items, so "Mark item covered" can advance
     * the meeting's current-item pointer. Returns null when there is no
     * following active item (the covered item was the last one).
     */
    private Long findNextActiveAgendaItemId(Long meetingId, Long afterItemId) {
        List<EsMeetingAgendaItem> items = agendaItemDao.findByMeetingIdOrdered(meetingId);
        boolean foundCurrent = false;
        for (EsMeetingAgendaItem item : items) {
            if (foundCurrent) {
                if (item.getStatus() != EsMeetingAgendaItem.AgendaItemStatus.CANCELLED
                        && item.getStatus() != EsMeetingAgendaItem.AgendaItemStatus.POSTPONED) {
                    return item.getEsMeetingAgendaItemId();
                }
                continue;
            }
            if (afterItemId.equals(item.getEsMeetingAgendaItemId())) {
                foundCurrent = true;
            }
        }
        return null;
    }

    private static String startSessionHelpText(EsMeeting meeting, boolean canStartSession) {
        if (canStartSession) {
            return "Session can now be started.";
        }
        if (meeting == null || meeting.getStatus() == null) {
            return "Meeting status is required before starting.";
        }
        if (meeting.getStatus() == EsMeeting.MeetingStatus.IN_SESSION) {
            return "Meeting is already in session.";
        }
        if (meeting.getStatus() != EsMeeting.MeetingStatus.FINALIZED) {
            return "Start session is only available after finalization.";
        }
        return "Start session opens 15 minutes before the scheduled start time.";
    }

    private static String endMeetingHelpText(EsMeeting meeting, boolean canEndMeeting) {
        if (canEndMeeting) {
            return "Ending the meeting will set close due date to 7 days from completion.";
        }
        if (meeting != null && meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED) {
            return "Meeting has already ended.";
        }
        return "End meeting is only available when the meeting is in session.";
    }

    private static String publishNotesHelpText(EsMeeting meeting, boolean canPublishNotes) {
        if (canPublishNotes) {
            return "Publishing notifies the community that notes are ready for review.";
        }
        if (meeting != null && meeting.getNotesPublishedAt() != null) {
            return "Notes have already been published for review.";
        }
        return "Notes can be published once the meeting is completed.";
    }

    private static String closeMeetingHelpText(EsMeeting meeting, boolean canCloseMeeting) {
        if (canCloseMeeting) {
            return "The meeting's scheduled time has passed. Closing locks notes on the usual 7-day timer.";
        }
        if (meeting != null && meeting.getStatus() == EsMeeting.MeetingStatus.IN_SESSION) {
            return "Use End meeting instead while the meeting is in session.";
        }
        if (meeting != null && (meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED
                || meeting.getStatus() == EsMeeting.MeetingStatus.CLOSED
                || meeting.getStatus() == EsMeeting.MeetingStatus.CANCELLED)) {
            return "This meeting has already ended.";
        }
        return "Close meeting is only available once the meeting's scheduled time has passed"
                + " (its end time, or start time if no end time was set).";
    }

    private Map<Long, User> resolveMeetingUsers(EsMeeting meeting) {
        List<Long> userIds = new ArrayList<>();
        addIfNotNull(userIds, meeting.getDesignatedChairUserId());
        addIfNotNull(userIds, meeting.getCurrentChairUserId());
        addIfNotNull(userIds, meeting.getDesignatedScribeUserId());
        addIfNotNull(userIds, meeting.getCurrentScribeUserId());
        addIfNotNull(userIds, meeting.getCreatedByUserId());
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userDao.findByIds(userIds).stream()
                .filter(user -> user.getUserId() != null)
                .collect(Collectors.toMap(User::getUserId, Function.identity(), (left, right) -> left,
                        LinkedHashMap::new));
    }

    private static String userLabel(User user) {
        if (user == null) {
            return "Unassigned";
        }
        String fullName = trimToNull(user.getFullName());
        if (fullName != null) {
            return fullName;
        }
        return trimToNull(user.getEmail()) != null ? user.getEmail() : "Unassigned";
    }

    private static String roleMeta(Long userId, boolean resolved) {
        if (userId == null) {
            return "Not assigned";
        }
        return resolved ? ("User #" + userId) : "Unknown user";
    }

    private static boolean shouldRenderRoleSummary(RoleSummary role) {
        if (role == null) {
            return false;
        }
        String name = role.name() != null ? role.name().trim() : "";
        return !name.isEmpty() && !"unassigned".equalsIgnoreCase(name);
    }

    /**
     * Chair/Scribe (and, when it differs from the designated one, Current
     * chair/Current scribe) get a real inline reassignment form once
     * {@code assignableUsers} is non-empty - populated by the caller only while
     * the meeting is actually in session and the viewer can control it (see
     * doGet). Every other role row (Created by) keeps the inert placeholder, as
     * before.
     */
    private static String renderRoleAssignControl(String contextPath, WorkspaceView view, RoleSummary role,
            List<User> assignableUsers) {
        MeetingRoleType roleType = switch (role.label()) {
            case "Chair", "Current chair" -> MeetingRoleType.CHAIR;
            case "Scribe", "Current scribe" -> MeetingRoleType.SCRIBE;
            default -> null;
        };
        if (roleType == null || assignableUsers.isEmpty()) {
            return "<button class=\"aira-button aira-button--small\" type=\"button\" disabled>Assign</button>";
        }
        String base = contextPath == null ? "" : contextPath;
        StringBuilder form = new StringBuilder();
        form.append("<form method=\"post\" action=\"").append(escapeHtml(base + WORKSPACE_PATH))
                .append("\" class=\"aira-inline-form\">");
        form.append("<input type=\"hidden\" name=\"meetingId\" value=\"").append(view.meeting().getEsMeetingId())
                .append("\" />");
        if (view.selectedItem() != null && view.selectedItem().agendaItemId() != null) {
            form.append("<input type=\"hidden\" name=\"itemId\" value=\"")
                    .append(view.selectedItem().agendaItemId()).append("\" />");
        }
        form.append("<input type=\"hidden\" name=\"action\" value=\"assignRole\" />");
        form.append("<input type=\"hidden\" name=\"roleType\" value=\"").append(roleType.name()).append("\" />");
        form.append("<select class=\"aira-select\" name=\"userId\" required>");
        form.append("<option value=\"\" disabled selected>Choose a person&#8230;</option>");
        for (User candidate : assignableUsers) {
            form.append("<option value=\"").append(candidate.getUserId()).append("\">")
                    .append(escapeHtml(userLabel(candidate))).append("</option>");
        }
        form.append("</select> ");
        form.append("<button class=\"aira-button aira-button--small\" type=\"submit\">Assign</button>");
        form.append("</form>");
        return form.toString();
    }

    private static String noteSummary(EsTopicNote note) {
        String title = trimToNull(note.getNoteTitle());
        if (title != null) {
            return title;
        }
        return "Open note #" + note.getEsTopicNoteId();
    }

    private static String presenterSummary(List<EsAgendaItemPresenter> presenters) {
        if (presenters == null || presenters.isEmpty()) {
            return null;
        }
        return presenters.stream()
                .filter(p -> p.getStatus() != EsAgendaItemPresenter.PresenterStatus.REMOVED
                        && p.getStatus() != EsAgendaItemPresenter.PresenterStatus.DECLINED)
                .map(EsMeetingWorkspaceServlet::presenterLabel)
                .filter(label -> label != null && !label.isBlank())
                .collect(Collectors.joining(", "));
    }

    private static String presenterLabel(EsAgendaItemPresenter presenter) {
        if (presenter == null) {
            return null;
        }
        String displayName = trimToNull(presenter.getDisplayName());
        if (displayName != null) {
            return displayName;
        }
        if (trimToNull(presenter.getEmail()) != null) {
            return presenter.getEmail();
        }
        if (presenter.getPresenterRole() != null) {
            return presenter.getPresenterRole().name().toLowerCase(Locale.ROOT).replace('_', ' ');
        }
        return null;
    }

    private static String titleCase(String enumName) {
        if (enumName == null || enumName.isBlank()) {
            return "";
        }
        String[] words = enumName.split("_");
        StringBuilder result = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (result.length() > 0) {
                result.append(' ');
            }
            result.append(word.substring(0, 1)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return result.toString();
    }

    static String formatMeetingSchedule(EsMeeting meeting, ZoneId viewerZone) {
        if (meeting == null || meeting.getScheduledStart() == null) {
            return "Schedule not set";
        }
        ZonedDateTime start = MeetingTimeFormatter.toViewerZone(meeting.getScheduledStart(),
                meetingZoneId(meeting), viewerZone);
        if (meeting.getScheduledEnd() != null) {
            ZonedDateTime end = MeetingTimeFormatter.toViewerZone(meeting.getScheduledEnd(),
                    meetingZoneId(meeting), viewerZone);
            return DATE_TIME_FMT.format(start) + " - " + TIME_FMT.format(end) + " " + ZONE_FMT.format(end);
        }
        return DATE_TIME_FMT.format(start) + " " + ZONE_FMT.format(start);
    }

    /** The meeting's own zone, or the InteropHub default when it has none. */
    private static String meetingZoneId(EsMeeting meeting) {
        return ViewerTimeZones.isValid(meeting.getTimezoneId()) ? meeting.getTimezoneId().trim()
                : MeetingTimeFormatter.DEFAULT_TIMEZONE;
    }

    private NotePanelView buildNotePanelView(EsMeeting meeting, EsTopicMeeting topicMeeting,
            AgendaItemView selectedItem,
            User user, String csrfToken, Map<Long, User> noteEditors) {
        if (selectedItem == null || selectedItem.agendaItemId() == null) {
            return null;
        }
        EsTopicNote note = noteDao.findByAgendaItemId(selectedItem.agendaItemId()).orElse(null);
        String effectiveTopicName = trimToNull(selectedItem.topicName()) != null
                ? selectedItem.topicName()
                : topicMeeting != null ? topicMeeting.getMeetingName() : "Topic";

        EsTopicNote authorizationCandidate = note != null ? note
                : buildNoteAuthorizationCandidate(meeting, selectedItem.agendaItemId(), effectiveTopicName);
        boolean userCanEdit = user != null
                && meetingAuthorizationService.canEditTopicNote(user.getUserId(), authorizationCandidate);
        boolean noteMutable = userCanEdit
                && meeting.getStatus() != EsMeeting.MeetingStatus.CLOSED
                && (note == null || note.getStatus() != TopicNoteStatus.FINALIZED);
        Long activeEditorUserId = note != null ? note.getActiveEditorUserId() : null;
        User activeEditor = activeEditorUserId != null
                ? noteEditors.getOrDefault(activeEditorUserId, userDao.findById(activeEditorUserId).orElse(null))
                : null;
        String activeEditorDisplayName = activeEditorUserId == null ? null : userLabel(activeEditor);
        boolean currentUserIsActiveEditor = user != null && activeEditorUserId != null
                && activeEditorUserId.equals(user.getUserId());
        boolean canAssumeEditor = noteMutable && userCanEdit;
        boolean showAssumeAction = canAssumeEditor && !currentUserIsActiveEditor;
        String assumeActionLabel = activeEditorUserId == null ? "Start taking notes" : "Take over notes";
        String assumeActionAriaLabel = activeEditorUserId == null || activeEditorDisplayName == null
                ? assumeActionLabel
                : "Take over notes from " + activeEditorDisplayName;
        String responsibilityMessage;
        if (meeting.getStatus() == EsMeeting.MeetingStatus.CLOSED
                || (note != null && note.getStatus() == TopicNoteStatus.FINALIZED)) {
            if (activeEditorDisplayName != null) {
                responsibilityMessage = "Last editor: " + activeEditorDisplayName;
            } else {
                responsibilityMessage = "Notes are read-only.";
            }
        } else if (activeEditorUserId == null) {
            responsibilityMessage = "No one is currently taking notes for this topic.";
        } else if (currentUserIsActiveEditor) {
            responsibilityMessage = "You are taking notes for this topic as " + userLabel(user) + ".";
        } else {
            responsibilityMessage = activeEditorDisplayName + " is taking notes for this topic.";
        }

        boolean noteEditable = noteMutable && currentUserIsActiveEditor;
        String noteDocumentJson = note != null ? note.getDocumentJson() : null;
        String editorSeedJson = noteDocumentJson != null ? noteDocumentJson
                : topicNoteDocumentSupport.buildEmptyBulletDocument();

        return new NotePanelView(
                effectiveTopicName,
                selectedItem.title(),
                note != null,
                note != null ? note.getEsTopicNoteId() : null,
                note != null ? note.getRevisionNo() : 0L,
                note != null && note.getActiveEditorVersion() != null ? note.getActiveEditorVersion() : 0L,
                note != null ? topicNoteStatusLabel(note.getStatus()) : "Open",
                note != null ? note.getStatus().name() : "OPEN",
                note != null ? noteLastSavedLabel(note) : null,
                note != null ? noteUpdatedAtIso(note.getUpdatedAt()) : null,
                noteDocumentJson,
                editorSeedJson,
                activeEditorUserId,
                activeEditorDisplayName,
                responsibilityMessage,
                assumeActionLabel,
                assumeActionAriaLabel,
                noteEditable,
                canAssumeEditor,
                showAssumeAction,
                user != null ? user.getUserId() : null,
                csrfToken);
    }

    private static String agendaResponsibilityLabel(EsTopicNote openNote, Map<Long, User> noteEditors) {
        if (openNote == null) {
            return "No note-taker";
        }
        if (openNote.getStatus() == TopicNoteStatus.FINALIZED) {
            return "Notes finalized";
        }
        if (openNote.getActiveEditorUserId() == null) {
            return "No note-taker";
        }
        User editor = noteEditors.get(openNote.getActiveEditorUserId());
        String label = userLabel(editor);
        if (label == null || label.isBlank() || "Unassigned".equals(label)) {
            return "User #" + openNote.getActiveEditorUserId() + " is taking notes";
        }
        return label + " is taking notes";
    }

    private EsTopicNote buildNoteAuthorizationCandidate(EsMeeting meeting, Long agendaItemId, String noteTitle) {
        EsTopicNote note = new EsTopicNote();
        note.setEsMeetingId(meeting.getEsMeetingId());
        note.setEsMeetingAgendaItemId(agendaItemId);
        note.setEsTopicId(resolveEffectiveTopicId(meeting, agendaItemId));
        note.setNoteTitle(noteTitle);
        return note;
    }

    private Long resolveEffectiveTopicId(EsMeeting meeting, Long agendaItemId) {
        EsMeetingAgendaItem agendaItem = agendaItemDao.findById(agendaItemId).orElse(null);
        if (agendaItem != null && agendaItem.getEsTopicId() != null) {
            return agendaItem.getEsTopicId();
        }
        return topicMeetingDao.findById(meeting.getEsTopicMeetingId())
                .map(EsTopicMeeting::getEsTopicId)
                .orElse(null);
    }

    private static String noteLastSavedLabel(EsTopicNote note) {
        LocalDateTime updatedAt = note.getUpdatedAt();
        if (updatedAt == null) {
            return null;
        }
        return DATE_TIME_FMT.format(updatedAt.atZone(ZoneOffset.UTC));
    }

    private static String noteUpdatedAtIso(LocalDateTime updatedAt) {
        if (updatedAt == null) {
            return null;
        }
        return updatedAt.atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static void renderTopicNotePanel(PrintWriter out, String contextPath, WorkspaceView view) {
        NotePanelView notePanel = view.notePanel();
        out.println("            <article class=\"aira-panel\">");
        out.println("              <h3 class=\"aira-section-title\">Topic Notes</h3>");
        if (notePanel == null) {
            out.println(
                    "              <div class=\"aira-empty-state\"><p class=\"aira-empty-state__title\">Select an agenda item to view its notes.</p></div>");
            out.println("            </article>");
            return;
        }
        out.println("              <div class=\"aira-stack aira-stack--compact\" data-meeting-note-root>");
        out.println("                <div class=\"aira-cluster aira-cluster--between\">");
        out.println("                  <div class=\"aira-stack aira-stack--compact\">");
        if (notePanel.noteId() != null) {
            out.println("                    <p class=\"aira-meta\">Revision " + notePanel.revision() + "</p>");
        }
        out.println("                  </div>");
        out.println("                </div>");
        out.println("                <p class=\"aira-alert aira-alert--info\" data-note-owner-text>"
                + escapeHtml(notePanel.responsibilityMessage()) + "</p>");
        out.println("                <div class=\"aira-alert aira-alert--info\" data-note-message hidden></div>");
        out.println("                <div class=\"aira-panel aira-prose\" data-note-readonly"
                + (notePanel.noteExists() ? "" : " hidden")
                + "></div>");
        if (!notePanel.noteExists()) {
            out.println(
                    "                <div class=\"aira-empty-state\" data-note-empty-state><p class=\"aira-empty-state__title\">No note has been saved for this agenda item yet.</p></div>");
        } else {
            out.println("                <div class=\"aira-meta\" data-note-empty-state hidden></div>");
        }
        if (notePanel.canAssumeEditor() && notePanel.showAssumeAction()) {
            out.println(
                    "                <button type=\"button\" class=\"aira-button aira-button--secondary\" data-note-assume-editorship"
                            + " aria-label=\""
                            + escapeHtml(notePanel.assumeActionAriaLabel()) + "\">"
                            + escapeHtml(notePanel.assumeActionLabel()) + "</button>");
        }
        out.println(
                "                <div class=\"aira-stack aira-stack--compact\" data-note-edit hidden>");
        out.println("                  <div class=\"aira-panel aira-prose\" data-note-editor></div>");
        out.println("                  <div class=\"aira-cluster aira-cluster--between imw-note-edit-footer\">");
        out.println("                    <div class=\"aira-cluster imw-note-edit-actions\">");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--primary\" data-note-save>Save now</button>");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--secondary\" data-note-cancel>Done</button>");
        out.println("                    </div>");
        out.println("                    <div class=\"aira-stack aira-stack--compact imw-note-edit-status\">");
        if (notePanel.lastSavedLabel() != null) {
            out.println(
                    "                      <p class=\"aira-meta\">Last saved " + escapeHtml(notePanel.lastSavedLabel())
                            + "</p>");
        }
        out.println(
                "                      <span class=\"aira-badge aira-badge--warning\" data-note-dirty hidden>Unsaved changes</span>");
        out.println("                      <p class=\"aira-meta\" data-note-save-state>Saved</p>");
        out.println("                    </div>");
        out.println("                  </div>");
        out.println("                </div>");
        out.println(
                "                <section class=\"aira-panel aira-stack aira-stack--compact\" data-note-outcomes-root>");
        out.println("                  <div class=\"aira-cluster aira-cluster--between\">");
        out.println("                    <h4 class=\"aira-section-title\">Recorded Outcomes</h4>");
        out.println(
                "                    <button type=\"button\" class=\"aira-button aira-button--secondary\" data-outcome-add hidden>Add outcome from selected bullet</button>");
        out.println("                  </div>");
        out.println("                  <div class=\"aira-stack aira-stack--compact\" data-outcome-list></div>");
        out.println("                </section>");
        renderOutcomeDialogs(out);
        out.println("                <script type=\"application/json\" data-note-config>"
                + escapeScriptData(noteConfigJson(contextPath, view, notePanel))
                + "</script>");
        out.println("              </div>");
        out.println("            </article>");
    }

    /**
     * Renders the "add/edit recorded outcome" dialog and the "remove recorded
     * outcome" confirmation dialog. meeting-workspace-notes.js drives both
     * entirely by the data-outcome-* attributes below (see openOutcomeDialog,
     * submitOutcomeDialog, and queueRemoveOutcome) — without this markup the
     * "Add outcome from selected bullet" button silently no-ops because the JS
     * finds no dialog element to open.
     */
    private static void renderOutcomeDialogs(PrintWriter out) {
        out.println("                <dialog data-outcome-dialog class=\"aira-dialog aira-no-print\""
                + " aria-labelledby=\"imw-outcome-dialog-title\">");
        out.println("                  <form data-outcome-form method=\"dialog\" class=\"aira-stack aira-stack--compact\">");
        out.println("                    <div class=\"aira-cluster aira-cluster--between\">");
        out.println(
                "                      <h3 class=\"aira-section-title\" id=\"imw-outcome-dialog-title\" data-outcome-dialog-title>Add Recorded Outcome</h3>");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--tertiary aira-button--small\" data-outcome-dialog-close aria-label=\"Close\">&times;</button>");
        out.println("                    </div>");
        out.println(
                "                    <div class=\"aira-error-summary\" data-outcome-error-summary hidden></div>");
        out.println("                    <div class=\"aira-stack aira-stack--compact\">");
        out.println("                      <span class=\"aira-label\">Outcome type</span>");
        out.println("                      <input type=\"hidden\" data-outcome-type required>");
        out.println(
                "                      <div class=\"aira-cluster\" data-outcome-type-options role=\"group\" aria-label=\"Outcome type\">");
        for (RecordedOutcomeType type : RecordedOutcomeType.values()) {
            out.println(
                    "                        <button type=\"button\" class=\"aira-button aira-button--tertiary aira-button--small imw-outcome-type-option\""
                            + " data-outcome-type-option=\"" + type.name() + "\""
                            + " onclick=\"imwSetOutcomeType(this,'" + type.name() + "')\">"
                            + escapeHtml(titleCase(type.name())) + "</button>");
        }
        out.println("                      </div>");
        out.println(
                "                      <span class=\"aira-field-error\" data-outcome-field-error=\"outcomeType\" hidden></span>");
        out.println("                    </div>");
        out.println("                    <label class=\"aira-stack aira-stack--compact\">");
        out.println("                      <span class=\"aira-label\">Short title (optional)</span>");
        out.println("                      <input class=\"aira-input\" type=\"text\" data-outcome-short-title maxlength=\"200\">");
        out.println(
                "                      <span class=\"aira-field-error\" data-outcome-field-error=\"shortTitle\" hidden></span>");
        out.println("                    </label>");
        out.println("                    <label class=\"aira-stack aira-stack--compact\">");
        out.println("                      <span class=\"aira-label\">Outcome</span>");
        out.println("                      <textarea class=\"aira-textarea\" data-outcome-text rows=\"4\"></textarea>");
        out.println(
                "                      <span class=\"aira-field-error\" data-outcome-field-error=\"outcomeText\" hidden></span>");
        out.println("                    </label>");
        out.println("                    <div class=\"aira-cluster aira-cluster--between\">");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--danger\" data-outcome-remove hidden>Remove Outcome</button>");
        out.println("                      <div class=\"aira-cluster\">");
        out.println(
                "                        <button type=\"button\" class=\"aira-button aira-button--secondary\" data-outcome-dialog-cancel>Cancel</button>");
        out.println(
                "                        <button type=\"submit\" class=\"aira-button aira-button--primary\" data-outcome-dialog-save>Save Recorded Outcome</button>");
        out.println("                      </div>");
        out.println("                    </div>");
        out.println("                    <p class=\"aira-meta\" data-outcome-dialog-status hidden></p>");
        out.println("                  </form>");
        out.println("                </dialog>");

        out.println("                <dialog data-remove-outcome-dialog class=\"aira-dialog aira-no-print\""
                + " aria-labelledby=\"imw-remove-outcome-title\">");
        out.println("                  <div class=\"aira-stack aira-stack--compact\">");
        out.println(
                "                    <h3 class=\"aira-section-title\" id=\"imw-remove-outcome-title\">Remove Recorded Outcome</h3>");
        out.println("                    <p data-remove-outcome-message></p>");
        out.println("                    <div class=\"aira-cluster aira-cluster--end\">");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--secondary\" data-remove-outcome-cancel>Cancel</button>");
        out.println(
                "                      <button type=\"button\" class=\"aira-button aira-button--danger\" data-remove-outcome-confirm>Remove Outcome</button>");
        out.println("                    </div>");
        out.println("                  </div>");
        out.println("                </dialog>");

        // Drives the outcome-type button group above: click sets the hidden
        // data-outcome-type input that meeting-workspace-notes.js reads at save
        // time, and a MutationObserver keeps the buttons' active state in sync
        // when the bundle opens the dialog in edit mode (it sets the input's
        // value directly, before calling showModal()).
        out.println("                <script>");
        out.println("                  function imwSyncOutcomeTypeButtons(dialog) {");
        out.println("                    var input = dialog.querySelector('[data-outcome-type]');");
        out.println("                    var value = input ? input.value : '';");
        out.println(
                "                    dialog.querySelectorAll('.imw-outcome-type-option').forEach(function(btn) {");
        out.println(
                "                      btn.classList.toggle('imw-outcome-type-option-active', btn.getAttribute('data-outcome-type-option') === value);");
        out.println("                    });");
        out.println("                  }");
        out.println("                  function imwSetOutcomeType(button, value) {");
        out.println("                    var dialog = button.closest('dialog');");
        out.println("                    if (!dialog) return;");
        out.println("                    var input = dialog.querySelector('[data-outcome-type]');");
        out.println("                    if (input) {");
        out.println("                      input.value = value;");
        out.println("                      input.removeAttribute('aria-invalid');");
        out.println("                    }");
        out.println("                    imwSyncOutcomeTypeButtons(dialog);");
        out.println(
                "                    var errorEl = dialog.querySelector('[data-outcome-field-error=\"outcomeType\"]');");
        out.println("                    if (errorEl) { errorEl.hidden = true; errorEl.textContent = ''; }");
        out.println("                  }");
        out.println("                  document.querySelectorAll('[data-outcome-dialog]').forEach(function(dialog) {");
        out.println("                    new MutationObserver(function() {");
        out.println("                      if (dialog.open) imwSyncOutcomeTypeButtons(dialog);");
        out.println("                    }).observe(dialog, { attributes: true, attributeFilter: ['open'] });");
        out.println("                  });");
        out.println("                </script>");
    }

    private static String noteConfigJson(String contextPath, WorkspaceView view, NotePanelView notePanel) {
        JSONObject json = new JSONObject();
        json.put("meetingId", view.meeting().getEsMeetingId());
        json.put("agendaItemId", view.selectedItem().agendaItemId());
        json.put("noteId", notePanel.noteId() == null ? JSONObject.NULL : notePanel.noteId());
        json.put("revision", notePanel.revision());
        json.put("editorVersion", notePanel.editorVersion());
        json.put("canEdit", notePanel.canEdit());
        json.put("canAssumeEditor", notePanel.canAssumeEditor());
        json.put("showAssumeAction", notePanel.showAssumeAction());
        json.put("currentUserId", notePanel.currentUserId() == null ? JSONObject.NULL : notePanel.currentUserId());
        json.put("activeEditorUserId",
                notePanel.activeEditorUserId() == null ? JSONObject.NULL : notePanel.activeEditorUserId());
        json.put("activeEditorDisplayName",
                notePanel.activeEditorDisplayName() == null ? JSONObject.NULL : notePanel.activeEditorDisplayName());
        json.put("responsibilityMessage",
                notePanel.responsibilityMessage() == null ? JSONObject.NULL : notePanel.responsibilityMessage());
        json.put("saveUrl", (contextPath == null ? "" : contextPath) + "/es/meeting-topic-note?meetingId="
                + view.meeting().getEsMeetingId() + "&agendaItemId=" + view.selectedItem().agendaItemId());
        json.put("startEditingUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=startEditing&meetingId=" + view.meeting().getEsMeetingId()
                + "&agendaItemId=" + view.selectedItem().agendaItemId());
        json.put("takeOverUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=takeOver");
        json.put("editorStateUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=editorState");
        json.put("contentUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=content");
        json.put("outcomesUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=outcomes");
        json.put("createOutcomeUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=createOutcome");
        json.put("updateOutcomeUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=updateOutcome");
        json.put("removeOutcomeUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note?action=removeOutcome");
        json.put("streamUrl", (contextPath == null ? "" : contextPath)
                + "/es/meeting-topic-note-stream");
        json.put("pollIntervalMs", 5000);
        json.put("autosaveDebounceMs", 1500);
        json.put("autosaveMaxIntervalMs", 10000);
        json.put("csrfToken", notePanel.csrfToken());
        json.put("noteStatus", notePanel.statusCode());
        json.put("meetingStatus",
                view.meeting().getStatus() == null ? JSONObject.NULL : view.meeting().getStatus().name());
        json.put("initialDocument", notePanel.editorDocumentJson() == null ? JSONObject.NULL
                : new JSONObject(notePanel.editorDocumentJson()));
        json.put("readOnlyDocument", notePanel.readOnlyDocumentJson() == null ? JSONObject.NULL
                : new JSONObject(notePanel.readOnlyDocumentJson()));
        json.put("lastSavedAt", notePanel.lastSavedIso() == null ? JSONObject.NULL : notePanel.lastSavedIso());
        json.put("canManageOutcomes", notePanel.canEdit());
        json.put("outcomeTypes", recordedOutcomeTypesJson());
        return json.toString();
    }

    private static org.json.JSONArray recordedOutcomeTypesJson() {
        org.json.JSONArray values = new org.json.JSONArray();
        for (RecordedOutcomeType type : RecordedOutcomeType.values()) {
            values.put(type.name());
        }
        return values;
    }

    private static String escapeScriptData(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("<", "\\u003c");
    }

    private static Map<Long, AgendaTimeRange> computeAgendaTimes(List<EsMeetingAgendaItem> agendaItems,
            EsMeeting meeting, ZoneId viewerZone) {
        if (agendaItems == null || agendaItems.isEmpty() || meeting == null || meeting.getScheduledStart() == null) {
            return Map.of();
        }
        Map<Long, AgendaTimeRange> times = new LinkedHashMap<>();
        ZonedDateTime cursor = MeetingTimeFormatter.toViewerZone(meeting.getScheduledStart(),
                meetingZoneId(meeting), viewerZone);
        for (EsMeetingAgendaItem item : agendaItems) {
            if (item == null || item.getEsMeetingAgendaItemId() == null) {
                continue;
            }
            ZonedDateTime start = cursor;
            int durationMinutes = item.getTimeMinutes() != null ? Math.max(0, item.getTimeMinutes()) : 0;
            ZonedDateTime end = start.plusMinutes(durationMinutes);
            times.put(item.getEsMeetingAgendaItemId(), new AgendaTimeRange(
                    TIME_FMT.format(start),
                    TIME_FMT.format(end),
                    TIME_FMT.format(start) + " - " + TIME_FMT.format(end)));
            cursor = end;
        }
        return times;
    }

    private static String formatAgendaDetailsHtml(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return escapeHtml(value).replace("\r\n", "\n").replace("\r", "\n").replace("\n", "<br>");
    }

    private static int agendaOrder(EsMeetingAgendaItem item) {
        return item != null && item.getDisplayOrder() != null ? item.getDisplayOrder() : Integer.MAX_VALUE;
    }

    private static int viewOrder(AgendaItemView view) {
        return view != null && view.displayOrder() != null ? view.displayOrder() : Integer.MAX_VALUE;
    }

    private static MeetingRoleType parseMeetingRoleType(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return MeetingRoleType.valueOf(trimmed);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Long parseId(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static void addIfNotNull(List<Long> values, Long candidate) {
        if (candidate != null) {
            values.add(candidate);
        }
    }

    private static String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public record WorkspaceView(EsMeeting meeting, EsTopicMeeting topicMeeting, String seriesName,
            String seriesDescription, String scheduleText, String meetingStatusLabel, String meetingStatusClass,
            List<RoleSummary> roleSummaries, List<AgendaItemView> agendaItems, AgendaItemView selectedItem,
            int attendeeCount, int openNoteCount, String createdByName,
            boolean canStartSession, boolean canEndMeeting, boolean canPublishNotes, boolean canCloseMeeting,
            String startSessionHelpText, String endMeetingHelpText, String publishNotesHelpText,
            String closeMeetingHelpText,
            String feedbackMessage, String errorMessage, String suggestBanner, NotePanelView notePanel) {
    }

    public record RoleSummary(String label, String name, String meta) {
    }

    private record AgendaTimeRange(String startTimeLabel, String endTimeLabel, String timeRangeLabel) {
    }

    public record AgendaItemView(Long agendaItemId, Integer displayOrder, String title, String topicName,
            String statusLabel, String statusClass, String presenterSummary, Integer timeMinutes,
            String agendaMarkdown, boolean selected, String noteSummary, String noteStatusLabel,
            String noteResponsibilityLabel,
            String startTimeLabel, String endTimeLabel, String timeRangeLabel) {
    }

    public record NotePanelView(String topicName, String agendaItemTitle, boolean noteExists, Long noteId,
            Long revision, Long editorVersion, String statusLabel, String statusCode,
            String lastSavedLabel, String lastSavedIso, String readOnlyDocumentJson, String editorDocumentJson,
            Long activeEditorUserId, String activeEditorDisplayName, String responsibilityMessage,
            String assumeActionLabel, String assumeActionAriaLabel,
            boolean canEdit, boolean canAssumeEditor, boolean showAssumeAction,
            Long currentUserId, String csrfToken) {
    }
}