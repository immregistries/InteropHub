package org.airahub.interophub.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EmailSendLogDao;
import org.airahub.interophub.dao.EsMeetingAvailabilityDao;
import org.airahub.interophub.dao.EsMeetingCalendarInviteDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsMeetingInviteRequestDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.EsTopicMeetingMemberDao;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EmailSendLog;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.model.EsMeetingCalendarInvite;
import org.airahub.interophub.model.EsMeetingInviteRequest;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.EsTopicMeetingMember;
import org.airahub.interophub.model.User;

/**
 * InteropHub-managed calendar invites (Small Group design, Sections 7.3 to
 * 7.6): "Email me the calendar invites" requests, and the sender that keeps
 * each person's calendar in step with what they should have. It runs on the
 * Small Group campaign scheduler's one thread, every minute and straight away
 * after a change ({@link #kick()}), so a missed run catches up and nothing is
 * sent twice.
 *
 * <p>Sent for meetings that are InteropHub-managed, not cancelled and haven't
 * started: a REQUEST to those who should have the invite and haven't got it,
 * and a CANCEL to those who have it and no longer should (they said they can't
 * attend, asked to stop, left the Group or the series, opted out of all email,
 * or the meeting moved to Outside InteropHub). Reschedules and cancelled
 * meetings are piece 10.
 */
public class MeetingInviteService {

    private static final Logger LOGGER = Logger.getLogger(MeetingInviteService.class.getName());

    /** The From name, and the invite's ORGANIZER name. */
    static final String SENDER_NAME = "AIRA Meetings";

    private final EsMeetingDao meetingDao = new EsMeetingDao();
    private final EsTopicMeetingDao seriesDao = new EsTopicMeetingDao();
    private final EsMeetingInviteRequestDao requestDao = new EsMeetingInviteRequestDao();
    private final EsMeetingCalendarInviteDao inviteDao = new EsMeetingCalendarInviteDao();
    private final EsMeetingAvailabilityDao availabilityDao = new EsMeetingAvailabilityDao();
    private final EsTopicMeetingMemberDao registrantDao = new EsTopicMeetingMemberDao();
    private final EsSmallGroupDao smallGroupDao = new EsSmallGroupDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final UserDao userDao = new UserDao();

    /** Has the sender look at what's due now, on the scheduler's thread. */
    public static void kick() {
        SmallGroupCampaignScheduler.kick();
    }

    // ------------------------------------------------------------------
    // Requests
    // ------------------------------------------------------------------

    /** The person's standing request for the series, if any. */
    public Optional<EsMeetingInviteRequest> request(Long seriesId, User user) {
        if (user == null) {
            return Optional.empty();
        }
        return requestDao.findBySeriesAndUser(seriesId, user.getUserId()).filter(EsMeetingInviteRequest::isActive);
    }

    /**
     * Email me the calendar invites for this series. Asking again also retries
     * any invite the mail server refused.
     */
    public void requestInvites(Long seriesId, User user) {
        if (user == null || seriesId == null) {
            throw new IllegalArgumentException("Sign in to ask for the calendar invites.");
        }
        if (!canRequest(seriesId, user)) {
            throw new IllegalArgumentException("InteropHub doesn't send calendar invites for this series to you.");
        }
        EsMeetingInviteRequest request = requestDao.findBySeriesAndUser(seriesId, user.getUserId())
                .orElseGet(EsMeetingInviteRequest::new);
        request.setEsTopicMeetingId(seriesId);
        request.setUserId(user.getUserId());
        request.setRequestedAt(LocalDateTime.now());
        request.setWithdrawnAt(null);
        requestDao.save(request);
        List<Long> meetingIds = new ArrayList<>();
        for (EsMeeting meeting : meetingDao.findByEsTopicMeetingId(seriesId)) {
            meetingIds.add(meeting.getEsMeetingId());
        }
        for (EsMeetingCalendarInvite invite : inviteDao.findByUserAndMeetingIds(user.getUserId(), meetingIds)) {
            if (invite.getState() == EsMeetingCalendarInvite.State.FAILED) {
                invite.setState(EsMeetingCalendarInvite.State.CANCELLED);
                inviteDao.save(invite);
            }
        }
        kick();
    }

