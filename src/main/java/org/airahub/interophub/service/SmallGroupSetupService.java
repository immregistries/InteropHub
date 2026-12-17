package org.airahub.interophub.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.airahub.interophub.dao.EsMeetingCalendarInviteDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicMeetingDao;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingCalendarInvite;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicMeeting;
import org.airahub.interophub.model.User;

/**
 * The Small Group page's Getting ready panel and Meetings section: what's set up
 * so far, and the three things an organizer does from there that used to live on
 * other pages (the guide and who can read it, the series' Zoom link, adding a
 * meeting).
 */
public class SmallGroupSetupService {

    /** Meetings are created at this length when no end is given. */
    static final int DEFAULT_MINUTES = 60;
    static final String DEFAULT_ZONE = "America/New_York";

    /** One meeting in the cycle, with how many people hold InteropHub's invite for it. */
    public record MeetingRow(EsMeeting meeting, int invitesSent) {
    }

    /** Everything the panel and the Meetings section show. {@code zoneId}: the series' meetings' zone. */
    public record Setup(List<SmallGroupSetupRules.Step> steps, EsTopicMeeting series, List<MeetingRow> meetings,
            String zoneId, int upcomingWithoutOwnLink) {

        public SmallGroupSetupRules.Step step(SmallGroupSetupRules.Key key) {
            for (SmallGroupSetupRules.Step step : steps) {
                if (step.key() == key) {
                    return step;
                }
            }
            return null;
        }
    }

    private final EsTopicMeetingDao seriesDao = new EsTopicMeetingDao();
    private final EsMeetingDao meetingDao = new EsMeetingDao();
    private final EsMeetingCalendarInviteDao inviteDao = new EsMeetingCalendarInviteDao();

    public Setup load(EsSmallGroup group, List<EsMeeting> cycleMeetings, SmallGroupQueries.GuideChoice guide,
            List<SmallGroupCampaignService.Summary> campaigns, ChecklistHints.Kickoff kickoff) {
        EsTopicMeeting series = group.getEsTopicMeetingId() == null ? null
                : seriesDao.findById(group.getEsTopicMeetingId()).orElse(null);
        Map<Long, Integer> sent = new HashMap<>();
        List<Long> ids = new ArrayList<>();
        for (EsMeeting meeting : cycleMeetings) {
            ids.add(meeting.getEsMeetingId());
        }
        if (!ids.isEmpty()) {
            for (EsMeetingCalendarInvite invite : inviteDao.findByMeetingIds(ids)) {
                if (invite.getState() == EsMeetingCalendarInvite.State.SENT) {
                    sent.merge(invite.getEsMeetingId(), 1, Integer::sum);
                }
            }
        }
        List<MeetingRow> rows = new ArrayList<>();
        int withoutJoin = 0;
        int outside = 0;
        for (EsMeeting meeting : cycleMeetings) {
            rows.add(new MeetingRow(meeting, sent.getOrDefault(meeting.getEsMeetingId(), 0)));
            if (MeetingCalendarFile.joinUrl(meeting) == null) {
                withoutJoin++;
            }
            if (!meeting.isCalendarManagedByInteropHub()) {
                outside++;
            }
        }
        int campaignsSent = 0;
        int invited = 0;
        int answered = 0;
        for (SmallGroupCampaignService.Summary summary : campaigns == null
                ? List.<SmallGroupCampaignService.Summary>of() : campaigns) {
            if (summary.sent()) {
                campaignsSent++;
            }
            invited += summary.invited();
            answered += summary.answered();
        }
        SmallGroupSetupRules.Facts facts = new SmallGroupSetupRules.Facts(series != null,
                group.getCycleStartDate() != null && group.getCloseoutDate() != null, guide != null,
                guide != null && guide.groupOnly(), cycleMeetings.size(), withoutJoin, outside,
                group.isParticipationOpen(), campaignsSent, invited, answered,
                kickoff == null ? null : kickoff.roundNumber(), kickoff == null ? 0 : kickoff.reviewers());
        List<EsMeeting> upcoming = series == null ? List.of() : upcoming(series);
        int withoutOwn = 0;
        for (EsMeeting meeting : upcoming) {
            if (usesSeriesLink(meeting, series)) {
                withoutOwn++;
            }
        }
        return new Setup(SmallGroupSetupRules.steps(facts), series, rows, zoneOf(cycleMeetings, upcoming),
                withoutOwn);
    }

