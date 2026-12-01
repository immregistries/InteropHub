package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;

/** Person picker context for a topic's followers (the champion's "manage followers"). Target: topic id. */
public class TopicFollowerPickerContext implements PersonPickerContext {

    public static final String KEY = "topic-followers";

    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsTopicSpaceDao spaceDao = new EsTopicSpaceDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final TopicFollowerManagementService followerService = new TopicFollowerManagementService();

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public boolean canUse(User actor, Long targetId) {
        EsTopic topic = targetId == null ? null : topicDao.findById(targetId).orElse(null);
        return actor != null && topic != null && followerService.canManageFollowers(actor, topic);
    }

    @Override
    public String rosterLabel() {
        return "Follows this topic";
    }

    @Override
    public List<PeopleSearch.Candidate> roster(Long targetId) {
        List<PeopleSearch.Candidate> candidates = new ArrayList<>();
        if (targetId == null) {
            return candidates;
        }
        for (TopicFollowerManagementService.FollowerRow row : followerService
                .listFollowerRows(subscriptionDao.findActiveByTopicId(targetId))) {
            User account = row.user();
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.ROSTER, null,
                    row.subscription().getUserId(), row.subscription().getEmail(),
                    account == null ? null : account.getDisplayName(),
                    account == null ? null : account.getFirstName(), account == null ? null : account.getLastName(),
                    row.subscription().getContactFirstName(), row.subscription().getContactLastName(),
                    row.organization()));
        }
        return candidates;
    }

    @Override
    public EsTopicSpace privateSpace(Long targetId) {
        EsTopic topic = targetId == null ? null : topicDao.findById(targetId).orElse(null);
        if (topic == null || topic.getEsTopicSpaceId() == null) {
            return null;
        }
        return spaceDao.findById(topic.getEsTopicSpaceId())
                .filter(space -> space.getVisibility() == EsTopicSpace.Visibility.PRIVATE)
                .orElse(null);
    }
}
