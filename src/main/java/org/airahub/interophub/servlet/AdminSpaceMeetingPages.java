package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.AdminMeetingBrowseRow;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingMemberDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.CalendarManagement;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingCommunication;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingMember;
import org.airahub.interophub.model.EsTopicMeetingMember.MembershipStatus;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.CalendarManagementRules;
import org.airahub.interophub.service.CalendarManagementService;
import org.airahub.interophub.service.MeetingCommunicationService;
import org.airahub.interophub.service.MeetingInviteService;
import org.airahub.interophub.service.MeetingTimeFormatter;
import org.airahub.interophub.service.PublicUrlService;
import org.airahub.interophub.service.ViewerTimeZones;

/**
 * Meeting series inside a Topic Space: {@code /admin/spaces/{code}/meetings} lists the series hosted by this
 * space's topics, {@code .../meetings/new} starts one for a topic in this space, and {@code .../meetings/{id}}
 * manages one (agendas, calendar invites, members). A series belongs to the space its host topic is in; a series
 * from another space is not found here.
 */
final class AdminSpaceMeetingPages implements AdminSpacePage.Handler {

    private static final String NEW = "new";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter DATE_ONLY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String DEFAULT_TIMEZONE = "America/New_York";

    private static final EsTopicMeetingDao SERIES_DAO = new EsTopicMeetingDao();
    private static final EsTopicDao TOPIC_DAO = new EsTopicDao();

    private final EsTopicMeetingMemberDao memberDao = new EsTopicMeetingMemberDao();
    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();
    private final UserDao userDao = new UserDao();
    private final PublicUrlService publicUrlService = new PublicUrlService();
    private final EsMeetingDao esMeetingDao = new EsMeetingDao();
    private final MeetingCommunicationService meetingCommunicationService = new MeetingCommunicationService();

    /** A series, if it exists and its host topic is in the given space. */
    static Optional<EsTopicMeeting> findSeriesInSpace(Long spaceId, Long seriesId) {
        if (spaceId == null || seriesId == null) {
            return Optional.empty();
        }
        return SERIES_DAO.findById(seriesId).filter(series -> series.getEsTopicId() != null
                && TOPIC_DAO.findById(series.getEsTopicId())
                        .map(topic -> spaceId.equals(topic.getEsTopicSpaceId()))
                        .orElse(false));
    }