    /** Stop emailing me the invites: the ones already sent are taken back. */
    public void withdraw(Long seriesId, User user) {
        if (user == null) {
            return;
        }
        requestDao.findBySeriesAndUser(seriesId, user.getUserId()).filter(EsMeetingInviteRequest::isActive)
                .ifPresent(request -> {
                    request.setWithdrawnAt(LocalDateTime.now());
                    requestDao.save(request);
                });
        kick();
    }

    /**
     * Whether InteropHub would send this person invites for the series: it has
     * an InteropHub-managed meeting ahead, and they are an active Group member
     * of a Small Group on it or an approved registrant (Section 7.5).
     */
    public boolean canRequest(Long seriesId, User user) {
        if (seriesId == null || user == null) {
            return false;
        }
        Instant now = Instant.now();
        boolean managedAhead = false;
        for (EsMeeting meeting : meetingDao.findByEsTopicMeetingId(seriesId)) {
            if (meeting.isCalendarManagedByInteropHub() && meeting.getStatus() != EsMeeting.MeetingStatus.CANCELLED
                    && CalendarManagementRules.startInstant(meeting).isAfter(now)) {
                managedAhead = true;
                break;
            }
        }
        if (!managedAhead) {
            return false;
        }
        String email = EsNormalizer.normalizeEmail(user.getEmail());
        List<Long> groupIds = new ArrayList<>();
        for (EsSmallGroup group : smallGroupDao.findLiveBySeriesIds(List.of(seriesId))) {
            groupIds.add(group.getEsSmallGroupId());
        }
        for (SmallGroupQueries.GroupMember member : SmallGroupQueries.activeGroupMembers(groupIds)) {
            if (matches(member.userId(), member.emailNormalized(), user.getUserId(), email)) {
                return true;
            }
        }
        for (EsTopicMeetingMember registrant : registrantDao.findByMeetingIdAndStatus(seriesId,
                EsTopicMeetingMember.MembershipStatus.APPROVED)) {
            if (matches(registrant.getUserId(), registrant.getEmailNormalized(), user.getUserId(), email)) {
                return true;
            }
        }
        return false;
    }

    /** How many people have this meeting on their calendar from InteropHub (the switch warning). */
    public long countSent(Long meetingId) {
        return inviteDao.countSent(meetingId);
    }

    /** One person's invite rows for these meetings, by meeting id. */
    public Map<Long, EsMeetingCalendarInvite> invitesFor(User user, Collection<Long> meetingIds) {
        Map<Long, EsMeetingCalendarInvite> byMeeting = new HashMap<>();
        if (user == null) {
            return byMeeting;
        }
        for (EsMeetingCalendarInvite invite : inviteDao.findByUserAndMeetingIds(user.getUserId(), meetingIds)) {
            byMeeting.put(invite.getEsMeetingId(), invite);
        }
        return byMeeting;
    }

    /**
     * Each person's invites for a Small Group (Group table and Coverage), by
     * user id: requested or not, and how many of the group's meetings ahead
     * they have an invite for. Empty when InteropHub sends none of the
     * group's invites.
     */
    public Map<Long, String> groupLabels(EsSmallGroup group, Collection<Long> userIds) {
        Map<Long, String> labels = new HashMap<>();
        if (group == null || group.getEsTopicMeetingId() == null || userIds == null || userIds.isEmpty()) {
            return labels;
        }
        Instant now = Instant.now();
        List<Long> meetingIds = new ArrayList<>();
        for (EsMeeting meeting : new SmallGroupMeetingService().meetings(group)) {
            if (meeting.isCalendarManagedByInteropHub() && !SmallGroupMeetingRules.started(meeting, now)) {
                meetingIds.add(meeting.getEsMeetingId());
            }
        }
        if (meetingIds.isEmpty()) {
            return labels;
        }
        Set<Long> requesters = new HashSet<>();
        for (EsMeetingInviteRequest request : requestDao.findActiveBySeriesIds(List.of(group.getEsTopicMeetingId()))) {
            requesters.add(request.getUserId());
        }
        Map<Long, Integer> sent = new HashMap<>();
        for (EsMeetingCalendarInvite invite : inviteDao.findByMeetingIds(meetingIds)) {
            if (invite.getState() == EsMeetingCalendarInvite.State.SENT) {
                sent.merge(invite.getUserId(), 1, Integer::sum);
            }
        }
        for (Long userId : userIds) {
            labels.put(userId, MeetingInviteRules.groupLabel(true, requesters.contains(userId),
                    sent.getOrDefault(userId, 0)));
        }
        return labels;
    }

