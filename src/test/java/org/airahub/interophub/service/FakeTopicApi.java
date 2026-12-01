package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;
import org.airahub.interophub.model.User;

/**
 * In-memory store and writer for {@link TopicApiService} tests. Two spaces: {@code open} (id 1, the
 * user may view; admin only if {@link #adminOfOpen}) and {@code hidden} (id 2, the user cannot view).
 */
public final class FakeTopicApi {
    public final User user = user(10L);
    public final EsTopicSpace open = space(1L, "open", true);
    public final EsTopicSpace hidden = space(2L, "hidden", true);
    public final List<EsTopic> topics = new ArrayList<>();
    public final Set<Long> editableTopicIds = new HashSet<>();
    public boolean adminOfOpen;
    public final List<String> writes = new ArrayList<>();
    public final Map<Long, List<String>> neighborhoods = new HashMap<>();
    public final List<TopicApiService.Relationship> relationships = new ArrayList<>();
    public Map<String, Object> nextChanges = new LinkedHashMap<>();
    public RuntimeException nextFailure;
    public Long lastTokenId;
    public Map<String, ?> lastFields;

    public final TopicApiService service = new TopicApiService(new Store(), new Writer());

    public static User user(Long id) {
        User user = new User();
        user.setUserId(id);
        return user;
    }

    private static EsTopicSpace space(Long id, String code, boolean active) {
        EsTopicSpace space = new EsTopicSpace();
        space.setEsTopicSpaceId(id);
        space.setSpaceCode(code);
        space.setSpaceName(code + " space");
        space.setVisibility(EsTopicSpace.Visibility.PUBLIC);
        space.setIsActive(active);
        return space;
    }

    public EsTopic addTopic(long id, String code, String name, EsTopicSpace space, EsTopic.EsTopicStatus status) {
        EsTopic topic = new EsTopic();
        topic.setEsTopicId(id);
        topic.setTopicCode(code);
        topic.setTopicName(name);
        topic.setEsTopicSpaceId(space.getEsTopicSpaceId());
        topic.setStatus(status);
        topic.setEsTopicStageDefinitionId(100L);
        topic.setCreatedAt(LocalDateTime.of(2026, 11, 1, 9, 0));
        topic.setUpdatedAt(LocalDateTime.of(2026, 11, 2, 9, 30, 15, 123_456_000));
        topics.add(topic);
        return topic;
    }

    private final class Store implements TopicApiService.Store {
        @Override
        public List<EsTopicSpace> spaces() {
            return List.of(open, hidden);
        }

        @Override
        public Optional<EsTopicSpace> spaceByCode(String spaceCode) {
            return spaces().stream().filter(s -> s.getSpaceCode().equals(spaceCode)).findFirst();
        }

        @Override
        public Optional<EsTopicSpace> spaceById(Long spaceId) {
            return spaces().stream().filter(s -> s.getEsTopicSpaceId().equals(spaceId)).findFirst();
        }

        @Override
        public boolean canViewSpace(User who, Long spaceId) {
            return Long.valueOf(1L).equals(spaceId);
        }

        @Override
        public boolean canCreateTopic(User who, Long spaceId) {
            return adminOfOpen && Long.valueOf(1L).equals(spaceId) && Boolean.TRUE.equals(open.getIsActive());
        }

        @Override
        public boolean canEditTopic(User who, EsTopic topic) {
            return adminOfOpen && topic.getEsTopicSpaceId() == 1L || editableTopicIds.contains(topic.getEsTopicId());
        }

        @Override
        public List<EsTopicStageDefinition> stages(long spaceId) {
            EsTopicStageDefinition stage = new EsTopicStageDefinition();
            stage.setEsTopicStageDefinitionId(100L);
            stage.setStageName("Idea");
            stage.setStageDescription("Just an idea.");
            stage.setIsActive(true);
            return List.of(stage);
        }

        @Override
        public List<EsTopicPathDefinition> paths(long spaceId) {
            EsTopicPathDefinition path = new EsTopicPathDefinition();
            path.setEsTopicPathDefinitionId(200L);
            path.setPathName("Standard");
            path.setIsActive(true);
            return List.of(path);
        }

        @Override
        public List<EsNeighborhood> activeNeighborhoods(long spaceId) {
            EsNeighborhood neighborhood = new EsNeighborhood();
            neighborhood.setNeighborhoodName("North");
            return List.of(neighborhood);
        }

        @Override
        public List<EsTopic> topicsInSpace(long spaceId) {
            return topics.stream().filter(t -> t.getEsTopicSpaceId() == spaceId).toList();
        }

        @Override
        public Optional<EsTopic> topicByCode(String topicCode) {
            return topics.stream().filter(t -> t.getTopicCode().equals(topicCode)).findFirst();
        }

        @Override
        public Optional<EsTopic> topicById(long topicId) {
            return topics.stream().filter(t -> t.getEsTopicId() == topicId).findFirst();
        }

        @Override
        public Map<Long, List<String>> neighborhoodNames(List<Long> topicIds) {
            Map<Long, List<String>> result = new HashMap<>();
            for (Long id : topicIds) {
                if (neighborhoods.containsKey(id)) {
                    result.put(id, neighborhoods.get(id));
                }
            }
            return result;
        }

        @Override
        public List<TopicApiService.Editor> editors(long topicId) {
            return List.of(new TopicApiService.Editor("Pat Champion", "CHAMPION"));
        }

        @Override
        public List<TopicApiService.Relationship> relationships(long topicId) {
            return relationships;
        }

        @Override
        public List<TopicApiService.GuideReference> guides(long topicId) {
            return List.of();
        }

        @Override
        public String topicUrl(long topicId) {
            return "https://hub.example/es/topic/" + topicId;
        }

        @Override
        public String spaceUrl(EsTopicSpace space) {
            return "https://hub.example/es/topics?space=" + space.getSpaceCode();
        }
    }

    private final class Writer implements TopicApiService.Writer {
        @Override
        public TopicEditService.TopicEditResult create(User who, EsTopicSpace space, Map<String, ?> fields,
                boolean dryRun, Long tokenId) {
            record(dryRun ? "create-dry" : "create", tokenId, fields);
            EsTopic topic = new EsTopic();
            topic.setTopicCode((String) fields.get("topicCode"));
            topic.setTopicName((String) fields.get("topicName"));
            topic.setEsTopicSpaceId(space.getEsTopicSpaceId());
            topic.setStatus(EsTopic.EsTopicStatus.ACTIVE);
            if (!dryRun) {
                topic.setEsTopicId(500L);
                topic.setUpdatedAt(LocalDateTime.of(2026, 12, 1, 8, 0));
                topics.add(topic);
            }
            return new TopicEditService.TopicEditResult(topic, nextChanges, dryRun);
        }

        @Override
        public TopicEditService.TopicEditResult update(User who, EsTopic topic, LocalDateTime expectedUpdatedAt,
                Map<String, ?> fields, boolean dryRun, Long tokenId) {
            record(dryRun ? "update-dry" : "update", tokenId, fields);
            if (!expectedUpdatedAt.equals(topic.getUpdatedAt())) {
                throw new IllegalStateException("expected the stored value");
            }
            return new TopicEditService.TopicEditResult(topic, nextChanges, dryRun);
        }

        private void record(String what, Long tokenId, Map<String, ?> fields) {
            if (nextFailure != null) {
                throw nextFailure;
            }
            writes.add(what);
            lastTokenId = tokenId;
            lastFields = fields;
        }
    }
}