    // ---------------------------------------------------------------- GET / POST

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            renderList(page);
            return;
        }
        if (NEW.equals(page.rest.get(0))) {
            EsTopicMeeting draft = new EsTopicMeeting();
            draft.setEsTopicId(parseLong(page.param("topicId")));
            renderNewSeriesForm(page, draft, null);
            return;
        }
        EsTopicMeeting series = findSeriesInSpace(page.spaceId(), parseLong(page.rest.get(0))).orElse(null);
        if (series == null) {
            page.notFound();
            return;
        }
        String calendarSaved = page.param("calendarSaved");
        String savedMsg = page.request.getParameter("created") != null
                ? "Meeting series created. Create its first agenda below."
                : calendarSaved != null ? calendarSavedMessage(series, calendarSaved)
                : page.request.getParameter("saved") != null ? "Saved." : null;
        renderDetail(page, series, savedMsg, null);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            page.notFound();
            return;
        }
        if (NEW.equals(page.rest.get(0))) {
            handleCreateSeries(page);
            return;
        }
        EsTopicMeeting series = findSeriesInSpace(page.spaceId(), parseLong(page.rest.get(0))).orElse(null);
        if (series == null) {
            page.notFound();
            return;
        }
        String seriesPath = String.valueOf(series.getEsTopicMeetingId());
        String action = page.param("action");
        if (action == null) {
            page.redirect(AdminSpacesServlet.Tab.MEETINGS, seriesPath, null);
            return;
        }
        if ("createAgenda".equals(action)) {
            handleCreateAgenda(page, series);
            return;
        }
        if ("calendarDefault".equals(action)) {
            handleCalendarDefault(page, series);
            return;
        }
        EsTopicMeetingMember member = memberDao.findById(parseLong(page.param("memberId"))).orElse(null);
        if (member != null && series.getEsTopicMeetingId().equals(member.getEsTopicMeetingId())) {
            applyTransition(member, action, page.adminUser.getUserId());
        }
        page.redirect(AdminSpacesServlet.Tab.MEETINGS, seriesPath, "saved=1");
    }

    // ---------------------------------------------------------------- actions

    private void applyTransition(EsTopicMeetingMember member, String action, Long adminUserId) {
        MembershipStatus current = member.getMembershipStatus();
        MembershipStatus newStatus = null;
        switch (action.toLowerCase()) {
            case "approve":
                if (current == MembershipStatus.REQUESTED
                        || current == MembershipStatus.DECLINED
                        || current == MembershipStatus.REMOVED) {
                    newStatus = MembershipStatus.APPROVED;
                }
                break;
            case "decline":
                if (current == MembershipStatus.REQUESTED) {
                    newStatus = MembershipStatus.DECLINED;
                }
                break;
            case "remove":
                if (current == MembershipStatus.APPROVED) {
                    newStatus = MembershipStatus.REMOVED;
                }
                break;
            default:
                break;
        }
        if (newStatus != null) {
            member.setMembershipStatus(newStatus);
            if (newStatus == MembershipStatus.APPROVED) {
                member.setApprovedByUserId(adminUserId);
                member.setApprovedAt(LocalDateTime.now());
            }
            memberDao.saveOrUpdate(member);
        }
    }

    private void handleCreateAgenda(AdminSpacePage page, EsTopicMeeting topicMeeting) throws IOException {
        EsTopic hostTopic = TOPIC_DAO.findById(topicMeeting.getEsTopicId()).orElse(null);
        if (hostTopic == null || !topicSpaceDao.isActiveSpaceId(hostTopic.getEsTopicSpaceId())) {
            renderDetail(page, topicMeeting, "Cannot create a new meeting because the host Topic Space is inactive.",
                    null);
            return;
        }
        String agendaDateRaw = page.param("agendaDate");
        if (agendaDateRaw == null) {
            renderDetail(page, topicMeeting, "Date is required to create an agenda.", null);
            return;
        }
        LocalDate submittedDate;
        try {
            submittedDate = LocalDate.parse(agendaDateRaw, DATE_ONLY_FORMAT);
        } catch (DateTimeParseException ex) {
            renderDetail(page, topicMeeting, "Invalid date: \"" + agendaDateRaw + "\". Use YYYY-MM-DD format.", null);
            return;
        }

        Optional<EsMeeting> previous = esMeetingDao.findMostRecentPrevious(
                topicMeeting.getEsTopicMeetingId(), submittedDate.atStartOfDay());
        LocalDateTime scheduledStart;
        LocalDateTime scheduledEnd = null;
        String timezoneId;
        String onlineMeetingUrl;
        String onlineMeetingDetails;
        if (previous.isPresent()) {
            EsMeeting prev = previous.get();
            timezoneId = prev.getTimezoneId();
            LocalTime prevTime = prev.getScheduledStart().toLocalTime();
            scheduledStart = submittedDate.atTime(prevTime);
            if (prev.getScheduledEnd() != null) {
                long durationMinutes = Duration.between(prev.getScheduledStart(), prev.getScheduledEnd()).toMinutes();
                scheduledEnd = scheduledStart.plusMinutes(durationMinutes);
            }
            onlineMeetingUrl = prev.getOnlineMeetingUrl();
            onlineMeetingDetails = prev.getOnlineMeetingDetails();
        } else {
            timezoneId = DEFAULT_TIMEZONE;
            scheduledStart = submittedDate.atTime(11, 0);
            onlineMeetingUrl = topicMeeting.getOnlineMeetingUrl();
            onlineMeetingDetails = topicMeeting.getOnlineMeetingDetails();
        }
        if (scheduledStart.atZone(safeZoneId(timezoneId)).isBefore(ZonedDateTime.now(safeZoneId(timezoneId)))) {
            renderDetail(page, topicMeeting, "Meeting date cannot be in the past: \"" + agendaDateRaw + "\".", null);
            return;
        }

        EsMeeting newMeeting = new EsMeeting();
        newMeeting.setEsTopicMeetingId(topicMeeting.getEsTopicMeetingId());
        newMeeting.setEsTopicSpaceId(hostTopic.getEsTopicSpaceId());
        newMeeting.setMeetingName(topicMeeting.getMeetingName());
        newMeeting.setMeetingDescription(topicMeeting.getMeetingDescription());
        newMeeting.setScheduledStart(scheduledStart);
        newMeeting.setScheduledEnd(scheduledEnd);
        newMeeting.setTimezoneId(timezoneId);
        newMeeting.setOnlineMeetingUrl(onlineMeetingUrl);
        newMeeting.setOnlineMeetingDetails(onlineMeetingDetails);
        newMeeting.setStatus(EsMeeting.MeetingStatus.DRAFT);
        newMeeting.setCalendarManagedBy(topicMeeting.getDefaultCalendarManagedBy());
        newMeeting.setCreatedByUserId(page.adminUser.getUserId());
        esMeetingDao.save(newMeeting);

        page.redirect(AdminSpacesServlet.Tab.MEETINGS, String.valueOf(topicMeeting.getEsTopicMeetingId()), "saved=1");
    }

    /**
     * The series' calendar invites default (Small Group design, Section 7.1). When future meetings would change,
     * the first post shows them for a confirming click; meetings that have happened keep what they had.
     */
    private void handleCalendarDefault(AdminSpacePage page, EsTopicMeeting series) throws IOException {
        CalendarManagement next = CalendarManagement.parse(page.request.getParameter("calendarManagedBy"));
        if (next == null) {
            renderDetail(page, series, "Choose who sends the calendar invites.", null);
            return;
        }
        CalendarManagementService calendars = new CalendarManagementService();
        List<EsMeeting> changing = calendars.previewSeriesDefault(series, next);
        if (!changing.isEmpty() && page.request.getParameter("confirm") == null) {
            renderDetail(page, series, null, new CalendarPreview(next, changing));
            return;
        }
        List<EsMeeting> changed = calendars.applySeriesDefault(series, next);
        page.redirect(AdminSpacesServlet.Tab.MEETINGS, String.valueOf(series.getEsTopicMeetingId()),
                "calendarSaved=" + changed.size());
    }

    private static String calendarSavedMessage(EsTopicMeeting series, String changedRaw) {
        CalendarManagement value = series.getDefaultCalendarManagedBy() == null ? CalendarManagement.EXTERNAL
                : series.getDefaultCalendarManagedBy();
        int changed;
        try {
            changed = Integer.parseInt(changedRaw);
        } catch (NumberFormatException ex) {
            changed = 0;
        }
        String who = value == CalendarManagement.INTEROPHUB ? "InteropHub sends the calendar invites"
                : "Calendar invites are sent outside InteropHub";
        return who + " for new meetings in this series"
                + (changed == 0 ? "." : changed == 1 ? ", and for 1 future meeting."
                        : ", and for " + changed + " future meetings.");
    }

    /** Future meetings a new series default would change, waiting for a confirming click. */
    private record CalendarPreview(CalendarManagement next, List<EsMeeting> meetings) {
    }

    private void handleCreateSeries(AdminSpacePage page) throws IOException {
        EsTopicMeeting draft = new EsTopicMeeting();
        draft.setEsTopicId(parseLong(page.param("topicId")));
        draft.setMeetingName(page.param("meetingName"));
        draft.setMeetingDescription(page.param("meetingDescription"));
        draft.setOnlineMeetingUrl(page.param("onlineMeetingUrl"));
        draft.setOnlineMeetingDetails(page.param("onlineMeetingDetails"));
        draft.setJoinRequiresApproval(page.request.getParameter("meetingRequiresApproval") != null);

        EsTopic topic = draft.getEsTopicId() == null ? null
                : TOPIC_DAO.findById(draft.getEsTopicId())
                        .filter(t -> page.spaceId().equals(t.getEsTopicSpaceId()))
                        .orElse(null);
        if (topic == null) {
            renderNewSeriesForm(page, draft, "Select the topic this meeting series belongs to.");
            return;
        }
        if (topic.getStatus() != EsTopic.EsTopicStatus.ACTIVE
                || !topicSpaceDao.isActiveSpaceId(topic.getEsTopicSpaceId())) {
            renderNewSeriesForm(page, draft,
                    "Meeting series can only be created for active topics in an active Topic Space.");
            return;
        }
        // A topic hosts at most one series; a previously disabled one is reactivated rather than duplicated.
        EsTopicMeeting meeting = SERIES_DAO.findByTopicId(topic.getEsTopicId()).orElse(null);
        if (meeting != null && meeting.getStatus() == EsTopicMeeting.MeetingStatus.ACTIVE) {
            renderNewSeriesForm(page, draft, "\"" + topic.getTopicName() + "\" already has a meeting series.");
            return;
        }
        if (meeting == null) {
            meeting = new EsTopicMeeting();
            meeting.setEsTopicId(topic.getEsTopicId());
        }
        meeting.setMeetingName(draft.getMeetingName() != null ? draft.getMeetingName() : topic.getTopicName());
        meeting.setMeetingDescription(draft.getMeetingDescription());
        meeting.setOnlineMeetingUrl(draft.getOnlineMeetingUrl());
        meeting.setOnlineMeetingDetails(draft.getOnlineMeetingDetails());
        meeting.setJoinRequiresApproval(draft.getJoinRequiresApproval());
        meeting.setStatus(EsTopicMeeting.MeetingStatus.ACTIVE);
        meeting.setDisabledAt(null);
        meeting.setDisabledByUserId(null);
        EsTopicMeeting saved = SERIES_DAO.saveOrUpdate(meeting);
        page.redirect(AdminSpacesServlet.Tab.MEETINGS, String.valueOf(saved.getEsTopicMeetingId()), "created=1");
    }

    // ---------------------------------------------------------------- pages

    private void renderList(AdminSpacePage page) throws IOException {
        List<AdminMeetingBrowseRow> meetings = SERIES_DAO.findActiveBrowseRowsBySpaceId(page.spaceId());
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Meeting Series</h2>");
            out.println("            <p class=\"aira-meta\">Each topic can host one recurring meeting series. Open a"
                    + " series to manage its members and create agendas for individual meetings. Its name, meeting"
                    + " URL and approval setting are edited on the topic.</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, NEW)) + "\">+ New Meeting Series</a>");
            out.println("            </div>");
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Series Name</th><th>Approved</th><th>Requested</th>"
                    + "<th>Polls and surveys</th></tr></thead>");
            out.println("              <tbody>");
            for (AdminMeetingBrowseRow row : meetings) {
                String id = String.valueOf(row.getEsTopicMeetingId());
                out.println("                <tr>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, id)) + "\">"
                        + escapeHtml(orEmpty(row.getMeetingName())) + "</a></td>");
                out.println("                  <td>" + row.getApprovedCount() + "</td>");
                out.println("                  <td>" + row.getRequestedCount() + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.POLLS) + "?series=" + id) + "\">Polls</a>"
                        + " | <a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS) + "?series=" + id)
                        + "\">Survey assignments</a></td>");
                out.println("                </tr>");
            }
            if (meetings.isEmpty()) {
                out.println("                <tr><td colspan=\"4\">No active meeting series in this Topic Space.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private void renderNewSeriesForm(AdminSpacePage page, EsTopicMeeting draft, String message) throws IOException {
        Set<Long> topicIdsWithSeries = SERIES_DAO.findTopicIdsWithActiveMeeting();
        List<EsTopic> candidates = TOPIC_DAO.findActiveBySpaceIdOrderByTopicName(page.spaceId()).stream()
                .filter(t -> !topicIdsWithSeries.contains(t.getEsTopicId()))
                .collect(Collectors.toList());
        page.render("New Meeting Series", null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">New Meeting Series</h2>");
            out.println("            <p class=\"aira-meta\">A meeting series belongs to a topic; its attendance link and"
                    + " membership come from that topic. Each topic can host one series. (You can also start a series"
                    + " from the topic's edit page.)</p>");
            if (message != null && !message.isBlank()) {
                out.println("            <div class=\"aira-alert aira-alert--info\"><p>" + escapeHtml(message)
                        + "</p></div>");
            }
            if (candidates.isEmpty()) {
                out.println("            <p>Every active topic in this Topic Space already has a meeting series."
                        + " Add a topic first, then start its series.</p>");
            } else {
                out.println("            <form class=\"aira-form\" method=\"post\" action=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, NEW)) + "\">");
                out.println("              <div class=\"aira-field\">");
                out.println("                <label for=\"topicId\">Topic</label>");
                out.println("                <select class=\"aira-select\" id=\"topicId\" name=\"topicId\" required>");
                out.println("                  <option value=\"\">Select a topic&hellip;</option>");
                for (EsTopic t : candidates) {
                    boolean selected = t.getEsTopicId().equals(draft.getEsTopicId());
                    out.println("                  <option value=\"" + t.getEsTopicId() + "\""
                            + (selected ? " selected" : "") + ">" + escapeHtml(orEmpty(t.getTopicName()))
                            + "</option>");
                }
                out.println("                </select>");
                out.println("              </div>");
                printInput(out, "meetingName", "Series Name (defaults to the topic name)", draft.getMeetingName());
                printTextarea(out, "meetingDescription", "Description", draft.getMeetingDescription(), 4);
                printInput(out, "onlineMeetingUrl", "Meeting URL (e.g. Zoom link)", draft.getOnlineMeetingUrl());
                printTextarea(out, "onlineMeetingDetails", "Connection Details (dial-in info, passcode, etc.)",
                        draft.getOnlineMeetingDetails(), 5);
                out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"meetingRequiresApproval\""
                        + (Boolean.TRUE.equals(draft.getJoinRequiresApproval()) ? " checked" : "")
                        + " /> Join Requires Approval</label>");
                out.println("              <div class=\"aira-action-group\">");
                out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Create Meeting Series</button>");
                out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS)) + "\">Cancel</a>");
                out.println("              </div>");
                out.println("            </form>");
            }
            out.println("          </section>");
        });
    }

    private void renderDetail(AdminSpacePage page, EsTopicMeeting meeting, String message,
            CalendarPreview calendarPreview) throws IOException {
        String contextPath = page.contextPath();
        Long meetingId = meeting.getEsTopicMeetingId();
        List<EsTopicMeetingMember> requested = memberDao.findByMeetingIdAndStatus(meetingId, MembershipStatus.REQUESTED);
        List<EsTopicMeetingMember> approved = memberDao.findByMeetingIdAndStatus(meetingId, MembershipStatus.APPROVED);
        List<EsTopicMeetingMember> declined = memberDao.findByMeetingIdAndStatus(meetingId, MembershipStatus.DECLINED);
        List<EsTopicMeetingMember> removed = memberDao.findByMeetingIdAndStatus(meetingId, MembershipStatus.REMOVED);
        Map<Long, User> usersById = loadUsersByMembers(requested, approved, declined, removed);

        EsTopic topic = TOPIC_DAO.findById(meeting.getEsTopicId()).orElse(null);
        String topicCode = topic != null ? topic.getTopicCode() : null;
        String seriesHref = page.href(AdminSpacesServlet.Tab.MEETINGS, String.valueOf(meetingId));
        String backPath = seriesHref.substring(contextPath.length());
        String attendancePath = topicCode != null ? "/attend/" + encodePathSegment(topicCode) : null;
        String attendanceAbsoluteUrl = attendancePath != null ? publicUrlService.resolveExternalUrl(attendancePath)
                : null;
        String attendanceQrUrl = attendancePath != null
                ? buildQrPageUrl(contextPath, attendancePath, "Meeting Attendance", backPath)
                : null;

        List<EsMeeting> agendas = esMeetingDao.findByEsTopicMeetingId(meetingId);
        Map<Long, EsMeetingCommunication> nextScheduledByMeetingId = new LinkedHashMap<>();
        for (EsMeeting agenda : agendas) {
            if (agenda.getEsMeetingId() != null) {
                meetingCommunicationService.findNextScheduledByMeetingId(agenda.getEsMeetingId())
                        .ifPresent(c -> nextScheduledByMeetingId.put(agenda.getEsMeetingId(), c));
            }
        }

        User viewer = new AuthFlowService().findAuthenticatedUser(page.request).orElse(null);
        ViewerTimeZones.Choice timeZone = TimeZoneLine.resolve(page.request, viewer);
        page.render(orEmpty(meeting.getMeetingName()), null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(orEmpty(meeting.getMeetingName()))
                    + "</h2>");
            TimeZoneLine.write(out, page.request, timeZone, viewer != null);
            if (message != null && !message.isBlank()) {
                out.println("            <div class=\"aira-alert aira-alert--info\"><p>" + escapeHtml(message)
                        + "</p></div>");
            }
            if (meeting.getStatus() != EsTopicMeeting.MeetingStatus.ACTIVE) {
                out.println("            <div class=\"aira-alert aira-alert--warning\"><p>This series is disabled."
                        + " Start it again from the topic's edit page.</p></div>");
            }
            if (attendanceAbsoluteUrl != null) {
                out.println("            <p><strong>Attendance URL:</strong> <a class=\"aira-inline-link\" href=\""
                        + escapeHtml(attendanceAbsoluteUrl) + "\">" + escapeHtml(attendanceAbsoluteUrl) + "</a>"
                        // The QR page (/admin/qr) is for InteropHub admins only.
                        + (page.globalAdmin ? " (<a class=\"aira-inline-link\" href=\"" + escapeHtml(attendanceQrUrl)
                                + "\">qr code</a>)" : "")
                        + "</p>");
            }
            out.println("            <div class=\"aira-action-group\">");
            if (topic != null) {
                out.println("              <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                        + "/es/topic-edit/" + topic.getEsTopicId() + "\">Edit Series Settings</a>");
                out.println("              <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                        + "/es/topic/" + topic.getEsTopicId() + "\">View Topic Page</a>");
            }
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.POLLS) + "?series=" + meetingId) + "\">Polls</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.SURVEY_ASSIGNMENTS) + "?series=" + meetingId)
                    + "\">Survey Assignments</a>");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\"" + contextPath
                    + "/es/meeting-series?seriesId=" + meetingId + "\">View Public Meetings</a>");
            out.println("            </div>");
            if (topic != null) {
                out.println("            <p class=\"aira-meta\">Name, meeting URL and approval are set on the topic's"
                        + " edit page.</p>");
            }

            renderAgendasSection(out, page, seriesHref, agendas, nextScheduledByMeetingId, timeZone.zone());
            renderCalendarSection(out, seriesHref, meeting, calendarPreview, timeZone.zone());

            renderMemberGroup(out, seriesHref, "Requested", requested, usersById, List.of("approve", "decline"));
            renderMemberGroup(out, seriesHref, "Approved", approved, usersById, List.of("remove"));
            renderMemberGroup(out, seriesHref, "Declined", declined, usersById, List.of("approve"));
            renderMemberGroup(out, seriesHref, "Removed", removed, usersById, List.of("approve"));
            if (requested.isEmpty() && approved.isEmpty() && declined.isEmpty() && removed.isEmpty()) {
                out.println("            <p class=\"aira-meta\">No members found for this meeting.</p>");
            }
            out.println("            <p><a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS)) + "\">Back to Meeting Series</a></p>");
            out.println("          </section>");
        });
    }

    private void renderCalendarSection(PrintWriter out, String seriesHref, EsTopicMeeting series,
            CalendarPreview preview, ZoneId viewerZone) {
        CalendarManagement current = series.getDefaultCalendarManagedBy() == null ? CalendarManagement.EXTERNAL
                : series.getDefaultCalendarManagedBy();
        String action = escapeHtml(seriesHref);
        out.println("            <h3 class=\"aira-subsection-title\" id=\"calendar-invites\">Calendar invites</h3>");
        if (preview != null) {
            int count = preview.meetings().size();
            String what = preview.next() == CalendarManagement.INTEROPHUB
                    ? "InteropHub will send the calendar invites for new meetings in this series, and for "
                    : "Calendar invites will be sent outside InteropHub for new meetings in this series, and for ";
            out.println("            <div class=\"aira-alert aira-alert--warning\">");
            out.println("              <p>" + escapeHtml(what + (count == 1 ? "this future meeting:"
                    : "these " + count + " future meetings:")) + "</p>");
            out.println("              <ul>");
            MeetingInviteService invites = new MeetingInviteService();
            for (EsMeeting m : preview.meetings()) {
                long sent = preview.next() == CalendarManagement.EXTERNAL ? invites.countSent(m.getEsMeetingId()) : 0;
                out.println("                <li>" + escapeHtml(MeetingTimeFormatter.forViewer(m.getScheduledStart(),
                        m.getScheduledEnd(), m.getTimezoneId(), viewerZone))
                        + (sent > 0 ? escapeHtml(" (" + sent + (sent == 1 ? " person has" : " people have")
                                + " it on their calendar from InteropHub; their invites will be cancelled)") : "")
                        + "</li>");
            }
            out.println("              </ul>");
            out.println("              <p>Meetings that have already happened keep their setting.</p>");
            out.println("              <form method=\"post\" action=\"" + action + "\" class=\"aira-action-group\">");
            out.println("                <input type=\"hidden\" name=\"action\" value=\"calendarDefault\">");
            out.println("                <input type=\"hidden\" name=\"calendarManagedBy\" value=\""
                    + preview.next().name() + "\">");
            out.println("                <input type=\"hidden\" name=\"confirm\" value=\"1\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Change "
                    + (count == 1 ? "it" : "them") + "</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\"" + action
                    + "\">Cancel</a>");
            out.println("              </form>");
            out.println("            </div>");
            return;
        }
        out.println("            <p class=\"aira-meta\">Who sends the calendar invites for new meetings in this series."
                + " With InteropHub, nobody also sends one from Outlook: people get their invites by email from"
                + " InteropHub. Each meeting can be changed on its own page.</p>");
        out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + action + "\">");
        out.println("              <input type=\"hidden\" name=\"action\" value=\"calendarDefault\">");
        for (CalendarManagement value : CalendarManagement.values()) {
            String hint = value == CalendarManagement.INTEROPHUB ? " (InteropHub emails the invites)"
                    : " (someone's Outlook or another tool; InteropHub sends none)";
            out.println("              <label class=\"aira-radio\"><input type=\"radio\" name=\"calendarManagedBy\" value=\""
                    + value.name() + "\"" + (value == current ? " checked" : "") + "> " + escapeHtml(value.label())
                    + "<span class=\"aira-meta\">" + escapeHtml(hint) + "</span></label>");
        }
        out.println("              <div class=\"aira-action-group\">");
        out.println("                <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">Save</button>");
        out.println("              </div>");
        out.println("            </form>");
    }

    private void renderAgendasSection(PrintWriter out, AdminSpacePage page, String seriesHref, List<EsMeeting> agendas,
            Map<Long, EsMeetingCommunication> nextScheduledByMeetingId, ZoneId viewerZone) {
        String contextPath = page.contextPath();
        LocalDateTime cutoff = LocalDateTime.now().minusDays(14);
        List<EsMeeting> visibleAgendas = agendas.stream()
                .filter(a -> a.getScheduledStart() == null || !a.getScheduledStart().isBefore(cutoff))
                .collect(Collectors.toList());

        out.println("            <h3 class=\"aira-subsection-title\">Agendas</h3>");
        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\">");
        out.println("              <thead><tr><th>Meeting Name</th><th>Date and time</th><th>Communication</th>"
                + "<th>Calendar invites</th><th>Status</th></tr></thead>");
        out.println("              <tbody>");
        for (EsMeeting agenda : visibleAgendas) {
            String dateStr = MeetingTimeFormatter.forOrganizer(agenda.getScheduledStart(), agenda.getScheduledEnd(),
                    agenda.getTimezoneId(), viewerZone);
            out.println("                <tr>");
            out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath
                    + "/es/agenda?meetingId=" + agenda.getEsMeetingId() + "\">"
                    + escapeHtml(orEmpty(agenda.getMeetingName())) + "</a></td>");
            out.println("                  <td>" + escapeHtml(dateStr) + "</td>");
            renderCommunicationCell(out, contextPath, agenda, nextScheduledByMeetingId.get(agenda.getEsMeetingId()));
            out.println("                  <td>" + escapeHtml(CalendarManagementRules.of(agenda).label()) + "</td>");
            out.println("                  <td>" + escapeHtml(agenda.getStatus() != null ? agenda.getStatus().name() : "")
                    + "</td>");
            out.println("                </tr>");
        }
        if (visibleAgendas.isEmpty()) {
            out.println("                <tr><td colspan=\"5\">No agendas yet.</td></tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
        out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + escapeHtml(seriesHref) + "\">");
        out.println("              <input type=\"hidden\" name=\"action\" value=\"createAgenda\">");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"agendaDate\">Date</label>");
        out.println("                <input class=\"aira-input\" id=\"agendaDate\" type=\"date\" name=\"agendaDate\" required>");
        out.println("              </div>");
        out.println("              <div class=\"aira-action-group\">");
        out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Create Agenda</button>");
        out.println("              </div>");
        out.println("            </form>");
    }

    private void renderCommunicationCell(PrintWriter out, String contextPath, EsMeeting agenda,
            EsMeetingCommunication nextScheduledCommunication) {
        if (agenda.getEsMeetingId() == null) {
            out.println("                  <td>&mdash;</td>");
            return;
        }
        if (nextScheduledCommunication != null) {
            String type = nextScheduledCommunication.getCommunicationType() != null
                    ? nextScheduledCommunication.getCommunicationType().name()
                    : "SCHEDULED";
            out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath
                    + "/es/meeting-communication-preview?id="
                    + nextScheduledCommunication.getEsMeetingCommunicationId() + "\">Next: " + escapeHtml(type)
                    + " at " + escapeHtml(formatScheduledSend(nextScheduledCommunication)) + "</a></td>");
            return;
        }
        String scheduleUrl = contextPath + "/es/meeting-communication?meetingId=" + agenda.getEsMeetingId();
        String suggestType = suggestTypeForMeetingStatus(agenda.getStatus());
        if (suggestType != null) {
            scheduleUrl += "&suggestType=" + URLEncoder.encode(suggestType, StandardCharsets.UTF_8);
        }
        out.println("                  <td><a class=\"aira-inline-link\" href=\"" + escapeHtml(scheduleUrl)
                + "\">Schedule communication</a></td>");
    }

    private static String suggestTypeForMeetingStatus(EsMeeting.MeetingStatus status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case PROPOSED -> "PROPOSED_AGENDA";
            case FINALIZED -> "FINAL_AGENDA";
            case CANCELLED -> "CANCELLED";
            default -> null;
        };
    }

    private static String formatScheduledSend(EsMeetingCommunication communication) {
        if (communication.getScheduledSendAt() == null) {
            return "";
        }
        ZoneId targetZone = safeZoneId(communication.getTimezoneId());
        ZonedDateTime local = communication.getScheduledSendAt().atZone(ZoneOffset.UTC)
                .withZoneSameInstant(targetZone);
        return DATE_FORMAT.format(local) + " " + targetZone.getId();
    }

    private static ZoneId safeZoneId(String timezoneId) {
        if (timezoneId != null && !timezoneId.isBlank()) {
            try {
                return ZoneId.of(timezoneId);
            } catch (Exception ignored) {
                // fall through
            }
        }
        return ZoneId.of(DEFAULT_TIMEZONE);
    }

    private void renderMemberGroup(PrintWriter out, String seriesHref, String title,
            List<EsTopicMeetingMember> members, Map<Long, User> usersById, List<String> actions) {
        if (members.isEmpty()) {
            return;
        }
        out.println("            <h3 class=\"aira-subsection-title\">" + title + " (" + members.size() + ")</h3>");
        out.println("            <div class=\"aira-table-wrap\">");
        out.println("            <table class=\"aira-table\">");
        out.println("              <thead><tr><th>Email</th><th>Display Name</th><th>Organization</th><th>Joined</th>"
                + "<th>Actions</th></tr></thead>");
        out.println("              <tbody>");
        for (EsTopicMeetingMember member : members) {
            User user = member.getUserId() != null ? usersById.get(member.getUserId()) : null;
            out.println("                <tr>");
            out.println("                  <td>" + escapeHtml(orEmpty(member.getEmail())) + "</td>");
            out.println("                  <td>" + escapeHtml(user != null ? orEmpty(user.getFullName()) : "") + "</td>");
            out.println("                  <td>" + escapeHtml(user != null ? orEmpty(user.getOrganization()) : "")
                    + "</td>");
            out.println("                  <td>" + escapeHtml(member.getCreatedAt() == null ? ""
                    : DATE_FORMAT.format(member.getCreatedAt())) + "</td>");
            out.println("                  <td>");
            out.println("                    <div class=\"aira-action-group\">");
            for (String action : actions) {
                out.println("                    <form method=\"post\" action=\"" + escapeHtml(seriesHref) + "\">");
                out.println("                      <input type=\"hidden\" name=\"memberId\" value=\""
                        + member.getEsTopicMeetingMemberId() + "\">");
                out.println("                      <input type=\"hidden\" name=\"action\" value=\"" + escapeHtml(action)
                        + "\">");
                out.println("                      <button class=\"aira-button aira-button--secondary aira-button--small\" type=\"submit\">"
                        + escapeHtml(Character.toUpperCase(action.charAt(0)) + action.substring(1)) + "</button>");
                out.println("                    </form>");
            }
            out.println("                    </div>");
            out.println("                  </td>");
            out.println("                </tr>");
        }
        out.println("              </tbody>");
        out.println("            </table>");
        out.println("            </div>");
    }

    @SafeVarargs
    private Map<Long, User> loadUsersByMembers(List<EsTopicMeetingMember>... groups) {
        List<Long> userIds = new ArrayList<>();
        for (List<EsTopicMeetingMember> group : groups) {
            for (EsTopicMeetingMember m : group) {
                if (m.getUserId() != null && !userIds.contains(m.getUserId())) {
                    userIds.add(m.getUserId());
                }
            }
        }
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userDao.findByIds(userIds).stream()
                .collect(Collectors.toMap(User::getUserId, u -> u, (a, b) -> a, LinkedHashMap::new));
    }

    private static void printInput(PrintWriter out, String name, String label, String value) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name
                + "\" type=\"text\" value=\"" + escapeHtml(orEmpty(value)) + "\" />");
        out.println("              </div>");
    }

    private static void printTextarea(PrintWriter out, String name, String label, String value, int rows) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"" + name + "\" name=\"" + name + "\" rows=\""
                + rows + "\">" + escapeHtml(orEmpty(value)) + "</textarea>");
        out.println("              </div>");
    }

    static String buildQrPageUrl(String contextPath, String targetPath, String label, String backPath) {
        return contextPath + "/admin/qr?target=" + URLEncoder.encode(targetPath, StandardCharsets.UTF_8)
                + "&label=" + URLEncoder.encode(label, StandardCharsets.UTF_8)
                + "&back=" + URLEncoder.encode(backPath, StandardCharsets.UTF_8);
    }

    static String encodePathSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
