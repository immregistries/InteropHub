package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.dao.EsInitiativeTimelineEntryDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSmallGroupInvitationDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeManager;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsInitiativeTimelineEntry;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupInvitation.Answer;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.User;

/**
 * A Small Group's participation page, step 1 (Small Group design, Sections 5.1,
 * 5.4 and 8.3): a signed-in person says what they want to do, and the answer sets
 * their participant row, level and roster status. Anyone signed in may answer once
 * the organizer opens the page.
 */
public class SmallGroupParticipationService {

    /** One person's view of a Small Group's participation page. */
    public record View(EsSmallGroup group, EsInitiative initiative, EsTopic topic, Answer current,
            EsSmallGroupParticipant.Level level, boolean accepting, boolean groupClosed, List<Answer> offered,
            Organizer organizer, SmallGroupQueries.GuideChoice guide, boolean canManage) {
    }

    /** Who to contact about joining the Group after registration closes. */
    public record Organizer(String name, String email) {
    }

    private final EsSmallGroupDao groupDao = new EsSmallGroupDao();
    private final EsSmallGroupInvitationDao invitationDao = new EsSmallGroupInvitationDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();
    private final UserDao userDao = new UserDao();
    private final InitiativeService initiatives = new InitiativeService();
    private final SmallGroupService smallGroups = new SmallGroupService();

    public Optional<View> view(User user, Long smallGroupId) {
        EsSmallGroup group = smallGroupId == null ? null : groupDao.findById(smallGroupId).orElse(null);
        if (group == null || user == null) {
            return Optional.empty();
        }
        EsInitiative initiative = initiativeOf(group);
        if (initiative == null) {
            return Optional.empty();
        }
        boolean canManage = InitiativeAccess.canEditSmallGroup(initiatives.access(user, initiative));
        boolean accepting = SmallGroupParticipationRules.accepting(group.isParticipationOpen(), group.getStatus());
        if (!accepting && !canManage && group.getStatus() != EsSmallGroup.Status.CLOSED
                && group.getStatus() != EsSmallGroup.Status.CANCELLED) {
            // Not open yet: it isn't announced, so it isn't shown.
            return Optional.empty();
        }
        Person person = person(user, group, initiative);
        boolean groupClosed = SmallGroupParticipationRules.groupClosed(group.getGroupRegistrationClosesAt(),
                LocalDateTime.now());
        Answer current = SmallGroupParticipationRules.current(
                person.invitation == null ? null : person.invitation.getAnswer(), person.level());
        EsTopic topic = initiatives.findTopic(group.getEsTopicId()).orElse(null);
        return Optional.of(new View(group, initiative, topic, current, person.level(), accepting, groupClosed,
                SmallGroupParticipationRules.offered(groupClosed, person.level()), organizer(group, initiative),
                smallGroups.guide(group).orElse(null), canManage));
    }

    /** Notes the first time a person sees the page. */
    public void seen(User user, View view) {
        if (user == null || view == null || !view.accepting()) {
            return;
        }
        String normalized = EsNormalizer.normalizeEmail(user.getEmail());
        if (normalized == null) {
            return;
        }
        EsSmallGroupInvitation invitation = invitationDao
                .findByGroupAndEmail(view.group().getEsSmallGroupId(), normalized).orElse(null);
        if (invitation == null) {
            invitation = newInvitation(view.group(), user, normalized);
        } else if (invitation.getFirstSeenAt() != null) {
            return;
        }
        invitation.setFirstSeenAt(LocalDateTime.now());
        invitationDao.save(invitation);
    }