    /** Everyone InteropHub has sent this meeting's invite to, for staff on the meeting page. */
    public List<EsMeetingCalendarInvite> invitesForMeeting(Long meetingId) {
        return inviteDao.findByMeetingIds(List.of(meetingId));
    }

    // ------------------------------------------------------------------
    // The sender
    // ------------------------------------------------------------------

    /** Sends what's due. Returns how many emails went. */
    public int processDue() {
        Instant now = Instant.now();
        Map<Long, EsMeeting> candidates = new LinkedHashMap<>();
        // A day back covers every zone; the exact start is checked below.
        for (EsMeeting meeting : meetingDao.findInteropHubManagedFrom(LocalDateTime.now().minusDays(1))) {
            candidates.put(meeting.getEsMeetingId(), meeting);
        }
        List<Long> withSent = inviteDao.findMeetingIdsWithSent();
        withSent.removeAll(candidates.keySet());
        for (EsMeeting meeting : meetingDao.findByIds(withSent)) {
            candidates.put(meeting.getEsMeetingId(), meeting);
        }
        List<EsMeeting> meetings = new ArrayList<>();
        for (EsMeeting meeting : candidates.values()) {
            // Cancelled meetings stay in, so standing invites to them are cancelled.
            if (meeting.getScheduledStart() != null && CalendarManagementRules.startInstant(meeting).isAfter(now)) {
                meetings.add(meeting);
            }
        }
        if (meetings.isEmpty()) {
            return 0;
        }
        Context context = new Context(meetings);
        int sent = 0;
        for (EsMeeting meeting : meetings) {
            sent += reconcile(context, meeting);
        }
        return sent;
    }

    /** Everything the sender needs for one run, loaded once. */
    private final class Context {
        final Map<Long, EsTopicMeeting> series = new HashMap<>();
        final Map<Long, Set<Long>> requestersBySeries = new HashMap<>();
        final Map<Long, List<EsSmallGroup>> groupsBySeries = new HashMap<>();
        final Map<Long, List<SmallGroupQueries.GroupMember>> membersByGroup = new HashMap<>();
        final Map<Long, List<EsTopicMeetingMember>> registrantsBySeries = new HashMap<>();
        final Map<Long, Map<Long, EsMeetingAvailability>> answersByMeeting = new HashMap<>();
        final Map<Long, Map<Long, EsMeetingCalendarInvite>> invitesByMeeting = new HashMap<>();
        final Map<Long, Optional<User>> users = new HashMap<>();
        final Map<String, Boolean> optedOut = new HashMap<>();

        Context(List<EsMeeting> meetings) {
            Set<Long> seriesIds = new HashSet<>();
            List<Long> meetingIds = new ArrayList<>();
            for (EsMeeting meeting : meetings) {
                seriesIds.add(meeting.getEsTopicMeetingId());
                meetingIds.add(meeting.getEsMeetingId());
            }
            for (Long seriesId : seriesIds) {
                seriesDao.findById(seriesId).ifPresent(s -> series.put(seriesId, s));
                registrantsBySeries.put(seriesId, registrantDao.findByMeetingIdAndStatus(seriesId,
                        EsTopicMeetingMember.MembershipStatus.APPROVED));
            }
            for (EsMeetingInviteRequest request : requestDao.findActiveBySeriesIds(seriesIds)) {
                requestersBySeries.computeIfAbsent(request.getEsTopicMeetingId(), k -> new HashSet<>())
                        .add(request.getUserId());
            }
            List<Long> groupIds = new ArrayList<>();
            for (EsSmallGroup group : smallGroupDao.findLiveBySeriesIds(seriesIds)) {
                groupsBySeries.computeIfAbsent(group.getEsTopicMeetingId(), k -> new ArrayList<>()).add(group);
                groupIds.add(group.getEsSmallGroupId());
            }
            for (SmallGroupQueries.GroupMember member : SmallGroupQueries.activeGroupMembers(groupIds)) {
                membersByGroup.computeIfAbsent(member.smallGroupId(), k -> new ArrayList<>()).add(member);
            }
            for (EsMeetingAvailability answer : availabilityDao.findByMeetingIds(meetingIds)) {
                answersByMeeting.computeIfAbsent(answer.getEsMeetingId(), k -> new HashMap<>())
                        .put(answer.getUserId(), answer);
            }
            for (EsMeetingCalendarInvite invite : inviteDao.findByMeetingIds(meetingIds)) {
                invitesByMeeting.computeIfAbsent(invite.getEsMeetingId(), k -> new HashMap<>())
                        .put(invite.getUserId(), invite);
            }
        }

