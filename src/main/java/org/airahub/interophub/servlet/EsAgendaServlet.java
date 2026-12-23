package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.airahub.interophub.service.CalendarManagementRules;
import org.airahub.interophub.service.CalendarManagementService;
import org.airahub.interophub.service.MeetingInviteRules;
import org.airahub.interophub.service.MeetingInviteService;
import org.airahub.interophub.service.MeetingTimeFormatter;
import org.airahub.interophub.service.ViewerTimeZones;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.immregistries.aira.web.AiraPage;
import org.airahub.interophub.dao.EsAgendaItemPresenterDao;
import org.airahub.interophub.dao.EsCampaignDao;
import org.airahub.interophub.dao.EsMeetingAgendaItemDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicCurationDao;
import org.airahub.interophub.dao.EsMeetingAttendanceDao;
import org.airahub.interophub.dao.EsMeetingRsvpDao;
import org.airahub.interophub.dao.EsRecordedOutcomeDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingMemberDao;
import org.airahub.interophub.dao.EsTopicNoteDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsCampaign;
import org.airahub.interophub.model.EsMeetingAttendance;
import org.airahub.interophub.model.EsMeetingRsvp;
import org.airahub.interophub.model.MeetingRsvpResponse;
import org.airahub.interophub.model.EsAgendaItemPresenter;
import org.airahub.interophub.model.CalendarManagement;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeeting.MeetingStatus;
import org.airahub.interophub.model.EsMeetingAgendaItem;
import org.airahub.interophub.model.EsMeetingAgendaItem.AgendaItemStatus;
import org.airahub.interophub.model.EsRecordedOutcome;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicCuration;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingMember;
import org.airahub.interophub.model.EsTopicNote;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.HubSettingDao;
import org.airahub.interophub.model.HubSetting;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.EmailService;
import org.airahub.interophub.service.EmailTemplates;
import org.airahub.interophub.service.EsMeetingViewHistoryService;
import org.airahub.interophub.model.EsMeetingCommunication;
import org.airahub.interophub.service.MeetingActionQueueService;
import org.airahub.interophub.service.MeetingAuthorizationService;
import org.airahub.interophub.service.MeetingCommunicationService;
import org.airahub.interophub.service.TopicNoteDocumentSupport;
import org.airahub.interophub.service.TopicSpaceAccessService;
import org.json.JSONArray;
import org.json.JSONObject;

public class EsAgendaServlet extends HttpServlet {

    private static final Logger LOGGER = Logger.getLogger(EsAgendaServlet.class.getName());

    // Ids of the parts of the page a save goes back to; agenda items use agendaItemAnchor.
    private static final String ANCHOR_SUGGESTION = "agenda-suggestion";
    private static final String ANCHOR_INVITATIONS = "agenda-invitations";
    private static final String ANCHOR_TITLE = "agenda-title";
    private static final String ANCHOR_DETAILS = "agenda-details";
    private static final String ANCHOR_INFORMATION = "agenda-information";
    private static final String ANCHOR_RSVP = "agenda-rsvp";
    private static final String ANCHOR_AGENDA = "agenda-items";
    private static final String ANCHOR_ADD_ITEM = "agenda-add-item";

    private static final DateTimeFormatter DATE_PARSE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter TIME_PARSE_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DISPLAY_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DISPLAY_TIME_FMT = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DISPLAY_ZONE_FMT = DateTimeFormatter.ofPattern("zzz", Locale.ENGLISH);
    private static final DateTimeFormatter INPUT_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter INPUT_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final int RECENTLY_VIEWED_LIMIT = 8;

    private final AuthFlowService authFlowService;
    private final EsMeetingDao meetingDao;
    private final EsMeetingAgendaItemDao agendaItemDao;
    private final EsTopicDao topicDao;
    private final EsTopicCurationDao topicCurationDao;
    private final EsAgendaItemPresenterDao presenterDao;
    private final EsSubscriptionDao subscriptionDao;
    private final EsTopicMeetingDao topicMeetingDao;
    private final EsTopicMeetingMemberDao topicMeetingMemberDao;
    private final EsCampaignDao campaignDao;
    private final EsTopicSpaceDao topicSpaceDao;
    private final UserDao userDao;
    private final EmailService emailService;
    private final HubSettingDao hubSettingDao;
    private final MeetingCommunicationService meetingCommunicationService;
    private final MeetingAuthorizationService meetingAuthorizationService;
    private final EsMeetingAttendanceDao attendanceDao;
    private final EsMeetingRsvpDao rsvpDao;
    private final TopicSpaceAccessService topicSpaceAccessService;
    private final EsMeetingViewHistoryService meetingViewHistoryService;
    private final EsTopicNoteDao topicNoteDao;
    private final EsRecordedOutcomeDao recordedOutcomeDao;
    private final TopicNoteDocumentSupport topicNoteDocumentSupport;

    public EsAgendaServlet() {
        this.authFlowService = new AuthFlowService();
        this.meetingDao = new EsMeetingDao();
        this.agendaItemDao = new EsMeetingAgendaItemDao();
        this.topicDao = new EsTopicDao();
        this.topicCurationDao = new EsTopicCurationDao();
        this.presenterDao = new EsAgendaItemPresenterDao();
        this.subscriptionDao = new EsSubscriptionDao();
        this.topicMeetingDao = new EsTopicMeetingDao();
        this.topicMeetingMemberDao = new EsTopicMeetingMemberDao();
        this.campaignDao = new EsCampaignDao();
        this.topicSpaceDao = new EsTopicSpaceDao();
        this.userDao = new UserDao();
        this.emailService = new EmailService();
        this.hubSettingDao = new HubSettingDao();
        this.meetingCommunicationService = new MeetingCommunicationService();
        this.meetingAuthorizationService = new MeetingAuthorizationService();
        this.attendanceDao = new EsMeetingAttendanceDao();
        this.rsvpDao = new EsMeetingRsvpDao();
        this.topicSpaceAccessService = new TopicSpaceAccessService();
        this.meetingViewHistoryService = new EsMeetingViewHistoryService();
        this.topicNoteDao = new EsTopicNoteDao();
        this.recordedOutcomeDao = new EsRecordedOutcomeDao();
        this.topicNoteDocumentSupport = new TopicNoteDocumentSupport();
    }

    // =========================================================================
    // GET
    // =========================================================================

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> userOpt = authFlowService.findAuthenticatedUser(request);
        User user = userOpt.orElse(null);
        String contextPath = request.getContextPath();

        // If the link contains a loginHint, redirect unauthenticated visitors to the
        // login page with the email pre-filled. The return URL was already saved by
        // findAuthenticatedUser so the user lands back here after signing in.
        String loginHint = trimToNull(request.getParameter("loginHint"));
        if (loginHint != null && user == null) {
            response.sendRedirect(contextPath + "/home?email="
                    + URLEncoder.encode(loginHint, StandardCharsets.UTF_8));
            return;
        }
        // If already logged in under a different email, surface a warning.
        String loginHintMismatch = null;
        if (loginHint != null && user != null
                && !loginHint.trim().equalsIgnoreCase(user.getEmailNormalized())) {
            loginHintMismatch = loginHint.trim();
        }

        Long meetingId = parseId(trimToNull(request.getParameter("meetingId")));
        if (meetingId == null) {
            renderError(request, response, contextPath, "Missing or invalid meetingId parameter.");
            return;
        }

        EsMeeting meeting = meetingDao.findById(meetingId).orElse(null);
        if (meeting == null) {
            renderError(request, response, contextPath, "Meeting not found.");
            return;
        }
        if (!topicSpaceAccessService.canViewMeeting(user, meeting)) {
            renderError(request, response, contextPath, "Meeting not found.");
            return;
        }

        if (user != null) {
            meetingViewHistoryService.recordAuthenticatedMeetingView(user.getUserId(), meetingId);
        }

        List<EsMeetingAgendaItem> items = agendaItemDao.findByMeetingIdOrdered(meetingId);
        boolean isEditor = user != null && isEditor(user, meeting, items);
        boolean isAdmin = user != null && authFlowService.isAdminUser(user);

        // Seed default agenda items when empty and meeting is editable
        if (items.isEmpty() && meeting.getStatus() != MeetingStatus.COMPLETED
                && meeting.getStatus() != MeetingStatus.CANCELLED) {
            createDefaultAgendaItems(meeting);
            items = agendaItemDao.findByMeetingIdOrdered(meetingId);
        }

        boolean editOverride = "true".equals(request.getParameter("edit"));
        boolean canEdit = canEdit(user, meeting, editOverride, isEditor);

        if ("state".equals(trimToNull(request.getParameter("action")))) {
            renderLiveStateJson(response, request.getContextPath(), meeting, items, isEditor);
            return;
        }

        // Load presenters keyed by agendaItemId
        Map<Long, List<EsAgendaItemPresenter>> presentersByItem = new LinkedHashMap<>();
        Map<Long, User> presenterUsers = new LinkedHashMap<>();
        for (EsMeetingAgendaItem item : items) {
            List<EsAgendaItemPresenter> ps = presenterDao.findByAgendaItemId(item.getEsMeetingAgendaItemId());
            presentersByItem.put(item.getEsMeetingAgendaItemId(), ps);
            for (EsAgendaItemPresenter p : ps) {
                if (p.getUserId() != null && !presenterUsers.containsKey(p.getUserId())) {
                    userDao.findById(p.getUserId()).ifPresent(u -> presenterUsers.put(u.getUserId(), u));
                }
            }
        }

        // Previous/next meeting for header navigation
        EsMeeting previousMeeting = findPreviousMeeting(meeting);
        EsMeeting nextMeeting = findNextMeeting(meeting);

        String savedMsg = request.getParameter("saved") != null ? "Changes saved." : null;
        String errorMsg = trimToNull(request.getParameter("err"));
        // Communication prompts are only for people who can actually send them. A
        // just-requested suggestion (e.g. CANCELLED, right after cancelling) wins;
        // otherwise keep prompting for an agenda notice that's still owed, so it
        // doesn't vanish after the one redirect that follows the status change.
        String suggestBanner = null;
        if (user != null && meetingAuthorizationService.canManageMeetingCommunications(user.getUserId(), meeting)) {
            String suggestType = trimToNull(request.getParameter("suggest"));
            if (suggestType == null) {
                EsMeetingCommunication.CommunicationType owed = MeetingActionQueueService.pendingAgendaNoticeType(
                        meeting, meetingCommunicationService.findByMeetingId(meeting.getEsMeetingId()),
                        java.time.Instant.now());
                suggestType = owed == null ? null : owed.name();
            }
            suggestBanner = buildSuggestBanner(contextPath, meeting.getEsMeetingId(), suggestType);
        }

        // Viewer's email for the Attendance section's "already registered" check.
        // For anonymous visitors this is set by EsMeetingAttendanceServlet
        // immediately after check-in, and is cleared here so it only applies to
        // the page load right after check-in, not stale on back-navigation.
        String attendanceViewerEmail;
        if (user != null) {
            attendanceViewerEmail = user.getEmailNormalized();
        } else {
            jakarta.servlet.http.HttpSession sess = request.getSession(false);
            attendanceViewerEmail = sess != null
                    ? (String) sess.getAttribute("interophub.lastAttendedEmail")
                    : null;
            if (sess != null) {
                sess.removeAttribute("interophub.lastAttendedEmail");
            }
        }

        // Agenda topics used for in-agenda engagement metrics (exclude postponed).
        List<Long> agendaTopicIds = items.stream()
                .filter(i -> i.getEsTopicId() != null && i.getStatus() != AgendaItemStatus.CANCELLED
                        && i.getStatus() != AgendaItemStatus.POSTPONED)
                .map(EsMeetingAgendaItem::getEsTopicId)
                .distinct()
                .collect(Collectors.toList());

        // Subscriptions for the signed-in viewer, used only to flag "Following" in
        // the in-agenda engagement line.
        Map<Long, EsSubscription> subsByTopicId = new java.util.LinkedHashMap<>();
        if (user != null && user.getUserId() != null && !agendaTopicIds.isEmpty()) {
            for (EsSubscription sub : subscriptionDao.findByUserId(user.getUserId())) {
                if (sub.getEsTopicId() != null && agendaTopicIds.contains(sub.getEsTopicId())) {
                    subsByTopicId.merge(sub.getEsTopicId(), sub, EsAgendaServlet::preferHigherRankSub);
                }
            }
        }

        // --- ATTENDANCE window check and data load ---
        ZoneId attendanceCheckZone = safeZoneId(meeting.getTimezoneId(), "America/New_York");
        boolean isWithinAttendanceWindow = meeting.getScheduledStart() != null
                && ZonedDateTime.now(attendanceCheckZone)
                        .isAfter(ZonedDateTime.of(meeting.getScheduledStart(), attendanceCheckZone).minusMinutes(15));
        List<EsMeetingAttendance> meetingAttendees = isWithinAttendanceWindow
                ? attendanceDao.findByEsMeetingId(meetingId)
                : List.of();

        // --- Topic engagement metadata (only within attendance window) ---
        Map<Long, TopicEngagementSummary> engagementByTopicId = Map.of();
        if (isWithinAttendanceWindow && !agendaTopicIds.isEmpty()) {
            Map<Long, Long> followerCountByTopicId = subscriptionDao.countActiveByTopicIds(agendaTopicIds);
            List<String> attendeeEmails = meetingAttendees.stream()
                    .map(EsMeetingAttendance::getEmailNormalized)
                    .distinct()
                    .collect(Collectors.toList());
            Map<Long, Long> attendeeFollowerCountByTopicId = new LinkedHashMap<>();
            if (!attendeeEmails.isEmpty()) {
                List<EsSubscription> attendeeSubs = subscriptionDao
                        .findActiveByEmailsNormalizedAndTopicIds(attendeeEmails, agendaTopicIds);
                Map<Long, Set<String>> emailsByTopic = new LinkedHashMap<>();
                for (EsSubscription s : attendeeSubs) {
                    emailsByTopic.computeIfAbsent(s.getEsTopicId(), k -> new HashSet<>())
                            .add(s.getEmailNormalized());
                }
                for (Long tid : agendaTopicIds) {
                    attendeeFollowerCountByTopicId.put(tid,
                            (long) emailsByTopic.getOrDefault(tid, Set.of()).size());
                }
            }
            Map<Long, TopicEngagementSummary> eng = new LinkedHashMap<>();
            for (Long tid : agendaTopicIds) {
                boolean viewerFollows = subsByTopicId.containsKey(tid)
                        && subsByTopicId.get(tid).getStatus() != EsSubscription.SubscriptionStatus.UNSUBSCRIBED;
                eng.put(tid, new TopicEngagementSummary(
                        followerCountByTopicId.getOrDefault(tid, 0L),
                        attendeeFollowerCountByTopicId.getOrDefault(tid, 0L),
                        viewerFollows));
            }
            engagementByTopicId = eng;
        }

        // RSVP: before the meeting only (DRAFT/PROPOSED/FINALIZED) - once it has
        // started, self sign-in is the relevant action, not stated intent.
        boolean rsvpOpen = meeting.getStatus() == MeetingStatus.DRAFT
                || meeting.getStatus() == MeetingStatus.PROPOSED
                || meeting.getStatus() == MeetingStatus.FINALIZED;
        MeetingRsvpResponse currentRsvp = (rsvpOpen && user != null)
                ? rsvpDao.findByMeetingIdAndUserId(meetingId, user.getUserId())
                        .map(EsMeetingRsvp::getResponse).orElse(null)
                : null;