    /**
     * Records the person's answer and applies it.
     *
     * @return what the page says next
     */
    public String answer(User user, Long smallGroupId, Answer answer) {
        View view = view(user, smallGroupId).orElseThrow(
                () -> new IllegalArgumentException("That work group was not found."));
        if (!view.accepting()) {
            throw new IllegalArgumentException("This work group isn't taking answers.");
        }
        if (answer == null || !SmallGroupParticipationRules.CHOICES.contains(answer)) {
            throw new IllegalArgumentException("Choose what you'd like to do.");
        }
        String normalized = EsNormalizer.normalizeEmail(user.getEmail());
        if (normalized == null) {
            throw new IllegalArgumentException("Your account has no email address.");
        }
        EsSmallGroup group = view.group();
        EsInitiative initiative = view.initiative();
        Person person = person(user, group, initiative);
        SmallGroupParticipationRules.Plan plan = SmallGroupParticipationRules.plan(answer, person.level(),
                person.member == null ? null : person.member.getMemberStatus(), view.groupClosed());
        if (plan.refused()) {
            throw new IllegalArgumentException(closedText(view, ReviewTimes.zone(user)));
        }
        String name = displayName(user, person.member);
        String joinedNote = "Answered " + answer.getLabel() + " for the " + group.getSmallGroupName()
                + " small group.";
        EsInitiativeMember member = person.member;
        if (plan.onRoster() && member == null) {
            member = initiatives.placePerson(user, initiative, "participant", null, user.getUserId(), user.getEmail(),
                    user.getFirstName(), user.getLastName(), null, null, null, null, null,
                    EsInitiativeMember.MemberStatus.JOINED, EsInitiativeMember.MemberSource.INVITATION, joinedNote)
                    .member();
        }
        switch (plan.participant()) {
            case ADD -> smallGroups.addParticipant(user, initiative, group, member.getEsInitiativeMemberId(),
                    person.participant == null ? null : person.participant.getParticipantRole(), plan.level(),
                    joinedNote, false);
            case CHANGE_LEVEL -> smallGroups.updateLevel(user, initiative, group,
                    person.participant.getEsSmallGroupParticipantId(), plan.level(), false);
            case REMOVE -> smallGroups.removeParticipant(user, initiative, group,
                    person.participant.getEsSmallGroupParticipantId(), null, false);
            case NONE -> {
            }
        }
        if (plan.memberStatus() != null && member != null
                && plan.participant() != SmallGroupParticipationRules.ParticipantChange.ADD) {
            // Adding a participant marks them Joined itself.
            initiatives.changeMemberStatus(user, initiative, member.getEsInitiativeMemberId(), plan.memberStatus(),
                    joinedNote);
        }
        if (plan.followTopic()) {
            smallGroups.followGroupTopic(user, group, user.getEmail(), user.getUserId(), user.getFirstName(),
                    user.getLastName(), null);
        }
        Answer previous = SmallGroupParticipationRules.current(
                person.invitation == null ? null : person.invitation.getAnswer(), person.level());
        EsSmallGroupInvitation invitation = person.invitation == null ? newInvitation(group, user, normalized)
                : person.invitation;
        boolean changed = invitation.getAnswer() != answer || previous != answer;
        invitation.setUserId(user.getUserId());
        if (member != null) {
            invitation.setEsInitiativeMemberId(member.getEsInitiativeMemberId());
        }
        if (invitation.getFirstSeenAt() == null) {
            invitation.setFirstSeenAt(LocalDateTime.now());
        }
        if (changed) {
            invitation.setAnswer(answer);
            invitation.setAnsweredAt(LocalDateTime.now());
        }
        invitationDao.save(invitation);
        if (previous != answer) {
            record(initiative, group, user, SmallGroupParticipationRules.timelineText(name, previous, answer));
        }
        return SmallGroupParticipationRules.notice(answer);
    }

    /** "Registration for the working group closed on ...". */
    public static String closedText(View view, java.time.ZoneId zone) {
        StringBuilder text = new StringBuilder("Registration for the working group closed on ")
                .append(ReviewTimes.full(view.group().getGroupRegistrationClosesAt(), zone))
                .append(". If you'd like to join the group, please contact ");
        Organizer organizer = view.organizer();
        if (organizer == null) {
            text.append("the people who run it directly.");
        } else {
            text.append(organizer.name());
            if (organizer.email() != null) {
                text.append(" (").append(organizer.email()).append(")");
            }
            text.append(" directly.");
        }
        return text.toString();
    }