        Optional<User> user(Long userId) {
            return users.computeIfAbsent(userId, id -> userDao.findById(id));
        }

        boolean optedOut(String email) {
            return email != null && optedOut.computeIfAbsent(email, subscriptionDao::hasGeneralUnsubscribed);
        }
    }

    private int reconcile(Context context, EsMeeting meeting) {
        Long seriesId = meeting.getEsTopicMeetingId();
        List<EsSmallGroup> covering = new ArrayList<>();
        for (EsSmallGroup group : context.groupsBySeries.getOrDefault(seriesId, List.of())) {
            if (!SmallGroupMeetingRules.inCycle(group, List.of(meeting)).isEmpty()) {
                covering.add(group);
            }
        }
        Map<Long, EsMeetingCalendarInvite> invites = context.invitesByMeeting.getOrDefault(meeting.getEsMeetingId(),
                Map.of());
        Set<Long> requesters = context.requestersBySeries.getOrDefault(seriesId, Set.of());
        Set<Long> people = new HashSet<>(requesters);
        people.addAll(invites.keySet());
        int sent = 0;
        for (Long userId : people) {
            Optional<User> user = context.user(userId);
            if (user.isEmpty() || EsNormalizer.normalizeEmail(user.get().getEmail()) == null) {
                continue;
            }
            String email = EsNormalizer.normalizeEmail(user.get().getEmail());
            boolean groupMember = false;
            for (EsSmallGroup group : covering) {
                for (SmallGroupQueries.GroupMember member : context.membersByGroup
                        .getOrDefault(group.getEsSmallGroupId(), List.of())) {
                    groupMember |= matches(member.userId(), member.emailNormalized(), userId, email);
                }
            }
            boolean registrant = false;
            for (EsTopicMeetingMember member : context.registrantsBySeries.getOrDefault(seriesId, List.of())) {
                registrant |= matches(member.getUserId(), member.getEmailNormalized(), userId, email);
            }
            EsMeetingAvailability answer = context.answersByMeeting.getOrDefault(meeting.getEsMeetingId(), Map.of())
                    .get(userId);
            MeetingInviteRules.Reason reason = MeetingInviteRules.reason(
                    meeting.getStatus() == EsMeeting.MeetingStatus.CANCELLED, new MeetingInviteRules.Facts(
                    meeting.isCalendarManagedByInteropHub(), requesters.contains(userId), context.optedOut(email),
                    !covering.isEmpty(), groupMember, answer == null ? null : answer.isCanAttend(), registrant));
            EsMeetingCalendarInvite existing = invites.get(userId);
            MeetingInviteRules.Action action = MeetingInviteRules.action(reason, existing,
                    meeting.getScheduledStart(), meeting.getScheduledEnd(), meeting.getTimezoneId(),
                    joinFingerprint(meeting));
            if (action == MeetingInviteRules.Action.NONE) {
                continue;
            }
            try {
                String answerUrl = groupMember && !covering.isEmpty()
                        ? SmallGroupCampaignService.PAGE_PATH + covering.get(0).getEsSmallGroupId() + "#step-2"
                        : null;
                if (send(context.series.get(seriesId), meeting, user.get(), existing, action, reason, answerUrl)) {
                    sent++;
                }
            } catch (RuntimeException ex) {
                // One person's problem doesn't hold up everyone else's invites.
                LOGGER.log(Level.WARNING, "Could not send the calendar invite for meeting "
                        + meeting.getEsMeetingId() + " to user " + userId, ex);
            }
        }
        return sent;
    }

