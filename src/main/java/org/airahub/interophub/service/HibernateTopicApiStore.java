package org.airahub.interophub.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.airahub.interophub.config.HibernateUtil;
import org.airahub.interophub.dao.EsGuideDocumentDao;
import org.airahub.interophub.dao.EsGuideDocumentUrlDao;
import org.airahub.interophub.dao.EsNeighborhoodDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicPathDefinitionDao;
import org.airahub.interophub.dao.EsTopicRelationshipDao;
import org.airahub.interophub.dao.EsTopicSpaceDao;
import org.airahub.interophub.dao.EsTopicStageDefinitionDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsGuideDocument;
import org.airahub.interophub.model.EsGuideDocumentUrl;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicRelationship;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;
import org.airahub.interophub.model.User;
import org.hibernate.Session;

/** Database side of {@link TopicApiService}. */
public class HibernateTopicApiStore implements TopicApiService.Store {
    private final EsTopicSpaceDao spaceDao = new EsTopicSpaceDao();
    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsTopicStageDefinitionDao stageDao = new EsTopicStageDefinitionDao();
    private final EsTopicPathDefinitionDao pathDao = new EsTopicPathDefinitionDao();
    private final EsNeighborhoodDao neighborhoodDao = new EsNeighborhoodDao();
    private final EsTopicNeighborhoodDao topicNeighborhoodDao = new EsTopicNeighborhoodDao();
    private final EsTopicRelationshipDao relationshipDao = new EsTopicRelationshipDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final UserDao userDao = new UserDao();
    private final EsGuideDocumentDao documentDao = new EsGuideDocumentDao();
    private final EsGuideDocumentUrlDao documentUrlDao = new EsGuideDocumentUrlDao();
    private final TopicSpaceAccessService access = new TopicSpaceAccessService();
    private final PublicUrlService publicUrls = new PublicUrlService();

    @Override
    public List<EsTopicSpace> spaces() {
        return spaceDao.findAllOrdered();
    }

    @Override
    public Optional<EsTopicSpace> spaceByCode(String spaceCode) {
        return spaceDao.findBySpaceCode(spaceCode);
    }

    @Override
    public Optional<EsTopicSpace> spaceById(Long spaceId) {
        return spaceId == null ? Optional.empty() : spaceDao.findById(spaceId);
    }

    @Override
    public boolean canViewSpace(User user, Long spaceId) {
        return spaceId != null && access.canViewSpaceId(user, spaceId);
    }

    @Override
    public boolean canCreateTopic(User user, Long spaceId) {
        return spaceId != null && access.canCreateTopicInSpace(user, spaceId);
    }

    @Override
    public boolean canEditTopic(User user, EsTopic topic) {
        return access.canEditTopic(user, topic);
    }

    @Override
    public List<EsTopicStageDefinition> stages(long spaceId) {
        return stageDao.findAllOrderedBySpaceId(spaceId);
    }

    @Override
    public List<EsTopicPathDefinition> paths(long spaceId) {
        return pathDao.findAllOrderedBySpaceId(spaceId);
    }

    @Override
    public List<EsNeighborhood> activeNeighborhoods(long spaceId) {
        return neighborhoodDao.findAllActiveBySpaceId(spaceId);
    }

    @Override
    public List<EsTopic> topicsInSpace(long spaceId) {
        return topicDao.findAllBySpaceIdOrderByTopicName(spaceId);
    }

    @Override
    public Optional<EsTopic> topicByCode(String topicCode) {
        return topicDao.findByTopicCode(topicCode);
    }

    @Override
    public Optional<EsTopic> topicById(long topicId) {
        return topicDao.findById(topicId);
    }

    @Override
    public Map<Long, List<String>> neighborhoodNames(List<Long> topicIds) {
        if (topicIds == null || topicIds.isEmpty()) {
            return Map.of();
        }
        return topicNeighborhoodDao.findNeighborhoodNamesByTopicIds(topicIds);
    }

    @Override
    public List<TopicApiService.Editor> editors(long topicId) {
        List<EsSubscription> rows = subscriptionDao.findChampionsByTopicId(topicId);
        List<Long> userIds = rows.stream().map(EsSubscription::getUserId).filter(id -> id != null).toList();
        Map<Long, User> users = new LinkedHashMap<>();
        if (!userIds.isEmpty()) {
            for (User user : userDao.findByIds(userIds)) {
                users.put(user.getUserId(), user);
            }
        }
        Set<String> seen = new LinkedHashSet<>();
        List<TopicApiService.Editor> editors = new ArrayList<>();
        for (EsSubscription row : rows) {
            String name = displayName(row, users.get(row.getUserId()));
            String role = row.getStatus() == null ? "CHAMPION" : row.getStatus().name();
            if (name == null || !seen.add(name + "|" + role)) {
                continue;
            }
            editors.add(new TopicApiService.Editor(name, role));
        }
        return editors;
    }

    /** Display name only, never the email address. */
    private static String displayName(EsSubscription row, User user) {
        String name = user == null ? null : user.getFullName();
        if (name == null || name.isBlank()) {
            String first = row.getContactFirstName() == null ? "" : row.getContactFirstName().trim();
            String last = row.getContactLastName() == null ? "" : row.getContactLastName().trim();
            name = (first + " " + last).trim();
        }
        return name.isBlank() ? null : name.trim();
    }

    @Override
    public List<TopicApiService.Relationship> relationships(long topicId) {
        List<TopicApiService.Relationship> result = new ArrayList<>();
        for (EsTopicRelationship row : relationshipDao.findByFromTopicId(topicId)) {
            EsTopicRelationship.RelationshipType type = type(row);
            result.add(new TopicApiService.Relationship(type.name(), true, type.getLabel(), row.getToTopicId()));
        }
        for (EsTopicRelationship row : relationshipDao.findByToTopicId(topicId)) {
            EsTopicRelationship.RelationshipType type = type(row);
            result.add(new TopicApiService.Relationship(type.name(), false, type.getInverseLabel(),
                    row.getFromTopicId()));
        }
        return result;
    }

    private static EsTopicRelationship.RelationshipType type(EsTopicRelationship row) {
        return row.getRelationshipType() == null ? EsTopicRelationship.RelationshipType.RELATED_TO
                : row.getRelationshipType();
    }

    @Override
    public List<TopicApiService.GuideReference> guides(long topicId) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<TopicApiService.GuideReference> result = new ArrayList<>();
            for (EsGuideDocument document : documentDao.findByTopicId(session, topicId)) {
                List<String[]> urls = new ArrayList<>();
                for (EsGuideDocumentUrl url : documentUrlDao.findByDocumentId(session, document.getGuideDocumentId())) {
                    urls.add(new String[] {url.getUrl(), url.getLabel()});
                }
                result.add(new TopicApiService.GuideReference(document.getDocumentKey(), document.getTitle(),
                        document.getRepositoryUrl(),
                        document.getHosting() == null ? GuideHtmlRules.EXTERNAL : document.getHosting(),
                        Boolean.TRUE.equals(document.getActive()), urls));
            }
            return result;
        }
    }

    @Override
    public String topicUrl(long topicId) {
        return publicUrls.resolveExternalUrl("/es/topic/" + topicId);
    }

    @Override
    public String spaceUrl(EsTopicSpace space) {
        return publicUrls.resolveExternalUrl("/es/topics?space="
                + URLEncoder.encode(space.getSpaceCode(), StandardCharsets.UTF_8));
    }
}
