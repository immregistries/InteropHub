package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicSpaceMemberDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceMember;
import org.airahub.interophub.model.User;

/**
 * Person picker context for a topic space's members (admin screen). Target:
 * topic space id. Adding a member is itself the grant of space access, so
 * there is no private-space gate here.
 */
public class TopicSpaceMemberPickerContext implements PersonPickerContext {

    public static final String KEY = "space-members";

    private final EsTopicSpaceDao spaceDao = new EsTopicSpaceDao();
    private final EsTopicSpaceMemberDao memberDao = new EsTopicSpaceMemberDao();
    private final UserDao userDao = new UserDao();
    private final AuthFlowService authFlowService = new AuthFlowService();

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public boolean canUse(User actor, Long targetId) {
        return actor != null && targetId != null && authFlowService.isAdminUser(actor)
                && spaceDao.findById(targetId).isPresent();
    }

    @Override
    public String rosterLabel() {
        return "Member of this space";
    }

    @Override
    public List<PeopleSearch.Candidate> roster(Long targetId) {
        List<PeopleSearch.Candidate> candidates = new ArrayList<>();
        if (targetId == null) {
            return candidates;
        }
        List<EsTopicSpaceMember> members = memberDao.findAllBySpaceId(targetId);
        List<Long> userIds = new ArrayList<>();
        for (EsTopicSpaceMember member : members) {
            userIds.add(member.getUserId());
        }
        Map<Long, User> users = new HashMap<>();
        if (!userIds.isEmpty()) {
            for (User user : userDao.findByIds(userIds)) {
                users.put(user.getUserId(), user);
            }
        }
        for (EsTopicSpaceMember member : members) {
            User user = users.get(member.getUserId());
            if (user == null || user.getStatus() == User.UserStatus.DELETED) {
                continue;
            }
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.ROSTER, null, user.getUserId(),
                    user.getEmail(), user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                    user.getOrganization()));
        }
        return candidates;
    }

    @Override
    public EsTopicSpace privateSpace(Long targetId) {
        return null;
    }
}
