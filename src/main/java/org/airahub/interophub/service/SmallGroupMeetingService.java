package org.airahub.interophub.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.dao.EsInitiativeTimelineEntryDao;
import org.airahub.interophub.dao.EsMeetingAvailabilityDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.model.EsInitiativeTimelineEntry;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingAvailability;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.airahub.interophub.service.SmallGroupMeetingRules.Summary;

/**
 * Step 2 of a Small Group's participation page (Small Group design, Section 5.3):
 * a Group member says which of the cycle's meetings they can attend. Answers are
 * kept per meeting and person in {@code es_meeting_availability}.
 */
public class SmallGroupMeetingService {

    /** A Group member's step 2: each meeting with their answer, the totals, and whether to offer the switch. */
    public record Step(List<Line> lines, Summary summary, boolean offerSwitch) {
    }

    private final EsMeetingDao meetingDao = new EsMeetingDao();
    private final EsMeetingAvailabilityDao availabilityDao = new EsMeetingAvailabilityDao();

    /** The group's meetings in the cycle (none when the group has no meeting series). */
    public List<EsMeeting> meetings(EsSmallGroup group) {
        if (group == null || group.getEsTopicMeetingId() == null) {
            return List.of();
        }
        return SmallGroupMeetingRules.inCycle(group, meetingDao.findByEsTopicMeetingId(group.getEsTopicMeetingId()));
    }

    /** One person's step 2. */
    public Step step(User user, EsSmallGroup group, EsSmallGroupParticipant participant) {
        List<EsMeeting> meetings = meetings(group);
        Map<Long, EsMeetingAvailability> answers = new HashMap<>();
        if (user != null) {
            for (EsMeetingAvailability answer : availabilityDao.findByUserAndMeetingIds(user.getUserId(),
                    ids(meetings))) {
                answers.put(answer.getEsMeetingId(), answer);
            }
        }
        List<Line> lines = SmallGroupMeetingRules.lines(meetings, answers, Instant.now());
        return new Step(lines, SmallGroupMeetingRules.summary(lines),
                SmallGroupMeetingRules.offerSwitch(lines, participant == null ? null : participant.getGroupKeptAt()));
    }

    /** The group's meetings and everyone's answers, for the organizer's views (participant table and Coverage). */
    public record Overview(List<EsMeeting> meetings, Map<Long, Map<Long, EsMeetingAvailability>> answers,
            Instant now) {

        /** One person's totals; null when the group has no meetings yet or the person has no account. */
        public Summary summary(Long userId) {
            if (meetings.isEmpty() || userId == null) {
                return null;
            }
            return SmallGroupMeetingRules.summary(SmallGroupMeetingRules.lines(meetings,
                    answers.getOrDefault(userId, Map.of()), now));
        }

        /** Totals for each of these people, by user id (none for a group without meetings). */
        public Map<Long, Summary> summaries(Collection<Long> userIds) {
            Map<Long, Summary> result = new HashMap<>();
            for (Long userId : userIds) {
                Summary summary = summary(userId);
                if (summary != null) {
                    result.put(userId, summary);
                }
            }
            return result;
        }
    }

    public Overview overview(EsSmallGroup group) {
        List<EsMeeting> meetings = meetings(group);
        Map<Long, Map<Long, EsMeetingAvailability>> byUser = new HashMap<>();
        for (EsMeetingAvailability answer : availabilityDao.findByMeetingIds(ids(meetings))) {
            byUser.computeIfAbsent(answer.getUserId(), key -> new HashMap<>()).put(answer.getEsMeetingId(), answer);
        }
        return new Overview(meetings, byUser, Instant.now());
    }

    /**
     * Saves one answer. Only an active Group participant, for a meeting of the
     * group's cycle that hasn't started.
     */
    public void answer(User user, EsSmallGroup group, EsSmallGroupParticipant participant, Long meetingId,
            boolean canAttend) {
        if (user == null || participant == null
                || participant.getParticipantStatus() != EsSmallGroupParticipant.Status.ACTIVE
                || SmallGroupParticipantRules.levelOf(participant.getParticipationLevel())
                        != EsSmallGroupParticipant.Level.GROUP) {
            throw new IllegalArgumentException("Only members of the Group are asked about the meetings.");
        }
        EsMeeting meeting = null;
        for (EsMeeting candidate : meetings(group)) {
            if (candidate.getEsMeetingId().equals(meetingId)) {
                meeting = candidate;
            }
        }
        if (meeting == null) {
            throw new IllegalArgumentException("That meeting isn't one of this group's meetings.");
        }
        if (SmallGroupMeetingRules.started(meeting, Instant.now())) {
            throw new IllegalArgumentException("That meeting has already been held.");
        }
        EsMeetingAvailability answer = availabilityDao.findByMeetingAndUser(meetingId, user.getUserId())
                .orElseGet(EsMeetingAvailability::new);
        boolean changed = answer.getEsMeetingAvailabilityId() == null || answer.isCanAttend() != canAttend
                || SmallGroupMeetingRules.moved(meeting, answer);
        answer.setEsMeetingId(meetingId);
        answer.setUserId(user.getUserId());
        answer.setCanAttend(canAttend);
        answer.setAnsweredStart(meeting.getScheduledStart());
        if (changed) {
            answer.setAnsweredAt(LocalDateTime.now());
            // Hibernate only bumps updated_at on a real change; keep it the time of the answer.
            answer.setUpdatedAt(LocalDateTime.now());
        }
        availabilityDao.save(answer);
        if (changed) {
            // Invites follow the answers (Section 5.3): send or take back this meeting's invite.
            MeetingInviteService.kick();
        }
    }

    /** Keep me in the group (Section 5.3): the member stays, and the organizer sees them flagged. */
    public void keepGroup(User user, Long initiativeId, EsSmallGroup group, EsSmallGroupParticipant participant,
            Summary summary, String name) {
        if (participant == null) {
            throw new IllegalArgumentException("You're not in this group.");
        }
        participant.setGroupKeptAt(LocalDateTime.now());
        new EsSmallGroupParticipantDao().save(participant);
        EsInitiativeTimelineEntry entry = new EsInitiativeTimelineEntry();
        entry.setEsInitiativeId(initiativeId);
        entry.setSubjectType(EsInitiativeTimelineEntry.SubjectType.SMALL_GROUP);
        entry.setSubjectId(group.getEsSmallGroupId());
        entry.setEntryType(EsInitiativeTimelineEntry.EntryType.COMMENT);
        entry.setNoteText(name + " chose to stay in the Group of the " + group.getSmallGroupName()
                + " small group though they can't attend " + summary.cantAttend() + " of " + summary.counted()
                + " meetings.");
        entry.setCreatedByUserId(user == null ? null : user.getUserId());
        new EsInitiativeTimelineEntryDao().save(entry);
    }

    private static List<Long> ids(Collection<EsMeeting> meetings) {
        List<Long> ids = new ArrayList<>();
        for (EsMeeting meeting : meetings) {
            ids.add(meeting.getEsMeetingId());
        }
        return ids;
    }
}