    /**
     * Links the group's Topic Reference and sets who can read it: only the
     * Small Group, or anyone who can see the topic.
     */
    public void saveGuide(User actor, EsInitiative initiative, EsSmallGroup group, Long guideDocumentId,
            boolean groupOnly) {
        SmallGroupService smallGroups = new SmallGroupService();
        SmallGroupQueries.GuideChoice guide = smallGroups.linkGuide(actor, initiative, group, guideDocumentId);
        if (guide == null || guide.groupOnly() == groupOnly) {
            return;
        }
        try {
            new GuideRegistrationService().update(actor, null, "WEB", false, guide.documentKey(), false, null, false,
                    null, false, List.of(), false, null, false, null, true,
                    groupOnly ? GuideAudience.SMALL_GROUP : GuideAudience.TOPIC);
        } catch (GuideApiException ex) {
            throw new IllegalArgumentException(ex.getMessage(), ex);
        }
        smallGroups.note(actor, initiative, group, "Who can read " + guide.title() + ": "
                + (groupOnly ? "only this Small Group." : "anyone who can see the topic."));
    }

    /**
     * Sets the series' join link and details, and with {@code applyToUpcoming}
     * the same on its upcoming meetings that use the series' link (or have none).
     * Meetings with a link of their own keep it. Invites already sent are
     * updated by the invite scheduler. Returns how many meetings changed.
     */
    public int saveJoinLink(User actor, boolean admin, EsInitiative initiative, EsSmallGroup group, String url,
            String details, boolean applyToUpcoming) {
        requireAdmin(admin, "Only an InteropHub admin can change a meeting series' Zoom link.");
        EsTopicMeeting series = requireSeries(group);
        String nextUrl = joinUrl(url);
        String nextDetails = details == null || details.isBlank() ? null : details.strip();
        if (nextDetails != null && nextDetails.length() > 4000) {
            throw new IllegalArgumentException("Keep the join details under 4,000 characters.");
        }
        int changed = 0;
        if (applyToUpcoming) {
            for (EsMeeting meeting : upcoming(series)) {
                if (!usesSeriesLink(meeting, series)) {
                    continue;
                }
                if (Objects.equals(meeting.getOnlineMeetingUrl(), nextUrl)
                        && Objects.equals(meeting.getOnlineMeetingDetails(), nextDetails)) {
                    continue;
                }
                meeting.setOnlineMeetingUrl(nextUrl);
                meeting.setOnlineMeetingDetails(nextDetails);
                meetingDao.saveOrUpdate(meeting);
                changed++;
            }
        }
        series.setOnlineMeetingUrl(nextUrl);
        series.setOnlineMeetingDetails(nextDetails);
        seriesDao.saveOrUpdate(series);
        new SmallGroupService().note(actor, initiative, group, "Zoom link for " + series.getMeetingName() + " set to "
                + (nextUrl == null ? "none" : nextUrl) + (changed > 0 ? " (also on " + changed
                        + (changed == 1 ? " upcoming meeting)." : " upcoming meetings).") : "."));
        return changed;
    }

