package org.airahub.interophub.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.dao.EsInitiativeDao;
import org.airahub.interophub.dao.EsInitiativeMemberDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.User;
import org.airahub.interophub.model.UserAction;
import org.airahub.interophub.service.SmallGroupMeetingRules.Line;
import org.airahub.interophub.service.SmallGroupMeetingRules.State;

/**
 * Small Group meetings a Group member still has to answer, in the action queue
 * (Small Group design, Section 5.3): when they haven't said which meetings they can
 * attend, or when a meeting has been added to the cycle or moved since they
 * answered. Only while the participation page is open, and only for meetings that
 * haven't started. Key: the Small Group id and a fingerprint of the meetings
 * waiting, so a snooze covers those meetings and a meeting added or moved later
 * asks again. Nothing goes in the staff digest.
 */
public class SmallGroupMeetingsActionSource implements UserActionSource {

    public static final String SOURCE = "SMALL_GROUP_MEETINGS";

    /** One Small Group where the user has meetings to answer. */
    public record Pending(EsSmallGroup group, EsInitiative initiative, List<Line> lines) {

        /** "{group id}:{fingerprint of the meetings waiting}". */
        public String key() {
            StringBuilder waiting = new StringBuilder();
            for (Line line : lines) {
                if (line.needsAnswer()) {
                    waiting.append(line.meeting().getEsMeetingId()).append('@')
                            .append(line.meeting().getScheduledStart()).append(';');
                }
            }
            return group.getEsSmallGroupId() + ":" + Integer.toHexString(waiting.toString().hashCode());
        }
    }

    private final EsSmallGroupDao groupDao = new EsSmallGroupDao();
    private final EsInitiativeDao initiativeDao = new EsInitiativeDao();
    private final EsInitiativeMemberDao memberDao = new EsInitiativeMemberDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();
    private final UserDao userDao = new UserDao();
    private final SmallGroupMeetingService meetings = new SmallGroupMeetingService();

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public List<UserAction> visibleActions(Long userId, Instant now) {
        List<UserAction> actions = new ArrayList<>();
        for (Pending pending : pending(user(userId))) {
            actions.add(toAction(pending));
        }
        return actions;
    }

    @Override
    public List<DigestAssignment> actionsForDigest(Instant now) {
        return List.of();
    }

    @Override
    public boolean canHoldState(Long userId, String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank()) {
            return false;
        }
        for (Pending pending : pending(user(userId))) {
            if (sourceKey.equals(pending.key())) {
                return true;
            }
        }
        return false;
    }

    /** The open Small Groups where this user is in the Group and has meetings waiting for an answer. */
    public List<Pending> pending(User user) {
        List<Pending> pending = new ArrayList<>();
        if (user == null || user.getUserId() == null || user.getStatus() == User.UserStatus.DELETED) {
            return pending;
        }
        String email = EsNormalizer.normalizeEmail(user.getEmail());
        for (EsSmallGroup group : groupDao.findAccepting()) {
            if (group.getEsTopicMeetingId() == null) {
                continue;
            }
            EsSmallGroupParticipant participant = groupParticipant(user, email, group).orElse(null);
            if (participant == null) {
                continue;
            }
            SmallGroupMeetingService.Step step = meetings.step(user, group, participant);
            if (step.summary().toAnswer() == 0) {
                continue;
            }
            EsInitiative initiative = initiativeDao.findById(group.getEsInitiativeId()).orElse(null);
            if (initiative != null) {
                pending.add(new Pending(group, initiative, step.lines()));
            }
        }
        return pending;
    }

    static UserAction toAction(Pending pending) {
        EsSmallGroup group = pending.group();
        return new UserAction(SOURCE, pending.key(), title(pending.lines(), group.getSmallGroupName()),
                pending.initiative().getInitiativeName() + ": can you attend?",
                "/es/work-group/" + group.getEsSmallGroupId() + "#step-2", "Answer for the meetings", null, false,
                true);
    }

    /**
     * "Tell us which of the Cycle 1 work group's meetings you can attend" the first
     * time; afterwards what changed: "A meeting was added to the Cycle 1 work group",
     * "2 meetings of the Cycle 1 work group moved", and so on.
     */
    static String title(List<Line> lines, String groupName) {
        int added = 0;
        int moved = 0;
        boolean answeredAny = false;
        for (Line line : lines) {
            if (line.state() == State.UNANSWERED) {
                added++;
            } else if (line.state() == State.MOVED) {
                moved++;
            }
            if (line.answer() != null) {
                answeredAny = true;
            }
        }
        if (!answeredAny) {
            return "Tell us which of the " + groupName + " work group's meetings you can attend";
        }
        if (moved == 0) {
            return added == 1 ? "A meeting was added to the " + groupName + " work group"
                    : added + " meetings were added to the " + groupName + " work group";
        }
        if (added == 0) {
            return moved == 1 ? "A meeting of the " + groupName + " work group moved"
                    : moved + " meetings of the " + groupName + " work group moved";
        }
        return (added + moved) + " meetings of the " + groupName + " work group were added or moved";
    }

    private User user(Long userId) {
        return userId == null ? null : userDao.findById(userId).orElse(null);
    }

    /** The user's active Group-level participation in this Small Group, by account or email. */
    private Optional<EsSmallGroupParticipant> groupParticipant(User user, String email, EsSmallGroup group) {
        Optional<EsInitiativeMember> member = memberDao.findByInitiativeAndUser(group.getEsInitiativeId(),
                user.getUserId());
        if (member.isEmpty() && email != null) {
            member = memberDao.findByInitiativeAndEmail(group.getEsInitiativeId(), email);
        }
        return member.flatMap(row -> participantDao.findByGroupAndMember(group.getEsSmallGroupId(),
                row.getEsInitiativeMemberId()))
                .filter(row -> row.getParticipantStatus() == EsSmallGroupParticipant.Status.ACTIVE)
                .filter(row -> SmallGroupParticipantRules.levelOf(row.getParticipationLevel())
                        == EsSmallGroupParticipant.Level.GROUP);
    }
}
