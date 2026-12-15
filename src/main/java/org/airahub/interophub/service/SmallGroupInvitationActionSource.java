package org.airahub.interophub.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.dao.EsInitiativeDao;
import org.airahub.interophub.dao.EsInitiativeManagerDao;
import org.airahub.interophub.dao.EsInitiativeMemberDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSmallGroupInvitationDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeManager;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.User;
import org.airahub.interophub.model.UserAction;

/**
 * Small Group invitations in the action queue and on topic pages (Small Group
 * design, Section 5.2): "You're invited to the <i>Cycle 1</i> work group." Until
 * campaigns exist (piece 5), the invited people are the signed-in followers of the
 * group topic and the initiative's primary topic, while the participation page is
 * open. The item goes away once they answer (any answer, including Following) or
 * snooze it. People who run the initiative aren't asked. Key: the Small Group id.
 * Nothing goes in the staff digest: reminders by email are the campaign's job.
 */
public class SmallGroupInvitationActionSource implements UserActionSource {

    public static final String SOURCE = "SMALL_GROUP_INVITE";

    /** One open invitation for a user: the group, and the topics that count as invited. */
    public record Pending(EsSmallGroup group, EsInitiative initiative) {
        public boolean onTopic(Long topicId) {
            return topicId != null && (topicId.equals(group.getEsTopicId())
                    || topicId.equals(initiative.getPrimaryEsTopicId()));
        }
    }

    private final EsSmallGroupDao groupDao = new EsSmallGroupDao();
    private final EsInitiativeDao initiativeDao = new EsInitiativeDao();
    private final EsInitiativeManagerDao managerDao = new EsInitiativeManagerDao();
    private final EsInitiativeMemberDao memberDao = new EsInitiativeMemberDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();
    private final EsSmallGroupInvitationDao invitationDao = new EsSmallGroupInvitationDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final UserDao userDao = new UserDao();

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public List<UserAction> visibleActions(Long userId, Instant now) {
        List<UserAction> actions = new ArrayList<>();
        User user = userId == null ? null : userDao.findById(userId).orElse(null);
        for (Pending pending : pending(user)) {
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
        Long groupId = parse(sourceKey);
        User user = userId == null ? null : userDao.findById(userId).orElse(null);
        if (groupId == null || user == null) {
            return false;
        }
        for (Pending pending : pending(user)) {
            if (groupId.equals(pending.group().getEsSmallGroupId())) {
                return true;
            }
        }
        return false;
    }

    /** The open Small Groups this user is invited to and hasn't answered. */
    public List<Pending> pending(User user) {
        List<Pending> pending = new ArrayList<>();
        if (user == null || user.getUserId() == null || user.getStatus() == User.UserStatus.DELETED) {
            return pending;
        }
        String email = EsNormalizer.normalizeEmail(user.getEmail());
        for (EsSmallGroup group : groupDao.findAccepting()) {
            EsInitiative initiative = initiativeDao.findById(group.getEsInitiativeId()).orElse(null);
            if (initiative == null || manages(user, initiative)) {
                continue;
            }
            if (!follows(user.getUserId(), email, group.getEsTopicId())
                    && !follows(user.getUserId(), email, initiative.getPrimaryEsTopicId())) {
                continue;
            }
            if (answered(group, email) || participating(user, email, group)) {
                continue;
            }
            pending.add(new Pending(group, initiative));
        }
        return pending;
    }

    static UserAction toAction(Pending pending) {
        EsSmallGroup group = pending.group();
        return new UserAction(SOURCE, String.valueOf(group.getEsSmallGroupId()),
                "You're invited to the " + group.getSmallGroupName() + " work group",
                pending.initiative().getInitiativeName() + ": tell us whether you'd like to take part",
                href(group.getEsSmallGroupId()), "Tell us what you'd like to do", null, false, true);
    }

    /** The participation page, marked as reached from the banner or queue. */
    public static String href(Long smallGroupId) {
        return "/es/work-group/" + smallGroupId + "?via=banner";
    }

    static Long parse(String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(sourceKey.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private boolean manages(User user, EsInitiative initiative) {
        for (EsInitiativeManager manager : managerDao.findByInitiativeId(initiative.getEsInitiativeId())) {
            if (user.getUserId().equals(manager.getUserId())) {
                return true;
            }
        }
        return false;
    }

    private boolean follows(Long userId, String email, Long topicId) {
        if (topicId == null) {
            return false;
        }
        Optional<EsSubscription> follow = subscriptionDao.findByUserOrEmailAndTopic(userId, email, topicId);
        return follow.map(EsSubscription::getStatus)
                .map(status -> status == EsSubscription.SubscriptionStatus.SUBSCRIBED
                        || status == EsSubscription.SubscriptionStatus.CHAMPION
                        || status == EsSubscription.SubscriptionStatus.SUPPORT)
                .orElse(false);
    }

    private boolean answered(EsSmallGroup group, String email) {
        return invitationDao.findByGroupAndEmail(group.getEsSmallGroupId(), email)
                .map(EsSmallGroupInvitation::getAnswer).isPresent();
    }

    private boolean participating(User user, String email, EsSmallGroup group) {
        Optional<EsInitiativeMember> member = memberDao.findByInitiativeAndUser(group.getEsInitiativeId(),
                user.getUserId());
        if (member.isEmpty() && email != null) {
            member = memberDao.findByInitiativeAndEmail(group.getEsInitiativeId(), email);
        }
        return member.flatMap(row -> participantDao.findByGroupAndMember(group.getEsSmallGroupId(),
                row.getEsInitiativeMemberId()))
                .filter(row -> row.getParticipantStatus() == EsSmallGroupParticipant.Status.ACTIVE)
                .isPresent();
    }
}