    /** Sends one REQUEST or CANCEL and records it. Returns whether it went. */
    private boolean send(EsTopicMeeting series, EsMeeting meeting, User user, EsMeetingCalendarInvite existing,
            MeetingInviteRules.Action action, MeetingInviteRules.Reason reason, String answerPath) {
        EsMeetingCalendarInvite invite = existing != null ? existing : new EsMeetingCalendarInvite();
        boolean update = action == MeetingInviteRules.Action.UPDATE;
        boolean request = update || action == MeetingInviteRules.Action.REQUEST;
        // What the invite said before the move, for the update email.
        Moved moved = update ? new Moved(existing.getLastStartSent(), existing.getLastEndSent(),
                existing.getLastTimezoneSent(), MeetingInviteRules.joinChanged(existing, joinFingerprint(meeting)))
                : null;
        int sequence = MeetingInviteRules.nextSequence(existing);
        String baseUrl = new PublicUrlService().resolveExternalBaseUrl();
        EmailService emailService = new EmailService();
        // The ORGANIZER must be the address the email comes from; a cancellation
        // goes from the address the invite went from, so the clients match it.
        String organizer = existing != null && existing.getOrganizerEmail() != null ? existing.getOrganizerEmail()
                : emailService.resolveFrom(EmailMessage.builder(EmailReason.MEETING_CALENDAR_INVITE,
                        user.getEmail(), "Invitation").paragraph("Invitation").fromName(SENDER_NAME).build())
                        .address();
        String seriesName = series == null ? null : series.getMeetingName();
        String answerUrl = answerPath == null ? null : baseUrl + answerPath;
        EmailMessage message = message(meeting, seriesName, user, request, reason, sequence, organizer, baseUrl,
                Instant.now(), moved, answerUrl);
        try {
            EmailService.SendResult result = emailService.send(message);
            invite.setEsMeetingId(meeting.getEsMeetingId());
            invite.setUserId(user.getUserId());
            invite.setEmail(user.getEmail());
            invite.setUid(MeetingCalendarFile.uidFor(meeting.getEsMeetingId()));
            invite.setSequence(sequence);
            invite.setState(request ? EsMeetingCalendarInvite.State.SENT : EsMeetingCalendarInvite.State.CANCELLED);
            invite.setLastMethod(request ? EsMeetingCalendarInvite.Method.REQUEST
                    : EsMeetingCalendarInvite.Method.CANCEL);
            invite.setLastReason(reason.name());
            invite.setLastSentAt(LocalDateTime.now());
            if (request) {
                invite.setLastStartSent(meeting.getScheduledStart());
                invite.setLastEndSent(meeting.getScheduledEnd());
                invite.setLastTimezoneSent(meeting.getTimezoneId());
                invite.setLastJoinSent(joinFingerprint(meeting));
            }
            invite.setOrganizerEmail(organizer);
            inviteDao.save(invite);
            log(message, user, result);
            return true;
        } catch (EmailService.EmailSendException ex) {
            String code = ex.getSmtpReplyCode();
            if (request && code != null && code.startsWith("5")) {
                // The server refused the address: it won't work on a retry.
                invite.setEsMeetingId(meeting.getEsMeetingId());
                invite.setUserId(user.getUserId());
                invite.setEmail(user.getEmail());
                invite.setUid(MeetingCalendarFile.uidFor(meeting.getEsMeetingId()));
                invite.setSequence(existing == null ? 0 : existing.getSequence());
                invite.setState(EsMeetingCalendarInvite.State.FAILED);
                invite.setLastMethod(EsMeetingCalendarInvite.Method.REQUEST);
                invite.setLastReason(reason.name());
                invite.setLastSentAt(LocalDateTime.now());
                invite.setOrganizerEmail(organizer);
                inviteDao.save(invite);
            }
            LOGGER.log(Level.WARNING, "Could not send the calendar invite to " + user.getEmail(), ex);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not send the calendar invite to " + user.getEmail(), ex);
        }
        return false;
    }

    private void log(EmailMessage message, User user, EmailService.SendResult result) {
        EmailSendLog entry = new EmailSendLog();
        entry.setEmailReason(message.reason());
        entry.setRecipientEmail(user.getEmail());
        entry.setRecipientEmailNormalized(EsNormalizer.normalizeEmail(user.getEmail()));
        entry.setUserId(user.getUserId());
        entry.setSubject(message.subject());
        entry.setBodyText(result.getBodyText());
        entry.setSmtpMessageId(result.getSmtpMessageId());
        entry.setSmtpProvider(result.getSmtpProvider());
        new EmailSendLogDao().log(entry);
    }