    /**
     * Adds a draft meeting to the group's series, in the series' time zone,
     * taking the series' Zoom link and calendar setting.
     */
    public EsMeeting addMeeting(User actor, boolean admin, EsInitiative initiative, EsSmallGroup group, String name,
            LocalDate date, LocalTime start, LocalTime end) {
        requireAdmin(admin, "Only an InteropHub admin can add meetings.");
        EsTopicMeeting series = requireSeries(group);
        if (date == null || start == null) {
            throw new IllegalArgumentException("Choose the meeting's date and start time.");
        }
        String zoneId = zoneOf(List.of(), upcoming(series));
        LocalDateTime from = date.atTime(start);
        LocalDateTime to = end == null ? from.plusMinutes(DEFAULT_MINUTES) : date.atTime(end);
        if (!to.isAfter(from)) {
            throw new IllegalArgumentException("The meeting must end after it starts.");
        }
        if (from.atZone(ZoneId.of(zoneId)).isBefore(ZonedDateTime.now(ZoneId.of(zoneId)))) {
            throw new IllegalArgumentException("The meeting can't start in the past.");
        }
        EsTopic topic = new EsTopicDao().findById(series.getEsTopicId())
                .orElseThrow(() -> new IllegalArgumentException("The series' topic was not found."));
        String meetingName = name == null || name.isBlank() ? series.getMeetingName() : name.trim();
        if (meetingName.length() > 200) {
            throw new IllegalArgumentException("Keep the meeting name under 200 characters.");
        }
        EsMeeting meeting = new EsMeeting();
        meeting.setEsTopicMeetingId(series.getEsTopicMeetingId());
        meeting.setEsTopicSpaceId(topic.getEsTopicSpaceId());
        meeting.setMeetingName(meetingName);
        meeting.setMeetingDescription(series.getMeetingDescription());
        meeting.setScheduledStart(from);
        meeting.setScheduledEnd(to);
        meeting.setTimezoneId(zoneId);
        meeting.setOnlineMeetingUrl(series.getOnlineMeetingUrl());
        meeting.setOnlineMeetingDetails(series.getOnlineMeetingDetails());
        meeting.setStatus(EsMeeting.MeetingStatus.DRAFT);
        meeting.setCalendarManagedBy(series.getDefaultCalendarManagedBy());
        meeting.setCreatedByUserId(actor.getUserId());
        meetingDao.save(meeting);
        new SmallGroupService().note(actor, initiative, group, "Added the meeting " + meetingName + " on " + date
                + ".");
        return meeting;
    }

    /** The series' meetings that haven't started and aren't cancelled or finished. */
    List<EsMeeting> upcoming(EsTopicMeeting series) {
        List<EsMeeting> result = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (EsMeeting meeting : meetingDao.findByEsTopicMeetingId(series.getEsTopicMeetingId())) {
            if (meeting.getStatus() == EsMeeting.MeetingStatus.CANCELLED
                    || meeting.getStatus() == EsMeeting.MeetingStatus.COMPLETED
                    || meeting.getStatus() == EsMeeting.MeetingStatus.CLOSED
                    || meeting.getScheduledStart() == null) {
                continue;
            }
            ZoneId zone = ZoneId.of(meeting.getTimezoneId() == null ? DEFAULT_ZONE : meeting.getTimezoneId());
            if (meeting.getScheduledStart().atZone(zone).isAfter(ZonedDateTime.now(zone))
                    || meeting.getScheduledStart().isAfter(now)) {
                result.add(meeting);
            }
        }
        return result;
    }

    /** A meeting that follows the series' link: it has none, or the series' own. */
    static boolean usesSeriesLink(EsMeeting meeting, EsTopicMeeting series) {
        String own = MeetingCalendarFile.joinUrl(meeting);
        String seriesUrl = series.getOnlineMeetingUrl() == null || series.getOnlineMeetingUrl().isBlank() ? null
                : series.getOnlineMeetingUrl().trim();
        return own == null || own.equals(seriesUrl);
    }

    /** The zone of the series' latest meeting, else Eastern. */
    static String zoneOf(List<EsMeeting> cycleMeetings, List<EsMeeting> upcoming) {
        List<EsMeeting> all = new ArrayList<>(cycleMeetings);
        all.addAll(upcoming);
        for (int i = all.size() - 1; i >= 0; i--) {
            String zone = all.get(i).getTimezoneId();
            if (zone != null && !zone.isBlank()) {
                return zone;
            }
        }
        return DEFAULT_ZONE;
    }

    static String joinUrl(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String url = value.trim();
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            throw new IllegalArgumentException("The Zoom link must start with https://");
        }
        if (url.length() > 1000 || url.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Paste just the Zoom link, without spaces.");
        }
        return url;
    }

    private EsTopicMeeting requireSeries(EsSmallGroup group) {
        if (group.getEsTopicMeetingId() == null) {
            throw new IllegalArgumentException("Choose the group's meeting series first (Group details).");
        }
        return seriesDao.findById(group.getEsTopicMeetingId())
                .orElseThrow(() -> new IllegalArgumentException("The group's meeting series was not found."));
    }

    private static void requireAdmin(boolean admin, String message) {
        if (!admin) {
            throw new IllegalArgumentException(message);
        }
    }
}