    /** The person's roster row, participant row and invitation, matched by account or email. */
    private Person person(User user, EsSmallGroup group, EsInitiative initiative) {
        String normalized = EsNormalizer.normalizeEmail(user.getEmail());
        EsInitiativeMember member = null;
        for (EsInitiativeMember candidate : initiatives.members(initiative.getEsInitiativeId())) {
            if (SmallGroupSeriesComparison.samePerson(candidate.getEmailNormalized(), candidate.getUserId(),
                    normalized, user.getUserId())) {
                member = candidate;
                break;
            }
        }
        EsSmallGroupParticipant participant = member == null ? null
                : participantDao.findByGroupAndMember(group.getEsSmallGroupId(), member.getEsInitiativeMemberId())
                        .orElse(null);
        EsSmallGroupInvitation invitation = invitationDao.findByGroupAndEmail(group.getEsSmallGroupId(), normalized)
                .orElse(null);
        return new Person(member, participant, invitation);
    }

    private record Person(EsInitiativeMember member, EsSmallGroupParticipant participant,
            EsSmallGroupInvitation invitation) {
        EsSmallGroupParticipant.Level level() {
            if (participant == null || participant.getParticipantStatus() != EsSmallGroupParticipant.Status.ACTIVE) {
                return null;
            }
            return SmallGroupParticipantRules.levelOf(participant.getParticipationLevel());
        }
    }

    private EsSmallGroupInvitation newInvitation(EsSmallGroup group, User user, String normalized) {
        EsSmallGroupInvitation invitation = new EsSmallGroupInvitation();
        invitation.setEsSmallGroupId(group.getEsSmallGroupId());
        invitation.setEmail(user.getEmail().trim());
        invitation.setEmailNormalized(normalized);
        invitation.setUserId(user.getUserId());
        invitation.setSource(EsSmallGroupInvitation.Source.TOPIC_PAGE);
        return invitation;
    }

    /** The person who created the Small Group, or else the initiative's first admin manager. */
    private Organizer organizer(EsSmallGroup group, EsInitiative initiative) {
        User user = group.getCreatedByUserId() == null ? null : userDao.findById(group.getCreatedByUserId()).orElse(null);
        if (user == null) {
            for (EsInitiativeManager manager : initiatives.managers(initiative.getEsInitiativeId())) {
                if (manager.getManagerRole() == EsInitiativeManager.ManagerRole.ADMIN && manager.getUserId() != null) {
                    user = userDao.findById(manager.getUserId()).orElse(null);
                    if (user != null) {
                        break;
                    }
                }
            }
        }
        if (user == null) {
            return null;
        }
        String name = PersonNames.display(user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                user.getEmail());
        return new Organizer(name, user.getEmail());
    }

    private EsInitiative initiativeOf(EsSmallGroup group) {
        return new org.airahub.interophub.dao.EsInitiativeDao().findById(group.getEsInitiativeId()).orElse(null);
    }

    private static String displayName(User user, EsInitiativeMember member) {
        if (member != null) {
            return member.displayName();
        }
        return PersonNames.display(user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                user.getEmail());
    }

    private void record(EsInitiative initiative, EsSmallGroup group, User actor, String text) {
        EsInitiativeTimelineEntry entry = new EsInitiativeTimelineEntry();
        entry.setEsInitiativeId(initiative.getEsInitiativeId());
        entry.setSubjectType(EsInitiativeTimelineEntry.SubjectType.SMALL_GROUP);
        entry.setSubjectId(group.getEsSmallGroupId());
        entry.setEntryType(EsInitiativeTimelineEntry.EntryType.COMMENT);
        entry.setNoteText(text);
        entry.setCreatedByUserId(actor == null ? null : actor.getUserId());
        new EsInitiativeTimelineEntryDao().save(entry);
    }
}