    // ------------------------------------------------------------------
    // The email
    // ------------------------------------------------------------------

    /** The invite or the cancellation, with its calendar part (Sections 7.3 and 7.6). */
    static EmailMessage message(EsMeeting meeting, String seriesName, User user, boolean request,
            MeetingInviteRules.Reason reason, int sequence, String organizerEmail, String baseUrl, Instant now) {
        return message(meeting, seriesName, user, request, reason, sequence, organizerEmail, baseUrl, now, null,
                null);
    }

    static String joinFingerprint(EsMeeting meeting) {
        return MeetingInviteRules.joinFingerprint(MeetingCalendarFile.joinUrl(meeting),
                MeetingCalendarFile.joinDetails(meeting));
    }

    /**
     * What a standing invite was last sent with, before the meeting changed: its
     * times, and whether the join link or details have changed since.
     */
    record Moved(LocalDateTime start, LocalDateTime end, String timezoneId, boolean joinChanged) {
        Moved(LocalDateTime start, LocalDateTime end, String timezoneId) {
            this(start, end, timezoneId, false);
        }
    }

    /**
     * As above; {@code moved} (not null) makes it the update for a meeting that
     * moved (Section 7.4), and {@code answerUrl} (a Small Group meeting) asks the
     * person to say again whether they can attend.
     */
    static EmailMessage message(EsMeeting meeting, String seriesName, User user, boolean request,
            MeetingInviteRules.Reason reason, int sequence, String organizerEmail, String baseUrl, Instant now,
            Moved moved, String answerUrl) {
        String pageUrl = MeetingCalendarFile.meetingPageUrl(baseUrl, meeting.getEsMeetingId());
        ZoneId zone = ReviewTimes.zone(user);
        String when = MeetingTimeFormatter.forViewer(meeting.getScheduledStart(), meeting.getScheduledEnd(),
                meeting.getTimezoneId(), zone);
        String day = MeetingTimeFormatter.toViewerZone(meeting.getScheduledStart(), meeting.getTimezoneId(), zone)
                .format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", java.util.Locale.ENGLISH));
        String name = meeting.getMeetingName() == null || meeting.getMeetingName().isBlank() ? "InteropHub meeting"
                : meeting.getMeetingName();
        String series = seriesName == null || seriesName.isBlank() ? name : seriesName;
        String description = MeetingCalendarFile.description(meeting, pageUrl,
                request ? "This invite is sent by InteropHub and is updated if the meeting changes."
                        : "InteropHub has taken this meeting off your calendar.");
        String joinUrl = MeetingCalendarFile.joinUrl(meeting);
        String where = joinUrl != null ? "Online: " + joinUrl
                : "Online. The meeting page has the agenda and the join link.";
        String ics = MeetingCalendarFile.write(new MeetingCalendarFile.Event(request ? "REQUEST" : "CANCEL",
                MeetingCalendarFile.uidFor(meeting.getEsMeetingId()), sequence, now, name,
                meeting.getScheduledStart(), meeting.getScheduledEnd(), meeting.getTimezoneId(),
                MeetingCalendarFile.location(meeting, pageUrl), pageUrl, description, !request, SENDER_NAME, organizerEmail, user.getEmail()));
        EmailMessage.Builder builder;
        if (request && moved != null) {
            boolean startMoved = !java.util.Objects.equals(moved.start(), meeting.getScheduledStart())
                    || (moved.timezoneId() != null && !moved.timezoneId().equals(meeting.getTimezoneId()));
            boolean timeChanged = startMoved
                    || !java.util.Objects.equals(moved.end(), meeting.getScheduledEnd());
            String was = MeetingTimeFormatter.forViewer(moved.start(), moved.end(),
                    moved.timezoneId() == null ? meeting.getTimezoneId() : moved.timezoneId(), zone);
            builder = EmailMessage.builder(EmailReason.MEETING_CALENDAR_UPDATE, user.getEmail(),
                    "Updated invitation: " + name + ", " + day);
            if (timeChanged) {
                builder.preheader("This meeting has moved to " + when + ".")
                        .heading(name)
                        .paragraph(startMoved
                                ? "This meeting has moved. Your calendar should update the event."
                                : "This meeting's time has changed. Your calendar should update the event.")
                        .detail("Now", when)
                        .detail("Was", was);
                if (moved.joinChanged()) {
                    builder.paragraph("The join link has changed too.");
                }
            } else {
                builder.preheader("The join link for " + when + " has changed.")
                        .heading(name)
                        .paragraph("The join link or details for this meeting have changed. Your calendar should"
                                + " update the event.")
                        .detail("When", when);
            }
            builder.detail("Where", where);
            // Step 2 asks again only when the start moves (piece 8-3).
            if (answerUrl != null && startMoved) {
                builder.paragraph("Please tell us again whether you can attend at the new time.")
                        .primaryAction("Can you attend?", answerUrl)
                        .secondaryAction("Open the meeting page", pageUrl);
            } else {
                builder.primaryAction("Open the meeting page", pageUrl);
            }
            builder.closingParagraph("To stop getting the invites for " + series
                    + ", use the link on the meeting page.")
                    .footerReason("You got this because InteropHub had sent you a calendar invite for this"
                            + " meeting.");
        } else if (request) {
            builder = EmailMessage.builder(EmailReason.MEETING_CALENDAR_INVITE, user.getEmail(),
                    "Invitation: " + name + ", " + day)
                    .preheader("Your calendar invite for " + when + ".")
                    .heading(name)
                    .paragraph("Here is your calendar invite for this meeting. Your calendar should show it, or"
                            + " offer to add it.")
                    .detail("When", when)
                    .detail("Where", where)
                    .primaryAction("Open the meeting page", pageUrl);
            if (joinUrl != null) {
                builder.secondaryAction("Join the meeting", joinUrl);
            }
            builder.closingParagraph("If the meeting moves, InteropHub will update this invite. To stop getting"
                            + " the invites for " + series + ", use the link on the meeting page.")
                    .footerReason("You got this because you asked InteropHub to email you the calendar invites"
                            + " for " + series + ".");
        } else {
            builder = EmailMessage.builder(EmailReason.MEETING_CALENDAR_CANCEL, user.getEmail(),
                    (reason == MeetingInviteRules.Reason.MEETING_CANCELLED ? "Cancelled: " : "Removed from your calendar: ")
                            + name + ", " + day)
                    .preheader("InteropHub has taken this meeting off your calendar.")
                    .heading(name)
                    .paragraph(cancelReason(reason, series))
                    .detail("When", when)
                    .primaryAction("Open the meeting page", pageUrl)
                    .footerReason("You got this because InteropHub had sent you a calendar invite for this"
                            + " meeting.");
        }
        return builder.category(EmailCategory.CALENDAR)
                .contextLine(series)
                .signature("InteropHub")
                .fromName(SENDER_NAME)
                .calendarInvite(request ? "REQUEST" : "CANCEL", ics)
                .build();
    }