        renderPage(request, response, contextPath, user, meeting, items, presentersByItem, presenterUsers,
                isEditor, isAdmin, canEdit, editOverride, previousMeeting, nextMeeting, savedMsg, errorMsg,
                loginHintMismatch, suggestBanner, attendanceViewerEmail,
                isWithinAttendanceWindow, meetingAttendees, engagementByTopicId, rsvpOpen, currentRsvp);
    }

    // =========================================================================
    // POST
    // =========================================================================

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");

        boolean wantsJson = wantsJson(request);
        if (wantsJson && authFlowService.findAuthenticatedUser(request).isEmpty()) {
            writeJsonError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Your change was not saved because you are signed out. Reload the page to sign in again.");
            return;
        }
        Optional<User> userOpt = requireLogin(request, response);
        if (userOpt.isEmpty()) {
            return;
        }
        User user = userOpt.get();
        String contextPath = request.getContextPath();

        Long meetingId = parseId(trimToNull(request.getParameter("meetingId")));
        if (meetingId == null) {
            response.sendRedirect(contextPath + "/es/agenda");
            return;
        }

        EsMeeting meeting = meetingDao.findById(meetingId).orElse(null);
        if (meeting == null) {
            response.sendRedirect(contextPath + "/es/agenda");
            return;
        }
        if (!topicSpaceAccessService.canViewMeeting(user, meeting)) {
            response.sendRedirect(contextPath + "/es/agenda");
            return;
        }

        List<EsMeetingAgendaItem> items = agendaItemDao.findByMeetingIdOrdered(meetingId);
        boolean isEditor = isEditor(user, meeting, items);
        boolean editOverride = "true".equals(request.getParameter("edit"));
        boolean canEdit = canEdit(user, meeting, editOverride, isEditor);

        String action = trimToNull(request.getParameter("action"));
        if (action == null) {
            redirectBack(response, contextPath, meetingId, editOverride);
            return;
        }

        // Viewer timezone update does not require edit permission
        if ("updateViewerTimezone".equals(action)) {
            handleUpdateViewerTimezone(request, response, contextPath, user, meetingId, editOverride);
            return;
        }

        // Presenter response actions (invitee responding to their own invitation)
        if ("presenterAccept".equals(action)) {
            handlePresenterAccept(request, response, contextPath, meeting, user, editOverride);
            return;
        }
        if ("presenterDecline".equals(action)) {
            handlePresenterDecline(request, response, contextPath, meeting, user, editOverride);
            return;
        }

        // RSVP (any authenticated viewer responding for themselves, not an editor action)
        if ("updateRsvp".equals(action)) {
            handleUpdateRsvp(request, response, contextPath, meeting, user, editOverride);
            return;
        }

        // Email me the calendar invites (any signed-in viewer, for themselves)
        if ("inviteRequest".equals(action)) {
            MeetingInviteService invites = new MeetingInviteService();
            try {
                if ("on".equals(request.getParameter("invites"))) {
                    invites.requestInvites(meeting.getEsTopicMeetingId(), user);
                } else {
                    invites.withdraw(meeting.getEsTopicMeetingId(), user);
                }
            } catch (IllegalArgumentException ex) {
                redirectBackWithError(response, contextPath, meetingId, editOverride, ex.getMessage(),
                        ANCHOR_DETAILS);
                return;
            }
            redirectBack(response, contextPath, meetingId, editOverride, ANCHOR_DETAILS);
            return;
        }

        // Calendar management is a setting of a meeting that hasn't happened yet,
        // not an agenda edit, so editors can change it on a finalized meeting too.
        if ("updateCalendarManagement".equals(action)) {
            if (!isEditor) {
                redirectBackWithError(response, contextPath, meetingId, editOverride,
                        "You do not have permission to edit this meeting.");
                return;
            }
            handleUpdateCalendarManagement(request, response, contextPath, meeting, editOverride);
            return;
        }

        // Meeting status transitions only require editor role, not full canEdit
        // (allows transitioning out of COMPLETED or FINALIZED without edit override)
        if ("updateMeetingStatus".equals(action)) {
            if (!isEditor) {
                redirectBackWithError(response, contextPath, meetingId, editOverride,
                        "You do not have permission to edit this agenda.");
                return;
            }
            handleUpdateMeetingStatus(request, response, contextPath, meeting, items, user, editOverride);
            return;
        }

        // All other actions require edit permission
        if (!canEdit) {
            if (wantsJson) {
                writeJsonError(response, HttpServletResponse.SC_FORBIDDEN,
                        "Your change was not saved. This agenda can't be edited right now; reload the page to see"
                                + " its current status.");
                return;
            }
            redirectBackWithError(response, contextPath, meetingId, editOverride,
                    "You do not have permission to edit this agenda.");
            return;
        }

        switch (action) {
            case "updateMeetingName":
                handleUpdateMeetingName(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingDate":
                handleUpdateMeetingDate(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingTime":
                handleUpdateMeetingTime(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingTimezone":
                handleUpdateMeetingTimezone(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingTimeAndTimezone":
                handleUpdateMeetingTimeAndTimezone(request, response, contextPath, meeting, user, editOverride);
                break;
            case "updateMeetingDescription":
                handleUpdateMeetingDescription(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingOnlineInfo":
                handleUpdateMeetingOnlineInfo(request, response, contextPath, meeting, editOverride);
                break;
            case "updateMeetingRoles":
                handleUpdateMeetingRoles(request, response, contextPath, meeting, editOverride);
                break;
            case "addAgendaItem":
                handleAddAgendaItem(request, response, contextPath, meeting, items, editOverride);
                break;
            case "updateAgendaItem":
                handleUpdateAgendaItem(request, response, contextPath, meeting, editOverride);
                break;
            case "moveItemUp":
                handleMoveItem(request, response, contextPath, meeting, items, editOverride, true);
                break;
            case "moveItemDown":
                handleMoveItem(request, response, contextPath, meeting, items, editOverride, false);
                break;
            case "cancelAgendaItem":
                handleCancelAgendaItem(request, response, contextPath, meeting, editOverride);
                break;
            case "updateItemStatus":
                handleUpdateItemStatus(request, response, contextPath, meeting, user, editOverride, wantsJson);
                break;
            case "addPresenter":
                handleAddPresenter(request, response, contextPath, meeting, user, editOverride);
                break;
            case "acceptPresenter":
                handleAcceptPresenter(request, response, contextPath, meeting, editOverride);
                break;
            case "removePresenter":
                handleRemovePresenter(request, response, contextPath, meeting, editOverride);
                break;
            case "updatePresenterRole":
                handleUpdatePresenterRole(request, response, contextPath, meeting, editOverride);
                break;
            case "copyAgendaItem":
                handleCopyAgendaItem(request, response, contextPath, meeting, items, user, editOverride);
                break;
            default:
                redirectBack(response, contextPath, meetingId, editOverride);
        }
    }

    // =========================================================================
    // Access control
    // =========================================================================

    private Optional<User> requireLogin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> userOpt = authFlowService.findAuthenticatedUser(request);
        if (userOpt.isEmpty()) {
            response.sendRedirect(request.getContextPath() + "/home");
        }
        return userOpt;
    }

    private boolean isEditor(User user, EsMeeting meeting, List<EsMeetingAgendaItem> items) {
        if (authFlowService.isAdminUser(user)) {
            return true;
        }
        // A Topic Space's ADMIN members edit the agendas of their space's meetings
        // (docs/admin-reorganization-plan.md, Phase 4 part 2).
        if (topicSpaceAccessService.canAdministerSpace(user, meeting.getEsTopicSpaceId())) {
            return true;
        }
        // Check if user is an active presenter on any agenda item of this meeting
        Set<Long> itemIds = items.stream()
                .map(EsMeetingAgendaItem::getEsMeetingAgendaItemId)
                .collect(Collectors.toSet());
        if (itemIds.isEmpty()) {
            return false;
        }
        for (Long itemId : itemIds) {
            List<EsAgendaItemPresenter> presenters = presenterDao.findByAgendaItemId(itemId);
            for (EsAgendaItemPresenter p : presenters) {
                if (p.getStatus() == EsAgendaItemPresenter.PresenterStatus.REMOVED
                        || p.getStatus() == EsAgendaItemPresenter.PresenterStatus.DECLINED) {
                    continue;
                }
                if (user.getUserId() != null && user.getUserId().equals(p.getUserId())) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean canEdit(User user, EsMeeting meeting, boolean editOverride, boolean isEditor) {
        if (!isEditor) {
            return false;
        }
        MeetingStatus status = meeting.getStatus();
        if (status == MeetingStatus.COMPLETED || status == MeetingStatus.CANCELLED) {
            return false;
        }
        if (status == MeetingStatus.FINALIZED) {
            return editOverride;
        }
        // DRAFT or PROPOSED
        return true;
    }

    // =========================================================================
    // POST handlers — meeting fields
    // =========================================================================

    private void handleUpdateCalendarManagement(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        CalendarManagement next = CalendarManagement.parse(request.getParameter("calendarManagedBy"));
        try {
            new CalendarManagementService().setMeeting(meeting, next);
        } catch (IllegalArgumentException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride, ex.getMessage(),
                    ANCHOR_DETAILS);
            return;
        }
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
    }

    private void handleUpdateMeetingName(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        String name = trimToNull(request.getParameter("name"));
        if (name == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting name is required.", ANCHOR_TITLE);
            return;
        }
        meeting.setMeetingName(name);
        meetingDao.saveOrUpdate(meeting);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_TITLE);
    }

    private void handleUpdateMeetingDate(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        String dateRaw = trimToNull(request.getParameter("date"));
        if (dateRaw == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride, "Date is required.",
                    ANCHOR_DETAILS);
            return;
        }
        LocalDate newDate;
        try {
            newDate = LocalDate.parse(dateRaw, DATE_PARSE_FMT);
        } catch (DateTimeParseException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid date format.", ANCHOR_DETAILS);
            return;
        }
        LocalTime existingStartTime = meeting.getScheduledStart() != null
                ? meeting.getScheduledStart().toLocalTime()
                : LocalTime.of(11, 0);
        LocalDateTime newStart = newDate.atTime(existingStartTime);
        if (isInPast(newStart, meeting)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting date cannot be in the past.", ANCHOR_DETAILS);
            return;
        }
        if (meeting.getScheduledEnd() != null && meeting.getScheduledStart() != null) {
            long durationMinutes = ChronoUnit.MINUTES.between(meeting.getScheduledStart(), meeting.getScheduledEnd());
            meeting.setScheduledEnd(newStart.plusMinutes(durationMinutes));
        }
        meeting.setScheduledStart(newStart);
        meetingDao.saveOrUpdate(meeting);
        // Standing calendar invites follow the new time (Section 7.4).
        MeetingInviteService.kick();
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
    }

    private void handleUpdateMeetingTime(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        String startTimeRaw = trimToNull(request.getParameter("startTime"));
        String endTimeRaw = trimToNull(request.getParameter("endTime"));
        if (startTimeRaw == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Start time is required.", ANCHOR_DETAILS);
            return;
        }
        LocalTime newStart;
        try {
            newStart = LocalTime.parse(startTimeRaw, TIME_PARSE_FMT);
        } catch (DateTimeParseException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid start time format (use HH:mm).", ANCHOR_DETAILS);
            return;
        }
        LocalDate existingDate = meeting.getScheduledStart() != null
                ? meeting.getScheduledStart().toLocalDate()
                : LocalDate.now();
        LocalDateTime newMeetingStart = existingDate.atTime(newStart);
        if (isInPast(newMeetingStart, meeting)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting time cannot be in the past.", ANCHOR_DETAILS);
            return;
        }
        meeting.setScheduledStart(newMeetingStart);
        if (endTimeRaw != null && !endTimeRaw.isBlank()) {
            try {
                LocalTime newEnd = LocalTime.parse(endTimeRaw, TIME_PARSE_FMT);
                meeting.setScheduledEnd(existingDate.atTime(newEnd));
            } catch (DateTimeParseException ex) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "Invalid end time format (use HH:mm).", ANCHOR_DETAILS);
                return;
            }
        } else {
            meeting.setScheduledEnd(null);
        }
        meetingDao.saveOrUpdate(meeting);
        // Standing calendar invites follow the new time (Section 7.4).
        MeetingInviteService.kick();
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
    }

    private void handleUpdateMeetingTimezone(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        String tz = trimToNull(request.getParameter("timezoneId"));
        if (tz == null || !ViewerTimeZones.isValid(tz)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid or unsupported timezone.", ANCHOR_DETAILS);
            return;
        }
        meeting.setTimezoneId(tz);
        meetingDao.saveOrUpdate(meeting);
        // Standing calendar invites follow the new time (Section 7.4).
        MeetingInviteService.kick();
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
    }

    private void handleUpdateMeetingTimeAndTimezone(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, User user, boolean editOverride) throws IOException {
        // 1. Meeting timezone (set first; times are entered relative to this zone)
        String meetingTzRaw = trimToNull(request.getParameter("meetingTimezone"));
        if (meetingTzRaw != null && ViewerTimeZones.isValid(meetingTzRaw)) {
            meeting.setTimezoneId(meetingTzRaw);
        }
        // 2. Start time (required)
        String startTimeRaw = trimToNull(request.getParameter("startTime"));
        if (startTimeRaw == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Start time is required.", ANCHOR_DETAILS);
            return;
        }
        LocalTime newStart;
        try {
            newStart = LocalTime.parse(startTimeRaw, TIME_PARSE_FMT);
        } catch (DateTimeParseException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid start time format (use HH:mm).", ANCHOR_DETAILS);
            return;
        }
        LocalDate existingDate = meeting.getScheduledStart() != null
                ? meeting.getScheduledStart().toLocalDate()
                : LocalDate.now();
        LocalDateTime newMeetingStart = existingDate.atTime(newStart);
        if (isInPast(newMeetingStart, meeting)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting time cannot be in the past.", ANCHOR_DETAILS);
            return;
        }
        meeting.setScheduledStart(newMeetingStart);
        // 3. End time (optional)
        String endTimeRaw = trimToNull(request.getParameter("endTime"));
        if (endTimeRaw != null && !endTimeRaw.isBlank()) {
            try {
                LocalTime newEnd = LocalTime.parse(endTimeRaw, TIME_PARSE_FMT);
                meeting.setScheduledEnd(existingDate.atTime(newEnd));
            } catch (DateTimeParseException ex) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "Invalid end time format (use HH:mm).", ANCHOR_DETAILS);
                return;
            }
        } else {
            meeting.setScheduledEnd(null);
        }
        meetingDao.saveOrUpdate(meeting);
        // Standing calendar invites follow the new time (Section 7.4).
        MeetingInviteService.kick();
        // 4. Viewer (My) timezone
        String viewerTzRaw = trimToNull(request.getParameter("viewerTimezone"));
        if (viewerTzRaw != null && ViewerTimeZones.isValid(viewerTzRaw)) {
            user.setTimezoneId(viewerTzRaw);
            userDao.saveOrUpdate(user);
        }
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
    }

    private void handleUpdateMeetingDescription(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        String desc = trimToNull(request.getParameter("description"));
        meeting.setMeetingDescription(desc);
        meetingDao.saveOrUpdate(meeting);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INFORMATION);
    }

    private void handleUpdateMeetingOnlineInfo(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        meeting.setOnlineMeetingUrl(trimToNull(request.getParameter("onlineMeetingUrl")));
        meeting.setOnlineMeetingDetails(trimToNull(request.getParameter("onlineMeetingDetails")));
        meetingDao.saveOrUpdate(meeting);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INFORMATION);
    }

    private void handleUpdateMeetingRoles(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        meeting.setDesignatedChairUserId(parseId(trimToNull(request.getParameter("chairUserId"))));
        meeting.setDesignatedScribeUserId(parseId(trimToNull(request.getParameter("scribeUserId"))));
        meetingDao.saveOrUpdate(meeting);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INFORMATION);
    }

    private void handleUpdateViewerTimezone(HttpServletRequest request, HttpServletResponse response,
            String contextPath, User user, Long meetingId, boolean editOverride) throws IOException {
        String tz = trimToNull(request.getParameter("timezoneId"));
        if (tz == null || !ViewerTimeZones.isValid(tz)) {
            redirectBackWithError(response, contextPath, meetingId, editOverride, "Invalid or unsupported timezone.");
            return;
        }
        user.setTimezoneId(tz);
        userDao.saveOrUpdate(user);
        redirectBack(response, contextPath, meetingId, editOverride);
    }

    // =========================================================================
    // POST handlers — agenda items
    // =========================================================================

    private void handleAddAgendaItem(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, List<EsMeetingAgendaItem> items,
            boolean editOverride) throws IOException {
        String title = trimToNull(request.getParameter("title"));
        if (title == null) {
            title = "New Agenda Item";
        }
        String topicIdRaw = trimToNull(request.getParameter("topicId"));
        Long topicId = null;
        if (topicIdRaw != null) {
            try {
                topicId = Long.parseLong(topicIdRaw);
            } catch (NumberFormatException ignored) {
            }
        }

        EsTopicSpace hostSpace = findMeetingHostSpace(meeting);
        if (hostSpace == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting host Topic Space could not be resolved.", ANCHOR_ADD_ITEM);
            return;
        }
        if (topicId != null) {
            EsTopic linkedTopic = topicDao.findById(topicId).orElse(null);
            if (linkedTopic == null) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "Selected topic was not found.", ANCHOR_ADD_ITEM);
                return;
            }
            if (!isTopicAllowedForMeetingHost(linkedTopic, hostSpace)) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "Selected topic is not allowed for this meeting's host Topic Space.", ANCHOR_ADD_ITEM);
                return;
            }
        }
        int maxOrder = items.stream()
                .mapToInt(i -> i.getDisplayOrder() != null ? i.getDisplayOrder() : 0)
                .max().orElse(0);
        // Default to end; insert before last item if it looks like a "Wrap Up" closer
        List<EsMeetingAgendaItem> visibleItems = items.stream()
                .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED)
                .collect(Collectors.toList());
        int newOrder = maxOrder + 10;
        if (!visibleItems.isEmpty()) {
            EsMeetingAgendaItem last = visibleItems.get(visibleItems.size() - 1);
            boolean isWrapUp = Integer.valueOf(5).equals(last.getTimeMinutes())
                    || "wrap up".equalsIgnoreCase(last.getTitle() != null ? last.getTitle().trim() : "");
            if (isWrapUp) {
                int wrapUpOrder = last.getDisplayOrder() != null ? last.getDisplayOrder() : maxOrder;
                if (visibleItems.size() > 1) {
                    EsMeetingAgendaItem prev = visibleItems.get(visibleItems.size() - 2);
                    int prevOrder = prev.getDisplayOrder() != null ? prev.getDisplayOrder() : 0;
                    newOrder = wrapUpOrder - prevOrder > 1
                            ? prevOrder + (wrapUpOrder - prevOrder) / 2
                            : wrapUpOrder - 1;
                } else {
                    newOrder = wrapUpOrder - 5;
                }
            }
        }
        EsMeetingAgendaItem newItem = new EsMeetingAgendaItem();
        newItem.setEsMeetingId(meeting.getEsMeetingId());
        newItem.setTitle(title);
        newItem.setAgendaMarkdown("");
        newItem.setTimeMinutes(20);
        newItem.setDisplayOrder(newOrder);
        newItem.setStatus(AgendaItemStatus.DRAFT);
        if (topicId != null) {
            newItem.setEsTopicId(topicId);
        }
        EsMeetingAgendaItem saved = agendaItemDao.save(newItem);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride,
                saved != null ? agendaItemAnchor(saved.getEsMeetingAgendaItemId()) : ANCHOR_AGENDA);
    }

    private void handleUpdateAgendaItem(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        Long itemId = parseId(trimToNull(request.getParameter("itemId")));
        if (itemId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        EsMeetingAgendaItem item = agendaItemDao.findById(itemId).orElse(null);
        if (item == null || !meeting.getEsMeetingId().equals(item.getEsMeetingId())) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        String title = trimToNull(request.getParameter("title"));
        if (title != null && !title.isBlank()) {
            item.setTitle(title);
        }
        String markdown = request.getParameter("agendaMarkdown");
        if (markdown != null) {
            item.setAgendaMarkdown(markdown.isBlank() ? null : markdown);
        }
        String minutesRaw = trimToNull(request.getParameter("timeMinutes"));
        if (minutesRaw != null) {
            try {
                item.setTimeMinutes(Integer.parseInt(minutesRaw));
            } catch (NumberFormatException ignored) {
                // keep existing value
            }
        }
        String linkUrlRaw = trimToNull(request.getParameter("linkUrl"));
        if (linkUrlRaw == null) {
            item.setLinkUrl(null);
            item.setLinkTitle(null);
        } else if (isHttpUrl(linkUrlRaw)) {
            item.setLinkUrl(linkUrlRaw);
            item.setLinkTitle(trimToNull(request.getParameter("linkTitle")));
        }
        agendaItemDao.saveOrUpdate(item);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
    }

    private void handleMoveItem(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, List<EsMeetingAgendaItem> items,
            boolean editOverride, boolean moveUp) throws IOException {
        Long itemId = parseId(trimToNull(request.getParameter("itemId")));
        if (itemId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        // Find the item and its neighbor in the ordered list
        int idx = -1;
        for (int i = 0; i < items.size(); i++) {
            if (itemId.equals(items.get(i).getEsMeetingAgendaItemId())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        int neighborIdx = moveUp ? idx - 1 : idx + 1;
        if (neighborIdx < 0 || neighborIdx >= items.size()) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        EsMeetingAgendaItem item = items.get(idx);
        EsMeetingAgendaItem neighbor = items.get(neighborIdx);
        int itemOrder = item.getDisplayOrder() != null ? item.getDisplayOrder() : 0;
        int neighborOrder = neighbor.getDisplayOrder() != null ? neighbor.getDisplayOrder() : 0;
        if (itemOrder == neighborOrder) {
            // Ensure distinct values before swap
            neighborOrder = itemOrder + (moveUp ? -1 : 1);
        }
        Map<Long, Integer> reorderMap = new LinkedHashMap<>();
        reorderMap.put(item.getEsMeetingAgendaItemId(), neighborOrder);
        reorderMap.put(neighbor.getEsMeetingAgendaItemId(), itemOrder);
        agendaItemDao.reorderItems(reorderMap);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
    }

    private void handleCancelAgendaItem(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        Long itemId = parseId(trimToNull(request.getParameter("itemId")));
        if (itemId != null) {
            EsMeetingAgendaItem item = agendaItemDao.findById(itemId).orElse(null);
            if (item != null && meeting.getEsMeetingId().equals(item.getEsMeetingId())) {
                agendaItemDao.cancelItem(itemId);
            }
        }
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride,
                nearestShownItemAnchor(meeting.getEsMeetingId(), itemId));
    }

    private void handleUpdateItemStatus(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, User user, boolean editOverride, boolean wantsJson)
            throws IOException {
        Long meetingId = meeting.getEsMeetingId();
        Long itemId = parseId(trimToNull(request.getParameter("itemId")));
        String error = changeItemStatus(meeting, itemId, trimToNull(request.getParameter("targetStatus")));
        List<EsMeetingAgendaItem> items = agendaItemDao.findByMeetingIdOrdered(meetingId);
        if (wantsJson) {
            renderItemStatusJson(request, response, contextPath, user, meeting, items, editOverride, error);
        } else if (error != null) {
            redirectBackWithError(response, contextPath, meetingId, editOverride, error, agendaItemAnchor(itemId));
        } else {
            // The item's own row, or the one that took its place if it was cancelled.
            redirectBack(response, contextPath, meetingId, editOverride, nearestShownItemAnchor(items, itemId));
        }
    }

    /** Changes an item's status, or returns why it could not be changed. */
    private String changeItemStatus(EsMeeting meeting, Long itemId, String targetStatusRaw) {
        EsMeetingAgendaItem item = itemId == null ? null : agendaItemDao.findById(itemId).orElse(null);
        if (item == null || !meeting.getEsMeetingId().equals(item.getEsMeetingId())) {
            return "Agenda item not found.";
        }
        AgendaItemStatus targetStatus;
        try {
            targetStatus = AgendaItemStatus.valueOf(orEmpty(targetStatusRaw));
        } catch (IllegalArgumentException ex) {
            return "Unknown agenda item status.";
        }
        if (item.getStatus() == targetStatus) {
            return null; // someone else already made this change
        }
        if (!isValidItemStatusTransition(item.getStatus(), targetStatus)) {
            return "This item is now " + titleCase(item.getStatus().name()) + ", so it can't be changed to "
                    + titleCase(targetStatus.name()) + ".";
        }
        applyItemStatusTransition(item, targetStatus);
        return null;
    }

    /**
     * Everything on the page that an item's status affects, for agenda-status.js to
     * put in place: each shown item's status and time, the progress line and the
     * planned duration.
     */
    private void renderItemStatusJson(HttpServletRequest request, HttpServletResponse response, String contextPath,
            User user, EsMeeting meeting, List<EsMeetingAgendaItem> items, boolean editOverride, String error)
            throws IOException {
        Map<Long, String> timeRanges = itemTimeRanges(items, meeting.getScheduledStart(),
                safeZoneId(meeting.getTimezoneId(), MeetingTimeFormatter.DEFAULT_TIMEZONE),
                TimeZoneLine.resolve(request, user).zone());
        JSONArray itemsJson = new JSONArray();
        for (EsMeetingAgendaItem item : items) {
            if (item.getStatus() == AgendaItemStatus.CANCELLED) {
                continue;
            }
            itemsJson.put(new JSONObject()
                    .put("agendaItemId", item.getEsMeetingAgendaItemId())
                    .put("status", item.getStatus().name())
                    .put("statusHtml", itemStatusFormHtml(contextPath, item, editOverride))
                    .put("timeHtml", itemTimeHtml(item, timeRanges.get(item.getEsMeetingAgendaItemId()))));
        }
        JSONObject json = new JSONObject()
                .put("ok", error == null)
                .put("items", itemsJson)
                .put("progressText", acceptedProgressText(items))
                .put("allAccepted", allActiveItemsAccepted(items))
                .put("finalizeBlocked", isFinalizeBlocked(items))
                .put("durationHtml", plannedTimeHtml(items, meeting));
        if (error != null) {
            json.put("error", error);
        }
        writeJson(response, error == null ? HttpServletResponse.SC_OK : HttpServletResponse.SC_CONFLICT, json);
    }

    private static boolean wantsJson(HttpServletRequest request) {
        return orEmpty(request.getHeader("Accept")).startsWith("application/json");
    }

    private static void writeJsonError(HttpServletResponse response, int status, String error) throws IOException {
        writeJson(response, status, new JSONObject().put("ok", false).put("error", error));
    }

    private static void writeJson(HttpServletResponse response, int status, JSONObject json) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().print(json);
    }

    private boolean isValidItemStatusTransition(AgendaItemStatus from, AgendaItemStatus to) {
        switch (from) {
            case DRAFT:
                return to == AgendaItemStatus.PROPOSED || to == AgendaItemStatus.ACCEPTED
                        || to == AgendaItemStatus.NEEDS_REVISION || to == AgendaItemStatus.POSTPONED
                        || to == AgendaItemStatus.CANCELLED;
            case PROPOSED:
                return to == AgendaItemStatus.ACCEPTED || to == AgendaItemStatus.NEEDS_REVISION
                        || to == AgendaItemStatus.POSTPONED || to == AgendaItemStatus.CANCELLED;
            case ACCEPTED:
                return to == AgendaItemStatus.POSTPONED || to == AgendaItemStatus.COVERED
                        || to == AgendaItemStatus.NOT_COVERED || to == AgendaItemStatus.CANCELLED;
            case NEEDS_REVISION:
                return to == AgendaItemStatus.ACCEPTED || to == AgendaItemStatus.PROPOSED
                        || to == AgendaItemStatus.POSTPONED || to == AgendaItemStatus.CANCELLED;
            case POSTPONED:
                return to == AgendaItemStatus.CANCELLED;
            default:
                return false;
        }
    }

    private void applyItemStatusTransition(EsMeetingAgendaItem item, AgendaItemStatus targetStatus) {
        switch (targetStatus) {
            case POSTPONED:
                agendaItemDao.postponeItem(item.getEsMeetingAgendaItemId(), null);
                break;
            case COVERED:
                agendaItemDao.markCovered(item.getEsMeetingAgendaItemId());
                break;
            case NOT_COVERED:
                agendaItemDao.markNotCovered(item.getEsMeetingAgendaItemId());
                break;
            case CANCELLED:
                agendaItemDao.cancelItem(item.getEsMeetingAgendaItemId());
                break;
            default:
                item.setStatus(targetStatus);
                if (targetStatus == AgendaItemStatus.ACCEPTED) {
                    item.setAcceptedAt(LocalDateTime.now());
                }
                agendaItemDao.saveOrUpdate(item);
        }
    }

    // =========================================================================
    // POST handlers — meeting status
    // =========================================================================

    private void handleUpdateMeetingStatus(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, List<EsMeetingAgendaItem> items,
            User user, boolean editOverride) throws IOException {
        String targetStatusRaw = trimToNull(request.getParameter("targetStatus"));
        if (targetStatusRaw == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_DETAILS);
            return;
        }
        MeetingStatus targetStatus;
        try {
            targetStatus = MeetingStatus.valueOf(targetStatusRaw);
        } catch (IllegalArgumentException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Unknown meeting status.", ANCHOR_DETAILS);
            return;
        }
        MeetingStatus current = meeting.getStatus();
        if (!isValidMeetingStatusTransition(current, targetStatus)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid meeting status transition: " + current + " → " + targetStatus, ANCHOR_DETAILS);
            return;
        }
        // Finalization requires no items still in DRAFT or PROPOSED
        if (targetStatus == MeetingStatus.FINALIZED) {
            if (isFinalizeBlocked(items)) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "This meeting cannot be finalized until all draft and proposed agenda items are resolved.",
                        ANCHOR_DETAILS);
                return;
            }
        }
        // Completion requires meeting to have already started
        if (targetStatus == MeetingStatus.COMPLETED && !isMeetingStarted(meeting)) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "This meeting cannot be marked complete before it has started.", ANCHOR_DETAILS);
            return;
        }
        applyMeetingStatusTransition(meeting, targetStatus,
                trimToNull(request.getParameter("cancellationReason")));
        // A cancelled (or reopened) meeting's calendar invites follow (Section 7.4).
        MeetingInviteService.kick();
        // After finalize or complete, edit override no longer makes sense
        boolean keepEdit = targetStatus == MeetingStatus.FINALIZED ? false : editOverride;
        // Auto-cancel pending communications when a meeting is cancelled
        if (targetStatus == MeetingStatus.CANCELLED) {
            meetingCommunicationService.cancelAllPendingForMeeting(
                    meeting.getEsMeetingId(), user.getUserId());
        }
        // Suggest relevant communication type via redirect param
        String suggestType = switch (targetStatus) {
            case PROPOSED -> "PROPOSED_AGENDA";
            case FINALIZED -> "FINAL_AGENDA";
            case CANCELLED -> "CANCELLED";
            default -> null;
        };
        redirectBackWithSuggest(response, contextPath, meeting.getEsMeetingId(), keepEdit, suggestType);
    }

    private boolean isValidMeetingStatusTransition(MeetingStatus from, MeetingStatus to) {
        switch (from) {
            case DRAFT:
                return to == MeetingStatus.PROPOSED || to == MeetingStatus.FINALIZED
                        || to == MeetingStatus.CANCELLED;
            case PROPOSED:
                return to == MeetingStatus.FINALIZED || to == MeetingStatus.COMPLETED
                        || to == MeetingStatus.CANCELLED;
            case FINALIZED:
                return to == MeetingStatus.COMPLETED || to == MeetingStatus.CANCELLED;
            case COMPLETED:
                return to == MeetingStatus.FINALIZED;
            default:
                return false;
        }
    }

    private void applyMeetingStatusTransition(EsMeeting meeting, MeetingStatus targetStatus,
            String cancellationReason) {
        switch (targetStatus) {
            case CANCELLED:
                meetingDao.cancelMeeting(meeting.getEsMeetingId(), cancellationReason);
                break;
            case FINALIZED:
                if (meeting.getStatus() == MeetingStatus.PROPOSED) {
                    meetingDao.finalizeMeeting(meeting.getEsMeetingId());
                } else if (meeting.getStatus() == MeetingStatus.COMPLETED) {
                    meetingDao.uncompleteMeeting(meeting.getEsMeetingId());
                } else {
                    meeting.setStatus(MeetingStatus.FINALIZED);
                    meeting.setFinalizedAt(LocalDateTime.now());
                    meetingDao.saveOrUpdate(meeting);
                }
                break;
            case COMPLETED:
                if (meeting.getStatus() == MeetingStatus.FINALIZED) {
                    meetingDao.completeMeeting(meeting.getEsMeetingId());
                } else {
                    // completedAt/closeDueAt are UTC-anchored (see MeetingActionQueueService's
                    // class doc) - closeDueAt drives both the 7-day note-editing lock
                    // (TopicNoteService) and the publish-notes reminder cutoff
                    // (MeetingActionQueueService.derivePublishNotes), so it must be set here too,
                    // the same as EsMeetingDao.completeMeeting and MeetingLifecycleService do.
                    LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
                    meeting.setStatus(MeetingStatus.COMPLETED);
                    meeting.setCompletedAt(nowUtc);
                    meeting.setCloseDueAt(nowUtc.plusDays(7));
                    meetingDao.saveOrUpdate(meeting);
                }
                break;
            default:
                meeting.setStatus(targetStatus);
                meetingDao.saveOrUpdate(meeting);
        }
    }

    // =========================================================================
    // POST handlers — presenters
    // =========================================================================

    private void handleAddPresenter(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, User currentUser, boolean editOverride) throws IOException {
        Long itemId = parseId(trimToNull(request.getParameter("itemId")));
        if (itemId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }
        EsMeetingAgendaItem item = agendaItemDao.findById(itemId).orElse(null);
        if (item == null || !meeting.getEsMeetingId().equals(item.getEsMeetingId())) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
            return;
        }

        String userIdRaw = trimToNull(request.getParameter("userId"));
        Long userId = null;
        String email = null;
        String displayName = null;

        if (userIdRaw != null) {
            try {
                userId = Long.parseLong(userIdRaw);
            } catch (NumberFormatException ignored) {
            }
        }

        if (userId != null) {
            User u = userDao.findById(userId).orElse(null);
            if (u == null) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "User not found.", agendaItemAnchor(itemId));
                return;
            }
            email = u.getEmail();
            displayName = u.getFullName();
        } else {
            email = trimToNull(request.getParameter("email"));
            displayName = trimToNull(request.getParameter("displayName"));
            if (email == null) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "Email is required.", agendaItemAnchor(itemId));
                return;
            }
        }

        String emailNormalized = email.trim().toLowerCase();

        // Check for duplicate active presenter
        for (EsAgendaItemPresenter existing : presenterDao.findByAgendaItemId(itemId)) {
            if (existing.getStatus() != EsAgendaItemPresenter.PresenterStatus.REMOVED
                    && existing.getStatus() != EsAgendaItemPresenter.PresenterStatus.DECLINED
                    && emailNormalized.equals(existing.getEmailNormalized())) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "This presenter is already on the agenda item.", agendaItemAnchor(itemId));
                return;
            }
        }

        boolean isAddingSelf = currentUser.getEmail() != null
                && emailNormalized.equals(currentUser.getEmail().trim().toLowerCase());
        EsAgendaItemPresenter.PresenterStatus status = isAddingSelf
                ? EsAgendaItemPresenter.PresenterStatus.ACCEPTED
                : EsAgendaItemPresenter.PresenterStatus.INVITED;

        EsAgendaItemPresenter p = new EsAgendaItemPresenter();
        p.setEsMeetingAgendaItemId(itemId);
        if (userId != null) {
            p.setUserId(userId);
        }
        p.setEmail(email.trim());
        p.setEmailNormalized(emailNormalized);
        if (displayName != null && !displayName.isBlank()) {
            p.setDisplayName(displayName);
        }
        EsAgendaItemPresenter.PresenterRole role = EsAgendaItemPresenter.PresenterRole.LEAD;
        String roleRaw = trimToNull(request.getParameter("presenterRole"));
        if (roleRaw != null) {
            try {
                role = EsAgendaItemPresenter.PresenterRole.valueOf(roleRaw);
            } catch (IllegalArgumentException ignored) {
            }
        }
        p.setPresenterRole(role);
        p.setStatus(status);
        presenterDao.save(p);
        if (status == EsAgendaItemPresenter.PresenterStatus.INVITED) {
            sendPresenterInvitationEmail(email, displayName, item, meeting, role);
        }
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, agendaItemAnchor(itemId));
    }

    private void handleAcceptPresenter(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        Long presenterId = parseId(trimToNull(request.getParameter("presenterId")));
        EsAgendaItemPresenter p = validatePresenterForMeeting(presenterId, meeting);
        if (p == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
            return;
        }
        presenterDao.acceptInvitation(presenterId);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
    }

    private void handleRemovePresenter(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        Long presenterId = parseId(trimToNull(request.getParameter("presenterId")));
        EsAgendaItemPresenter p = validatePresenterForMeeting(presenterId, meeting);
        if (p == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
            return;
        }
        presenterDao.removePresenter(presenterId);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
    }

    private void handleUpdatePresenterRole(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, boolean editOverride) throws IOException {
        Long presenterId = parseId(trimToNull(request.getParameter("presenterId")));
        EsAgendaItemPresenter p = validatePresenterForMeeting(presenterId, meeting);
        if (p == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
            return;
        }
        String roleRaw = trimToNull(request.getParameter("presenterRole"));
        if (roleRaw == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
            return;
        }
        EsAgendaItemPresenter.PresenterRole role;
        try {
            role = EsAgendaItemPresenter.PresenterRole.valueOf(roleRaw);
        } catch (IllegalArgumentException ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid presenter role.", presenterItemAnchor(p));
            return;
        }
        presenterDao.updateRole(presenterId, role);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, presenterItemAnchor(p));
    }

    private void handlePresenterAccept(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, User currentUser, boolean editOverride) throws IOException {
        Long presenterId = parseId(trimToNull(request.getParameter("presenterId")));
        if (presenterId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
            return;
        }
        EsAgendaItemPresenter p = presenterDao.findById(presenterId).orElse(null);
        if (p == null || !meeting.getEsMeetingId().equals(
                agendaItemDao.findById(p.getEsMeetingAgendaItemId()).map(EsMeetingAgendaItem::getEsMeetingId)
                        .orElse(null))) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
            return;
        }
        if (currentUser.getUserId() == null || !currentUser.getUserId().equals(p.getUserId())) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "You can only respond to your own invitations.", ANCHOR_INVITATIONS);
            return;
        }
        String roleRaw = trimToNull(request.getParameter("presenterRole"));
        if (roleRaw != null) {
            try {
                EsAgendaItemPresenter.PresenterRole newRole = EsAgendaItemPresenter.PresenterRole.valueOf(roleRaw);
                presenterDao.updateRole(presenterId, newRole);
            } catch (IllegalArgumentException ignored) {
            }
        }
        presenterDao.acceptInvitation(presenterId);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
    }

    private void handlePresenterDecline(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, User currentUser, boolean editOverride) throws IOException {
        Long presenterId = parseId(trimToNull(request.getParameter("presenterId")));
        if (presenterId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
            return;
        }
        EsAgendaItemPresenter p = presenterDao.findById(presenterId).orElse(null);
        if (p == null || !meeting.getEsMeetingId().equals(
                agendaItemDao.findById(p.getEsMeetingAgendaItemId()).map(EsMeetingAgendaItem::getEsMeetingId)
                        .orElse(null))) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
            return;
        }
        if (currentUser.getUserId() == null || !currentUser.getUserId().equals(p.getUserId())) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "You can only respond to your own invitations.", ANCHOR_INVITATIONS);
            return;
        }
        String responseNote = trimToNull(request.getParameter("responseNote"));
        presenterDao.declineInvitation(presenterId, responseNote);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_INVITATIONS);
    }

    /**
     * Records (creating or replacing) the current user's RSVP for this specific
     * occurrence. RSVP is intent, not attendance - a participant who RSVPs
     * still needs to self-sign when they actually attend
     * (docs/meeting-attendance-console-design.md).
     */
    private void handleUpdateRsvp(HttpServletRequest request, HttpServletResponse response, String contextPath,
            EsMeeting meeting, User user, boolean editOverride) throws IOException {
        MeetingRsvpResponse rsvpResponse;
        try {
            rsvpResponse = MeetingRsvpResponse.valueOf(trimToNull(request.getParameter("response")));
        } catch (Exception ex) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Invalid RSVP response.", ANCHOR_RSVP);
            return;
        }
        String note = trimToNull(request.getParameter("rsvpNote"));
        rsvpDao.setRsvp(meeting.getEsMeetingId(), user.getUserId(), rsvpResponse, note);
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_RSVP);
    }

    private void sendPresenterInvitationEmail(String recipientEmail, String recipientName,
            EsMeetingAgendaItem item, EsMeeting meeting, EsAgendaItemPresenter.PresenterRole role) {
        try {
            HubSetting settings = hubSettingDao.findActive()
                    .or(() -> hubSettingDao.findFirst())
                    .orElse(null);
            String baseUrl = (settings != null && settings.getExternalBaseUrl() != null
                    && !settings.getExternalBaseUrl().isBlank())
                            ? settings.getExternalBaseUrl().trim()
                            : "http://localhost:8080/hub";
            if (baseUrl.endsWith("/")) {
                baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            }
            String agendaLink = baseUrl + "/es/agenda?meetingId=" + meeting.getEsMeetingId()
                    + "&loginHint=" + URLEncoder.encode(recipientEmail, StandardCharsets.UTF_8);
            String itemTitle = item.getTitle() != null ? item.getTitle() : "Agenda Item";
            String topicName = null;
            if (item.getEsTopicId() != null) {
                topicName = topicDao.findById(item.getEsTopicId())
                        .map(t -> t.getTopicName()).orElse(null);
            }
            String roleLabel = titleCase(role != null ? role.name() : "LEAD");
            String dateDisplay = meeting.getScheduledStart() != null
                    ? DISPLAY_DATE_FMT.format(meeting.getScheduledStart().toLocalDate())
                    : null;
            String subject = EmailTemplates.presenterInvitationSubject(itemTitle);
            String body = EmailTemplates.presenterInvitationBody(
                    recipientName, itemTitle, topicName,
                    meeting.getMeetingName(), dateDisplay, roleLabel, agendaLink);
            if (!subscriptionDao.hasGeneralUnsubscribed(recipientEmail.trim().toLowerCase())) {
                emailService.send(recipientEmail, subject, body);
            }
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Failed to send presenter invitation email to " + recipientEmail, ex);
        }
    }

    private EsAgendaItemPresenter validatePresenterForMeeting(Long presenterId, EsMeeting meeting) {
        if (presenterId == null || meeting == null) {
            return null;
        }
        EsAgendaItemPresenter p = presenterDao.findById(presenterId).orElse(null);
        if (p == null) {
            return null;
        }
        EsMeetingAgendaItem item = agendaItemDao.findById(p.getEsMeetingAgendaItemId()).orElse(null);
        if (item == null) {
            return null;
        }
        return meeting.getEsMeetingId().equals(item.getEsMeetingId()) ? p : null;
    }

    // =========================================================================
    // Default agenda items
    // =========================================================================

    private void handleCopyAgendaItem(HttpServletRequest request, HttpServletResponse response,
            String contextPath, EsMeeting meeting, List<EsMeetingAgendaItem> items,
            User user, boolean editOverride) throws IOException {
        Long sourceItemId = parseId(trimToNull(request.getParameter("sourceItemId")));
        if (sourceItemId == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_ADD_ITEM);
            return;
        }
        EsMeetingAgendaItem src = agendaItemDao.findById(sourceItemId).orElse(null);
        if (src == null) {
            redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride, ANCHOR_ADD_ITEM);
            return;
        }
        EsTopicSpace hostSpace = findMeetingHostSpace(meeting);
        if (hostSpace == null) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Meeting host Topic Space could not be resolved.", ANCHOR_ADD_ITEM);
            return;
        }
        if (src.getEsTopicId() != null) {
            EsTopic linkedTopic = topicDao.findById(src.getEsTopicId()).orElse(null);
            if (linkedTopic == null || !isTopicAllowedForMeetingHost(linkedTopic, hostSpace)) {
                redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                        "This agenda item cannot be copied because its linked topic is not allowed for this meeting host.",
                        ANCHOR_ADD_ITEM);
                return;
            }
        }
        // Verify the source item belongs to the same meeting series
        EsMeeting srcMeeting = meetingDao.findById(src.getEsMeetingId()).orElse(null);
        if (srcMeeting == null
                || !meeting.getEsTopicMeetingId().equals(srcMeeting.getEsTopicMeetingId())) {
            redirectBackWithError(response, contextPath, meeting.getEsMeetingId(), editOverride,
                    "Source item does not belong to this meeting series.", ANCHOR_ADD_ITEM);
            return;
        }
        // Compute insertion order — before Wrap Up if present (same logic as
        // addAgendaItem)
        int maxOrder = items.stream()
                .mapToInt(i -> i.getDisplayOrder() != null ? i.getDisplayOrder() : 0)
                .max().orElse(0);
        List<EsMeetingAgendaItem> visibleItems = items.stream()
                .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED)
                .collect(Collectors.toList());
        int newOrder = maxOrder + 10;
        if (!visibleItems.isEmpty()) {
            EsMeetingAgendaItem last = visibleItems.get(visibleItems.size() - 1);
            boolean isWrapUp = Integer.valueOf(5).equals(last.getTimeMinutes())
                    || "wrap up".equalsIgnoreCase(last.getTitle() != null ? last.getTitle().trim() : "");
            if (isWrapUp) {
                int wrapUpOrder = last.getDisplayOrder() != null ? last.getDisplayOrder() : maxOrder;
                if (visibleItems.size() > 1) {
                    EsMeetingAgendaItem prev = visibleItems.get(visibleItems.size() - 2);
                    int prevOrder = prev.getDisplayOrder() != null ? prev.getDisplayOrder() : 0;
                    newOrder = wrapUpOrder - prevOrder > 1
                            ? prevOrder + (wrapUpOrder - prevOrder) / 2
                            : wrapUpOrder - 1;
                } else {
                    newOrder = wrapUpOrder - 5;
                }
            }
        }
        // Create the new agenda item
        EsMeetingAgendaItem newItem = new EsMeetingAgendaItem();
        newItem.setEsMeetingId(meeting.getEsMeetingId());
        newItem.setTitle(src.getTitle());
        newItem.setAgendaMarkdown(src.getAgendaMarkdown());
        newItem.setTimeMinutes(src.getTimeMinutes());
        newItem.setEsTopicId(src.getEsTopicId());
        newItem.setDisplayOrder(newOrder);
        newItem.setStatus(AgendaItemStatus.DRAFT);
        if (user.getUserId() != null) {
            newItem.setProposedByUserId(user.getUserId());
        }
        EsMeetingAgendaItem saved = agendaItemDao.save(newItem);
        // Copy active presenters, applying ACCEPTED for self and INVITED for others
        if (saved != null && saved.getEsMeetingAgendaItemId() != null) {
            String myEmailNorm = user.getEmail() != null ? user.getEmail().trim().toLowerCase() : null;
            for (EsAgendaItemPresenter srcP : presenterDao.findByAgendaItemId(sourceItemId)) {
                if (srcP.getStatus() == EsAgendaItemPresenter.PresenterStatus.REMOVED
                        || srcP.getStatus() == EsAgendaItemPresenter.PresenterStatus.DECLINED) {
                    continue;
                }
                boolean isSelf = myEmailNorm != null
                        && myEmailNorm.equals(srcP.getEmailNormalized());
                EsAgendaItemPresenter np = new EsAgendaItemPresenter();
                np.setEsMeetingAgendaItemId(saved.getEsMeetingAgendaItemId());
                if (srcP.getUserId() != null) {
                    np.setUserId(srcP.getUserId());
                }
                np.setEmail(srcP.getEmail());
                np.setEmailNormalized(srcP.getEmailNormalized());
                if (srcP.getDisplayName() != null) {
                    np.setDisplayName(srcP.getDisplayName());
                }
                np.setPresenterRole(srcP.getPresenterRole());
                np.setStatus(isSelf
                        ? EsAgendaItemPresenter.PresenterStatus.ACCEPTED
                        : EsAgendaItemPresenter.PresenterStatus.INVITED);
                presenterDao.save(np);
            }
        }
        redirectBack(response, contextPath, meeting.getEsMeetingId(), editOverride,
                saved != null ? agendaItemAnchor(saved.getEsMeetingAgendaItemId()) : ANCHOR_AGENDA);
    }

    private void createDefaultAgendaItems(EsMeeting meeting) {
        EsMeetingAgendaItem welcome = new EsMeetingAgendaItem();
        welcome.setEsMeetingId(meeting.getEsMeetingId());
        welcome.setTitle("Welcome and Introductions");
        welcome.setAgendaMarkdown("Welcome\nIntroductions");
        welcome.setTimeMinutes(5);
        welcome.setDisplayOrder(10);
        welcome.setStatus(AgendaItemStatus.DRAFT);
        agendaItemDao.save(welcome);

        EsMeetingAgendaItem wrapUp = new EsMeetingAgendaItem();
        wrapUp.setEsMeetingId(meeting.getEsMeetingId());
        wrapUp.setTitle("Wrap Up");
        wrapUp.setAgendaMarkdown("Next steps\nNext topics");
        wrapUp.setTimeMinutes(5);
        wrapUp.setDisplayOrder(20);
        wrapUp.setStatus(AgendaItemStatus.DRAFT);
        agendaItemDao.save(wrapUp);
    }

    // =========================================================================
    // Next meeting lookup
    // =========================================================================

    private EsMeeting findNextMeeting(EsMeeting current) {
        if (current.getScheduledStart() == null) {
            return null;
        }
        List<EsMeeting> siblings = meetingDao.findByEsTopicMeetingId(current.getEsTopicMeetingId());
        return siblings.stream()
                .filter(m -> !m.getEsMeetingId().equals(current.getEsMeetingId()))
                .filter(m -> m.getStatus() != MeetingStatus.CANCELLED)
                .filter(m -> m.getScheduledStart() != null
                        && m.getScheduledStart().isAfter(current.getScheduledStart()))
                .min((a, b) -> a.getScheduledStart().compareTo(b.getScheduledStart()))
                .orElse(null);
    }

    private EsMeeting findPreviousMeeting(EsMeeting current) {
        if (current.getScheduledStart() == null) {
            return null;
        }
        List<EsMeeting> siblings = meetingDao.findByEsTopicMeetingId(current.getEsTopicMeetingId());
        return siblings.stream()
                .filter(m -> !m.getEsMeetingId().equals(current.getEsMeetingId()))
                .filter(m -> m.getStatus() != MeetingStatus.CANCELLED)
                .filter(m -> m.getScheduledStart() != null
                        && m.getScheduledStart().isBefore(current.getScheduledStart()))
                .max((a, b) -> a.getScheduledStart().compareTo(b.getScheduledStart()))
                .orElse(null);
    }

    // =========================================================================
    // Redirect helpers
    // =========================================================================

    private void redirectBack(HttpServletResponse response, String contextPath, Long meetingId,
            boolean editOverride) throws IOException {
        redirectBack(response, contextPath, meetingId, editOverride, null);
    }

    /** Goes back to the agenda after a save, at the part of the page that was changed. */
    private void redirectBack(HttpServletResponse response, String contextPath, Long meetingId,
            boolean editOverride, String anchor) throws IOException {
        response.sendRedirect(agendaUrl(contextPath, meetingId, "saved=1", editOverride, null, anchor));
    }

    /** A suggested next message is what the editor needs to see next, so it wins over the Details panel. */
    private void redirectBackWithSuggest(HttpServletResponse response, String contextPath,
            Long meetingId, boolean editOverride, String suggestType) throws IOException {
        response.sendRedirect(agendaUrl(contextPath, meetingId, "saved=1", editOverride, suggestType,
                suggestType != null ? ANCHOR_SUGGESTION : ANCHOR_DETAILS));
    }

    static String agendaUrl(String contextPath, Long meetingId, String outcome, boolean editOverride,
            String suggestType, String anchor) {
        String url = contextPath + "/es/agenda?meetingId=" + meetingId + "&" + outcome;
        if (editOverride) {
            url += "&edit=true";
        }
        if (suggestType != null) {
            url += "&suggest=" + URLEncoder.encode(suggestType, StandardCharsets.UTF_8);
        }
        return anchor == null ? url : url + "#" + anchor;
    }

    /** The id of an agenda item's row, or null when there is no item to go back to. */
    static String agendaItemAnchor(Long itemId) {
        return itemId == null ? null : "agenda-item-" + itemId;
    }

    private static String presenterItemAnchor(EsAgendaItemPresenter presenter) {
        return presenter == null ? null : agendaItemAnchor(presenter.getEsMeetingAgendaItemId());
    }

    private String nearestShownItemAnchor(Long meetingId, Long itemId) {
        return nearestShownItemAnchor(agendaItemDao.findByMeetingIdOrdered(meetingId), itemId);
    }

    /**
     * A cancelled item has no row any more, so go to the item that took its place:
     * the next one shown, or the one before it when it was last.
     */
    static String nearestShownItemAnchor(List<EsMeetingAgendaItem> items, Long itemId) {
        Long before = null;
        boolean passed = false;
        for (EsMeetingAgendaItem item : items) {
            if (item.getEsMeetingAgendaItemId().equals(itemId)) {
                passed = true;
            }
            if (item.getStatus() == AgendaItemStatus.CANCELLED) {
                continue;
            }
            if (passed) {
                return agendaItemAnchor(item.getEsMeetingAgendaItemId());
            }
            before = item.getEsMeetingAgendaItemId();
        }
        return before == null ? ANCHOR_AGENDA : agendaItemAnchor(before);
    }

    private String buildSuggestBanner(String contextPath, Long meetingId, String suggestType) {
        if (suggestType == null || meetingId == null) {
            return null;
        }
        String link = contextPath + "/es/meeting-communication?meetingId=" + meetingId
                + "&suggestType=" + URLEncoder.encode(suggestType, StandardCharsets.UTF_8);
        String label = switch (suggestType) {
            case "PROPOSED_AGENDA" -> "Send Proposed Agenda communication";
            case "FINAL_AGENDA" -> "Send Final Agenda communication";
            case "CANCELLED" -> "Send Cancellation notice to attendees";
            default -> null;
        };
        if (label == null)
            return null;
        return "<a href=\"" + link + "\">" + label + "</a>";
    }

    private EsTopicSpace findMeetingHostSpace(EsMeeting meeting) {
        if (meeting == null || meeting.getEsTopicSpaceId() == null) {
            return null;
        }
        return topicSpaceDao.findById(meeting.getEsTopicSpaceId()).orElse(null);
    }

    private boolean isTopicAllowedForMeetingHost(EsTopic topic, EsTopicSpace hostSpace) {
        if (topic == null || topic.getEsTopicSpaceId() == null || hostSpace == null
                || hostSpace.getEsTopicSpaceId() == null || hostSpace.getVisibility() == null) {
            return false;
        }

        EsTopicSpace topicSpace = topicSpaceDao.findById(topic.getEsTopicSpaceId()).orElse(null);
        if (topicSpace == null || topicSpace.getVisibility() == null) {
            return false;
        }

        if (hostSpace.getVisibility() == EsTopicSpace.Visibility.PUBLIC) {
            return topicSpace.getVisibility() == EsTopicSpace.Visibility.PUBLIC;
        }

        return hostSpace.getEsTopicSpaceId().equals(topicSpace.getEsTopicSpaceId());
    }

    private void redirectBackWithError(HttpServletResponse response, String contextPath, Long meetingId,
            boolean editOverride, String errorMsg) throws IOException {
        redirectBackWithError(response, contextPath, meetingId, editOverride, errorMsg, null);
    }

    private void redirectBackWithError(HttpServletResponse response, String contextPath, Long meetingId,
            boolean editOverride, String errorMsg, String anchor) throws IOException {
        response.sendRedirect(agendaUrl(contextPath, meetingId,
                "err=" + URLEncoder.encode(errorMsg, StandardCharsets.UTF_8), editOverride, null, anchor));
    }

    // =========================================================================
    // Live meeting-state polling (notes, outcomes, current agenda item)
    // =========================================================================

    private static final String AGENDA_NOTES_HEADING_HTML = "<div class=\"agenda-notes-heading\">Notes</div>";
    private static final String AGENDA_OUTCOMES_HEADING_HTML = "<div class=\"agenda-outcomes-heading\">Outcomes</div>";

    private void renderLiveStateJson(HttpServletResponse response, String contextPath, EsMeeting meeting,
            List<EsMeetingAgendaItem> items, boolean isEditor) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        var attachmentsByItem = new org.airahub.interophub.dao.EsMeetingAgendaAttachmentDao()
                .findActiveByMeetingId(meeting.getEsMeetingId());
        boolean meetingInSession = meeting.getStatus() == MeetingStatus.IN_SESSION;
        Long currentAgendaItemId = meeting.getCurrentAgendaItemId();

        JSONObject json = new JSONObject();
        json.put("meetingStatus", meeting.getStatus() == null ? JSONObject.NULL : meeting.getStatus().name());
        JSONArray itemsJson = new JSONArray();
        for (EsMeetingAgendaItem item : items) {
            if (item.getStatus() == AgendaItemStatus.CANCELLED) {
                continue;
            }
            if (item.getStatus() == AgendaItemStatus.POSTPONED && !isEditor) {
                continue;
            }
            boolean isCurrent = meetingInSession && item.getEsMeetingAgendaItemId().equals(currentAgendaItemId);
            EsTopicNote note = topicNoteDao.findByAgendaItemId(item.getEsMeetingAgendaItemId()).orElse(null);
            List<EsRecordedOutcome> outcomes = note != null
                    ? recordedOutcomeDao.findByNoteIdOrdered(note.getEsTopicNoteId())
                    : List.of();
            JSONObject itemJson = new JSONObject();
            itemJson.put("agendaItemId", item.getEsMeetingAgendaItemId());
            itemJson.put("isCurrent", isCurrent);
            itemJson.put("attachmentsHtml", MeetingAttachmentRenderer.agenda(contextPath,
                    attachmentsByItem.getOrDefault(item.getEsMeetingAgendaItemId(), List.of())));
            itemJson.put("notesHtml", buildNotesInnerHtml(note, isCurrent));
            itemJson.put("outcomesHtml", buildOutcomesInnerHtml(outcomes));
            itemsJson.put(itemJson);
        }
        json.put("items", itemsJson);
        try (PrintWriter out = response.getWriter()) {
            out.print(json.toString());
        }
    }

    /**
     * Renders the inner HTML of an agenda item's Notes block: a "Notes" heading
     * followed by the nested note list. The heading is shown with no list when
     * the item is currently under discussion but no note text has been entered
     * yet, per the participant-facing agenda's live-notes behavior. Returns an
     * empty string when nothing should be displayed.
     */
    private String buildNotesInnerHtml(EsTopicNote note, boolean forceHeading) {
        String notesHtml = note != null ? topicNoteDocumentSupport.renderNotesHtml(note.getDocumentJson()) : "";
        if (notesHtml.isEmpty()) {
            return forceHeading ? AGENDA_NOTES_HEADING_HTML : "";
        }
        return AGENDA_NOTES_HEADING_HTML + notesHtml;
    }

    private String buildOutcomesInnerHtml(List<EsRecordedOutcome> outcomes) {
        if (outcomes == null || outcomes.isEmpty()) {
            return "";
        }
        StringBuilder html = new StringBuilder(AGENDA_OUTCOMES_HEADING_HTML).append("<ul>");
        for (EsRecordedOutcome outcome : outcomes) {
            html.append("<li>").append(escapeHtml(orEmpty(outcome.getOutcomeText()))).append("</li>");
        }
        html.append("</ul>");
        return html.toString();
    }

    // =========================================================================
    // Page fragments that change with an item's status
    // =========================================================================

    private static boolean isActiveItem(EsMeetingAgendaItem item) {
        return item.getStatus() != AgendaItemStatus.CANCELLED && item.getStatus() != AgendaItemStatus.POSTPONED;
    }

    /** Covered and Not Covered can only follow Accepted, so they count as accepted. */
    private static long acceptedItemCount(List<EsMeetingAgendaItem> items) {
        return items.stream().filter(i -> i.getStatus() == AgendaItemStatus.ACCEPTED
                || i.getStatus() == AgendaItemStatus.COVERED
                || i.getStatus() == AgendaItemStatus.NOT_COVERED).count();
    }

    static String acceptedProgressText(List<EsMeetingAgendaItem> items) {
        long active = items.stream().filter(EsAgendaServlet::isActiveItem).count();
        return acceptedItemCount(items) + " of " + active + (active == 1 ? " item" : " items") + " accepted";
    }

    static boolean allActiveItemsAccepted(List<EsMeetingAgendaItem> items) {
        long active = items.stream().filter(EsAgendaServlet::isActiveItem).count();
        return active > 0 && acceptedItemCount(items) == active;
    }

    /** Finalization requires no items still in DRAFT or PROPOSED. */
    private static boolean isFinalizeBlocked(List<EsMeetingAgendaItem> items) {
        return items.stream().anyMatch(i -> i.getStatus() == AgendaItemStatus.DRAFT
                || i.getStatus() == AgendaItemStatus.PROPOSED);
    }

    /** When each active item runs, in the viewer's time zone, keyed by item id. */
    static Map<Long, String> itemTimeRanges(List<EsMeetingAgendaItem> items, LocalDateTime start,
            ZoneId meetingZone, ZoneId viewerZone) {
        Map<Long, String> ranges = new LinkedHashMap<>();
        if (start == null) {
            return ranges;
        }
        LocalDateTime cursor = start;
        for (EsMeetingAgendaItem item : items) {
            if (!isActiveItem(item)) {
                continue;
            }
            int minutes = item.getTimeMinutes() != null ? item.getTimeMinutes() : 0;
            ZonedDateTime itemStart = ZonedDateTime.of(cursor, meetingZone).withZoneSameInstant(viewerZone);
            ranges.put(item.getEsMeetingAgendaItemId(), DISPLAY_TIME_FMT.format(itemStart) + "–"
                    + DISPLAY_TIME_FMT.format(itemStart.plusMinutes(minutes)));
            cursor = cursor.plusMinutes(minutes);
        }
        return ranges;
    }

    private static String itemTimeHtml(EsMeetingAgendaItem item, String timeRange) {
        String html = timeRange == null ? ""
                : "<div class=\"agenda-item-time\">" + escapeHtml(timeRange) + "</div>";
        if (item.getTimeMinutes() != null && isActiveItem(item)) {
            html += "<div class=\"agenda-item-duration aira-no-print\">" + item.getTimeMinutes() + " min</div>";
        }
        return html;
    }

    /** How much of the meeting the agenda fills, or "" when the meeting has no start and end. */
    static String plannedTimeHtml(List<EsMeetingAgendaItem> items, EsMeeting meeting) {
        if (meeting.getScheduledStart() == null || meeting.getScheduledEnd() == null) {
            return "";
        }
        int planned = items.stream().filter(EsAgendaServlet::isActiveItem)
                .mapToInt(i -> i.getTimeMinutes() != null ? i.getTimeMinutes() : 0).sum();
        long available = ChronoUnit.MINUTES.between(meeting.getScheduledStart(), meeting.getScheduledEnd());
        String text = planned + " of " + available + " min planned";
        return planned > available
                ? "<span class=\"agenda-duration-over\">" + text + ", " + (planned - available) + " min over</span>"
                : text;
    }

    private static String itemStatusBadgeHtml(EsMeetingAgendaItem item) {
        return "<span class=\"aira-badge " + agendaItemStatusBadgeVariant(item.getStatus()) + "\">"
                + escapeHtml(titleCase(item.getStatus().name())) + "</span>";
    }

    /**
     * An item's status with a one-click Accept, and its other changes in a menu.
     * agenda-status.js posts it in place; without JavaScript it posts normally.
     */
    static String itemStatusFormHtml(String contextPath, EsMeetingAgendaItem item, boolean editOverride) {
        List<AgendaItemStatus> transitions = validItemTransitions(item.getStatus());
        if (transitions.isEmpty()) {
            return itemStatusBadgeHtml(item);
        }
        String title = escapeHtml(orEmpty(item.getTitle()));
        String menuId = "agenda-status-menu-" + item.getEsMeetingAgendaItemId();
        StringBuilder html = new StringBuilder("<form class=\"agenda-status-form\" method=\"post\" action=\"")
                .append(contextPath).append("/es/agenda\">")
                .append(hiddenInput("meetingId", item.getEsMeetingId()))
                .append(hiddenInput("action", "updateItemStatus"))
                .append(hiddenInput("itemId", item.getEsMeetingAgendaItemId()));
        if (editOverride) {
            html.append(hiddenInput("edit", "true"));
        }
        html.append(itemStatusBadgeHtml(item));
        if (transitions.contains(AgendaItemStatus.ACCEPTED)) {
            html.append("<button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\"")
                    .append(" name=\"targetStatus\" value=\"ACCEPTED\" aria-label=\"Accept ").append(title)
                    .append("\">&#10003; Accept</button>");
        }
        html.append("<button class=\"aira-button aira-button--tertiary aira-button--small agenda-status-more\"")
                .append(" type=\"button\" popovertarget=\"").append(menuId)
                .append("\" title=\"Change status\" aria-label=\"Change status of ").append(title)
                .append("\">&#8943;</button>")
                .append("<div class=\"aira-menu\" id=\"").append(menuId).append("\" popover>");
        for (AgendaItemStatus target : transitions) {
            if (target != AgendaItemStatus.ACCEPTED) {
                html.append("<button class=\"aira-button aira-button--ghost aira-button--small\" type=\"submit\"")
                        .append(" name=\"targetStatus\" value=\"").append(target.name()).append("\">")
                        .append(escapeHtml(titleCase(target.name()))).append("</button>");
            }
        }
        return html.append("</div></form>").toString();
    }

    private static String hiddenInput(String name, Object value) {
        return "<input type=\"hidden\" name=\"" + name + "\" value=\"" + value + "\">";
    }

    /**
     * The line above the agenda, for editors: the minutes planned and, while the
     * agenda can be edited, how many items are accepted, with Finalize once they
     * all are.
     */
    static String progressLineHtml(String contextPath, EsMeeting meeting, List<EsMeetingAgendaItem> items,
            boolean canEdit, boolean editOverride) {
        StringBuilder html = new StringBuilder("<div class=\"aira-cluster aira-no-print agenda-progress\">");
        if (canEdit) {
            html.append("<span id=\"agenda-progress-text\" role=\"status\">")
                    .append(acceptedProgressText(items)).append("</span>");
        }
        html.append("<span id=\"agenda-duration\" class=\"aira-meta\">").append(plannedTimeHtml(items, meeting))
                .append("</span>");
        if (canEdit && (meeting.getStatus() == MeetingStatus.DRAFT
                || meeting.getStatus() == MeetingStatus.PROPOSED)) {
            html.append("<form id=\"agenda-progress-finalize\" method=\"post\" action=\"").append(contextPath)
                    .append("/es/agenda\"").append(allActiveItemsAccepted(items) ? "" : " hidden").append(">")
                    .append(hiddenInput("meetingId", meeting.getEsMeetingId()))
                    .append(hiddenInput("action", "updateMeetingStatus"))
                    .append(hiddenInput("targetStatus", MeetingStatus.FINALIZED.name()));
            if (editOverride) {
                html.append(hiddenInput("edit", "true"));
            }
            html.append("<button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\"")
                    .append(" onclick=\"return confirm('Finalize this meeting?')\">Finalize</button></form>");
        }
        return html.append("</div>").toString();
    }

    /**
     * The line that stands for the folded Meeting details section: what is needed
     * during a meeting. The links work without unfolding it.
     */
    static String meetingSummaryHtml(EsMeeting meeting, String date, String time, String rsvpText,
            Integer attendeeCount, String signInUrl) {
        StringBuilder html = new StringBuilder("<summary class=\"aira-fold__summary aira-no-print\">")
                .append("<span class=\"aira-visually-hidden\">Meeting details: </span>");
        if (!date.isEmpty()) {
            html.append("<strong>").append(escapeHtml(date)).append("</strong>");
        }
        if (!time.isEmpty()) {
            html.append("<span>").append(escapeHtml(time)).append("</span>");
        }
        html.append("<span class=\"aira-badge ").append(meetingStatusBadgeVariant(meeting.getStatus())).append("\">")
                .append(escapeHtml(titleCase(meeting.getStatus().name()))).append("</span>");
        if (trimToNull(meeting.getOnlineMeetingUrl()) != null) {
            html.append("<a class=\"aira-button aira-button--primary aira-button--small\" href=\"")
                    .append(escapeHtml(meeting.getOnlineMeetingUrl()))
                    .append("\" target=\"_blank\" rel=\"noopener noreferrer\">Join Online &#8599;</a>");
        }
        if (rsvpText != null) {
            html.append("<span>").append(escapeHtml(rsvpText)).append("</span>");
        }
        if (attendeeCount != null) {
            html.append("<span>").append(attendeeCount).append(attendeeCount == 1 ? " attendee" : " attendees")
                    .append("</span>");
        }
        if (signInUrl != null) {
            html.append("<a href=\"").append(escapeHtml(signInUrl)).append("\">Sign in for this meeting &rarr;</a>");
        }
        return html.append("</summary>").toString();
    }

    static String rsvpSummaryText(MeetingRsvpResponse response) {
        if (response == null) {
            return "Will you attend?";
        }
        return switch (response) {
            case COMING -> "You plan to attend";
            case MAYBE -> "You might attend";
            case NOT_COMING -> "You can't attend";
        };
    }

    // =========================================================================
    // Page rendering
    // =========================================================================

    private void renderPage(HttpServletRequest request, HttpServletResponse response, String contextPath, User user,
            EsMeeting meeting, List<EsMeetingAgendaItem> items,
            Map<Long, List<EsAgendaItemPresenter>> presentersByItem,
            Map<Long, User> presenterUsers,
            boolean isEditor, boolean isAdmin, boolean canEdit, boolean editOverride,
            EsMeeting previousMeeting, EsMeeting nextMeeting, String savedMsg, String errorMsg,
            String loginHintMismatch, String suggestBanner, String attendanceViewerEmail,
            boolean isWithinAttendanceWindow, List<EsMeetingAttendance> meetingAttendees,
            Map<Long, TopicEngagementSummary> engagementByTopicId,
            boolean rsvpOpen, MeetingRsvpResponse currentRsvp) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        var attachmentsByItem = new org.airahub.interophub.dao.EsMeetingAgendaAttachmentDao()
                .findActiveByMeetingId(meeting.getEsMeetingId());

        ViewerTimeZones.Choice timeZone = TimeZoneLine.resolve(request, user);
        ZoneId viewerZone = timeZone.zone();
        ZoneId meetingZone = safeZoneId(meeting.getTimezoneId(), MeetingTimeFormatter.DEFAULT_TIMEZONE);

        // Convert meeting times to viewer's timezone for display
        ZonedDateTime displayStart = meeting.getScheduledStart() != null
                ? ZonedDateTime.of(meeting.getScheduledStart(), meetingZone).withZoneSameInstant(viewerZone)
                : null;
        ZonedDateTime displayEnd = meeting.getScheduledEnd() != null
                ? ZonedDateTime.of(meeting.getScheduledEnd(), meetingZone).withZoneSameInstant(viewerZone)
                : null;

        String dateDisplay = displayStart != null ? DISPLAY_DATE_FMT.format(displayStart) : "";
        String startTimeDisplay = displayStart != null ? DISPLAY_TIME_FMT.format(displayStart) : "";
        String endTimeDisplay = displayEnd != null ? DISPLAY_TIME_FMT.format(displayEnd) : "";
        String tzAbbr = displayStart != null ? DISPLAY_ZONE_FMT.format(displayStart) : "";
        String meetingTzDisplay = orEmpty(meeting.getTimezoneId()).isEmpty() ? "America/New_York"
                : meeting.getTimezoneId();

        boolean isCancelled = meeting.getStatus() == MeetingStatus.CANCELLED;
        String selfUrl = contextPath + "/es/agenda?meetingId=" + meeting.getEsMeetingId();
        String editUrl = selfUrl + "&edit=true";

        EsTopicMeeting topicMeeting = meeting.getEsTopicMeetingId() != null
                ? topicMeetingDao.findById(meeting.getEsTopicMeetingId()).orElse(null)
                : null;
        EsTopicSpace hostTopicSpace = findMeetingHostSpace(meeting);
        String seriesName = topicMeeting != null && topicMeeting.getMeetingName() != null
                ? topicMeeting.getMeetingName()
                : null;

        // Topics: needed for linked-topic display (all users) and autocomplete
        // (editors)
        List<EsTopic> allTopics = topicDao.findAllOrderByTopicName();
        Map<Long, EsTopic> topicById = allTopics.stream()
                .collect(Collectors.toMap(EsTopic::getEsTopicId, t -> t));
        List<EsTopic> selectableTopics = allTopics.stream()
                .filter(t -> t.getStatus() == EsTopic.EsTopicStatus.ACTIVE)
                .filter(t -> isTopicAllowedForMeetingHost(t, hostTopicSpace))
                .collect(Collectors.toList());

        // Champions and all users: only needed when canEdit (for add-presenter
        // quick-pick)
        Map<Long, List<EsSubscription>> championsByTopic = new LinkedHashMap<>();
        Map<Long, User> championUserMap = new LinkedHashMap<>();
        List<User> allUsers = List.of();
        if (canEdit) {
            Set<Long> linkedTopicIds = items.stream()
                    .filter(i -> i.getEsTopicId() != null)
                    .map(EsMeetingAgendaItem::getEsTopicId)
                    .collect(Collectors.toSet());
            for (Long tid : linkedTopicIds) {
                List<EsSubscription> champs = subscriptionDao.findChampionsByTopicId(tid);
                championsByTopic.put(tid, champs);
                List<Long> champUserIds = champs.stream()
                        .filter(c -> c.getUserId() != null)
                        .map(EsSubscription::getUserId)
                        .collect(Collectors.toList());
                if (!champUserIds.isEmpty()) {
                    for (User cu : userDao.findByIds(champUserIds)) {
                        championUserMap.put(cu.getUserId(), cu);
                    }
                }
            }
            allUsers = userDao.findAllOrderByName();
        }

        // Previous meeting items for "open items" and "copy from previous" panels
        // (canEdit only)
        List<EsMeetingAgendaItem> openItems = List.of();
        Map<Long, EsMeeting> openMeetingById = new LinkedHashMap<>();
        List<EsMeeting> copyMeetings = List.of();
        Map<Long, List<EsMeetingAgendaItem>> copyItemsByMeeting = new LinkedHashMap<>();
        Map<Long, List<EsAgendaItemPresenter>> prevPresentersByItem = new LinkedHashMap<>();
        if (canEdit && meeting.getEsTopicMeetingId() != null) {
            // Fetch ALL previous meetings in this series (all statuses, including
            // DRAFT/PROPOSED)
            List<EsMeeting> allPrevMeetings = meetingDao.findAllPreviousByTopicMeeting(
                    meeting.getEsTopicMeetingId(), meeting.getEsMeetingId());
            if (!allPrevMeetings.isEmpty()) {
                List<Long> allPrevIds = allPrevMeetings.stream()
                        .map(EsMeeting::getEsMeetingId).collect(Collectors.toList());
                List<EsMeetingAgendaItem> allPrevItems = agendaItemDao.findByMeetingIds(allPrevIds);

                // Group items by meeting (DAO returns ordered by meetingId, displayOrder)
                Map<Long, List<EsMeetingAgendaItem>> itemsByMtg = new LinkedHashMap<>();
                for (EsMeeting pm : allPrevMeetings) {
                    itemsByMtg.put(pm.getEsMeetingId(), new ArrayList<>());
                }
                for (EsMeetingAgendaItem pi : allPrevItems) {
                    List<EsMeetingAgendaItem> bucket = itemsByMtg.get(pi.getEsMeetingId());
                    if (bucket != null)
                        bucket.add(pi);
                }

                // Build current meeting's occupied topic IDs and titles (suppress from open
                // items)
                Set<Long> currentTopicIds = items.stream()
                        .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED && i.getEsTopicId() != null)
                        .map(EsMeetingAgendaItem::getEsTopicId)
                        .collect(Collectors.toSet());
                Set<String> currentTitles = items.stream()
                        .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED
                                && i.getEsTopicId() == null
                                && i.getTitle() != null && !i.getTitle().isBlank())
                        .map(i -> i.getTitle().trim().toLowerCase())
                        .collect(Collectors.toSet());

                // ── Open Items ──
                // Iterate most-recent-first; first (most recent) occurrence of each
                // topic/title wins. Surface only if that occurrence is POSTPONED,
                // NOT_COVERED, or NEEDS_REVISION. Suppress if already on this meeting.
                Set<Long> seenTopicIds = new HashSet<>();
                Set<String> seenTitles = new HashSet<>();
                List<EsMeetingAgendaItem> open = new ArrayList<>();
                Map<Long, EsMeeting> openMtgMap = new LinkedHashMap<>();
                for (EsMeeting pm : allPrevMeetings) {
                    for (EsMeetingAgendaItem mi : itemsByMtg.getOrDefault(pm.getEsMeetingId(), List.of())) {
                        if (mi.getStatus() == AgendaItemStatus.CANCELLED)
                            continue;
                        Long topicId = mi.getEsTopicId();
                        String normTitle = topicId == null
                                ? (mi.getTitle() != null ? mi.getTitle().trim().toLowerCase() : "")
                                : null;
                        // Dedup: first occurrence (most recent) wins
                        if (topicId != null) {
                            if (!seenTopicIds.add(topicId))
                                continue;
                        } else {
                            if (normTitle == null || normTitle.isEmpty())
                                continue;
                            if (!seenTitles.add(normTitle))
                                continue;
                        }
                        // Only surface actionable statuses
                        if (mi.getStatus() != AgendaItemStatus.POSTPONED
                                && mi.getStatus() != AgendaItemStatus.NOT_COVERED
                                && mi.getStatus() != AgendaItemStatus.NEEDS_REVISION)
                            continue;
                        // Suppress if already on current meeting's agenda
                        if (topicId != null && currentTopicIds.contains(topicId))
                            continue;
                        if (topicId == null && currentTitles.contains(normTitle))
                            continue;
                        open.add(mi);
                        openMtgMap.put(pm.getEsMeetingId(), pm);
                    }
                }
                // Sort: POSTPONED first, then NOT_COVERED, then NEEDS_REVISION
                open.sort((a, b) -> {
                    int rankA = a.getStatus() == AgendaItemStatus.POSTPONED ? 0
                            : a.getStatus() == AgendaItemStatus.NOT_COVERED ? 1 : 2;
                    int rankB = b.getStatus() == AgendaItemStatus.POSTPONED ? 0
                            : b.getStatus() == AgendaItemStatus.NOT_COVERED ? 1 : 2;
                    return Integer.compare(rankA, rankB);
                });
                openItems = open;
                openMeetingById = openMtgMap;

                // ── Copy Section: last 2 previous meetings ──
                copyMeetings = allPrevMeetings.size() > 2
                        ? allPrevMeetings.subList(0, 2)
                        : new ArrayList<>(allPrevMeetings);
                for (EsMeeting cm : copyMeetings) {
                    List<EsMeetingAgendaItem> cmItems = itemsByMtg
                            .getOrDefault(cm.getEsMeetingId(), List.of()).stream()
                            .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED)
                            .collect(Collectors.toList());
                    copyItemsByMeeting.put(cm.getEsMeetingId(), cmItems);
                }

                // ── Batch-load presenters for all candidate items ──
                List<Long> allCandidateIds = new ArrayList<>();
                for (EsMeetingAgendaItem oi : openItems)
                    allCandidateIds.add(oi.getEsMeetingAgendaItemId());
                for (EsMeeting cm : copyMeetings) {
                    for (EsMeetingAgendaItem ci : copyItemsByMeeting.getOrDefault(cm.getEsMeetingId(), List.of())) {
                        allCandidateIds.add(ci.getEsMeetingAgendaItemId());
                    }
                }
                if (!allCandidateIds.isEmpty()) {
                    for (EsAgendaItemPresenter p : presenterDao.findByAgendaItemIds(allCandidateIds)) {
                        prevPresentersByItem
                                .computeIfAbsent(p.getEsMeetingAgendaItemId(), k -> new ArrayList<>())
                                .add(p);
                    }
                }
            }
        }

        List<CuratedAgendaTopicRow> curatedTopicRows = List.of();
        if (canEdit && topicMeeting != null && topicMeeting.getEsTopicId() != null
                && meeting.getEsTopicMeetingId() != null) {
            List<EsTopicCuration> curatedEntries = topicCurationDao.findByCuratorTopicId(topicMeeting.getEsTopicId())
                    .stream()
                    .filter(c -> c.getCuratedTopicId() != null
                            && c.getAgendaCadenceDays() != null
                            && c.getAgendaCadenceDays() > 0)
                    .collect(Collectors.toList());

            if (!curatedEntries.isEmpty()) {
                Set<Long> curatedTopicIds = curatedEntries.stream()
                        .map(EsTopicCuration::getCuratedTopicId)
                        .collect(Collectors.toSet());

                Set<Long> currentAgendaTopicIds = items.stream()
                        .filter(i -> i.getStatus() != AgendaItemStatus.CANCELLED
                                && i.getStatus() != AgendaItemStatus.POSTPONED
                                && i.getEsTopicId() != null)
                        .map(EsMeetingAgendaItem::getEsTopicId)
                        .collect(Collectors.toSet());

                LocalDate referenceDate = meeting.getScheduledStart() != null
                        ? meeting.getScheduledStart().toLocalDate()
                        : LocalDate.now();

                Map<Long, LocalDate> lastAppearedByTopicId = new LinkedHashMap<>();
                List<EsMeeting> seriesMeetings = meetingDao.findByEsTopicMeetingId(meeting.getEsTopicMeetingId());
                List<Long> seriesMeetingIds = seriesMeetings.stream()
                        .map(EsMeeting::getEsMeetingId)
                        .collect(Collectors.toList());
                if (!seriesMeetingIds.isEmpty()) {
                    Map<Long, EsMeeting> meetingById = seriesMeetings.stream()
                            .collect(Collectors.toMap(EsMeeting::getEsMeetingId, m -> m));
                    List<EsMeetingAgendaItem> seriesAgendaItems = agendaItemDao.findByMeetingIds(seriesMeetingIds);
                    for (EsMeetingAgendaItem agendaItem : seriesAgendaItems) {
                        Long topicId = agendaItem.getEsTopicId();
                        if (topicId == null || !curatedTopicIds.contains(topicId)) {
                            continue;
                        }
                        if (agendaItem.getStatus() == AgendaItemStatus.CANCELLED
                                || agendaItem.getStatus() == AgendaItemStatus.POSTPONED) {
                            continue;
                        }
                        EsMeeting sourceMeeting = meetingById.get(agendaItem.getEsMeetingId());
                        if (sourceMeeting == null || sourceMeeting.getScheduledStart() == null) {
                            continue;
                        }
                        LocalDate appearedOn = sourceMeeting.getScheduledStart().toLocalDate();
                        LocalDate previous = lastAppearedByTopicId.get(topicId);
                        if (previous == null || appearedOn.isAfter(previous)) {
                            lastAppearedByTopicId.put(topicId, appearedOn);
                        }
                    }
                }

                List<CuratedAgendaTopicRow> rows = new ArrayList<>();
                for (EsTopicCuration curation : curatedEntries) {
                    EsTopic curatedTopic = topicById.get(curation.getCuratedTopicId());
                    if (curatedTopic == null) {
                        continue;
                    }
                    if (!isTopicAllowedForMeetingHost(curatedTopic, hostTopicSpace)) {
                        continue;
                    }
                    LocalDate lastAppearedOn = lastAppearedByTopicId.get(curation.getCuratedTopicId());
                    Long daysSinceLastAppeared = lastAppearedOn == null
                            ? null
                            : ChronoUnit.DAYS.between(lastAppearedOn, referenceDate);
                    int cadenceDays = curation.getAgendaCadenceDays();
                    boolean overdue = lastAppearedOn == null
                            || (daysSinceLastAppeared != null && daysSinceLastAppeared > cadenceDays);
                    boolean dueSoon = !overdue
                            && daysSinceLastAppeared != null
                            && daysSinceLastAppeared >= Math.max(1, cadenceDays - 7);
                    boolean onCurrentAgenda = currentAgendaTopicIds.contains(curation.getCuratedTopicId());

                    rows.add(new CuratedAgendaTopicRow(
                            curation.getCuratedTopicId(),
                            trimToNull(curation.getTopicAlias()) != null ? curation.getTopicAlias()
                                    : curatedTopic.getTopicName(),
                            cadenceDays,
                            lastAppearedOn,
                            daysSinceLastAppeared,
                            overdue,
                            dueSoon,
                            onCurrentAgenda));
                }

                rows.sort((a, b) -> {
                    int byCadence = Integer.compare(a.cadenceDays, b.cadenceDays);
                    if (byCadence != 0) {
                        return byCadence;
                    }
                    int byOverdue = Boolean.compare(b.isOverdue, a.isOverdue);
                    if (byOverdue != 0) {
                        return byOverdue;
                    }
                    long aDays = a.daysSinceLastAppeared != null ? a.daysSinceLastAppeared : Long.MAX_VALUE;
                    long bDays = b.daysSinceLastAppeared != null ? b.daysSinceLastAppeared : Long.MAX_VALUE;
                    int byRecency = Long.compare(bDays, aDays);
                    if (byRecency != 0) {
                        return byRecency;
                    }
                    String aName = a.topicName != null ? a.topicName.toLowerCase() : "";
                    String bName = b.topicName != null ? b.topicName.toLowerCase() : "";
                    return aName.compareTo(bName);
                });
                curatedTopicRows = rows;
            }
        }

        // Compute current user's INVITED presenter records for the response banner
        Map<Long, EsMeetingAgendaItem> itemById = new LinkedHashMap<>();
        for (EsMeetingAgendaItem i : items) {
            itemById.put(i.getEsMeetingAgendaItemId(), i);
        }
        List<EsAgendaItemPresenter> myInvitations = new ArrayList<>();
        if (user != null && user.getUserId() != null) {
            for (List<EsAgendaItemPresenter> ps : presentersByItem.values()) {
                for (EsAgendaItemPresenter inv : ps) {
                    if (inv.getStatus() == EsAgendaItemPresenter.PresenterStatus.INVITED
                            && user.getUserId().equals(inv.getUserId())) {
                        myInvitations.add(inv);
                    }
                }
            }
        }

        // Meeting-series registration status for the header action (mirrors the
        // Register/Unregister control on the topic page, but anonymous visitors can
        // also request access here without signing in first).
        boolean showMeetingRegister = topicMeeting != null;
        boolean viewerRegisteredForMeeting = false;
        String registerAnonymousUrl = null;
        if (topicMeeting != null) {
            if (user != null) {
                Optional<EsTopicMeetingMember> membership = topicMeetingMemberDao.findByMeetingIdAndUserOrEmail(
                        topicMeeting.getEsTopicMeetingId(), user.getUserId(), user.getEmailNormalized());
                viewerRegisteredForMeeting = membership.isPresent()
                        && (membership.get().getMembershipStatus() == EsTopicMeetingMember.MembershipStatus.REQUESTED
                                || membership.get()
                                        .getMembershipStatus() == EsTopicMeetingMember.MembershipStatus.APPROVED);
            } else {
                EsTopic seriesTopic = topicById.get(topicMeeting.getEsTopicId());
                if (seriesTopic != null && trimToNull(seriesTopic.getTopicCode()) != null) {
                    Optional<EsCampaign> campaign = campaignDao.findMostRecentActive();
                    if (campaign.isPresent()) {
                        registerAnonymousUrl = contextPath + "/registerForMeeting/"
                                + URLEncoder.encode(campaign.get().getCampaignCode(), StandardCharsets.UTF_8) + "/"
                                + URLEncoder.encode(seriesTopic.getTopicCode(), StandardCharsets.UTF_8);
                    }
                }
            }
        }

        response.setContentType("text/html;charset=UTF-8");

        AiraPage page = InteropAiraPageFactory.base(request, orEmpty(meeting.getMeetingName()) + " - Agenda")
                .applicationSubtitle("Agenda")
                .mainClass("aira-main")
                .addLocalStylesheet("/css/agenda.css")
                .context(InteropAiraPageFactory.topicsMeetingsContext(
                        hostTopicSpace != null ? hostTopicSpace.getSpaceName() : "InteropHub",
                        hostTopicSpace != null ? hostTopicSpace.getSpaceCode() : null,
                        false,
                        true))
                .build();

        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--wide aira-stack\">");

            // Cancellation banner
            if (isCancelled) {
                out.println("      <div class=\"aira-alert aira-alert--danger\">");
                out.println("        <p class=\"aira-alert__title\">Cancelled</p>");
                if (meeting.getCancellationReason() != null && !meeting.getCancellationReason().isBlank()) {
                    out.println("        <p>" + escapeHtml(meeting.getCancellationReason()) + "</p>");
                }
                out.println("      </div>");
            }

            // Messages
            if (suggestBanner != null) {
                out.println("      <div class=\"aira-alert aira-alert--info aira-no-print\" id=\""
                        + ANCHOR_SUGGESTION + "\"><p>" + suggestBanner
                        + "</p></div>");
            }
            if (errorMsg != null) {
                out.println("      <div class=\"aira-alert aira-alert--error aira-no-print\"><p>"
                        + escapeHtml(errorMsg) + "</p></div>");
            }
            if (loginHintMismatch != null) {
                out.println("      <div class=\"aira-alert aira-alert--warning aira-no-print\">");
                out.println("        <p><strong>Wrong account?</strong> This invitation was sent to"
                        + " <strong>" + escapeHtml(loginHintMismatch) + "</strong>."
                        + " You are currently signed in as <strong>"
                        + escapeHtml(user.getEmailNormalized()) + "</strong>."
                        + " Sign in with the correct account to respond to this invitation.</p>");
                out.println("      </div>");
            }

            // --- YOUR AGENDA ITEMS BANNER ---
            if (!myInvitations.isEmpty()) {
                out.println("      <section class=\"aira-panel aira-no-print\" id=\"" + ANCHOR_INVITATIONS
                        + "\" aria-label=\"Your agenda items\">");
                out.println("        <div class=\"aira-stack aira-stack--compact\">");
                for (EsAgendaItemPresenter inv : myInvitations) {
                    EsMeetingAgendaItem invItem = itemById.get(inv.getEsMeetingAgendaItemId());
                    if (invItem == null)
                        continue;
                    EsTopic invTopic = invItem.getEsTopicId() != null ? topicById.get(invItem.getEsTopicId()) : null;
                    String invTitle = invItem.getTitle() != null ? invItem.getTitle() : "Agenda Item";
                    String invName = (invTopic != null ? escapeHtml(invTopic.getTopicName()) + " &rsaquo; " : "")
                            + escapeHtml(invTitle);
                    out.println("          <div class=\"aira-cluster agenda-invitation\">");
                    out.println("                <span>You're invited to present <strong>" + invName
                            + "</strong></span>");
                    // Accept form
                    out.println("                <form method=\"post\" action=\"" + contextPath
                            + "/es/agenda\" class=\"aira-inline-form\">");
                    out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println("                  <input type=\"hidden\" name=\"action\" value=\"presenterAccept\">");
                    out.println("                  <input type=\"hidden\" name=\"presenterId\" value=\""
                            + inv.getEsAgendaItemPresenterId() + "\">");
                    if (editOverride)
                        out.println("                  <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println("                  <select class=\"aira-select\" name=\"presenterRole\""
                            + " aria-label=\"Your role\">");
                    for (EsAgendaItemPresenter.PresenterRole r : EsAgendaItemPresenter.PresenterRole.values()) {
                        boolean sel = r == inv.getPresenterRole();
                        out.println("                    <option value=\"" + r.name() + "\"" + (sel ? " selected" : "")
                                + ">" + escapeHtml(titleCase(r.name())) + "</option>");
                    }
                    out.println("                  </select>");
                    out.println(
                            "                  <button type=\"submit\" class=\"aira-button aira-button--success aira-button--small\">Accept</button>");
                    out.println("                </form>");
                    // Decline form
                    out.println("                <form method=\"post\" action=\"" + contextPath
                            + "/es/agenda\" class=\"aira-inline-form\">");
                    out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                  <input type=\"hidden\" name=\"action\" value=\"presenterDecline\">");
                    out.println("                  <input type=\"hidden\" name=\"presenterId\" value=\""
                            + inv.getEsAgendaItemPresenterId() + "\">");
                    if (editOverride)
                        out.println("                  <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println(
                            "                  <input class=\"aira-input\" type=\"text\" name=\"responseNote\" placeholder=\"Reason (optional)\" aria-label=\"Reason for declining (optional)\">");
                    out.println(
                            "                  <button type=\"submit\" class=\"aira-button aira-button--danger aira-button--small\">Decline</button>");
                    out.println("                </form>");
                    out.println("          </div>");
                }
                out.println("        </div>");
                out.println("      </section>");
            }

            out.println("      <div class=\"aira-right-rail-layout\">");
            out.println("        <div class=\"aira-stack\">");

            // --- PAGE HEADER: title, previous/next nav, meeting registration ---
            out.println("          <div class=\"aira-page-header\" id=\"" + ANCHOR_TITLE + "\">");
            out.println("            <div>");
            out.println("              <div class=\"aira-cluster\">");
            if (previousMeeting != null) {
                out.println(
                        "                <a class=\"aira-button aira-button--tertiary aira-button--small\" href=\""
                                + contextPath + "/es/agenda?meetingId=" + previousMeeting.getEsMeetingId()
                                + "\">&laquo; Previous</a>");
            }
            if (canEdit) {
                out.println("                <h1 id=\"meeting-name-display\" class=\"aira-page-title click-to-edit\""
                        + " onclick=\"esShowEdit('meeting-name')\" title=\"Click to edit the name\">"
                        + escapeHtml(orEmpty(meeting.getMeetingName())) + "</h1>");
                out.println(
                        "              <form id=\"meeting-name-form\" class=\"aira-inline-form aira-no-print\" method=\"post\" action=\""
                                + contextPath + "/es/agenda\" style=\"display:none\">");
                out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                        + meeting.getEsMeetingId() + "\">");
                out.println("                <input type=\"hidden\" name=\"action\" value=\"updateMeetingName\">");
                if (editOverride)
                    out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                out.println("                <input class=\"aira-input\" type=\"text\" name=\"name\" aria-label=\"Meeting name\" value=\""
                        + escapeHtml(orEmpty(meeting.getMeetingName())) + "\" required size=\"40\">");
                out.println(
                        "                <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                out.println(
                        "                <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-name')\">Cancel</button>");
                out.println("              </form>");
            } else {
                out.println("                <h1 class=\"aira-page-title\">"
                        + escapeHtml(orEmpty(meeting.getMeetingName())) + "</h1>");
            }
            if (nextMeeting != null) {
                out.println(
                        "                <a class=\"aira-button aira-button--tertiary aira-button--small\" href=\""
                                + contextPath + "/es/agenda?meetingId=" + nextMeeting.getEsMeetingId()
                                + "\">Next &raquo;</a>");
            }
            out.println("              </div>");
            out.println("            </div>");
            if (showMeetingRegister) {
                out.println("            <div class=\"aira-topic-actions\">");
                if (user != null) {
                    out.println(
                            "              <span class=\"aira-badge aira-badge--success\" id=\"meeting-register-status\" style=\""
                                    + (viewerRegisteredForMeeting ? "" : "display:none")
                                    + "\">&#10003; Registered</span>");
                    String registerClass = viewerRegisteredForMeeting
                            ? "aira-button aira-button--tertiary"
                            : "aira-button aira-button--primary";
                    String registerLabel = viewerRegisteredForMeeting ? "Unregister" : "Register for Meeting";
                    out.println("              <button type=\"button\" id=\"meeting-register-toggle\" class=\""
                            + registerClass + "\" data-registered=\""
                            + (viewerRegisteredForMeeting ? "1" : "0") + "\">" + registerLabel + "</button>");
                } else if (registerAnonymousUrl != null) {
                    out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                            + escapeHtml(registerAnonymousUrl) + "\">Request to Join</a>");
                }
                out.println("            </div>");
            }
            out.println("          </div>");
            // The time zone line says once that the zone changed; that must be seen even
            // while the details are folded.
            boolean timeZoneNotice = TimeZoneLine.hasNotice(request);
            if (timeZoneNotice) {
                TimeZoneLine.write(out, request, timeZone, user != null);
            }

            // Requires self_signed_at specifically, not just a matching attendance row -
            // a staff-observed-only record must not read back as "you're registered"
            // (docs/meeting-attendance-console-design.md: observation supplements
            // attendance but never replaces participant self-confirmation).
            boolean viewerIsRegistered = attendanceViewerEmail != null
                    && meetingAttendees.stream()
                            .anyMatch(a -> a.getSelfSignedAt() != null
                                    && attendanceViewerEmail.equalsIgnoreCase(a.getEmailNormalized()));

            // Build the /attend/ URL using the topic code from the meeting series topic
            EsTopic meetingSeriesTopic = (topicMeeting != null && topicMeeting.getEsTopicId() != null)
                    ? topicById.get(topicMeeting.getEsTopicId())
                    : null;
            String attendUrl = null;
            if (meetingSeriesTopic != null && meetingSeriesTopic.getTopicCode() != null) {
                attendUrl = contextPath + "/attend/"
                        + URLEncoder.encode(meetingSeriesTopic.getTopicCode(), StandardCharsets.UTF_8);
                if (meeting.getMeetingKey() != null) {
                    attendUrl += "/" + URLEncoder.encode(meeting.getMeetingKey(), StandardCharsets.UTF_8);
                }
            }

            // --- MEETING DETAILS: folded to one summary line (agenda-fold.js) ---
            String viewerTimeDisplay = startTimeDisplay.isEmpty() ? ""
                    : startTimeDisplay + (endTimeDisplay.isEmpty() ? "" : " – " + endTimeDisplay) + " " + tzAbbr;
            boolean signInOffered = isWithinAttendanceWindow && !viewerIsRegistered
                    && (rsvpOpen || meeting.getStatus() == MeetingStatus.IN_SESSION);
            out.println("          <details class=\"aira-panel aira-fold\" data-fold=\"meeting-details\">");
            out.println("            " + meetingSummaryHtml(meeting, dateDisplay, viewerTimeDisplay,
                    rsvpOpen && user != null ? rsvpSummaryText(currentRsvp) : null,
                    meetingAttendees.isEmpty() ? null : meetingAttendees.size(),
                    signInOffered ? attendUrl : null));
            if (!timeZoneNotice) {
                TimeZoneLine.write(out, request, timeZone, user != null);
            }

            // --- METADATA BLOCK ---
            out.println("          <section id=\"" + ANCHOR_DETAILS + "\">");

            // Date (editable)
            if (canEdit) {
                String dateInputVal = meeting.getScheduledStart() != null
                        ? INPUT_DATE_FMT.format(meeting.getScheduledStart().toLocalDate())
                        : "";
                out.println("            <div class=\"aira-field\">");
                out.println("              <span class=\"aira-label\">Date</span>");
                out.println(
                        "              <div id=\"meeting-date-display\" class=\"click-to-edit\" onclick=\"esShowEdit('meeting-date')\" title=\"Click to edit\">"
                                + escapeHtml(dateDisplay) + "</div>");
                out.println(
                        "              <form id=\"meeting-date-form\" class=\"aira-inline-form aira-no-print\" method=\"post\" action=\""
                                + contextPath + "/es/agenda\" style=\"display:none\">");
                out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                        + meeting.getEsMeetingId() + "\">");
                out.println("                <input type=\"hidden\" name=\"action\" value=\"updateMeetingDate\">");
                if (editOverride)
                    out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                out.println("                <span class=\"aira-field-help\">Date in meeting timezone: "
                        + escapeHtml(meetingTzDisplay) + "</span>");
                out.println("                <input class=\"aira-input\" type=\"date\" name=\"date\" value=\""
                        + escapeHtml(dateInputVal) + "\" required>");
                out.println(
                        "                <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                out.println(
                        "                <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-date')\">Cancel</button>");
                out.println("              </form>");
                out.println("            </div>");
            } else {
                out.println("            <div class=\"aira-field\">");
                out.println("              <span class=\"aira-label\">Date</span>");
                out.println("              <div>" + escapeHtml(dateDisplay) + "</div>");
                out.println("            </div>");
            }

            // Time + Timezone (combined click-to-edit)
            String timeDisplay = startTimeDisplay.isEmpty() ? ""
                    : canEdit ? MeetingTimeFormatter.organizerTimes(meeting.getScheduledStart(),
                            meeting.getScheduledEnd(), meetingTzDisplay, viewerZone)
                    : (endTimeDisplay.isEmpty() ? startTimeDisplay + " " + tzAbbr
                            : startTimeDisplay + " – " + endTimeDisplay + " " + tzAbbr);
            {
                out.println("            <div class=\"aira-field\">");
                out.println("              <span class=\"aira-label\">Time</span>");
                if (canEdit) {
                    out.println("              <div id=\"meeting-time-display\" class=\"click-to-edit\""
                            + " onclick=\"esShowEdit('meeting-time')\" title=\"Click to edit the time or the meeting's time zone\">"
                            + escapeHtml(timeDisplay.isEmpty() ? "Not set" : timeDisplay) + "</div>");
                } else {
                    out.println("              <div id=\"meeting-time-display\">"
                            + escapeHtml(timeDisplay.isEmpty() ? "Not set" : timeDisplay) + "</div>");
                }
                boolean interopHubInvites = meeting.isCalendarManagedByInteropHub();
                if (!timeDisplay.isEmpty() && !isCancelled && EsMeetingCalendarServlet.offered(meeting)) {
                    out.println("              <div class=\"aira-no-print\"><a class=\"aira-inline-link\" href=\""
                            + escapeHtml(EsMeetingCalendarServlet.href(contextPath, meeting.getEsMeetingId()))
                            + "\" download>Add to my calendar</a>"
                            + " <span class=\"aira-meta\">(.ics file; it won't change if the meeting does"
                            + (interopHubInvites ? ". InteropHub can email you the invite instead, and an emailed"
                                    + " invite is updated when the meeting changes" : "")
                            + ")</span></div>");
                }
                if (interopHubInvites && !isCancelled && user != null) {
                    renderInviteRequest(out, contextPath, meeting, user, editOverride);
                }
                if (isEditor && !isCancelled) {
                    renderCalendarManagementField(out, contextPath, meeting, editOverride);
                    renderInviteLog(out, meeting);
                }
                if (canEdit) {
                    String startInput = meeting.getScheduledStart() != null
                            ? INPUT_TIME_FMT.format(meeting.getScheduledStart().toLocalTime())
                            : "";
                    String endInput = meeting.getScheduledEnd() != null
                            ? INPUT_TIME_FMT.format(meeting.getScheduledEnd().toLocalTime())
                            : "";
                    out.println("              <form id=\"meeting-time-form\" class=\"aira-form aira-no-print\""
                            + " method=\"post\" action=\"" + contextPath + "/es/agenda\" style=\"display:none\">");
                    out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                <input type=\"hidden\" name=\"action\" value=\"updateMeetingTimeAndTimezone\">");
                    if (editOverride)
                        out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println("                <span class=\"aira-field-help\">Start and end are in the meeting's time zone, "
                            + escapeHtml(ViewerTimeZones.label(meetingTzDisplay)) + "." + "</span>");
                    out.println("                <div class=\"aira-field-row\">");
                    out.println(
                            "                  <label>Start <input class=\"aira-input\" type=\"time\" name=\"startTime\" value=\""
                                    + escapeHtml(startInput) + "\" required></label>");
                    out.println(
                            "                  <label>End <input class=\"aira-input\" type=\"time\" name=\"endTime\" value=\""
                                    + escapeHtml(endInput) + "\"></label>");
                    out.println("                  <label>Meeting Timezone "
                            + renderTimezoneSelect("meetingTimezone", meetingTzDisplay) + "</label>");
                    out.println("                </div>");
                    out.println("                <div class=\"aira-action-group\">");
                    out.println(
                            "                  <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                    out.println(
                            "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-time')\">Cancel</button>");
                    out.println("                </div>");
                    out.println("              </form>");
                }
                out.println("            </div>");
            }

            // Meeting status (click-to-edit for editors with available transitions)
            List<MeetingStatus> statusTransitions = (isEditor && !isCancelled)
                    ? validMeetingTransitions(meeting.getStatus())
                    : List.of();
            boolean finalizeBlocked = statusTransitions.contains(MeetingStatus.FINALIZED)
                    && isFinalizeBlocked(items);
            boolean completionAllowed = !statusTransitions.contains(MeetingStatus.COMPLETED)
                    || isMeetingStarted(meeting);
            out.println("            <div class=\"aira-field aira-no-print\">");
            out.println("              <span class=\"aira-label\">Status</span>");
            String statusBadgeVariant = meetingStatusBadgeVariant(meeting.getStatus());
            String statusLabelText = titleCase(meeting.getStatus().name());
            if (!statusTransitions.isEmpty()) {
                out.println("              <span id=\"meeting-status-display\" class=\"aira-badge "
                        + statusBadgeVariant
                        + " click-to-edit\" onclick=\"esShowEdit('meeting-status')\" title=\"Click to change status\">"
                        + escapeHtml(statusLabelText) + "</span>");
                out.println(
                        "              <div id=\"meeting-status-form\" class=\"aira-action-group aira-no-print\" style=\"display:none\">");
                for (MeetingStatus ts : statusTransitions) {
                    out.println("                <form method=\"post\" action=\"" + contextPath
                            + "/es/agenda\" style=\"display:contents\">");
                    out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                  <input type=\"hidden\" name=\"action\" value=\"updateMeetingStatus\">");
                    out.println("                  <input type=\"hidden\" name=\"targetStatus\" value=\"" + ts.name()
                            + "\">");
                    if (editOverride)
                        out.println("                  <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    if (ts == MeetingStatus.FINALIZED) {
                        out.println(
                                "                  <button id=\"meeting-status-finalize\" class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\""
                                        + (finalizeBlocked ? " disabled" : "")
                                        + " onclick=\"return confirm('Finalize this meeting?')\">Finalize</button>");
                    } else if (ts == MeetingStatus.COMPLETED) {
                        if (!completionAllowed) {
                            out.println(
                                    "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\" disabled title=\"Meeting has not started yet\">Complete</button>");
                        } else {
                            out.println(
                                    "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\" onclick=\"return confirm('Mark this meeting as complete?')\">Complete</button>");
                        }
                    } else if (ts == MeetingStatus.CANCELLED) {
                        out.println(
                                "                  <input class=\"aira-input\" type=\"text\" name=\"cancellationReason\" placeholder=\"Cancellation reason (optional)\" size=\"20\">");
                        out.println(
                                "                  <button class=\"aira-button aira-button--danger aira-button--small\" type=\"submit\" onclick=\"return confirm('Cancel this meeting?')\">Cancel Meeting</button>");
                    } else {
                        out.println(
                                "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">"
                                        + escapeHtml(titleCase(ts.name())) + "</button>");
                    }
                    out.println("                </form>");
                }
                if (statusTransitions.contains(MeetingStatus.FINALIZED)) {
                    out.println(
                            "                <span id=\"meeting-status-finalize-help\" class=\"aira-field-help\""
                                    + (finalizeBlocked ? "" : " hidden") + ">All active items must be accepted before finalizing.</span>");
                }
                out.println(
                        "                <button class=\"aira-button aira-button--tertiary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-status')\">Close</button>");
                out.println("              </div>");
            } else {
                out.println("              <span class=\"aira-badge " + statusBadgeVariant + "\">"
                        + escapeHtml(statusLabelText) + "</span>");
            }
            out.println("            </div>");

            out.println("          </section>"); // end meta panel

            // --- DESCRIPTION / MEETING INFORMATION ---
            boolean hasDescription = meeting.getMeetingDescription() != null
                    && !meeting.getMeetingDescription().isBlank();
            boolean hasOnlineMeetingUrl = meeting.getOnlineMeetingUrl() != null
                    && !meeting.getOnlineMeetingUrl().isBlank();
            boolean hasOnlineMeetingDetails = meeting.getOnlineMeetingDetails() != null
                    && !meeting.getOnlineMeetingDetails().isBlank();
            boolean hasSeriesLink = meeting.getEsTopicMeetingId() != null;
            User designatedChairUser = meeting.getDesignatedChairUserId() != null
                    ? userDao.findById(meeting.getDesignatedChairUserId()).orElse(null)
                    : null;
            User designatedScribeUser = meeting.getDesignatedScribeUserId() != null
                    ? userDao.findById(meeting.getDesignatedScribeUserId()).orElse(null)
                    : null;
            boolean hasChair = designatedChairUser != null;
            boolean hasScribe = designatedScribeUser != null;
            if (hasDescription || canEdit || hasOnlineMeetingUrl || hasSeriesLink || hasChair || hasScribe) {
                out.println("          <section id=\"" + ANCHOR_INFORMATION + "\">");
                out.println("            <div class=\"aira-cluster aira-cluster--between\">");
                out.println("              <h2 class=\"aira-section-title\">Meeting Information</h2>");
                if (hasSeriesLink) {
                    String allLabel = seriesName != null ? "All " + seriesName + " Meetings" : "All Meetings";
                    out.println(
                            "              <a class=\"aira-button aira-button--secondary aira-button--small\" href=\""
                                    + contextPath + "/es/meeting-series?seriesId=" + meeting.getEsTopicMeetingId()
                                    + "\">" + escapeHtml(allLabel) + "</a>");
                }
                out.println("            </div>");
                if (hasDescription) {
                    if (canEdit) {
                        out.println(
                                "            <div id=\"description-display\" class=\"click-to-edit\" onclick=\"esShowEdit('description')\" title=\"Click to edit\">"
                                        + renderPlainText(meeting.getMeetingDescription()) + "</div>");
                    } else {
                        out.println("            <div>" + renderPlainText(meeting.getMeetingDescription())
                                + "</div>");
                    }
                } else if (canEdit) {
                    out.println(
                            "            <span id=\"description-display\" class=\"aira-meta click-to-edit\" onclick=\"esShowEdit('description')\" title=\"Click to add\">No meeting information provided. Click to add.</span>");
                }
                if (canEdit) {
                    out.println(
                            "            <form id=\"description-form\" class=\"aira-form aira-no-print\" method=\"post\" action=\""
                                    + contextPath + "/es/agenda\" style=\"display:none\">");
                    out.println("              <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "              <input type=\"hidden\" name=\"action\" value=\"updateMeetingDescription\">");
                    if (editOverride)
                        out.println("              <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println(
                            "              <textarea class=\"aira-textarea\" name=\"description\" rows=\"4\" placeholder=\"Join information, conference link, etc.\">"
                                    + escapeHtml(orEmpty(meeting.getMeetingDescription())) + "</textarea>");
                    out.println("              <div class=\"aira-action-group\">");
                    out.println(
                            "                <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                    out.println(
                            "                <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('description')\">Cancel</button>");
                    out.println("              </div>");
                    out.println("            </form>");
                }
                // --- ONLINE MEETING LINK ---
                if (canEdit) {
                    String displayUrl = hasOnlineMeetingUrl ? meeting.getOnlineMeetingUrl() : "Add Meeting Link";
                    out.println("            <div class=\"aira-field\">");
                    out.println("              <span class=\"aira-label\">Online Meeting</span>");
                    out.println("              <div id=\"meeting-link-display\" class=\"click-to-edit\""
                            + " onclick=\"esShowEdit('meeting-link')\" title=\"Click to edit\">"
                            + escapeHtml(displayUrl) + "</div>");
                    out.println(
                            "              <form id=\"meeting-link-form\" class=\"aira-form aira-no-print\" method=\"post\" action=\""
                                    + contextPath + "/es/agenda\" style=\"display:none\">");
                    out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                <input type=\"hidden\" name=\"action\" value=\"updateMeetingOnlineInfo\">");
                    if (editOverride)
                        out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println("                <div class=\"aira-field\">");
                    out.println("                  <label>Meeting URL</label>");
                    out.println(
                            "                  <input class=\"aira-input\" type=\"text\" name=\"onlineMeetingUrl\" value=\""
                                    + escapeHtml(orEmpty(meeting.getOnlineMeetingUrl()))
                                    + "\" placeholder=\"https://zoom.us/j/...\">");
                    out.println("                </div>");
                    out.println("                <div class=\"aira-field\">");
                    out.println("                  <label>Connection Details</label>");
                    out.println(
                            "                  <textarea class=\"aira-textarea\" name=\"onlineMeetingDetails\" rows=\"5\" placeholder=\"Dial-in numbers, passcode, etc.\">"
                                    + escapeHtml(orEmpty(meeting.getOnlineMeetingDetails())) + "</textarea>");
                    out.println("                </div>");
                    out.println("                <div class=\"aira-action-group\">");
                    out.println(
                            "                  <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                    out.println(
                            "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-link')\">Cancel</button>");
                    out.println("                </div>");
                    out.println("              </form>");
                    out.println("            </div>");
                } else if (hasOnlineMeetingUrl) {
                    out.println("            <div class=\"aira-action-group\">");
                    out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                            + escapeHtml(meeting.getOnlineMeetingUrl())
                            + "\" target=\"_blank\" rel=\"noopener noreferrer\">Join Online &#8599;</a>");
                    out.println("            </div>");
                    if (hasOnlineMeetingDetails) {
                        out.println("            <details>");
                        out.println("              <summary>More information</summary>");
                        out.println("              <div>" + renderPlainText(meeting.getOnlineMeetingDetails())
                                + "</div>");
                        out.println("            </details>");
                    }
                }

                // --- CHAIR / SCRIBE ---
                if (canEdit) {
                    String rolesDisplay = (hasChair ? "Chair: " + escapeHtml(userDisplayName(designatedChairUser))
                            : "Chair: not set")
                            + " &middot; "
                            + (hasScribe ? "Scribe: " + escapeHtml(userDisplayName(designatedScribeUser))
                                    : "Scribe: not set");
                    out.println("            <div class=\"aira-field\">");
                    out.println("              <div id=\"meeting-roles-display\" class=\"click-to-edit\""
                            + " onclick=\"esShowEdit('meeting-roles')\" title=\"Click to edit\">" + rolesDisplay
                            + "</div>");
                    out.println(
                            "              <form id=\"meeting-roles-form\" class=\"aira-form aira-no-print\" method=\"post\" action=\""
                                    + contextPath + "/es/agenda\" style=\"display:none\">");
                    out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                <input type=\"hidden\" name=\"action\" value=\"updateMeetingRoles\">");
                    if (editOverride)
                        out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println("                <div class=\"aira-field\">");
                    out.println("                  <label for=\"meeting-roles-chair\">Chair</label>");
                    out.println("                  <select class=\"aira-select\" id=\"meeting-roles-chair\" name=\"chairUserId\">");
                    out.println("                    <option value=\"\">&mdash; None &mdash;</option>");
                    for (User candidate : allUsers) {
                        boolean selected = candidate.getUserId() != null
                                && candidate.getUserId().equals(meeting.getDesignatedChairUserId());
                        out.println("                    <option value=\"" + candidate.getUserId() + "\""
                                + (selected ? " selected" : "") + ">" + escapeHtml(userDisplayName(candidate))
                                + "</option>");
                    }
                    out.println("                  </select>");
                    out.println("                </div>");
                    out.println("                <div class=\"aira-field\">");
                    out.println("                  <label for=\"meeting-roles-scribe\">Scribe</label>");
                    out.println("                  <select class=\"aira-select\" id=\"meeting-roles-scribe\" name=\"scribeUserId\">");
                    out.println("                    <option value=\"\">&mdash; None &mdash;</option>");
                    for (User candidate : allUsers) {
                        boolean selected = candidate.getUserId() != null
                                && candidate.getUserId().equals(meeting.getDesignatedScribeUserId());
                        out.println("                    <option value=\"" + candidate.getUserId() + "\""
                                + (selected ? " selected" : "") + ">" + escapeHtml(userDisplayName(candidate))
                                + "</option>");
                    }
                    out.println("                  </select>");
                    out.println("                </div>");
                    out.println("                <div class=\"aira-action-group\">");
                    out.println(
                            "                  <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                    out.println(
                            "                  <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('meeting-roles')\">Cancel</button>");
                    out.println("                </div>");
                    out.println("              </form>");
                    out.println("            </div>");
                } else if (hasChair || hasScribe) {
                    StringBuilder compact = new StringBuilder();
                    if (hasChair) {
                        compact.append("Chair: ").append(escapeHtml(userDisplayName(designatedChairUser)));
                    }
                    if (hasScribe) {
                        if (compact.length() > 0) {
                            compact.append(" &middot; ");
                        }
                        compact.append("Scribe: ").append(escapeHtml(userDisplayName(designatedScribeUser)));
                    }
                    out.println("            <p class=\"aira-meta\">" + compact + "</p>");
                }

                out.println("          </section>");
            }

            // --- RSVP SECTION ---
            // Intent only, separate from attendance - a participant who RSVPs still
            // needs to self-sign when they actually attend
            // (docs/meeting-attendance-console-design.md, Phase 4).
            if (rsvpOpen && user != null) {
                out.println("          <section id=\"" + ANCHOR_RSVP + "\">");
                out.println("            <h2 class=\"aira-section-title\">Will you attend?</h2>");
                out.println("            <div class=\"aira-action-group\">");
                out.println(rsvpButtonForm(contextPath, meeting.getEsMeetingId(), "COMING", "I plan to attend",
                        currentRsvp));
                out.println(
                        rsvpButtonForm(contextPath, meeting.getEsMeetingId(), "MAYBE", "Maybe", currentRsvp));
                out.println(rsvpButtonForm(contextPath, meeting.getEsMeetingId(), "NOT_COMING", "I cannot attend",
                        currentRsvp));
                out.println("            </div>");
                out.println("          </section>");
            }

            // --- ATTENDANCE SECTION ---
            if (isWithinAttendanceWindow) {
                out.println("          <section>");
                out.println("            <h2 class=\"aira-section-title\">Attendance</h2>");
                if (!viewerIsRegistered) {
                    out.println("            <p>Haven't signed in for this meeting yet?</p>");
                    if (attendUrl != null) {
                        out.println("            <a class=\"aira-button aira-button--primary\" href=\""
                                + escapeHtml(attendUrl) + "\">Sign in for this meeting &rarr;</a>");
                    }
                } else {
                    if (!meetingAttendees.isEmpty()) {
                        out.println("            <details data-fold=\"attendance\">");
                        out.println("            <summary>" + meetingAttendees.size() + " registered attendee"
                                + (meetingAttendees.size() == 1 ? "" : "s") + "</summary>");
                        out.println("            <ul>");
                        for (EsMeetingAttendance a : meetingAttendees) {
                            String name = escapeHtml(a.getFirstName()
                                    + (a.getLastName() != null && !a.getLastName().isBlank()
                                            ? " " + a.getLastName()
                                            : ""));
                            String org = (a.getOrganization() != null && !a.getOrganization().isBlank())
                                    ? escapeHtml(a.getOrganization())
                                    : null;
                            out.println("              <li>"
                                    + name
                                    + (org != null ? " &mdash; <span class=\"aira-meta\">" + org + "</span>" : "")
                                    + "</li>");
                        }
                        out.println("            </ul>");
                        out.println("            </details>");
                    }
                }
                out.println("          </section>");
            }
            out.println("          </details>");
            // Right after the section, so it opens (or not) before it is seen.
            out.println("          <script src=\"" + contextPath + "/js/agenda-fold.js\"></script>");

            if (isEditor) {
                out.println("          " + progressLineHtml(contextPath, meeting, items, canEdit, editOverride));
            }

            // --- AGENDA TABLE ---
            out.println("          <div class=\"aira-table-wrap\" id=\"" + ANCHOR_AGENDA + "\">");
            out.println("          <table class=\"aira-table agenda-main-table"
                    + (!canEdit && !isEditor ? " agenda-main-table--readonly" : "") + "\">");
            out.println("            <thead>");
            out.println("              <tr>");
            if (canEdit)
                out.println("                <th class=\"aira-no-print\">Controls</th>");
            out.println("                <th>Topic / Time</th>");
            out.println("                <th>Agenda</th>");
            out.println("                <th>Presenter(s)</th>");
            if (isEditor)
                out.println("                <th class=\"aira-no-print\">Status</th>");
            out.println("              </tr>");
            out.println("            </thead>");
            out.println("            <tbody>");

            // Calculate item time ranges
            Map<Long, String> itemTimeRanges = itemTimeRanges(items, meeting.getScheduledStart(), meetingZone,
                    viewerZone);

            for (int i = 0; i < items.size(); i++) {
                EsMeetingAgendaItem item = items.get(i);
                if (item.getStatus() == AgendaItemStatus.CANCELLED)
                    continue;
                boolean isPostponedItem = item.getStatus() == AgendaItemStatus.POSTPONED;
                if (isPostponedItem && !isEditor)
                    continue;
                boolean meetingInSession = meeting.getStatus() == MeetingStatus.IN_SESSION;
                boolean isCurrentItem = meetingInSession
                        && item.getEsMeetingAgendaItemId().equals(meeting.getCurrentAgendaItemId());
                EsTopicNote itemNote = topicNoteDao.findByAgendaItemId(item.getEsMeetingAgendaItemId())
                        .orElse(null);
                List<EsRecordedOutcome> itemOutcomes = itemNote != null
                        ? recordedOutcomeDao.findByNoteIdOrdered(itemNote.getEsTopicNoteId())
                        : List.of();
                out.println("              <tr id=\"" + agendaItemAnchor(item.getEsMeetingAgendaItemId())
                        + "\" class=\"" + (isCurrentItem ? "agenda-row-current" : "")
                        + "\" data-agenda-item-id=\"" + item.getEsMeetingAgendaItemId() + "\">");

                // Controls column
                if (canEdit) {
                    out.println("                <td class=\"aira-no-print\">");
                    out.println("                  <div class=\"aira-action-group\">");
                    // Move up
                    if (i > 0) {
                        out.println("                  <form method=\"post\" action=\"" + contextPath
                                + "/es/agenda\" style=\"display:inline\">");
                        out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                    <input type=\"hidden\" name=\"action\" value=\"moveItemUp\">");
                        out.println("                    <input type=\"hidden\" name=\"itemId\" value=\""
                                + item.getEsMeetingAgendaItemId() + "\">");
                        if (editOverride)
                            out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        out.println(
                                "                    <button class=\"aira-button aira-button--tertiary aira-button--small\" type=\"submit\" title=\"Move up\">&#8593;</button>");
                        out.println("                  </form>");
                    }
                    // Move down
                    if (i < items.size() - 1) {
                        out.println("                  <form method=\"post\" action=\"" + contextPath
                                + "/es/agenda\" style=\"display:inline\">");
                        out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                    <input type=\"hidden\" name=\"action\" value=\"moveItemDown\">");
                        out.println("                    <input type=\"hidden\" name=\"itemId\" value=\""
                                + item.getEsMeetingAgendaItemId() + "\">");
                        if (editOverride)
                            out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        out.println(
                                "                    <button class=\"aira-button aira-button--tertiary aira-button--small\" type=\"submit\" title=\"Move down\">&#8595;</button>");
                        out.println("                  </form>");
                    }
                    out.println("                  </div>");
                    out.println("                </td>");
                }

                // Topic / Time column
                if (canEdit) {
                    out.println("                <td class=\"click-to-edit\" onclick=\"esShowEdit('item-"
                            + item.getEsMeetingAgendaItemId() + "')\" title=\"Click to edit\">");
                } else {
                    out.println("                <td>");
                }
                EsTopic linkedTopic = item.getEsTopicId() != null ? topicById.get(item.getEsTopicId()) : null;
                String currentTopicBadge = "<span class=\"agenda-current-badge\">Current topic</span>";
                if (linkedTopic != null && !canEdit) {
                    out.println("          <div class=\"agenda-item-title\"><a href=\"" + contextPath
                            + "/es/topic/" + item.getEsTopicId() + "\" class=\"agenda-topic-link\">"
                            + escapeHtml(orEmpty(item.getTitle())) + "</a> " + currentTopicBadge + "</div>");
                } else {
                    out.println("          <div class=\"agenda-item-title\">" + escapeHtml(orEmpty(item.getTitle()))
                            + " " + currentTopicBadge + "</div>");
                }
                if (isWithinAttendanceWindow && linkedTopic != null) {
                    TopicEngagementSummary eng = engagementByTopicId.get(item.getEsTopicId());
                    if (eng != null) {
                        StringBuilder engLine = new StringBuilder();
                        if (eng.viewerFollows) {
                            engLine.append(
                                    "<span class=\"agenda-topic-following-indicator\">&#9733; Following</span> &middot; ");
                        }
                        engLine.append(eng.totalFollowerCount).append(" following &middot; ")
                                .append(eng.attendeeFollowerCount).append(" here today");
                        out.println("          <div class=\"agenda-topic-engagement\">" + engLine + "</div>");
                    }
                }
                out.println("          <div data-agenda-time>"
                        + itemTimeHtml(item, itemTimeRanges.get(item.getEsMeetingAgendaItemId())) + "</div>");
                out.println("                </td>");

                // Agenda text column
                out.println("                <td>");
                if (canEdit) {
                    out.println("                  <div id=\"item-" + item.getEsMeetingAgendaItemId()
                            + "-display\" class=\"click-to-edit\" onclick=\"esShowEdit('item-"
                            + item.getEsMeetingAgendaItemId() + "')\" title=\"Click to edit\">");
                    if (item.getAgendaMarkdown() != null && !item.getAgendaMarkdown().isBlank()) {
                        out.println("                    <div class=\"agenda-item-text\">"
                                + renderPlainText(item.getAgendaMarkdown()) + "</div>");
                    } else {
                        out.println("                    <span class=\"aira-meta\">Click to edit...</span>");
                    }
                    renderAgendaItemLink(out, item);
                    out.println("                  </div>");
                    out.println("                  <form id=\"item-" + item.getEsMeetingAgendaItemId()
                            + "-form\" class=\"aira-form aira-no-print\" method=\"post\" action=\""
                            + contextPath + "/es/agenda\" style=\"display:none\">");
                    out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                    <input type=\"hidden\" name=\"action\" value=\"updateAgendaItem\">");
                    out.println("                    <input type=\"hidden\" name=\"itemId\" value=\""
                            + item.getEsMeetingAgendaItemId() + "\">");
                    if (editOverride)
                        out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    EsTopic editLinkedTopic = item.getEsTopicId() != null ? topicById.get(item.getEsTopicId()) : null;
                    if (editLinkedTopic != null) {
                        out.println("                    <div class=\"aira-meta\">Linked to: <a href=\""
                                + contextPath + "/es/topic/" + item.getEsTopicId() + "\" target=\"_blank\">"
                                + escapeHtml(orEmpty(editLinkedTopic.getTopicName())) + "</a></div>");
                    }
                    out.println("                    <input class=\"aira-input\" type=\"text\" name=\"title\" value=\""
                            + escapeHtml(orEmpty(item.getTitle())) + "\" placeholder=\"Title\" size=\"30\">");
                    out.println(
                            "                    <textarea class=\"aira-textarea\" name=\"agendaMarkdown\" rows=\"2\" placeholder=\"Agenda text\">"
                                    + escapeHtml(orEmpty(item.getAgendaMarkdown())) + "</textarea>");
                    out.println("                    <div class=\"aira-cluster\">");
                    out.println(
                            "                      <input class=\"aira-input\" type=\"url\" name=\"linkUrl\" value=\""
                                    + escapeHtml(orEmpty(item.getLinkUrl()))
                                    + "\" placeholder=\"Link URL (optional)\">");
                    out.println(
                            "                      <input class=\"aira-input\" type=\"text\" name=\"linkTitle\" value=\""
                                    + escapeHtml(orEmpty(item.getLinkTitle()))
                                    + "\" placeholder=\"Link title\">");
                    out.println("                    </div>");
                    out.println("                    <div class=\"aira-cluster\">");
                    out.println(
                            "                      <input class=\"aira-input\" type=\"number\" name=\"timeMinutes\" value=\""
                                    + (item.getTimeMinutes() != null ? item.getTimeMinutes() : "")
                                    + "\" min=\"0\" max=\"480\" style=\"width:4.5rem\">");
                    out.println("                      <span>min</span>");
                    out.println("                    </div>");
                    out.println("                    <div class=\"aira-action-group\">");
                    out.println(
                            "                      <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
                    out.println(
                            "                      <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideEdit('item-"
                                    + item.getEsMeetingAgendaItemId() + "')\">Cancel</button>");
                    out.println("                    </div>");
                    out.println("                  </form>");
                } else {
                    if (item.getAgendaMarkdown() != null && !item.getAgendaMarkdown().isBlank()) {
                        out.println("                  <div class=\"agenda-item-text\">"
                                + renderPlainText(item.getAgendaMarkdown()) + "</div>");
                    }
                    renderAgendaItemLink(out, item);
                }
                out.println("                  <div id=\"agenda-attachments-" + item.getEsMeetingAgendaItemId()
                        + "\">" + MeetingAttachmentRenderer.agenda(contextPath,
                                attachmentsByItem.getOrDefault(item.getEsMeetingAgendaItemId(), List.of())) + "</div>");
                out.println("                  <div class=\"agenda-notes\" id=\"agenda-notes-"
                        + item.getEsMeetingAgendaItemId() + "\">"
                        + buildNotesInnerHtml(itemNote, isCurrentItem) + "</div>");
                out.println("                  <div class=\"agenda-outcomes\" id=\"agenda-outcomes-"
                        + item.getEsMeetingAgendaItemId() + "\">"
                        + buildOutcomesInnerHtml(itemOutcomes) + "</div>");
                out.println("                </td>");

                // Presenter(s) column
                out.println("                <td>");
                List<EsAgendaItemPresenter> pList = presentersByItem.getOrDefault(
                        item.getEsMeetingAgendaItemId(), List.of());
                // Build set of active presenter emails on this item (for deduplication in
                // quick-pick)
                Set<String> activeEmailsOnItem = new HashSet<>();
                for (EsAgendaItemPresenter p : pList) {
                    if (p.getStatus() != EsAgendaItemPresenter.PresenterStatus.REMOVED
                            && p.getStatus() != EsAgendaItemPresenter.PresenterStatus.DECLINED
                            && p.getEmailNormalized() != null) {
                        activeEmailsOnItem.add(p.getEmailNormalized());
                    }
                }
                // Render each presenter
                for (EsAgendaItemPresenter p : pList) {
                    if (p.getStatus() == EsAgendaItemPresenter.PresenterStatus.REMOVED) {
                        continue;
                    }
                    String pName = presenterDisplayName(p, presenterUsers);
                    String pStatusLabel = titleCase(p.getStatus().name());
                    String pId = "pres-" + p.getEsAgendaItemPresenterId();
                    if (canEdit) {
                        out.println("                  <div class=\"agenda-presenter\">");
                        out.println(
                                "                    <span class=\"click-to-edit\" onclick=\"esShowPresEdit('"
                                        + pId + "')\">"
                                        + escapeHtml(pName) + " <span class=\"aira-meta\">("
                                        + escapeHtml(pStatusLabel) + ")</span></span>");
                        out.println("                    <dialog id=\"" + pId
                                + "-panel\" class=\"aira-dialog aira-no-print\">");
                        // Role form
                        out.println("                      <form method=\"post\" action=\"" + contextPath
                                + "/es/agenda\" class=\"aira-inline-form\">");
                        out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                <input type=\"hidden\" name=\"action\" value=\"updatePresenterRole\">");
                        out.println("                <input type=\"hidden\" name=\"presenterId\" value=\""
                                + p.getEsAgendaItemPresenterId() + "\">");
                        if (editOverride)
                            out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        out.println(
                                "                        <label>Role: <select class=\"aira-select\" name=\"presenterRole\">");
                        for (EsAgendaItemPresenter.PresenterRole r : EsAgendaItemPresenter.PresenterRole.values()) {
                            String sel = r == p.getPresenterRole() ? " selected" : "";
                            out.println("                          <option value=\"" + r.name() + "\"" + sel + ">"
                                    + escapeHtml(titleCase(r.name())) + "</option>");
                        }
                        out.println("                        </select></label>");
                        out.println(
                                "                        <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">Save Role</button>");
                        out.println("                      </form>");
                        // Accept form (if not already accepted)
                        if (p.getStatus() != EsAgendaItemPresenter.PresenterStatus.ACCEPTED) {
                            out.println("                      <form method=\"post\" action=\"" + contextPath
                                    + "/es/agenda\" style=\"display:inline\">");
                            out.println("                        <input type=\"hidden\" name=\"meetingId\" value=\""
                                    + meeting.getEsMeetingId() + "\">");
                            out.println(
                                    "                        <input type=\"hidden\" name=\"action\" value=\"acceptPresenter\">");
                            out.println("                        <input type=\"hidden\" name=\"presenterId\" value=\""
                                    + p.getEsAgendaItemPresenterId() + "\">");
                            if (editOverride)
                                out.println(
                                        "                        <input type=\"hidden\" name=\"edit\" value=\"true\">");
                            out.println(
                                    "                        <button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\">Accept</button>");
                            out.println("                      </form>");
                        }
                        // Remove form
                        out.println("                      <form method=\"post\" action=\"" + contextPath
                                + "/es/agenda\" style=\"display:inline\">");
                        out.println("                        <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                        <input type=\"hidden\" name=\"action\" value=\"removePresenter\">");
                        out.println("                        <input type=\"hidden\" name=\"presenterId\" value=\""
                                + p.getEsAgendaItemPresenterId() + "\">");
                        if (editOverride)
                            out.println("                        <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        out.println(
                                "                        <button class=\"aira-button aira-button--danger aira-button--small\" type=\"submit\" onclick=\"return confirm('Remove this presenter?')\">Remove</button>");
                        out.println("                      </form>");
                        out.println("                      <div class=\"aira-action-group\">");
                        out.println(
                                "                        <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHidePresEdit('"
                                        + pId + "')\">Close</button>");
                        out.println("                      </div>");
                        out.println("                    </dialog>"); // end panel
                        out.println("                  </div>"); // end agenda-presenter
                    } else {
                        // View mode: just show name and status for editors
                        String statusSuffix = isEditor ? " (" + pStatusLabel + ")" : "";
                        out.println("                  <div class=\"agenda-presenter\">" + escapeHtml(pName)
                                + escapeHtml(statusSuffix) + "</div>");
                    }
                }
                // Add Presenter UI (canEdit only)
                if (canEdit) {
                    String addPanelId = "add-pres-" + item.getEsMeetingAgendaItemId();
                    out.println("                  <div class=\"aira-no-print\">");
                    out.println(
                            "                    <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esShowAddPres('"
                                    + addPanelId + "')\">+ Add Presenter</button>");
                    out.println("                  </div>");
                    out.println("                  <dialog id=\"" + addPanelId
                            + "\" class=\"aira-dialog aira-no-print\">");

                    // --- Role Picker ---
                    out.println("                    <div class=\"role-picker-row\">");
                    out.println("                      <span class=\"aira-label\">Role:</span>");
                    out.println("                      <div class=\"aira-cluster\">");
                    boolean firstRole = true;
                    for (EsAgendaItemPresenter.PresenterRole presRole : EsAgendaItemPresenter.PresenterRole.values()) {
                        String roleOptLabel = titleCase(presRole.name());
                        String activeClass = firstRole ? " role-option-active" : "";
                        out.println(
                                "                        <button type=\"button\" class=\"aira-button aira-button--tertiary aira-button--small role-option"
                                        + activeClass + "\""
                                        + " onclick=\"esOnPresRoleChange('" + addPanelId + "','" + presRole.name()
                                        + "',this)\">" + escapeHtml(roleOptLabel) + "</button>");
                        firstRole = false;
                    }
                    out.println("                      </div>");
                    out.println("                    </div>");

                    // --- Quick Pick: Myself ---
                    if (user.getEmail() != null) {
                        String myEmailNorm = user.getEmail().trim().toLowerCase();
                        if (!activeEmailsOnItem.contains(myEmailNorm)) {
                            String myName = user.getFullName();
                            if (myName == null || myName.isBlank())
                                myName = user.getEmail();
                            out.println("                    <div class=\"aira-stack\">");
                            out.println("                      <div class=\"aira-label\">Quick Add:</div>");
                            out.println("              <form method=\"post\" action=\"" + contextPath
                                    + "/es/agenda\" style=\"display:inline\">");
                            out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                                    + meeting.getEsMeetingId() + "\">");
                            out.println(
                                    "                <input type=\"hidden\" name=\"action\" value=\"addPresenter\">");
                            out.println("                <input type=\"hidden\" name=\"itemId\" value=\""
                                    + item.getEsMeetingAgendaItemId() + "\">");
                            if (user.getUserId() != null)
                                out.println("                <input type=\"hidden\" name=\"userId\" value=\""
                                        + user.getUserId() + "\">");
                            out.println("                <input type=\"hidden\" name=\"email\" value=\""
                                    + escapeHtml(user.getEmail()) + "\">");
                            String myFullName = user.getFullName();
                            if (myFullName != null && !myFullName.isBlank())
                                out.println("                <input type=\"hidden\" name=\"displayName\" value=\""
                                        + escapeHtml(myFullName) + "\">");
                            if (editOverride)
                                out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                            out.println(
                                    "                <input type=\"hidden\" name=\"presenterRole\" class=\"pres-role-input\" value=\"LEAD\">");
                            out.println(
                                    "                <button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\">"
                                            + escapeHtml(myName) + " (me)</button>");
                            out.println("              </form>");
                            out.println("            </div>");
                        }
                    }

                    // --- Quick Pick: From this meeting ---
                    Set<String> shownInMeeting = new HashSet<>();
                    List<EsAgendaItemPresenter> meetingQuickPicks = new ArrayList<>();
                    for (Map.Entry<Long, List<EsAgendaItemPresenter>> entry : presentersByItem.entrySet()) {
                        if (entry.getKey().equals(item.getEsMeetingAgendaItemId()))
                            continue;
                        for (EsAgendaItemPresenter qp : entry.getValue()) {
                            if (qp.getStatus() == EsAgendaItemPresenter.PresenterStatus.REMOVED
                                    || qp.getStatus() == EsAgendaItemPresenter.PresenterStatus.DECLINED)
                                continue;
                            if (qp.getEmailNormalized() == null)
                                continue;
                            if (activeEmailsOnItem.contains(qp.getEmailNormalized()))
                                continue;
                            if (!shownInMeeting.add(qp.getEmailNormalized()))
                                continue;
                            meetingQuickPicks.add(qp);
                        }
                    }
                    if (!meetingQuickPicks.isEmpty()) {
                        out.println("                    <div class=\"aira-stack\">");
                        out.println("                      <div class=\"aira-label\">From this meeting:</div>");
                        for (EsAgendaItemPresenter qp : meetingQuickPicks) {
                            String qpName = presenterDisplayName(qp, presenterUsers);
                            out.println("              <form method=\"post\" action=\"" + contextPath
                                    + "/es/agenda\" style=\"display:inline\">");
                            out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                                    + meeting.getEsMeetingId() + "\">");
                            out.println(
                                    "                <input type=\"hidden\" name=\"action\" value=\"addPresenter\">");
                            out.println("                <input type=\"hidden\" name=\"itemId\" value=\""
                                    + item.getEsMeetingAgendaItemId() + "\">");
                            if (qp.getUserId() != null)
                                out.println("                <input type=\"hidden\" name=\"userId\" value=\""
                                        + qp.getUserId() + "\">");
                            out.println("                <input type=\"hidden\" name=\"email\" value=\""
                                    + escapeHtml(qp.getEmail()) + "\">");
                            if (qp.getDisplayName() != null)
                                out.println("                <input type=\"hidden\" name=\"displayName\" value=\""
                                        + escapeHtml(qp.getDisplayName()) + "\">");
                            if (editOverride)
                                out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                            out.println(
                                    "                <input type=\"hidden\" name=\"presenterRole\" class=\"pres-role-input\" value=\"LEAD\">");
                            out.println(
                                    "                <button class=\"aira-button aira-button--tertiary aira-button--small\" type=\"submit\">"
                                            + escapeHtml(qpName) + "</button>");
                            out.println("              </form>");
                        }
                        out.println("            </div>");
                    }

                    // --- Quick Pick: Topic Champions ---
                    if (item.getEsTopicId() != null) {
                        List<EsSubscription> champs = championsByTopic.getOrDefault(item.getEsTopicId(), List.of());
                        List<EsSubscription> champPicks = new ArrayList<>();
                        Set<String> shownChamps = new HashSet<>();
                        for (EsSubscription ch : champs) {
                            if (ch.getEmailNormalized() == null)
                                continue;
                            if (activeEmailsOnItem.contains(ch.getEmailNormalized()))
                                continue;
                            if (!shownChamps.add(ch.getEmailNormalized()))
                                continue;
                            champPicks.add(ch);
                        }
                        if (!champPicks.isEmpty()) {
                            out.println("                    <div class=\"aira-stack\">");
                            out.println("                      <div class=\"aira-label\">Topic Champions:</div>");
                            for (EsSubscription ch : champPicks) {
                                String champName = ch.getEmail();
                                if (ch.getUserId() != null) {
                                    User cu = championUserMap.get(ch.getUserId());
                                    if (cu != null && cu.getFullName() != null && !cu.getFullName().isBlank()) {
                                        champName = cu.getFullName();
                                    }
                                }
                                out.println("              <form method=\"post\" action=\"" + contextPath
                                        + "/es/agenda\" style=\"display:inline\">");
                                out.println("                <input type=\"hidden\" name=\"meetingId\" value=\""
                                        + meeting.getEsMeetingId() + "\">");
                                out.println(
                                        "                <input type=\"hidden\" name=\"action\" value=\"addPresenter\">");
                                out.println("                <input type=\"hidden\" name=\"itemId\" value=\""
                                        + item.getEsMeetingAgendaItemId() + "\">");
                                if (ch.getUserId() != null)
                                    out.println("                <input type=\"hidden\" name=\"userId\" value=\""
                                            + ch.getUserId() + "\">");
                                out.println("                <input type=\"hidden\" name=\"email\" value=\""
                                        + escapeHtml(ch.getEmail()) + "\">");
                                if (editOverride)
                                    out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
                                out.println(
                                        "                <input type=\"hidden\" name=\"presenterRole\" class=\"pres-role-input\" value=\"LEAD\">");
                                out.println(
                                        "                <button class=\"aira-button aira-button--tertiary aira-button--small\" type=\"submit\">"
                                                + escapeHtml(champName) + "</button>");
                                out.println("              </form>");
                            }
                            out.println("            </div>");
                        }
                    }

                    // --- Find registered user ---
                    String userSearchId = "pres-user-search-" + item.getEsMeetingAgendaItemId();
                    String userHiddenId = "pres-user-id-" + item.getEsMeetingAgendaItemId();
                    out.println("                    <div class=\"aira-stack\">");
                    out.println("                      <div class=\"aira-label\">Find registered user:</div>");
                    out.println("                      <form method=\"post\" action=\"" + contextPath
                            + "/es/agenda\" class=\"aira-inline-form\">");
                    out.println("                        <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                        <input type=\"hidden\" name=\"action\" value=\"addPresenter\">");
                    out.println("                        <input type=\"hidden\" name=\"itemId\" value=\""
                            + item.getEsMeetingAgendaItemId() + "\">");
                    out.println("                        <input type=\"hidden\" name=\"userId\" id=\"" + userHiddenId
                            + "\">");
                    if (editOverride)
                        out.println("                        <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println(
                            "                        <input type=\"hidden\" name=\"presenterRole\" class=\"pres-role-input\" value=\"LEAD\">");
                    out.println("                        <input class=\"aira-input\" type=\"text\" id=\"" + userSearchId
                            + "\" list=\"pres-user-list\" placeholder=\"Search name or email...\" autocomplete=\"off\" oninput=\"esOnPresUserInput(this.value,'"
                            + userHiddenId + "')\">");
                    out.println(
                            "                        <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">Add User</button>");
                    out.println("                      </form>");
                    out.println("                    </div>");

                    // --- Add by name & email ---
                    out.println("                    <div class=\"aira-stack\">");
                    out.println("                      <div class=\"aira-label\">Add by name &amp; email:</div>");
                    out.println("                      <form method=\"post\" action=\"" + contextPath
                            + "/es/agenda\" class=\"aira-inline-form\">");
                    out.println("                        <input type=\"hidden\" name=\"meetingId\" value=\""
                            + meeting.getEsMeetingId() + "\">");
                    out.println(
                            "                        <input type=\"hidden\" name=\"action\" value=\"addPresenter\">");
                    out.println("                        <input type=\"hidden\" name=\"itemId\" value=\""
                            + item.getEsMeetingAgendaItemId() + "\">");
                    if (editOverride)
                        out.println("                        <input type=\"hidden\" name=\"edit\" value=\"true\">");
                    out.println(
                            "                        <input type=\"hidden\" name=\"presenterRole\" class=\"pres-role-input\" value=\"LEAD\">");
                    out.println(
                            "                        <input class=\"aira-input\" type=\"text\" name=\"displayName\" placeholder=\"Name\">");
                    out.println(
                            "                        <input class=\"aira-input\" type=\"email\" name=\"email\" placeholder=\"Email (required)\" required>");
                    out.println(
                            "                        <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">Add</button>");
                    out.println("                      </form>");
                    out.println("                    </div>");

                    out.println("                    <div class=\"aira-action-group\">");
                    out.println(
                            "                      <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"button\" onclick=\"esHideAddPres('"
                                    + addPanelId + "')\">Close</button>");
                    out.println("                    </div>");
                    out.println("                  </dialog>"); // end add-pres-panel
                }
                out.println("                </td>");

                // Status column (editor only)
                if (isEditor) {
                    out.println("                <td class=\"aira-no-print\" data-agenda-status=\""
                            + item.getStatus().name() + "\">"
                            + (canEdit ? itemStatusFormHtml(contextPath, item, editOverride)
                                    : itemStatusBadgeHtml(item))
                            + "</td>");
                }

                out.println("              </tr>");
            }

            if (items.isEmpty()) {
                int colspan = 3 + (canEdit ? 1 : 0) + (isEditor ? 1 : 0);
                out.println("              <tr><td colspan=\"" + colspan + "\">No agenda items.</td></tr>");
            }

            out.println("            </tbody>");
            out.println("          </table>");
            out.println("          </div>"); // end aira-table-wrap

            // --- ADD AGENDA ITEM ---
            if (canEdit) {
                out.println("          <section class=\"aira-panel aira-no-print\" id=\"" + ANCHOR_ADD_ITEM + "\">");
                out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + contextPath
                        + "/es/agenda\">");
                out.println("              <input type=\"hidden\" name=\"meetingId\" value=\""
                        + meeting.getEsMeetingId() + "\">");
                out.println("              <input type=\"hidden\" name=\"action\" value=\"addAgendaItem\">");
                if (editOverride)
                    out.println("              <input type=\"hidden\" name=\"edit\" value=\"true\">");
                out.println("              <input type=\"hidden\" name=\"topicId\" id=\"add-topic-id\">");
                out.println("              <div class=\"aira-field\">");
                out.println(
                        "                <input class=\"aira-input\" type=\"text\" id=\"add-topic-search\" list=\"add-topic-list\"");
                out.println(
                        "                       placeholder=\"Search topics...\" autocomplete=\"off\"");
                out.println("                       oninput=\"esOnTopicInput(this.value)\">");
                out.println("                <datalist id=\"add-topic-list\"></datalist>");
                out.println("              </div>");
                out.println("              <div class=\"aira-inline-form\">");
                out.println(
                        "                <input class=\"aira-input\" type=\"text\" name=\"title\" id=\"add-item-title\" placeholder=\"Title (optional)\">");
                out.println(
                        "                <button class=\"aira-button aira-button--primary\" type=\"submit\">+ Add Agenda Item</button>");
                out.println("              </div>");
                out.println("            </form>");
                out.println("          </section>");
            }

            // --- OPEN ITEMS (carry-forward: POSTPONED / NOT_COVERED / NEEDS_REVISION) ---
            if (canEdit && !openItems.isEmpty()) {
                out.println("          <div class=\"aira-table-panel aira-table-panel--warning aira-no-print\">");
                out.println("            <div class=\"aira-table-panel__header\">");
                out.println("              <h3 class=\"aira-table-panel__title\">Open Items</h3>");
                out.println(
                        "              <p class=\"aira-table-panel__description\">Not addressed in a previous meeting and needs to be rescheduled.</p>");
                out.println("            </div>");
                out.println("            <div class=\"aira-table-panel__body\">");
                out.println("            <div class=\"aira-table-wrap\">");
                out.println("            <table class=\"aira-table\">");
                out.println("              <thead><tr>");
                out.println("                <th>Topic / Title</th>");
                out.println("                <th>Min</th>");
                out.println("                <th>Status</th>");
                out.println("                <th>From</th>");
                out.println("                <th></th>");
                out.println("              </tr></thead>");
                out.println("              <tbody>");
                for (EsMeetingAgendaItem oi : openItems) {
                    EsMeeting srcMtg = openMeetingById.get(oi.getEsMeetingId());
                    String srcLabel = srcMtg != null && srcMtg.getScheduledStart() != null
                            ? DISPLAY_DATE_FMT.format(srcMtg.getScheduledStart().toLocalDate())
                            : "Previous";
                    String oiStatusLabel = titleCase(oi.getStatus().name());
                    String statusCls = oi.getStatus() == AgendaItemStatus.POSTPONED ? "aira-badge--warning"
                            : "aira-badge--danger";
                    out.println("              <tr>");
                    out.println("                <td>");
                    EsTopic oiTopic = oi.getEsTopicId() != null ? topicById.get(oi.getEsTopicId()) : null;
                    if (oiTopic != null) {
                        out.println("                  <a href=\"" + contextPath + "/es/topic/" + oi.getEsTopicId()
                                + "\" class=\"agenda-topic-link\" target=\"_blank\">"
                                + escapeHtml(oiTopic.getTopicName()) + "</a>");
                        if (oi.getTitle() != null && !oi.getTitle().isBlank())
                            out.println("                  <div>" + escapeHtml(oi.getTitle()) + "</div>");
                    } else {
                        out.println("                  " + escapeHtml(oi.getTitle()));
                    }
                    List<EsAgendaItemPresenter> oiPs = prevPresentersByItem
                            .getOrDefault(oi.getEsMeetingAgendaItemId(), List.of()).stream()
                            .filter(p -> p.getStatus() != EsAgendaItemPresenter.PresenterStatus.REMOVED
                                    && p.getStatus() != EsAgendaItemPresenter.PresenterStatus.DECLINED)
                            .collect(Collectors.toList());
                    if (!oiPs.isEmpty()) {
                        out.println("                  <div class=\"aira-cluster\">");
                        for (EsAgendaItemPresenter pp : oiPs) {
                            out.println("                    <span class=\"aira-badge aira-badge--subtle\">"
                                    + escapeHtml(presenterDisplayName(pp, presenterUsers)) + "</span>");
                        }
                        out.println("                  </div>");
                    }
                    out.println("                </td>");
                    out.println("                <td>"
                            + (oi.getTimeMinutes() != null ? oi.getTimeMinutes() : "") + "</td>");
                    out.println("                <td><span class=\"aira-badge " + statusCls + "\">"
                            + escapeHtml(oiStatusLabel) + "</span></td>");
                    out.println("                <td>" + escapeHtml(srcLabel) + "</td>");
                    out.println("                <td>");
                    boolean canCopyOpenItem = oi.getEsTopicId() == null
                            || isTopicAllowedForMeetingHost(topicById.get(oi.getEsTopicId()), hostTopicSpace);
                    if (canCopyOpenItem) {
                        out.println(
                                "                  <form method=\"post\" action=\"" + contextPath + "/es/agenda\">");
                        out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                    <input type=\"hidden\" name=\"action\" value=\"copyAgendaItem\">");
                        out.println("                    <input type=\"hidden\" name=\"sourceItemId\" value=\""
                                + oi.getEsMeetingAgendaItemId() + "\">");
                        if (editOverride)
                            out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        out.println(
                                "                    <button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\">Add to Agenda</button>");
                        out.println("                  </form>");
                    } else {
                        out.println(
                                "                  <span class=\"aira-badge aira-badge--success\">Not allowed in this meeting</span>");
                    }
                    out.println("                </td>");
                    out.println("              </tr>");
                }
                out.println("              </tbody>");
                out.println("            </table>");
                out.println("            </div>"); // aira-table-wrap
                out.println("            </div>"); // aira-table-panel__body
                out.println("          </div>"); // aira-table-panel
            }

            // --- COPY FROM PREVIOUS MEETINGS (last 2) ---
            if (canEdit && !copyMeetings.isEmpty()) {
                out.println("          <section class=\"aira-panel aira-no-print\">");
                out.println("            <h2 class=\"aira-section-title\">Copy from Previous Meetings</h2>");
                for (EsMeeting cm : copyMeetings) {
                    List<EsMeetingAgendaItem> cmItems = copyItemsByMeeting.getOrDefault(cm.getEsMeetingId(), List.of());
                    if (cmItems.isEmpty())
                        continue;
                    String cmLabel = (seriesName != null ? seriesName + " \u00b7 " : "")
                            + (cm.getScheduledStart() != null
                                    ? DISPLAY_DATE_FMT.format(cm.getScheduledStart().toLocalDate())
                                    : "Previous");
                    out.println("            <h3 class=\"aira-section-title\">" + escapeHtml(cmLabel) + "</h3>");
                    out.println("            <div class=\"aira-table-wrap\">");
                    out.println("            <table class=\"aira-table\">");
                    out.println("              <thead><tr>");
                    out.println("                <th>Topic / Title</th>");
                    out.println("                <th>Min</th>");
                    out.println("                <th>Status</th>");
                    out.println("                <th></th>");
                    out.println("              </tr></thead>");
                    out.println("              <tbody>");
                    for (EsMeetingAgendaItem ci : cmItems) {
                        String ciStatusLabel = titleCase(ci.getStatus().name());
                        String statusCls = ci.getStatus() == AgendaItemStatus.POSTPONED ? "aira-badge--warning"
                                : (ci.getStatus() == AgendaItemStatus.NOT_COVERED
                                        || ci.getStatus() == AgendaItemStatus.NEEDS_REVISION)
                                                ? "aira-badge--danger"
                                                : "aira-badge--subtle";
                        out.println("              <tr>");
                        out.println("                <td>");
                        EsTopic ciTopic = ci.getEsTopicId() != null ? topicById.get(ci.getEsTopicId()) : null;
                        if (ciTopic != null) {
                            out.println("                  <a href=\"" + contextPath + "/es/topic/" + ci.getEsTopicId()
                                    + "\" class=\"agenda-topic-link\" target=\"_blank\">"
                                    + escapeHtml(ciTopic.getTopicName()) + "</a>");
                            if (ci.getTitle() != null && !ci.getTitle().isBlank())
                                out.println("                  <div>" + escapeHtml(ci.getTitle()) + "</div>");
                        } else {
                            out.println("                  " + escapeHtml(ci.getTitle()));
                        }
                        List<EsAgendaItemPresenter> ciPs = prevPresentersByItem
                                .getOrDefault(ci.getEsMeetingAgendaItemId(), List.of()).stream()
                                .filter(p -> p.getStatus() != EsAgendaItemPresenter.PresenterStatus.REMOVED
                                        && p.getStatus() != EsAgendaItemPresenter.PresenterStatus.DECLINED)
                                .collect(Collectors.toList());
                        if (!ciPs.isEmpty()) {
                            out.println("                  <div class=\"aira-cluster\">");
                            for (EsAgendaItemPresenter pp : ciPs) {
                                out.println("                    <span class=\"aira-badge aira-badge--subtle\">"
                                        + escapeHtml(presenterDisplayName(pp, presenterUsers)) + "</span>");
                            }
                            out.println("                  </div>");
                        }
                        out.println("                </td>");
                        out.println("                <td>"
                                + (ci.getTimeMinutes() != null ? ci.getTimeMinutes() : "") + "</td>");
                        out.println("                <td><span class=\"aira-badge " + statusCls + "\">"
                                + escapeHtml(ciStatusLabel) + "</span></td>");
                        out.println("                <td>");
                        boolean canCopyItem = ci.getEsTopicId() == null
                                || isTopicAllowedForMeetingHost(topicById.get(ci.getEsTopicId()), hostTopicSpace);
                        if (canCopyItem) {
                            out.println("                  <form method=\"post\" action=\"" + contextPath
                                    + "/es/agenda\">");
                            out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                                    + meeting.getEsMeetingId() + "\">");
                            out.println(
                                    "                    <input type=\"hidden\" name=\"action\" value=\"copyAgendaItem\">");
                            out.println("                    <input type=\"hidden\" name=\"sourceItemId\" value=\""
                                    + ci.getEsMeetingAgendaItemId() + "\">");
                            if (editOverride)
                                out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                            out.println(
                                    "                    <button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\">Copy</button>");
                            out.println("                  </form>");
                        } else {
                            out.println(
                                    "                  <span class=\"aira-badge aira-badge--success\">Not allowed in this meeting</span>");
                        }
                        out.println("                </td>");
                        out.println("              </tr>");
                    }
                    out.println("              </tbody>");
                    out.println("            </table>");
                    out.println("            </div>"); // aira-table-wrap
                }
                out.println("          </section>"); // Copy from Previous Meetings
            }

            if (canEdit && !curatedTopicRows.isEmpty()) {
                out.println("          <div class=\"aira-table-panel aira-table-panel--danger aira-no-print\">");
                out.println("            <div class=\"aira-table-panel__header\">");
                out.println("              <h3 class=\"aira-table-panel__title\">Curated Topic Cadence</h3>");
                out.println(
                        "              <p class=\"aira-table-panel__description\">Lower cadence means higher priority. Topics in red are overdue or have never appeared.</p>");
                out.println("            </div>");
                out.println("            <div class=\"aira-table-panel__body\">");
                out.println("            <div class=\"aira-table-wrap\">");
                out.println("            <table class=\"aira-table\">");
                out.println("              <thead><tr>");
                out.println("                <th>Topic</th>");
                out.println("                <th>Agenda Cadence</th>");
                out.println("                <th>Last Appeared</th>");
                out.println("                <th>Status</th>");
                out.println("                <th></th>");
                out.println("              </tr></thead>");
                out.println("              <tbody>");
                for (CuratedAgendaTopicRow row : curatedTopicRows) {
                    String lastAppearedText;
                    if (row.lastAppearedOn == null) {
                        lastAppearedText = "<span class=\"aira-meta\">Never</span>";
                    } else {
                        lastAppearedText = escapeHtml(DISPLAY_DATE_FMT.format(row.lastAppearedOn))
                                + " <span class=\"aira-meta\">("
                                + row.daysSinceLastAppeared
                                + " days ago)</span>";
                    }

                    String statusText;
                    String statusClass;
                    if (row.lastAppearedOn == null) {
                        statusText = "Never covered";
                        statusClass = "aira-badge--danger";
                    } else if (row.isOverdue) {
                        long overdueBy = row.daysSinceLastAppeared - row.cadenceDays;
                        statusText = "Overdue by " + overdueBy + " day" + (overdueBy == 1 ? "" : "s");
                        statusClass = "aira-badge--danger";
                    } else if (row.isDueSoon) {
                        statusText = "Due soon";
                        statusClass = "aira-badge--warning";
                    } else {
                        statusText = "Recently covered";
                        statusClass = "aira-badge--success";
                    }

                    out.println("              <tr>");
                    out.println("                <td>"
                            + "<a href=\"" + contextPath + "/es/topic/" + row.topicId
                            + "\" class=\"agenda-topic-link\" target=\"_blank\">"
                            + escapeHtml(row.topicName) + "</a>"
                            + "</td>");
                    out.println("                <td>" + escapeHtml(cadenceLabel(row.cadenceDays)) + "</td>");
                    out.println("                <td>" + lastAppearedText + "</td>");
                    out.println("                <td><span class=\"aira-badge " + statusClass + "\">"
                            + escapeHtml(statusText) + "</span></td>");
                    out.println("                <td>");
                    if (row.onCurrentAgenda) {
                        out.println(
                                "                  <span class=\"aira-badge aira-badge--success\">Already on agenda</span>");
                    } else {
                        out.println(
                                "                  <form method=\"post\" action=\"" + contextPath + "/es/agenda\">");
                        out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                                + meeting.getEsMeetingId() + "\">");
                        out.println(
                                "                    <input type=\"hidden\" name=\"action\" value=\"addAgendaItem\">");
                        out.println(
                                "                    <input type=\"hidden\" name=\"topicId\" value=\"" + row.topicId
                                        + "\">");
                        out.println("                    <input type=\"hidden\" name=\"title\" value=\""
                                + escapeHtml(row.topicName) + "\">");
                        if (editOverride) {
                            out.println("                    <input type=\"hidden\" name=\"edit\" value=\"true\">");
                        }
                        out.println(
                                "                    <button class=\"aira-button aira-button--success aira-button--small\" type=\"submit\">Add to Agenda</button>");
                        out.println("                  </form>");
                    }
                    out.println("                </td>");
                    out.println("              </tr>");
                }
                out.println("              </tbody>");
                out.println("            </table>");
                out.println("            </div>"); // aira-table-wrap
                out.println("            </div>"); // aira-table-panel__body
                out.println("          </div>"); // aira-table-panel
            }

            out.println("        </div>"); // end main content aira-stack

            renderAgendaRightRail(out, contextPath, user, meeting.getEsMeetingId(), meeting.getEsTopicMeetingId(),
                    isEditor, canEdit, meeting.getStatus(), isAdmin, editUrl);

            out.println("      </div>"); // end aira-right-rail-layout
            out.println("    </div>"); // end aira-container--wide aira-stack

            // Global datalist for presenter user search
            if (canEdit) {
                out.println("    <datalist id=\"pres-user-list\"></datalist>");
            }

            out.println("<script>");
            // Topic autocomplete data
            if (canEdit && !selectableTopics.isEmpty()) {
                out.print("const esTopics=[");
                for (int i = 0; i < selectableTopics.size(); i++) {
                    EsTopic t = selectableTopics.get(i);
                    if (i > 0)
                        out.print(",");
                    out.print("{id:" + t.getEsTopicId() + ",name:" + jsString(t.getTopicName()) + "}");
                }
                out.println("];");
                out.println("const esTopicNameMap={};");
                out.println("esTopics.forEach(function(t){esTopicNameMap[t.name]=t.id;});");
                out.println("(function(){");
                out.println("  var dl=document.getElementById('add-topic-list');");
                out.println("  if(!dl) return;");
                out.println(
                        "  esTopics.forEach(function(t){var o=document.createElement('option');o.value=t.name;dl.appendChild(o);});");
                out.println("})();");
                out.println("function esOnTopicInput(val){");
                out.println("  var tid=esTopicNameMap[val];");
                out.println("  document.getElementById('add-topic-id').value=tid!==undefined?tid:'';");
                out.println("  if(tid!==undefined) document.getElementById('add-item-title').value=val;");
                out.println("}");
            }
            out.println("function esShowEdit(id) {");
            out.println("  document.getElementById(id+'-display').style.display='none';");
            out.println("  var form=document.getElementById(id+'-form');");
            out.println("  form.style.display='';");
            out.println(
                    "  var inp=form.querySelector('input[type=text],input[type=date],input[type=time],select,textarea');");
            out.println("  if(inp) inp.focus();");
            out.println("}");
            out.println("function esHideEdit(id) {");
            out.println("  document.getElementById(id+'-display').style.display='';");
            out.println("  document.getElementById(id+'-form').style.display='none';");
            out.println("}");
            // Presenter dialog functions
            out.println("function esShowPresEdit(id) {");
            out.println("  document.getElementById(id+'-panel').showModal();");
            out.println("}");
            out.println("function esHidePresEdit(id) {");
            out.println("  document.getElementById(id+'-panel').close();");
            out.println("}");
            out.println("function esShowAddPres(id) {");
            out.println("  document.getElementById(id).showModal();");
            out.println("}");
            out.println("function esHideAddPres(id) {");
            out.println("  document.getElementById(id).close();");
            out.println("}");
            out.println("function esOnPresRoleChange(panelId,role,btn){");
            out.println("  var panel=document.getElementById(panelId);");
            out.println("  if(!panel) return;");
            out.println("  panel.querySelectorAll('.pres-role-input').forEach(function(inp){inp.value=role;});");
            out.println("  if(btn){var pp=btn.parentElement;if(pp){");
            out.println(
                    "    pp.querySelectorAll('.role-option').forEach(function(b){b.classList.remove('role-option-active');});");
            out.println("    btn.classList.add('role-option-active');");
            out.println("  }}");
            out.println("}");
            // User search datalist and lookup map
            if (canEdit && !allUsers.isEmpty()) {
                out.print("const esPresUsers=[");
                for (int j = 0; j < allUsers.size(); j++) {
                    User u = allUsers.get(j);
                    if (j > 0)
                        out.print(",");
                    String fullName = u.getFullName();
                    out.print("{id:" + u.getUserId() + ",name:" + jsString(fullName) + ",email:"
                            + jsString(u.getEmail()) + "}");
                }
                out.println("];");
                out.println("const esPresUserMap={};");
                out.println("esPresUsers.forEach(function(u){");
                out.println("  var label=u.name&&u.name.length>0?u.name+' <'+u.email+'>':u.email;");
                out.println("  esPresUserMap[label]=u.id;");
                out.println("});");
                out.println("document.addEventListener('DOMContentLoaded',function(){");
                out.println("  var dl=document.getElementById('pres-user-list');");
                out.println("  if(!dl) return;");
                out.println("  esPresUsers.forEach(function(u){");
                out.println("    var label=u.name&&u.name.length>0?u.name+' <'+u.email+'>':u.email;");
                out.println("    var o=document.createElement('option');o.value=label;dl.appendChild(o);");
                out.println("  });");
                out.println("});");
                out.println("function esOnPresUserInput(val,hiddenId){");
                out.println("  var uid=esPresUserMap[val];");
                out.println("  document.getElementById(hiddenId).value=uid!==undefined?uid:'';");
                out.println("}");
            }
            if (showMeetingRegister && user != null) {
                out.println("(function(){");
                out.println("  var registerButton=document.getElementById('meeting-register-toggle');");
                out.println("  var registerStatusBadge=document.getElementById('meeting-register-status');");
                out.println("  if (!registerButton) { return; }");
                out.println("  function setRegisterButtonState(isRegistered){");
                out.println("    registerButton.setAttribute('data-registered',isRegistered?'1':'0');");
                out.println(
                        "    registerButton.textContent=isRegistered?'Unregister':'Register for Meeting';");
                out.println(
                        "    registerButton.classList.toggle('aira-button--primary',!isRegistered);");
                out.println(
                        "    registerButton.classList.toggle('aira-button--tertiary',isRegistered);");
                out.println(
                        "    if (registerStatusBadge) { registerStatusBadge.style.display=isRegistered?'':'none'; }");
                out.println("  }");
                out.println("  registerButton.addEventListener('click',function(){");
                out.println(
                        "    var isRegistered=registerButton.getAttribute('data-registered')==='1';");
                out.println("    var params=new URLSearchParams();");
                out.println("    params.set('topicId',String(" + topicMeeting.getEsTopicId() + "));");
                out.println("    params.set('meetingId',String(" + topicMeeting.getEsTopicMeetingId() + "));");
                out.println("    params.set('action',isRegistered?'unrequest':'request');");
                out.println("    registerButton.disabled=true;");
                out.println("    fetch('" + contextPath + "/es/topics/meeting-toggle',{");
                out.println("      method:'POST',");
                out.println(
                        "      headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8'},");
                out.println("      body:params.toString()");
                out.println("    }).then(function(res){ return res.json(); }).then(function(json){");
                out.println("      if (!json || !json.ok) {");
                out.println(
                        "        window.alert((json && json.error) ? json.error : 'Unable to update meeting registration.');");
                out.println("        return;");
                out.println("      }");
                out.println("      setRegisterButtonState(!!json.requested);");
                out.println("    }).catch(function(){");
                out.println("      window.alert('Unable to update meeting registration.');");
                out.println("    }).finally(function(){");
                out.println("      registerButton.disabled=false;");
                out.println("    });");
                out.println("  });");
                out.println("})();");
            }
            out.println("</script>");

            out.println("<script type=\"application/json\" id=\"agenda-live-config\">"
                    + escapeScriptData(agendaLiveConfigJson(contextPath, meeting)) + "</script>");
            out.println("<script src=\"" + contextPath + "/js/agenda-live.js\"></script>");
            renderNotice(out, savedMsg, errorMsg);
            out.println("<script src=\"" + contextPath + "/js/agenda-notice.js\"></script>");
            if (canEdit) {
                out.println("<script src=\"" + contextPath + "/js/agenda-status.js\"></script>");
            }

            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    /**
     * The result of a save, in a corner of the screen because the page comes back
     * at the changed item rather than at the top. agenda-notice.js reveals it and
     * fades out a confirmation; an error stays until it is closed, and is also in
     * the alert at the top of the page.
     */
    static void renderNotice(PrintWriter out, String savedMsg, String errorMsg) {
        String message = errorMsg != null ? errorMsg : savedMsg;
        out.println("<div class=\"aira-toast-region\" role=\"status\" aria-live=\"polite\" aria-atomic=\"false\">");
        if (message != null) {
            out.println("  <div class=\"aira-toast aira-toast--" + (errorMsg != null ? "error" : "success")
                    + "\" id=\"agenda-notice\"" + (errorMsg != null ? "" : " data-fades=\"1\"") + " hidden>");
            out.println("    <p class=\"aira-toast__message\">" + escapeHtml(message) + "</p>");
            out.println("    <button type=\"button\" class=\"aira-toast__dismiss\""
                    + " aria-label=\"Dismiss notice\">&times;</button>");
            out.println("  </div>");
        }
        out.println("</div>");
    }

    /**
     * Email me the calendar invites for this series (Small Group design, Section
     * 7.5), for a signed-in viewer InteropHub would send them to.
     */
    private void renderInviteRequest(PrintWriter out, String contextPath, EsMeeting meeting, User user,
            boolean editOverride) {
        MeetingInviteService invites = new MeetingInviteService();
        Long seriesId = meeting.getEsTopicMeetingId();
        boolean requested = invites.request(seriesId, user).isPresent();
        String status = MeetingInviteRules.status(invites.invitesFor(user, java.util.List.of(meeting.getEsMeetingId()))
                .get(meeting.getEsMeetingId()));
        if (!requested && !invites.canRequest(seriesId, user)) {
            if (status != null) {
                out.println("              <div class=\"aira-meta aira-no-print\">" + escapeHtml(status) + "</div>");
            }
            return;
        }
        if (status != null) {
            out.println("              <div class=\"aira-meta aira-no-print\">" + escapeHtml(status) + "</div>");
        }
        boolean smallGroup = !new org.airahub.interophub.dao.EsSmallGroupDao()
                .findLiveBySeriesIds(java.util.List.of(seriesId)).isEmpty();
        out.println("              <form class=\"aira-no-print\" id=\"calendar-invites\" method=\"post\" action=\""
                + contextPath + "/es/agenda\">");
        out.println("                <input type=\"hidden\" name=\"meetingId\" value=\"" + meeting.getEsMeetingId() + "\">");
        out.println("                <input type=\"hidden\" name=\"action\" value=\"inviteRequest\">");
        out.println("                <input type=\"hidden\" name=\"invites\" value=\"" + (requested ? "off" : "on") + "\">");
        if (editOverride) {
            out.println("                <input type=\"hidden\" name=\"edit\" value=\"true\">");
        }
        if (requested) {
            out.println("                <span class=\"aira-meta\">InteropHub emails you the calendar invites for this"
                    + " series" + (smallGroup ? ", for the meetings you said you can attend" : "") + ".</span>");
            out.println("                <button class=\"aira-button aira-button--secondary aira-button--small\""
                    + " type=\"submit\">Stop emailing me the invites</button>");
        } else {
            out.println("                <button class=\"aira-button aira-button--secondary aira-button--small\""
                    + " type=\"submit\">Email me the calendar invites for this series</button>");
        }
        out.println("              </form>");
    }

    /** What InteropHub has sent each person for this meeting (Section 7.5), for editors. */
    private void renderInviteLog(PrintWriter out, EsMeeting meeting) {
        java.util.List<org.airahub.interophub.model.EsMeetingCalendarInvite> log =
                new MeetingInviteService().invitesForMeeting(meeting.getEsMeetingId());
        if (log.isEmpty()) {
            return;
        }
        long standing = log.stream()
                .filter(i -> i.getState() == org.airahub.interophub.model.EsMeetingCalendarInvite.State.SENT).count();
        log.sort(java.util.Comparator.comparing(i -> i.getEmail() == null ? "" : i.getEmail().toLowerCase()));
        out.println("              <details class=\"aira-no-print\" id=\"meeting-invite-log\">");
        out.println("                <summary class=\"aira-meta\">Invites from InteropHub: " + standing
                + (standing == 1 ? " person has" : " people have") + " this meeting on their calendar</summary>");
        out.println("                <div class=\"aira-table-wrap\"><table class=\"aira-table\">");
        out.println("                  <thead><tr><th>Person</th><th>Invite</th></tr></thead><tbody>");
        for (org.airahub.interophub.model.EsMeetingCalendarInvite invite : log) {
            out.println("                  <tr><td>" + escapeHtml(orEmpty(invite.getEmail())) + "</td><td>"
                    + escapeHtml(orEmpty(MeetingInviteRules.status(invite))) + "</td></tr>");
        }
        out.println("                </tbody></table></div>");
        out.println("              </details>");
    }

    /** Who sends this meeting's calendar invites (Small Group design, Section 7.1), for editors. */
    private void renderCalendarManagementField(PrintWriter out, String contextPath, EsMeeting meeting,
            boolean editOverride) {
        CalendarManagement current = CalendarManagementRules.of(meeting);
        boolean changeable = CalendarManagementRules.canChange(meeting, java.time.Instant.now());
        String label = current == CalendarManagement.INTEROPHUB ? "sent by InteropHub" : "sent outside InteropHub";
        if (!changeable) {
            out.println("              <div class=\"aira-meta aira-no-print\">Calendar invites: " + label + "</div>");
            return;
        }
        out.println("              <details class=\"aira-no-print\" id=\"meeting-calendar\">");
        out.println("                <summary class=\"aira-meta\">Calendar invites: " + label + " (change)</summary>");
        out.println("                <form class=\"aira-form\" method=\"post\" action=\"" + contextPath + "/es/agenda\">");
        out.println("                  <input type=\"hidden\" name=\"meetingId\" value=\"" + meeting.getEsMeetingId() + "\">");
        out.println("                  <input type=\"hidden\" name=\"action\" value=\"updateCalendarManagement\">");
        if (editOverride) {
            out.println("                  <input type=\"hidden\" name=\"edit\" value=\"true\">");
        }
        out.println("                  <span class=\"aira-field-help\">Who sends this meeting's calendar invites. With"
                + " InteropHub, nobody also sends one from Outlook.</span>");
        long sent = current == CalendarManagement.INTEROPHUB ? new MeetingInviteService().countSent(
                meeting.getEsMeetingId()) : 0;
        if (sent > 0) {
            out.println("                  <div class=\"aira-alert aira-alert--warning\"><p>" + sent
                    + (sent == 1 ? " person has" : " people have") + " this meeting on their calendar from"
                    + " InteropHub. If you choose Outside InteropHub, their invites will be cancelled.</p></div>");
        }
        for (CalendarManagement value : CalendarManagement.values()) {
            out.println("                  <label class=\"aira-radio\"><input type=\"radio\" name=\"calendarManagedBy\" value=\""
                    + value.name() + "\"" + (value == current ? " checked" : "") + "> " + escapeHtml(value.label())
                    + "</label>");
        }
        out.println("                  <div class=\"aira-action-group\">");
        out.println("                    <button class=\"aira-button aira-button--primary aira-button--small\" type=\"submit\">Save</button>");
        out.println("                  </div>");
        out.println("                </form>");
        out.println("              </details>");
    }

    private void renderAgendaRightRail(PrintWriter out, String contextPath, User viewer, Long currentMeetingId,
            Long seriesId, boolean isEditor, boolean canEdit, MeetingStatus meetingStatus, boolean isAdmin,
            String editUrl) {
        out.println("        <aside class=\"aira-right-rail\" aria-label=\"Meeting activity\">");
        renderRecentlyViewedMeetingsCard(out, contextPath, viewer, currentMeetingId);
        if (isEditor) {
            boolean showEditMeeting = meetingStatus == MeetingStatus.FINALIZED && !canEdit;
            renderMeetingAdminCard(out, contextPath, currentMeetingId, seriesId, isAdmin, showEditMeeting, editUrl);
        }
        out.println("        </aside>");
    }

    static void renderMeetingAdminCard(PrintWriter out, String contextPath, Long meetingId, Long seriesId,
            boolean isAdmin, boolean showEditMeeting, String editUrl) {
        out.println("          <section class=\"aira-section-card\">");
        out.println(
                "            <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">Meeting Admin</h2></div>");
        out.println("            <div class=\"aira-section-card__body\">");
        out.println("              <nav class=\"aira-sidebar-nav\" aria-label=\"Meeting admin links\">");
        if (showEditMeeting) {
            out.println("                <a class=\"aira-sidebar-link\" href=\"" + escapeHtml(editUrl)
                    + "\">Edit Meeting</a>");
        }
        out.println("                <a class=\"aira-sidebar-link\" href=\""
                + EsMeetingWorkspaceServlet.workspaceUrl(contextPath, meetingId, null)
                + "\">Open Meeting Workspace</a>");
        if (isAdmin) {
            out.println("                <a class=\"aira-sidebar-link\" href=\"" + contextPath
                    + "/es/agenda/confluence?meetingId=" + meetingId + "\">Confluence export</a>");
            if (seriesId != null) {
                out.println("                <a class=\"aira-sidebar-link\" href=\"" + contextPath
                        + "/admin/es/meetings?meetingId=" + seriesId + "\">All Meetings in Series</a>");
            }
            if (seriesId != null) {
                // Old admin URLs with the series redirect to its Topic Space's Polls and Survey Assignments.
                out.println("                <a class=\"aira-sidebar-link\" href=\"" + contextPath
                        + "/admin/es/meeting-polls?esTopicMeetingId=" + seriesId + "\">Meeting Polls</a>");
                out.println("                <a class=\"aira-sidebar-link\" href=\"" + contextPath
                        + "/admin/es/meeting-survey?meetingId=" + seriesId + "\">Meeting Surveys</a>");
            }
        }
        out.println("              </nav>");
        out.println("            </div>");
        out.println("          </section>");
    }

    private void renderRecentlyViewedMeetingsCard(PrintWriter out, String contextPath, User viewer,
            Long currentMeetingId) {
        out.println("          <section class=\"aira-section-card\">");
        out.println(
                "            <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\">Recently Viewed Meetings</h2></div>");
        out.println("            <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        if (viewer == null) {
            out.println(
                    "              <p class=\"aira-meta\">Sign in to keep a persistent recently viewed meeting list.</p>");
        } else {
            List<EsMeetingViewHistoryService.RecentlyViewedMeeting> recent = meetingViewHistoryService
                    .findRecentAuthenticatedMeetingViews(viewer.getUserId(), RECENTLY_VIEWED_LIMIT + 1).stream()
                    .filter(item -> !item.esMeetingId().equals(currentMeetingId))
                    .limit(RECENTLY_VIEWED_LIMIT)
                    .collect(Collectors.toList());
            if (recent.isEmpty()) {
                out.println("              <p class=\"aira-meta\">No other meetings viewed yet.</p>");
            } else {
                for (EsMeetingViewHistoryService.RecentlyViewedMeeting item : recent) {
                    out.println("              <a class=\"aira-recent-topic\" href=\"" + contextPath
                            + "/es/agenda?meetingId=" + item.esMeetingId() + "\">");
                    out.println("                <span><span class=\"aira-recent-topic__title\">"
                            + escapeHtml(orEmpty(item.meetingName())) + "</span>");
                    out.println("                <span class=\"aira-recent-topic__meta\">"
                            + (item.scheduledStart() == null ? "" : item.scheduledStart().toLocalDate().toString())
                            + "</span></span>");
                    out.println("              </a>");
                }
            }
        }
        out.println("            </div>");
        out.println("          </section>");
    }

    private String agendaLiveConfigJson(String contextPath, EsMeeting meeting) {
        JSONObject json = new JSONObject();
        json.put("stateUrl", (contextPath == null ? "" : contextPath) + "/es/agenda?action=state&meetingId="
                + meeting.getEsMeetingId());
        json.put("meetingStatus", meeting.getStatus() == null ? JSONObject.NULL : meeting.getStatus().name());
        json.put("pollIntervalMs", 7000);
        return json.toString();
    }

    private static String escapeScriptData(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("<", "\\u003c");
    }

    private static String jsString(String s) {
        if (s == null)
            return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\r", "").replace("\n", "\\n") + "\"";
    }

    private static boolean isHttpUrl(String url) {
        return url.startsWith("http://") || url.startsWith("https://");
    }

    private static void renderAgendaItemLink(PrintWriter out, EsMeetingAgendaItem item) {
        String url = item.getLinkUrl();
        if (url == null || url.isBlank()) {
            return;
        }
        String label = item.getLinkTitle();
        if (label == null || label.isBlank()) {
            label = url;
        }
        out.println("                  <div class=\"agenda-item-link\">"
                + "<span class=\"agenda-item-link-icon\" aria-hidden=\"true\">&#128279;</span> "
                + "<a href=\"" + escapeHtml(url) + "\" target=\"_blank\" rel=\"noopener noreferrer\">"
                + escapeHtml(label) + "</a></div>");
    }

    private static String titleCase(String enumName) {
        if (enumName == null)
            return "";
        return Arrays.stream(enumName.split("_"))
                .map(w -> w.isEmpty() ? w : w.substring(0, 1) + w.substring(1).toLowerCase())
                .collect(Collectors.joining(" "));
    }

    private static String meetingStatusBadgeVariant(MeetingStatus status) {
        return switch (status) {
            case DRAFT -> "aira-badge--outline";
            case PROPOSED -> "aira-badge--info";
            case FINALIZED -> "aira-badge--success";
            case IN_SESSION -> "aira-badge--warning";
            case COMPLETED -> "aira-badge--success";
            case CLOSED -> "aira-badge--subtle";
            case CANCELLED -> "aira-badge--danger";
        };
    }

    private static String agendaItemStatusBadgeVariant(AgendaItemStatus status) {
        return switch (status) {
            case DRAFT -> "aira-badge--outline";
            case PROPOSED -> "aira-badge--info";
            case ACCEPTED -> "aira-badge--success";
            case NEEDS_REVISION -> "aira-badge--warning";
            case POSTPONED -> "aira-badge--subtle";
            case COVERED -> "aira-badge--success";
            case NOT_COVERED -> "aira-badge--danger";
            case CANCELLED -> "aira-badge--subtle";
        };
    }

    // =========================================================================
    // Error pages
    // =========================================================================

    private void renderError(HttpServletRequest request, HttpServletResponse response, String contextPath,
            String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        response.setContentType("text/html;charset=UTF-8");
        AiraPage page = InteropAiraPageFactory.base(request, "Agenda Not Found - InteropHub").build();
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--wide aira-stack\">");
            out.println("      <div class=\"aira-page-header\">");
            out.println("        <div>");
            out.println("          <h1 class=\"aira-page-title\">Agenda Not Found</h1>");
            out.println("        </div>");
            out.println("      </div>");
            out.println("      <div class=\"aira-alert aira-alert--danger\"><p>" + escapeHtml(message) + "</p></div>");
            out.println("      <p><a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                    + "/welcome\">Return to Welcome</a></p>");
            out.println("    </div>");
            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private boolean isInPast(LocalDateTime candidateStart, EsMeeting meeting) {
        ZoneId zone = safeZoneId(meeting.getTimezoneId(), "America/New_York");
        return candidateStart.atZone(zone).isBefore(ZonedDateTime.now(zone));
    }

    private ZoneId safeZoneId(String tzId, String fallback) {
        if (tzId != null && !tzId.isBlank()) {
            try {
                return ZoneId.of(tzId);
            } catch (Exception ignored) {
                // fall through
            }
        }
        try {
            return ZoneId.of(fallback);
        } catch (Exception ignored) {
            return ZoneId.of("America/New_York");
        }
    }

    private String userDisplayName(User user) {
        if (user == null) {
            return "";
        }
        String fullName = trimToNull(user.getFullName());
        if (fullName != null) {
            return fullName;
        }
        return orEmpty(user.getEmail());
    }

    private String presenterDisplayName(EsAgendaItemPresenter p, Map<Long, User> presenterUsers) {
        if (p.getDisplayName() != null && !p.getDisplayName().isBlank()) {
            return p.getDisplayName();
        }
        if (p.getUserId() != null) {
            User u = presenterUsers.get(p.getUserId());
            if (u != null && u.getFullName() != null && !u.getFullName().isBlank()) {
                return u.getFullName();
            }
        }
        return orEmpty(p.getEmail());
    }

    private String renderPlainText(String text) {
        if (text == null)
            return "";
        return escapeHtml(text).replace("\n", "<br>");
    }

    private String renderTimezoneSelect(String name, String selected) {
        StringBuilder sb = new StringBuilder();
        sb.append("<select class=\"aira-select\" name=\"").append(escapeHtml(name)).append("\">");
        Map<String, String> zones = new LinkedHashMap<>(ViewerTimeZones.common());
        if (ViewerTimeZones.isValid(selected) && !zones.containsKey(selected)) {
            zones.put(selected, ViewerTimeZones.label(selected));
        }
        for (Map.Entry<String, String> zone : zones.entrySet()) {
            sb.append("<option value=\"").append(escapeHtml(zone.getKey())).append("\"");
            if (zone.getKey().equals(selected))
                sb.append(" selected");
            sb.append(">").append(escapeHtml(zone.getValue())).append("</option>");
        }
        sb.append("</select>");
        return sb.toString();
    }

    private static List<AgendaItemStatus> validItemTransitions(AgendaItemStatus from) {
        switch (from) {
            case DRAFT:
                return List.of(AgendaItemStatus.PROPOSED, AgendaItemStatus.ACCEPTED,
                        AgendaItemStatus.NEEDS_REVISION, AgendaItemStatus.POSTPONED,
                        AgendaItemStatus.CANCELLED);
            case PROPOSED:
                return List.of(AgendaItemStatus.ACCEPTED, AgendaItemStatus.NEEDS_REVISION,
                        AgendaItemStatus.POSTPONED, AgendaItemStatus.CANCELLED);
            case ACCEPTED:
                return List.of(AgendaItemStatus.POSTPONED, AgendaItemStatus.COVERED,
                        AgendaItemStatus.NOT_COVERED, AgendaItemStatus.CANCELLED);
            case NEEDS_REVISION:
                return List.of(AgendaItemStatus.ACCEPTED, AgendaItemStatus.PROPOSED,
                        AgendaItemStatus.POSTPONED, AgendaItemStatus.CANCELLED);
            case POSTPONED:
                return List.of(AgendaItemStatus.CANCELLED);
            default:
                return List.of();
        }
    }

    private List<MeetingStatus> validMeetingTransitions(MeetingStatus from) {
        switch (from) {
            case DRAFT:
                return List.of(MeetingStatus.PROPOSED, MeetingStatus.FINALIZED, MeetingStatus.CANCELLED);
            case PROPOSED:
                return List.of(MeetingStatus.FINALIZED, MeetingStatus.COMPLETED, MeetingStatus.CANCELLED);
            case FINALIZED:
                return List.of(MeetingStatus.COMPLETED, MeetingStatus.CANCELLED);
            case COMPLETED:
                return List.of(MeetingStatus.FINALIZED);
            default:
                return List.of();
        }
    }

    private boolean isMeetingStarted(EsMeeting meeting) {
        LocalDateTime start = meeting.getScheduledStart();
        String tzId = meeting.getTimezoneId();
        if (tzId != null) {
            try {
                ZoneId zone = ZoneId.of(tzId);
                return !ZonedDateTime.now(zone).isBefore(start.atZone(zone));
            } catch (Exception ex) {
                // fall through to raw comparison
            }
        }
        return !LocalDateTime.now().isBefore(start);
    }

    private static Long parseId(String value) {
        if (value == null)
            return null;
        try {
            long v = Long.parseLong(value);
            return v > 0 ? v : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null)
            return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String rsvpButtonForm(String contextPath, Long meetingId, String value, String label,
            MeetingRsvpResponse current) {
        boolean isCurrent = current != null && current.name().equals(value);
        String variant = isCurrent ? "aira-button--primary" : "aira-button--secondary";
        StringBuilder sb = new StringBuilder();
        sb.append("<form class=\"aira-inline-form\" method=\"post\" action=\"").append(contextPath)
                .append("/es/agenda\">");
        sb.append("<input type=\"hidden\" name=\"meetingId\" value=\"").append(meetingId).append("\">");
        sb.append("<input type=\"hidden\" name=\"action\" value=\"updateRsvp\">");
        sb.append("<input type=\"hidden\" name=\"response\" value=\"").append(value).append("\">");
        sb.append("<button class=\"aira-button ").append(variant).append("\" type=\"submit\">")
                .append(isCurrent ? "&#10003; " : "").append(escapeHtml(label)).append("</button>");
        sb.append("</form>");
        return sb.toString();
    }

    private static String escapeHtml(String value) {
        if (value == null)
            return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String orEmpty(String value) {
        return value != null ? value : "";
    }

    // =========================================================================
    // Topic interest helpers
    // =========================================================================

    /**
     * Merge helper: returns the subscription with higher status rank.
     * Priority: CHAMPION > SUBSCRIBED > others.
     */
    private static EsSubscription preferHigherRankSub(EsSubscription a, EsSubscription b) {
        if (a.getStatus() == EsSubscription.SubscriptionStatus.CHAMPION) {
            return a;
        }
        if (b.getStatus() == EsSubscription.SubscriptionStatus.CHAMPION) {
            return b;
        }
        if (a.getStatus() == EsSubscription.SubscriptionStatus.SUBSCRIBED) {
            return a;
        }
        return b;
    }

    private String cadenceLabel(int cadenceDays) {
        if (cadenceDays <= 1) {
            return "Every day";
        }
        if (cadenceDays == 7) {
            return "Weekly (every 7 days)";
        }
        if (cadenceDays == 14) {
            return "Every 2 weeks (14 days)";
        }
        if (cadenceDays == 30) {
            return "Monthly (30 days)";
        }
        return "Every " + cadenceDays + " days";
    }

    private static final class CuratedAgendaTopicRow {
        final Long topicId;
        final String topicName;
        final int cadenceDays;
        final LocalDate lastAppearedOn;
        final Long daysSinceLastAppeared;
        final boolean isOverdue;
        final boolean isDueSoon;
        final boolean onCurrentAgenda;

        CuratedAgendaTopicRow(Long topicId, String topicName,
                int cadenceDays, LocalDate lastAppearedOn, Long daysSinceLastAppeared,
                boolean isOverdue, boolean isDueSoon, boolean onCurrentAgenda) {
            this.topicId = topicId;
            this.topicName = topicName;
            this.cadenceDays = cadenceDays;
            this.lastAppearedOn = lastAppearedOn;
            this.daysSinceLastAppeared = daysSinceLastAppeared;
            this.isOverdue = isOverdue;
            this.isDueSoon = isDueSoon;
            this.onCurrentAgenda = onCurrentAgenda;
        }
    }

    private static final class TopicEngagementSummary {
        final long totalFollowerCount;
        final long attendeeFollowerCount;
        final boolean viewerFollows;

        TopicEngagementSummary(long totalFollowerCount, long attendeeFollowerCount, boolean viewerFollows) {
            this.totalFollowerCount = totalFollowerCount;
            this.attendeeFollowerCount = attendeeFollowerCount;
            this.viewerFollows = viewerFollows;
        }
    }

}
