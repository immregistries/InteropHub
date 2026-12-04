package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;

/**
 * Person picker context for a Topic Reference review round's reviewers (rounds
 * design 4.0 and 4.0.1). Target: the guide's document id. People already on the
 * planned or active round are the roster; the topic's followers come next; the
 * negative signals are notes on each match. The private-space rule (4.0.2) is the
 * topic's, as for followers.
 */
public class ReviewRoundPickerContext implements PersonPickerContext {

    public static final String KEY = "review-round-reviewers";

    private final GuideReviewService reviews;
    private final TopicFollowerPickerContext followers = new TopicFollowerPickerContext();
    private final UserDao userDao = new UserDao();

    public ReviewRoundPickerContext() {
        this(new GuideReviewService());
    }

    ReviewRoundPickerContext(GuideReviewService reviews) {
        this.reviews = reviews;
    }

    @Override
    public String key() {
        return KEY;
    }

    @Override
    public boolean canUse(User actor, Long targetId) {
        return actor != null && targetId != null && reviews.canManage(actor, targetId);
    }

    @Override
    public String rosterLabel() {
        return "On this review round";
    }

    @Override
    public List<PeopleSearch.Candidate> roster(Long targetId) {
        List<PeopleSearch.Candidate> candidates = new ArrayList<>();
        if (targetId == null) {
            return candidates;
        }
        List<Long> ids = reviews.currentRoster(targetId).stream().filter(id -> id > 0).toList();
        if (ids.isEmpty()) {
            return candidates;
        }
        for (User user : userDao.findByIds(ids)) {
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.ROSTER, null, user.getUserId(),
                    user.getEmail(), user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                    user.getOrganization()));
        }
        return candidates;
    }

    @Override
    public List<PeopleSearch.Candidate> preferred(Long targetId) {
        Long topicId = targetId == null ? null : reviews.topicIdOf(targetId);
        if (topicId == null) {
            return List.of();
        }
        List<PeopleSearch.Candidate> candidates = new ArrayList<>();
        for (PeopleSearch.Candidate follower : followers.roster(topicId)) {
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.PREFERRED, follower.memberId(),
                    follower.userId(), follower.email(), follower.accountDisplay(), follower.accountFirst(),
                    follower.accountLast(), follower.firstName(), follower.lastName(), follower.organization()));
        }
        return candidates;
    }

    @Override
    public String preferredLabel() {
        return "Follows this topic";
    }

    @Override
    public Map<Long, List<String>> notes(Long targetId) {
        return targetId == null ? new HashMap<>() : reviews.signalNotes(targetId);
    }

    @Override
    public EsTopicSpace privateSpace(Long targetId) {
        Long topicId = targetId == null ? null : reviews.topicIdOf(targetId);
        return topicId == null ? null : followers.privateSpace(topicId);
    }
}