    /** Why a cancellation was sent, in a sentence for the email. */
    static String cancelReason(MeetingInviteRules.Reason reason, String series) {
        return switch (reason) {
            case CANT_ATTEND -> "You said you can't attend this meeting, so we've taken it off your calendar."
                    + " If you can attend after all, change your answer and we'll send the invite again.";
            case NOT_ANSWERED -> "This meeting is waiting for your answer, so we've taken it off your calendar"
                    + " for now. Say you can attend and we'll send the invite again.";
            case WITHDRAWN -> "You asked InteropHub to stop emailing you the calendar invites for " + series
                    + ", so we've taken this meeting off your calendar.";
            case OPTED_OUT -> "You've opted out of InteropHub emails, so we've taken this meeting off your"
                    + " calendar.";
            case MANAGED_OUTSIDE -> "The invites for this meeting now come from outside InteropHub, so we've"
                    + " taken InteropHub's copy off your calendar. The organizer will send a new invite.";
            case MEETING_CANCELLED -> "This meeting has been cancelled, so we've taken it off your calendar.";
            default -> "You're no longer on the invitation list for this meeting, so we've taken it off your"
                    + " calendar.";
        };
    }

    static boolean matches(Long rowUserId, String rowEmail, Long userId, String emailNormalized) {
        if (rowUserId != null) {
            return rowUserId.equals(userId);
        }
        return rowEmail != null && rowEmail.equals(emailNormalized);
    }
}
