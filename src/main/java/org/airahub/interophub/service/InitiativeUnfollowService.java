package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.dao.EsInitiativeDao;
import org.airahub.interophub.dao.EsInitiativeMemberDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.User;

/**
 * Initiatives design, following rule 3: explicitly unfollowing an initiative's
 * primary topic means leaving the initiative. The follow toggle asks first; once
 * confirmed, the member becomes Left with a note, and (Small Group design 4.3)
 * their Small Group participant rows in that initiative are removed.
 * Unsubscribe links don't come through here and never remove anyone.
 */
public class InitiativeUnfollowService {

    /** A joined membership the unfollow would end. */
    public record Membership(EsInitiative initiative, EsInitiativeMember member) {
    }

    private final EsInitiativeDao initiativeDao = new EsInitiativeDao();
    private final EsInitiativeMemberDao memberDao = new EsInitiativeMemberDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();

    /** The initiatives with this primary topic that the user has joined. */
    public List<Membership> joinedThroughPrimaryTopic(User user, Long topicId) {
        List<Membership> joined = new ArrayList<>();
        if (user == null || topicId == null) {
            return joined;
        }
        for (EsInitiative initiative : initiativeDao.findAllOrderByName()) {
            if (!topicId.equals(initiative.getPrimaryEsTopicId())) {
                continue;
            }
            EsInitiativeMember member = memberDao
                    .findByInitiativeAndUser(initiative.getEsInitiativeId(), user.getUserId())
                    .or(() -> memberDao.findByInitiativeAndEmail(initiative.getEsInitiativeId(),
                            EsNormalizer.normalizeEmail(user.getEmail())))
                    .orElse(null);
            if (member != null && member.getMemberStatus() == EsInitiativeMember.MemberStatus.JOINED) {
                joined.add(new Membership(initiative, member));
            }
        }
        return joined;
    }

    /** "This will remove you from the X initiative. Continue?" */
    public static String question(List<Membership> joined) {
        List<String> names = new ArrayList<>();
        for (Membership membership : joined) {
            names.add(membership.initiative().getInitiativeName());
        }
        String list = names.size() == 1 ? names.get(0)
                : String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
        return "This will remove you from the " + list + (names.size() == 1 ? " initiative" : " initiatives")
                + ", including any of " + (names.size() == 1 ? "its" : "their") + " work groups. Continue?";
    }

    /** Marks the user Left in each initiative and removes them from its Small Groups. */
    public void leave(User user, List<Membership> joined) {
        InitiativeService initiatives = new InitiativeService();
        SmallGroupService smallGroups = new SmallGroupService();
        for (Membership membership : joined) {
            EsInitiative initiative = membership.initiative();
            initiatives.changeMemberStatus(user, initiative, membership.member().getEsInitiativeMemberId(),
                    EsInitiativeMember.MemberStatus.LEFT, "Unfollowed the initiative's primary topic.");
            for (EsSmallGroup group : smallGroups.list(initiative.getEsInitiativeId())) {
                participantDao.findByGroupAndMember(group.getEsSmallGroupId(),
                        membership.member().getEsInitiativeMemberId())
                        .filter(row -> row.getParticipantStatus() == EsSmallGroupParticipant.Status.ACTIVE)
                        .ifPresent(row -> smallGroups.removeParticipant(user, initiative, group,
                                row.getEsSmallGroupParticipantId(), "Left the initiative by unfollowing its"
                                        + " primary topic."));
            }
        }
    }
}
